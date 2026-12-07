package com.example.car_logger.services

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.data.insights.GasPriceResolver
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

@Immutable
data class GasPriceSyncStatusDisplay(
    val oilPriceApiKeyConfigured: Boolean,
    val stateCode: String?,
    val lastSyncTimeMs: Long?,
    val lastSyncStatus: String?,
    val isStale: Boolean = false,
    val asOfDateIso: String? = null,
    val latestPricePerGallon: Double? = null,
    val latestSnapshotDateIso: String? = null,
    val useCustomGasPrice: Boolean = false,
    val includeMissingKeyShortCircuit: Boolean = false,
    val separator: String = " · "
)

sealed interface GasPriceSyncResult {
    data class Synced(
        val snapshot: GasPriceSnapshotEntity,
        val backfilledCount: Int = 0
    ) : GasPriceSyncResult
    data object SkippedMissingApiKey : GasPriceSyncResult
    data object SkippedMissingState : GasPriceSyncResult
    data class RateLimited(val message: String) : GasPriceSyncResult
    data class AuthError(val code: Int, val message: String) : GasPriceSyncResult
    data class TransientError(val message: String) : GasPriceSyncResult
}

class GasPriceSyncService(
    private val preferencesManager: PreferencesManager,
    private val gasPriceSnapshotDao: GasPriceSnapshotDao,
    internal val httpClient: OkHttpClient = AppContainer.defaultHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val earliestHistoryDateProvider: (suspend () -> LocalDate?)? = null
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.oilpriceapi.com"

        internal const val DEFAULT_BACKFILL_DAYS = 365L
        internal const val MAX_BACKFILL_YEARS = 5L
        internal const val BACKFILL_PER_PAGE = 500
        internal const val MAX_BACKFILL_PAGES = 5

        private const val PREFIX_AUTH_ERROR = "Auth error"
        private const val PREFIX_RATE_LIMITED = "Rate limited"
        private const val PREFIX_SYNC_FAILED = "Sync failed"
        private val ERROR_STATUS_PREFIXES = listOf(
            PREFIX_AUTH_ERROR,
            PREFIX_RATE_LIMITED,
            PREFIX_SYNC_FAILED
        )

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun isErrorSyncStatus(status: String?): Boolean {
            val trimmed = status?.trim()?.takeIf { it.isNotEmpty() } ?: return false
            return ERROR_STATUS_PREFIXES.any { prefix ->
                trimmed.startsWith(prefix, ignoreCase = true)
            }
        }

        fun formatSyncStatusSubtitle(
            display: GasPriceSyncStatusDisplay,
            nowMs: Long = System.currentTimeMillis()
        ): String {
            if (display.includeMissingKeyShortCircuit && !display.oilPriceApiKeyConfigured) {
                return "Add your OilPriceAPI key in Settings to enable daily state pricing."
            }
            val parts = mutableListOf<String>()
            val price = display.latestPricePerGallon
            if (price != null) {
                val formattedPrice = String.format(Locale.US, "$%.2f/gal", price)
                val dateSuffix = display.latestSnapshotDateIso?.let { " ($it)" }.orEmpty()
                parts.add("$formattedPrice$dateSuffix")
            } else if (display.isStale && !display.asOfDateIso.isNullOrBlank()) {
                parts.add("Cached ${GasPriceResolver.formatAsOfDate(display.asOfDateIso)}")
            }
            val status = display.lastSyncStatus?.trim()?.takeIf { it.isNotEmpty() }
            val relTime = OdometerSyncService.formatRelativeTime(
                display.lastSyncTimeMs?.takeIf { it > 0L },
                nowMs
            )
            when {
                status != null && relTime != null -> parts.add("$status${display.separator}$relTime")
                status != null -> parts.add(status)
                relTime != null -> parts.add("Synced $relTime")
            }
            if (parts.isNotEmpty()) {
                if (display.useCustomGasPrice) {
                    parts.add("Custom override active")
                }
                return parts.joinToString(display.separator)
            }
            val code = display.stateCode?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }
            return when {
                !display.oilPriceApiKeyConfigured && code == null ->
                    "Add OilPriceAPI key & select state"
                !display.oilPriceApiKeyConfigured -> "Add OilPriceAPI key to enable sync"
                code == null -> "Select a U.S. state to enable sync"
                else -> "Ready to sync $code daily at 7:00 AM"
            }
        }

        suspend fun updateStateCodeAndScheduleSync(
            stateCode: String,
            preferencesManager: PreferencesManager,
            syncSchedulerController: SyncSchedulerController
        ): Boolean {
            val state = UsStateCatalog.findByCode(stateCode) ?: return false
            preferencesManager.setGasPriceStateCode(state.code)
            reconcileDailySyncSchedule(preferencesManager, syncSchedulerController)
            return true
        }

        suspend fun updateApiKeyAndScheduleSync(
            apiKey: String,
            preferencesManager: PreferencesManager,
            syncSchedulerController: SyncSchedulerController
        ) {
            val previousKey = preferencesManager.getOilPriceApiKey()?.trim().orEmpty()
            val nextKey = apiKey.trim()
            preferencesManager.setOilPriceApiKey(apiKey)
            if (nextKey.isEmpty() || nextKey != previousKey) {
                preferencesManager.setGasPriceTrialBackfillCompleted(false)
            }
            reconcileDailySyncSchedule(preferencesManager, syncSchedulerController)
        }

        suspend fun reconcileDailySyncSchedule(
            preferencesManager: PreferencesManager,
            syncSchedulerController: SyncSchedulerController
        ) {
            val hasKey = !preferencesManager.getOilPriceApiKey().isNullOrBlank()
            val hasValidState = UsStateCatalog.isValidCode(preferencesManager.getGasPriceStateCode())
            when {
                hasKey && hasValidState -> syncSchedulerController.scheduleDailyGasPriceSync()
                !hasKey -> syncSchedulerController.cancelDailyGasPriceSync()
            }
        }

        fun formatSyncResultMessage(result: GasPriceSyncResult): String = when (result) {
            is GasPriceSyncResult.Synced -> {
                val priceFormatted = String.format(Locale.US, "$%.2f/gal", result.snapshot.pricePerGallon)
                val backfillSuffix = when {
                    result.backfilledCount == 1 -> " · backfilled 1 day"
                    result.backfilledCount > 1 -> " · backfilled ${result.backfilledCount} days"
                    else -> ""
                }
                "Synced ${result.snapshot.stateCode} gas price ($priceFormatted)$backfillSuffix"
            }
            GasPriceSyncResult.SkippedMissingApiKey -> "Add an OilPriceAPI key first"
            GasPriceSyncResult.SkippedMissingState -> "Select a U.S. state first"
            is GasPriceSyncResult.AuthError ->
                "OilPriceAPI auth error (${result.code}): ${result.message}"
            is GasPriceSyncResult.RateLimited ->
                "OilPriceAPI rate limited: ${result.message}"
            is GasPriceSyncResult.TransientError ->
                "Gas price sync failed: ${result.message}"
        }
    }

    suspend fun syncToday(): GasPriceSyncResult = withContext(Dispatchers.IO) {
        val apiKey = preferencesManager.getOilPriceApiKey()?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            return@withContext GasPriceSyncResult.SkippedMissingApiKey
        }
        val state = UsStateCatalog.findByCode(preferencesManager.getGasPriceStateCode())
            ?: return@withContext GasPriceSyncResult.SkippedMissingState

        val url = "${baseUrl.trimEnd('/')}/v1/prices/latest?by_code=GASOLINE_RETAIL_STATE_${state.code}_USD"
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Token $apiKey")
            .addHeader("Accept", "application/json")
            .build()

        val nowMs = clock()
        try {
            httpClient.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext handleHttpError(response.code, bodyString, nowMs)
                }

                val price = parsePricePerGallon(bodyString)
                if (price == null || !price.isFinite() || price <= 0.0) {
                    val message = "Invalid price response from OilPriceAPI"
                    recordSyncMetadata(nowMs, "$PREFIX_SYNC_FAILED: $message")
                    return@withContext GasPriceSyncResult.TransientError(message)
                }

                val localDate = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
                val snapshot = GasPriceSnapshotEntity(
                    dateIso = localDate.toString(),
                    epochDay = localDate.toEpochDay(),
                    stateCode = state.code,
                    pricePerGallon = price,
                    fetchedAtMs = nowMs
                )
                gasPriceSnapshotDao.upsertSnapshot(snapshot)
                val formattedPrice = String.format(Locale.US, "$%.2f/gal", price)
                recordSyncMetadata(nowMs, "Synced ${state.code} ($formattedPrice)")
                GasPriceSyncResult.Synced(snapshot)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            recordSyncMetadata(nowMs, "$PREFIX_SYNC_FAILED: $message")
            GasPriceSyncResult.TransientError(message)
        }
    }

    /**
     * Runs [syncToday] and, if a one-off historical backfill has not yet been completed or declined
     * for the current OilPriceAPI key, attempts a silent best-effort backfill from OilPriceAPI's
     * `/v1/prices/historical` endpoint (available during the 7-day free trial).
     *
     * Any `402 UPGRADE_REQUIRED` (expired trial / Free tier) marks the one-off attempt resolved so
     * future daily syncs only call `/v1/prices/latest`.
     */
    suspend fun syncTodayWithTrialBackfill(): GasPriceSyncResult = withContext(Dispatchers.IO) {
        val todayResult = syncToday()
        if (todayResult !is GasPriceSyncResult.Synced) {
            return@withContext todayResult
        }
        if (preferencesManager.isGasPriceTrialBackfillCompleted()) {
            return@withContext todayResult
        }
        val apiKey = preferencesManager.getOilPriceApiKey()?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            return@withContext todayResult
        }

        val today = LocalDate.ofEpochDay(todayResult.snapshot.epochDay)
        val nowMs = todayResult.snapshot.fetchedAtMs
        val backfilledCount = performOneOffTrialBackfill(
            stateCode = todayResult.snapshot.stateCode,
            apiKey = apiKey,
            today = today,
            nowMs = nowMs
        )
        if (backfilledCount > 0) {
            val formattedPrice = String.format(Locale.US, "$%.2f/gal", todayResult.snapshot.pricePerGallon)
            val dayLabel = if (backfilledCount == 1) "1 day" else "$backfilledCount days"
            recordSyncMetadata(nowMs, "Synced ${todayResult.snapshot.stateCode} ($formattedPrice) · +$dayLabel")
            todayResult.copy(backfilledCount = backfilledCount)
        } else {
            todayResult
        }
    }

    private suspend fun performOneOffTrialBackfill(
        stateCode: String,
        apiKey: String,
        today: LocalDate,
        nowMs: Long
    ): Int {
        val endDate = today.minusDays(1)
        val startDate = resolveBackfillStartDate(today, endDate)
        val collectedByDate = linkedMapOf<String, GasPriceSnapshotEntity>()

        try {
            for (page in 1..MAX_BACKFILL_PAGES) {
                val url = "${baseUrl.trimEnd('/')}/v1/prices/historical" +
                    "?by_code=GASOLINE_RETAIL_STATE_${stateCode}_USD" +
                    "&start_date=$startDate" +
                    "&end_date=$endDate" +
                    "&interval=daily" +
                    "&page=$page" +
                    "&per_page=$BACKFILL_PER_PAGE"
                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Token $apiKey")
                    .addHeader("Accept", "application/json")
                    .build()

                var totalPages = 1
                var pageSnapshots: List<GasPriceSnapshotEntity>? = null
                var shouldAbort = false

                httpClient.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val errorCode = extractErrorCode(bodyString)
                        val isPermanentPlanGate = response.code in setOf(400, 402, 403, 404, 422) ||
                            (response.code == 429 && errorCode.equals("TRIAL_LIMIT_EXCEEDED", ignoreCase = true))
                        if (isPermanentPlanGate) {
                            preferencesManager.setGasPriceTrialBackfillCompleted(true)
                        }
                        shouldAbort = true
                        return@use
                    }

                    totalPages = response.header("X-Total-Pages")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    pageSnapshots = parseHistoricalSnapshots(
                        bodyString = bodyString,
                        stateCode = stateCode,
                        today = today,
                        fetchedAtMs = nowMs
                    )
                }

                if (shouldAbort) {
                    return 0
                }
                val parsed = pageSnapshots ?: return 0
                parsed.forEach { snapshot ->
                    collectedByDate.putIfAbsent(snapshot.dateIso, snapshot)
                }
                if (parsed.isEmpty() || page >= totalPages) {
                    break
                }
            }

            val existingDates = gasPriceSnapshotDao.getAllSnapshotsList()
                .asSequence()
                .filter { it.pricePerGallon.isFinite() && it.pricePerGallon > 0.0 }
                .map { it.dateIso }
                .toSet()

            val newSnapshots = collectedByDate.values.filter { it.dateIso !in existingDates }
            if (newSnapshots.isNotEmpty()) {
                gasPriceSnapshotDao.upsertSnapshots(newSnapshots)
            }
            preferencesManager.setGasPriceTrialBackfillCompleted(true)
            return newSnapshots.size
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return 0
        }
    }

    private suspend fun resolveBackfillStartDate(today: LocalDate, endDate: LocalDate): LocalDate {
        val defaultStart = today.minusDays(DEFAULT_BACKFILL_DAYS)
        val minAllowedStart = today.minusYears(MAX_BACKFILL_YEARS)
        val earliestNeeded = try {
            earliestHistoryDateProvider?.invoke()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val candidate = if (earliestNeeded != null && earliestNeeded.isBefore(defaultStart)) {
            if (earliestNeeded.isBefore(minAllowedStart)) minAllowedStart else earliestNeeded
        } else {
            defaultStart
        }
        return if (candidate.isAfter(endDate)) endDate else candidate
    }

    private suspend fun handleHttpError(
        code: Int,
        bodyString: String,
        nowMs: Long
    ): GasPriceSyncResult {
        val detail = extractErrorMessage(bodyString) ?: "HTTP $code"
        return when (code) {
            401, 402, 403 -> {
                recordSyncMetadata(nowMs, "$PREFIX_AUTH_ERROR ($code): $detail")
                GasPriceSyncResult.AuthError(code = code, message = detail)
            }
            429 -> {
                recordSyncMetadata(nowMs, "$PREFIX_RATE_LIMITED (429): $detail")
                GasPriceSyncResult.RateLimited(message = detail)
            }
            else -> {
                recordSyncMetadata(nowMs, "$PREFIX_SYNC_FAILED (HTTP $code): $detail")
                GasPriceSyncResult.TransientError(message = "HTTP $code: $detail")
            }
        }
    }

    private suspend fun recordSyncMetadata(timestampMs: Long, status: String) {
        preferencesManager.setLastGasPriceSyncTimeMs(timestampMs)
        preferencesManager.setLastGasPriceSyncStatus(status)
    }

    private fun parsePricePerGallon(bodyString: String): Double? {
        if (bodyString.isBlank()) return null
        return try {
            val root = json.parseToJsonElement(bodyString) as? JsonObject ?: return null
            val dataElement: JsonElement = root["data"] ?: return null
            val dataObject: JsonObject? = when (dataElement) {
                is JsonObject -> dataElement
                is JsonArray -> dataElement.firstOrNull() as? JsonObject
                else -> null
            }
            dataObject?.get("price")?.jsonPrimitive?.doubleOrNull
        } catch (_: Exception) {
            null
        }
    }

    private fun parseHistoricalSnapshots(
        bodyString: String,
        stateCode: String,
        today: LocalDate,
        fetchedAtMs: Long
    ): List<GasPriceSnapshotEntity>? {
        if (bodyString.isBlank()) return null
        return try {
            val root = json.parseToJsonElement(bodyString) as? JsonObject ?: return null
            val dataElement = root["data"] ?: return null
            val pricesArray: JsonArray = when (dataElement) {
                is JsonObject -> dataElement["prices"] as? JsonArray ?: return null
                is JsonArray -> dataElement
                else -> return null
            }
            pricesArray.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val price = obj["price"]?.jsonPrimitive?.doubleOrNull
                    ?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
                val date = parseHistoricalUtcDate(obj) ?: return@mapNotNull null
                if (!date.isBefore(today)) return@mapNotNull null
                GasPriceSnapshotEntity(
                    dateIso = date.toString(),
                    epochDay = date.toEpochDay(),
                    stateCode = stateCode,
                    pricePerGallon = price,
                    fetchedAtMs = fetchedAtMs
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseHistoricalUtcDate(obj: JsonObject): LocalDate? {
        val raw = obj["source_date"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj["observed_at"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj["created_at"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null

        return runCatching { LocalDate.parse(raw) }.getOrNull()
            ?: runCatching { Instant.parse(raw).atZone(ZoneOffset.UTC).toLocalDate() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(raw).atZoneSameInstant(ZoneOffset.UTC).toLocalDate() }.getOrNull()
            ?: if (raw.length >= 10) runCatching { LocalDate.parse(raw.substring(0, 10)) }.getOrNull() else null
    }

    private fun extractErrorCode(bodyString: String): String? {
        if (bodyString.isBlank()) return null
        return try {
            val root = json.parseToJsonElement(bodyString) as? JsonObject ?: return null
            val topLevel = root["error_code"]?.jsonPrimitive?.contentOrNull
            val nested = (root["error"] as? JsonObject)?.get("code")?.jsonPrimitive?.contentOrNull
            (topLevel ?: nested)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractErrorMessage(bodyString: String): String? {
        if (bodyString.isBlank()) return null
        return try {
            val root = json.parseToJsonElement(bodyString) as? JsonObject ?: return null
            val raw = root["error"]?.let { elem ->
                when (elem) {
                    is JsonObject -> elem["message"]?.jsonPrimitive?.contentOrNull
                    else -> elem.jsonPrimitive.contentOrNull
                }
            } ?: root["message"]?.jsonPrimitive?.contentOrNull
            raw?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }
}
