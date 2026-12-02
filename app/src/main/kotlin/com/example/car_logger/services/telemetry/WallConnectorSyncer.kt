package com.example.car_logger.services.telemetry

import android.util.Log
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.TeslaWallConnectorChargeSession
import com.example.car_logger.services.TeslaWallConnectorDevice
import com.example.car_logger.services.WallConnectorSyncResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

internal class WallConnectorSyncer(
    private val preferencesManager: PreferencesManager,
    private val chargingSessionDao: ChargingSessionDao?,
    private val teslaAuthClient: TeslaAuthClient,
    private val stateSink: TelemetrySyncStateSink
) {
    companion object {
        private const val TAG = "OdometerSyncService"
        private const val MISSING_ENERGY_SCOPE_MSG =
            "Tesla token is missing energy_device_data scope — tap Reconnect in Settings"
        private const val UNAUTHORIZED_NO_DETAIL_MSG =
            "Tesla token expired or unauthorized (401) — reconnect or update token in Settings"
    }

    private data class TelemetryWindowParams(
        val zoneId: ZoneId,
        val startFormatted: String,
        val endFormatted: String,
        val encodedStart: String,
        val encodedEnd: String,
        val encodedStartDate: String,
        val encodedEndDate: String,
        val encodedTz: String
    )

    private sealed interface ProductsFetchResult {
        data class Success(val body: String, val token: String) : ProductsFetchResult
        data class Failure(val syncResult: WallConnectorSyncResult) : ProductsFetchResult
    }

    private sealed interface SiteTelemetryResult {
        data class Success(val sessions: List<TeslaWallConnectorChargeSession>, val token: String) : SiteTelemetryResult
        data class SiteFailure(val errorText: String, val token: String) : SiteTelemetryResult
        data class Terminal(val syncResult: WallConnectorSyncResult) : SiteTelemetryResult
    }

    suspend fun syncWallConnectorCharging(
        cars: List<Car>,
        lookbackDays: Int? = null
    ): WallConnectorSyncResult = withContext(Dispatchers.IO) {
        val dao = chargingSessionDao ?: return@withContext WallConnectorSyncResult.Error("Charging database unavailable")
        val (storedAccess, _, _) = preferencesManager.getTeslaTokens()
        if (storedAccess.isNullOrBlank()) {
            return@withContext WallConnectorSyncResult.NotConfigured
        }
        val initialToken = teslaAuthClient.getValidTeslaAccessToken()
        if (initialToken.isNullOrBlank()) {
            val expiredMsg = "Tesla access token expired — reconnect or paste a new token in Settings"
            return@withContext recordRawMessage(expiredMsg, WallConnectorSyncResult.Error(expiredMsg))
        }

        stateSink.setSyncing(true)
        try {
            val products = fetchProducts(initialToken)
            if (products is ProductsFetchResult.Failure) {
                return@withContext products.syncResult
            }
            var token = (products as ProductsFetchResult.Success).token

            val discoveredDevices = WallConnectorDeviceParser.parseTeslaEnergySites(products.body)
            val uniqueSiteIds = discoveredDevices.map { it.energySiteId }.distinct()
            if (uniqueSiteIds.isEmpty()) {
                return@withContext handleNoSitesFound(token)
            }

            val (enrichedDevices, afterEnrichToken) = enrichWallConnectorDevices(discoveredDevices, uniqueSiteIds, token)
            token = afterEnrichToken

            val existingSessions = dao.getAllSessionsList()
            val hasHistory = existingSessions.any { it.uploadBatchId == ElectricityImportParser.AUTO_WALL_CONNECTOR_BATCH_ID }
            val lastChargerSyncMs = preferencesManager.getLastChargerSyncTime()
            val effectiveLookbackDays = (lookbackDays ?: if (lastChargerSyncMs == 0L || !hasHistory) 30 else 7)
                .coerceIn(1, 30)
            val window = resolveTelemetryWindow(effectiveLookbackDays)

            Log.i(
                TAG,
                "Wall Connector sync: sites=${uniqueSiteIds.size}, devices=${enrichedDevices.size}, " +
                    "lookback=${effectiveLookbackDays}d (${window.startFormatted} -> ${window.endFormatted})"
            )

            val allRawSessions = mutableListOf<TeslaWallConnectorChargeSession>()
            val siteErrors = mutableListOf<String>()
            for (siteId in uniqueSiteIds) {
                when (val siteResult = fetchSiteTelemetryHistory(siteId, window, token)) {
                    is SiteTelemetryResult.Terminal -> return@withContext siteResult.syncResult
                    is SiteTelemetryResult.SiteFailure -> {
                        token = siteResult.token
                        siteErrors.add(siteResult.errorText)
                    }
                    is SiteTelemetryResult.Success -> {
                        token = siteResult.token
                        allRawSessions.addAll(siteResult.sessions)
                    }
                }
            }

            if (allRawSessions.isEmpty() && siteErrors.isNotEmpty()) {
                return@withContext recordErrorStatus(WallConnectorSyncResult.Error(siteErrors.first()))
            }

            val (gen3OverrideCarId, universalOverrideCarId) = preferencesManager.getWallConnectorCarMapping()
            val nowMs = System.currentTimeMillis()
            val newEntities = WallConnectorParser.buildWallConnectorSessionEntities(
                rawSessions = allRawSessions,
                devices = enrichedDevices,
                cars = cars,
                gen3OverrideCarId = gen3OverrideCarId,
                universalOverrideCarId = universalOverrideCarId,
                existingIds = existingSessions.map { it.id }.toSet(),
                existingFingerprints = existingSessions.map { it.fingerprint }.toSet(),
                uploadedAtMs = nowMs,
                zoneId = window.zoneId
            )
            if (newEntities.isNotEmpty()) {
                dao.insertSessions(newEntities)
            }

            val result = WallConnectorSyncResult.Synced(
                insertedCount = newEntities.size,
                totalKwhAdded = newEntities.sumOf { it.kwh },
                totalSessionsScanned = allRawSessions.size
            )
            val statusMsg = TelemetryStatusFormatters.formatWallConnectorSyncMessage(result)
            preferencesManager.recordChargerSyncResult(nowMs, statusMsg)
            stateSink.setMessage(statusMsg)
            result
        } finally {
            stateSink.setSyncing(false)
        }
    }

    private suspend fun fetchProducts(initialToken: String): ProductsFetchResult {
        val (productsCode, productsBody, refreshedToken) = try {
            teslaAuthClient.executeTeslaGetWithRefresh(
                "${OdometerSyncService.TESLA_API_BASE}/api/1/products",
                initialToken
            )
        } catch (e: Exception) {
            val res = WallConnectorSyncResult.Error("Network error: ${e.message ?: e.javaClass.simpleName}")
            return ProductsFetchResult.Failure(recordErrorStatus(res))
        }

        val authOutcome = classifyWallConnectorAuthError(productsCode, productsBody)
        if (authOutcome != null) {
            val syncResult = when (authOutcome) {
                is TeslaAuthErrorOutcome.Unauthorized ->
                    recordRawMessage(authOutcome.message, WallConnectorSyncResult.Error(authOutcome.message))
                is TeslaAuthErrorOutcome.MissingScope ->
                    recordRawMessage(authOutcome.message, WallConnectorSyncResult.MissingScope(authOutcome.message))
                is TeslaAuthErrorOutcome.Forbidden -> {
                    val errMsg = authOutcome.detail?.let { "Tesla API error (403: $it)" } ?: "Tesla products API (403)"
                    recordErrorStatus(WallConnectorSyncResult.Error(errMsg))
                }
            }
            return ProductsFetchResult.Failure(syncResult)
        }

        if (productsCode !in 200..299) {
            val detail = TeslaAuthClient.parseTeslaErrorDetail(productsBody)
            val errMsg = detail?.let { "Tesla products API ($productsCode: $it)" }
                ?: "Tesla products API ($productsCode)"
            return ProductsFetchResult.Failure(recordErrorStatus(WallConnectorSyncResult.Error(errMsg)))
        }

        return ProductsFetchResult.Success(productsBody, refreshedToken)
    }

    private suspend fun handleNoSitesFound(token: String): WallConnectorSyncResult {
        val jwtScopes = TelemetryJsonUtils.extractJwtScopes(token)
        if (jwtScopes != null && !jwtScopes.contains(OdometerSyncService.TESLA_SCOPE_ENERGY_DEVICE_DATA)) {
            return recordRawMessage(MISSING_ENERGY_SCOPE_MSG, WallConnectorSyncResult.MissingScope(MISSING_ENERGY_SCOPE_MSG))
        }
        val noDevicesRes = WallConnectorSyncResult.NoDevices()
        return recordRawMessage(noDevicesRes.message, noDevicesRes)
    }

    private fun resolveTelemetryWindow(effectiveLookbackDays: Int): TelemetryWindowParams {
        val zoneId = ZoneId.systemDefault()
        val endZdt = ZonedDateTime.now(zoneId).truncatedTo(ChronoUnit.SECONDS)
        val startCandidate = endZdt.minusDays(effectiveLookbackDays.toLong())
            .withHour(0).withMinute(0).withSecond(0).withNano(0)
        val earliestAllowedStart = Instant.ofEpochMilli(
            endZdt.toInstant().toEpochMilli() - 30L * 86_400_000L
        ).atZone(zoneId).truncatedTo(ChronoUnit.SECONDS)
        val startZdt = if (startCandidate.isBefore(earliestAllowedStart)) earliestAllowedStart else startCandidate

        val startFormatted = startZdt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        val endFormatted = endZdt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        return TelemetryWindowParams(
            zoneId = zoneId,
            startFormatted = startFormatted,
            endFormatted = endFormatted,
            encodedStart = URLEncoder.encode(startFormatted, "UTF-8"),
            encodedEnd = URLEncoder.encode(endFormatted, "UTF-8"),
            encodedStartDate = URLEncoder.encode(startZdt.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE), "UTF-8"),
            encodedEndDate = URLEncoder.encode(endZdt.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE), "UTF-8"),
            encodedTz = URLEncoder.encode(zoneId.id, "UTF-8")
        )
    }

    private suspend fun fetchSiteTelemetryHistory(
        siteId: String,
        window: TelemetryWindowParams,
        initialToken: String
    ): SiteTelemetryResult {
        var token = initialToken
        val primaryUrl = "${OdometerSyncService.TESLA_API_BASE}/api/1/energy_sites/$siteId/telemetry_history" +
            "?kind=charge&start_date=${window.encodedStart}&end_date=${window.encodedEnd}&time_zone=${window.encodedTz}"
        val fallbackUrl = "${OdometerSyncService.TESLA_API_BASE}/api/1/energy_sites/$siteId/telemetry_history" +
            "?kind=charge&start_date=${window.encodedStartDate}&end_date=${window.encodedEndDate}&time_zone=${window.encodedTz}"

        return try {
            var (code, bodyStr, updatedToken) = teslaAuthClient.executeTeslaGetWithRefresh(primaryUrl, token)
            token = updatedToken
            if (code == 400) {
                val retry = teslaAuthClient.executeTeslaGetWithRefresh(fallbackUrl, token)
                code = retry.first
                bodyStr = retry.second
                token = retry.third
            }

            val authOutcome = classifyWallConnectorAuthError(code, bodyStr)
            if (authOutcome != null) {
                return when (authOutcome) {
                    is TeslaAuthErrorOutcome.Unauthorized -> SiteTelemetryResult.Terminal(
                        recordRawMessage(authOutcome.message, WallConnectorSyncResult.Error(authOutcome.message))
                    )
                    is TeslaAuthErrorOutcome.MissingScope -> SiteTelemetryResult.Terminal(
                        recordRawMessage(authOutcome.message, WallConnectorSyncResult.MissingScope(authOutcome.message))
                    )
                    is TeslaAuthErrorOutcome.Forbidden -> {
                        val err = authOutcome.detail?.let { "Site $siteId (403: $it)" } ?: "Site $siteId (403)"
                        SiteTelemetryResult.SiteFailure(err, token)
                    }
                }
            }

            if (code !in 200..299) {
                val detail = TeslaAuthClient.parseTeslaErrorDetail(bodyStr)
                val err = detail?.let { "Site $siteId ($code: $it)" } ?: "Site $siteId ($code)"
                return SiteTelemetryResult.SiteFailure(err, token)
            }

            val siteSessions = WallConnectorParser.parseTeslaWallConnectorChargeHistory(bodyStr, siteId)
            logSiteTelemetryResult(siteId, code, bodyStr, siteSessions)
            SiteTelemetryResult.Success(siteSessions, token)
        } catch (e: Exception) {
            Log.w(TAG, "Wall Connector telemetry_history fetch failed for $siteId: ${e.message}")
            SiteTelemetryResult.SiteFailure("Site $siteId (${e.message ?: e.javaClass.simpleName})", token)
        }
    }

    private fun logSiteTelemetryResult(
        siteId: String,
        code: Int,
        bodyStr: String,
        siteSessions: List<TeslaWallConnectorChargeSession>
    ) {
        if (siteSessions.isNotEmpty()) {
            Log.i(TAG, "Site $siteId telemetry_history HTTP $code -> ${siteSessions.size} parsed session(s)")
            return
        }
        val keysSummary = runCatching {
            val rootObj = telemetryJson.parseToJsonElement(bodyStr) as? JsonObject
            val respObj = rootObj?.get("response") as? JsonObject
            "top=${rootObj?.keys?.joinToString(",") ?: "non-obj"};" +
                "resp=${respObj?.keys?.joinToString(",") ?: "non-obj"}"
        }.getOrElse { "unparseable" }
        Log.i(TAG, "Site $siteId telemetry_history HTTP $code -> 0 parsed sessions ($keysSummary)")
    }

    private fun classifyWallConnectorAuthError(code: Int, body: String): TeslaAuthErrorOutcome? =
        classifyTeslaAuthError(
            code = code,
            body = body,
            unauthorizedWithDetail = { "Tesla authorization failed (401: $it) — reconnect or update token in Settings" },
            unauthorizedNoDetail = UNAUTHORIZED_NO_DETAIL_MSG,
            missingScopeMessage = MISSING_ENERGY_SCOPE_MSG
        )

    private suspend fun enrichWallConnectorDevices(
        discoveredDevices: List<TeslaWallConnectorDevice>,
        uniqueSiteIds: List<String>,
        initialToken: String
    ): Pair<List<TeslaWallConnectorDevice>, String> {
        var token = initialToken
        val enrichedDevices = mutableListOf<TeslaWallConnectorDevice>()
        for (siteId in uniqueSiteIds) {
            val siteDevices = discoveredDevices.filter { it.energySiteId == siteId }
            val needsSiteInfo = siteDevices.all { it.din.isNullOrBlank() && it.partNumber.isNullOrBlank() }
            if (!needsSiteInfo) {
                enrichedDevices.addAll(siteDevices)
                continue
            }
            val parsedInfo = try {
                val (infoCode, infoBody, updatedToken) = teslaAuthClient.executeTeslaGetWithRefresh(
                    "${OdometerSyncService.TESLA_API_BASE}/api/1/energy_sites/$siteId/site_info",
                    token
                )
                token = updatedToken
                if (infoCode in 200..299) {
                    WallConnectorDeviceParser.parseTeslaSiteInfoWallConnectors(
                        siteInfoJson = infoBody,
                        energySiteId = siteId,
                        fallbackSiteName = siteDevices.firstOrNull()?.siteName,
                        startingIndex = enrichedDevices.size
                    )
                } else {
                    emptyList()
                }
            } catch (_: Exception) {
                emptyList()
            }
            enrichedDevices.addAll(parsedInfo.ifEmpty { siteDevices })
        }
        return Pair(enrichedDevices, token)
    }

    private suspend fun recordRawMessage(statusMsg: String, res: WallConnectorSyncResult): WallConnectorSyncResult {
        preferencesManager.recordChargerSyncResult(System.currentTimeMillis(), statusMsg)
        stateSink.setMessage(statusMsg)
        return res
    }

    private suspend fun recordErrorStatus(res: WallConnectorSyncResult): WallConnectorSyncResult {
        val statusMsg = TelemetryStatusFormatters.formatWallConnectorSyncMessage(res)
        return recordRawMessage(statusMsg, res)
    }
}
