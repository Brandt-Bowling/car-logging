package com.example.car_logger.services

import com.example.car_logger.data.gas.UsStateCatalog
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

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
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
                    recordSyncMetadata(nowMs, "Sync failed: $message")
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
            recordSyncMetadata(nowMs, "Sync failed: $message")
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
                recordSyncMetadata(nowMs, "Auth error ($code): $detail")
                GasPriceSyncResult.AuthError(code = code, message = detail)
            }
            429 -> {
                recordSyncMetadata(nowMs, "Rate limited (429): $detail")
                GasPriceSyncResult.RateLimited(message = detail)
            }
            else -> {
                recordSyncMetadata(nowMs, "Sync failed (HTTP $code): $detail")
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
