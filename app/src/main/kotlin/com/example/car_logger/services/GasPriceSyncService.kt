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
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.ZoneId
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
    data class Synced(val snapshot: GasPriceSnapshotEntity) : GasPriceSyncResult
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
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.oilpriceapi.com"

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
            preferencesManager.setOilPriceApiKey(apiKey)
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
                "Synced ${result.snapshot.stateCode} gas price ($priceFormatted)"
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

    private fun extractErrorMessage(bodyString: String): String? {
        if (bodyString.isBlank()) return null
        return try {
            val root = json.parseToJsonElement(bodyString) as? JsonObject ?: return null
            val raw = root["error"]?.jsonPrimitive?.content
                ?: root["message"]?.jsonPrimitive?.content
            raw?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }
}
