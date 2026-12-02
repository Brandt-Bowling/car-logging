package com.example.car_logger.services.telemetry

import android.util.Log
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.SuperchargerSyncResult
import com.example.car_logger.services.TeslaSuperchargerSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal class TeslaSuperchargerSyncer(
    private val preferencesManager: PreferencesManager,
    private val chargingSessionDao: ChargingSessionDao?,
    private val teslaAuthClient: TeslaAuthClient,
    private val stateSink: TelemetrySyncStateSink
) {
    companion object {
        private const val TAG = "OdometerSyncService"
        private const val MISSING_CHARGING_SCOPE_MSG =
            "Requires Vehicle Charging Management (vehicle_charging_cmds) scope — enable in Tesla Developer Portal & reconnect"
        private const val UNAUTHORIZED_NO_DETAIL_MSG =
            "Tesla token expired (401) — reconnect in Settings"
        private const val PAGE_SIZE = 50
        private const val MAX_PAGES_PER_WINDOW = 5
    }

    private sealed interface WindowFetchResult {
        data class Success(val sessions: List<TeslaSuperchargerSession>, val token: String) : WindowFetchResult
        data class Failure(val result: SuperchargerSyncResult) : WindowFetchResult
    }

    suspend fun syncTeslaSuperchargerCharging(
        cars: List<Car>,
        lookbackDays: Int? = null,
        startInstant: Instant? = null,
        endInstant: Instant? = null
    ): SuperchargerSyncResult = withContext(Dispatchers.IO) {
        val dao = chargingSessionDao ?: return@withContext SuperchargerSyncResult.Error("Charging database unavailable")
        val (storedAccess, _, _) = preferencesManager.getTeslaTokens()
        if (storedAccess.isNullOrBlank()) {
            return@withContext SuperchargerSyncResult.NotConfigured
        }
        val initialToken = teslaAuthClient.getValidTeslaAccessToken()
        if (initialToken.isNullOrBlank()) {
            val expiredMsg = "Tesla access token expired — reconnect in Settings"
            return@withContext recordRawMessage(expiredMsg, SuperchargerSyncResult.Error(expiredMsg))
        }

        val jwtScopes = TelemetryJsonUtils.extractJwtScopes(initialToken)
        if (jwtScopes != null && !jwtScopes.contains(OdometerSyncService.TESLA_SCOPE_VEHICLE_CHARGING_CMDS)) {
            val missing = SuperchargerSyncResult.MissingScope(MISSING_CHARGING_SCOPE_MSG)
            preferencesManager.recordSuperchargerSyncResult(System.currentTimeMillis(), missing.message)
            return@withContext missing
        }

        stateSink.setSyncing(true)
        try {
            val existingSessions = dao.getAllSessionsList()
            val zoneId = ZoneId.systemDefault()
            val windows = resolveDateWindows(existingSessions, lookbackDays, startInstant, endInstant, zoneId)

            Log.i(
                TAG,
                "Supercharger sync: ${windows.size} window(s) (${windows.last().first} -> ${windows.first().second})"
            )

            var token: String = initialToken!!
            val allRaw = mutableListOf<TeslaSuperchargerSession>()
            for ((windowStart, windowEnd) in windows) {
                when (val fetched = fetchWindowPages(windowStart, windowEnd, token)) {
                    is WindowFetchResult.Failure -> return@withContext fetched.result
                    is WindowFetchResult.Success -> {
                        token = fetched.token
                        allRaw.addAll(fetched.sessions)
                    }
                }
            }

            val dedupedRaw = allRaw.distinctBy { it.sessionId }.sortedBy { it.startDateMs }
            val nowMs = System.currentTimeMillis()
            val newEntities = TeslaSuperchargerParser.buildSuperchargerSessionEntities(
                rawSessions = dedupedRaw,
                cars = cars,
                existingSessions = existingSessions,
                uploadedAtMs = nowMs,
                zoneId = zoneId
            )
            if (newEntities.isNotEmpty()) {
                dao.insertSessions(newEntities)
            }

            val result = SuperchargerSyncResult.Synced(
                insertedCount = newEntities.size,
                totalKwhAdded = newEntities.sumOf { it.kwh },
                totalCostAdded = newEntities.sumOf { it.directCost ?: 0.0 },
                totalSessionsScanned = dedupedRaw.size
            )
            recordFormattedResult(nowMs, result)
        } finally {
            stateSink.setSyncing(false)
        }
    }

    private fun resolveDateWindows(
        existingSessions: List<ChargingSessionEntity>,
        lookbackDays: Int?,
        startInstant: Instant?,
        endInstant: Instant?,
        zoneId: ZoneId
    ): List<Pair<Instant, Instant>> {
        val nowInstant = Instant.now()
        return when {
            startInstant != null -> TeslaSuperchargerParser.buildSuperchargerDateWindowsForRange(
                startInstant = startInstant,
                endInstant = endInstant ?: nowInstant,
                nowInstant = nowInstant
            )
            lookbackDays != null -> TeslaSuperchargerParser.buildSuperchargerDateWindows(
                endInstant = nowInstant,
                lookbackDays = lookbackDays,
                zoneId = zoneId
            )
            else -> TeslaSuperchargerParser.resolveIncrementalSuperchargerWindows(
                existingSessions = existingSessions,
                nowInstant = nowInstant,
                zoneId = zoneId
            )
        }
    }

    private suspend fun fetchWindowPages(
        windowStart: Instant,
        windowEnd: Instant,
        initialToken: String
    ): WindowFetchResult {
        var token = initialToken
        val encodedStart = URLEncoder.encode(DateTimeFormatter.ISO_INSTANT.format(windowStart), "UTF-8")
        val encodedEnd = URLEncoder.encode(DateTimeFormatter.ISO_INSTANT.format(windowEnd), "UTF-8")
        val collected = mutableListOf<TeslaSuperchargerSession>()

        for (pageNo in 1..MAX_PAGES_PER_WINDOW) {
            val url = "${OdometerSyncService.TESLA_API_BASE}/api/1/dx/charging/history" +
                "?startTime=$encodedStart&endTime=$encodedEnd&pageNo=$pageNo&pageSize=$PAGE_SIZE"
            val (code, bodyStr, updatedToken) = try {
                teslaAuthClient.executeTeslaGetWithRefresh(url, token)
            } catch (e: Exception) {
                val err = SuperchargerSyncResult.Error("Network error: ${e.message ?: e.javaClass.simpleName}")
                return WindowFetchResult.Failure(recordFormattedResult(System.currentTimeMillis(), err))
            }
            token = updatedToken

            val authOutcome = classifyTeslaAuthError(
                code = code,
                body = bodyStr,
                unauthorizedWithDetail = { "Tesla authorization failed (401: $it) — reconnect in Settings" },
                unauthorizedNoDetail = UNAUTHORIZED_NO_DETAIL_MSG,
                missingScopeMessage = MISSING_CHARGING_SCOPE_MSG
            )
            if (authOutcome != null) {
                val failureResult = when (authOutcome) {
                    is TeslaAuthErrorOutcome.Unauthorized ->
                        recordRawMessage(authOutcome.message, SuperchargerSyncResult.Error(authOutcome.message))
                    is TeslaAuthErrorOutcome.MissingScope ->
                        recordRawMessage(authOutcome.message, SuperchargerSyncResult.MissingScope(authOutcome.message))
                    is TeslaAuthErrorOutcome.Forbidden -> {
                        val err = SuperchargerSyncResult.Error(authOutcome.detail?.let { "Tesla (403: $it)" } ?: "Tesla (403)")
                        recordFormattedResult(System.currentTimeMillis(), err)
                    }
                }
                return WindowFetchResult.Failure(failureResult)
            }

            if (code !in 200..299) {
                val detail = TeslaAuthClient.parseTeslaErrorDetail(bodyStr)
                val err = SuperchargerSyncResult.Error(detail?.let { "Tesla ($code: $it)" } ?: "Tesla ($code)")
                return WindowFetchResult.Failure(recordFormattedResult(System.currentTimeMillis(), err))
            }

            val (pageSessions, hasMore) = TeslaSuperchargerParser.parseTeslaSuperchargerHistory(bodyStr)
            collected.addAll(pageSessions)
            if (!hasMore && pageSessions.size < PAGE_SIZE) {
                break
            }
        }
        return WindowFetchResult.Success(collected, token)
    }

    private suspend fun recordRawMessage(msg: String, result: SuperchargerSyncResult): SuperchargerSyncResult {
        preferencesManager.recordSuperchargerSyncResult(System.currentTimeMillis(), msg)
        stateSink.setMessage(msg)
        return result
    }

    private suspend fun recordFormattedResult(nowMs: Long, result: SuperchargerSyncResult): SuperchargerSyncResult {
        val statusMsg = TelemetryStatusFormatters.formatSuperchargerSyncMessage(result)
        preferencesManager.recordSuperchargerSyncResult(nowMs, statusMsg)
        stateSink.setMessage(statusMsg)
        return result
    }
}
