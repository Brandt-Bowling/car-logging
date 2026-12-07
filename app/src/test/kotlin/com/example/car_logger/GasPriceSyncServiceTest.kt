package com.example.car_logger

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.security.AesGcmSecretCipher
import com.example.car_logger.services.GasPriceSyncResult
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GasPriceSyncStatusDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

class GasPriceSyncServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun withDeps(
        fixedNowMs: Long = 1_795_176_000_000L, // 2026-11-20T12:00:00Z
        zoneId: ZoneId = ZoneId.of("America/New_York"),
        httpHandler: (okhttp3.Request) -> Pair<Int, String> = { 200 to "{}" },
        block: suspend (
            prefs: PreferencesManager,
            dao: FakeGasPriceSnapshotDao,
            service: GasPriceSyncService,
            requestCount: () -> Int
        ) -> Unit
    ) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder("gas_${System.nanoTime()}"), "prefs.preferences_pb") }
            )
            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())
            val dao = FakeGasPriceSnapshotDao()
            var count = 0
            val client = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    count++
                    val req = chain.request()
                    val (code, body) = httpHandler(req)
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("HTTP $code")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build()
            val service = GasPriceSyncService(
                preferencesManager = prefs,
                gasPriceSnapshotDao = dao,
                httpClient = client,
                clock = { fixedNowMs },
                zoneId = zoneId
            )
            block(prefs, dao, service) { count }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `missing api key or missing state skips network call cleanly`() = withDeps { prefs, dao, service, requestCount ->
        assertEquals(GasPriceSyncResult.SkippedMissingApiKey, service.syncToday())
        assertEquals(0, requestCount())
        assertTrue(dao.snapshots.isEmpty())

        prefs.setOilPriceApiKey("oil_key_123")
        assertEquals(GasPriceSyncResult.SkippedMissingState, service.syncToday())
        assertEquals(0, requestCount())

        prefs.setGasPriceStateCode("ZZ")
        assertEquals(GasPriceSyncResult.SkippedMissingState, service.syncToday())
        assertEquals(0, requestCount())
    }

    @Test
    fun `happy path fetches state price, upserts today snapshot, and records sync metadata`() {
        var capturedUrl: String? = null
        var capturedAuth: String? = null
        val fixedMs = 1_795_176_000_000L // 2026-11-20T12:00:00Z -> 2026-11-20 in America/New_York
        withDeps(
            fixedNowMs = fixedMs,
            httpHandler = { req ->
                capturedUrl = req.url.toString()
                capturedAuth = req.header("Authorization")
                200 to """
                    {
                      "status": "success",
                      "data": {
                        "code": "GASOLINE_RETAIL_STATE_OH_USD",
                        "name": "U.S. Regular Gasoline Retail Price - Ohio",
                        "price": 3.149,
                        "currency": "USD",
                        "unit": "gallon"
                      }
                    }
                """.trimIndent()
            }
        ) { prefs, dao, service, requestCount ->
            prefs.setOilPriceApiKey("oil_secret_abc")
            prefs.setGasPriceStateCode("oh")

            val result = service.syncToday()

            assertEquals(1, requestCount())
            assertEquals(
                "https://api.oilpriceapi.com/v1/prices/latest?by_code=GASOLINE_RETAIL_STATE_OH_USD",
                capturedUrl
            )
            assertEquals("Token oil_secret_abc", capturedAuth)

            val synced = result as GasPriceSyncResult.Synced
            val expectedDate = LocalDate.of(2026, 11, 20)
            assertEquals("2026-11-20", synced.snapshot.dateIso)
            assertEquals(expectedDate.toEpochDay(), synced.snapshot.epochDay)
            assertEquals("OH", synced.snapshot.stateCode)
            assertEquals(3.149, synced.snapshot.pricePerGallon, 0.0001)
            assertEquals(fixedMs, synced.snapshot.fetchedAtMs)

            assertEquals(synced.snapshot, dao.getLatestSnapshot())
            assertEquals(fixedMs, prefs.getLastGasPriceSyncTimeMs())
            assertTrue(prefs.getLastGasPriceSyncStatus()!!.contains("OH"))
        }
    }

    @Test
    fun `defensively parses data array and UsStateCatalog includes all 50 states plus DC`() =
        withDeps(
            httpHandler = {
                200 to """
                    {
                      "status": "success",
                      "data": [
                        {
                          "code": "GASOLINE_RETAIL_STATE_DC_USD",
                          "price": 3.49
                        }
                      ]
                    }
                """.trimIndent()
            }
        ) { prefs, dao, service, _ ->
            assertEquals(51, UsStateCatalog.states.size)
            assertTrue(UsStateCatalog.isValidCode("DC"))
            assertTrue(UsStateCatalog.isValidCode("ca"))
            assertEquals("District of Columbia", UsStateCatalog.findByCode("dc")?.name)

            prefs.setOilPriceApiKey("oil_key")
            prefs.setGasPriceStateCode("DC")

            val result = service.syncToday() as GasPriceSyncResult.Synced
            assertEquals("DC", result.snapshot.stateCode)
            assertEquals(3.49, result.snapshot.pricePerGallon, 0.0001)
            assertEquals(1, dao.getAllSnapshotsList().size)
        }

    @Test
    fun `changing state preserves historical snapshots and upserts today snapshot`() =
        withDeps(
            httpHandler = {
                200 to """{"status":"success","data":{"price":4.59}}"""
            }
        ) { prefs, dao, service, _ ->
            val yesterday = GasPriceSnapshotEntity(
                dateIso = "2026-11-19",
                epochDay = LocalDate.of(2026, 11, 19).toEpochDay(),
                stateCode = "OH",
                pricePerGallon = 3.10,
                fetchedAtMs = 1_795_089_600_000L
            )
            dao.upsertSnapshot(yesterday)

            prefs.setOilPriceApiKey("oil_key")
            prefs.setGasPriceStateCode("CA")
            val result = service.syncToday() as GasPriceSyncResult.Synced

            assertEquals("CA", result.snapshot.stateCode)
            assertEquals(4.59, result.snapshot.pricePerGallon, 0.0001)

            val all = dao.getAllSnapshotsList()
            assertEquals(2, all.size)
            assertEquals("2026-11-20", all[0].dateIso)
            assertEquals("CA", all[0].stateCode)
            assertEquals(yesterday, all[1])
        }

    @Test
    fun `HTTP auth, rate limit, transient, and network errors keep cached snapshots intact`() {
        val cached = GasPriceSnapshotEntity(
            dateIso = "2026-11-19",
            epochDay = LocalDate.of(2026, 11, 19).toEpochDay(),
            stateCode = "OH",
            pricePerGallon = 3.15,
            fetchedAtMs = 1_795_089_600_000L
        )
        var nextHandler: (okhttp3.Request) -> Pair<Int, String> = { 401 to """{"error":"Invalid token"}""" }
        withDeps(
            httpHandler = { req -> nextHandler(req) }
        ) { prefs, dao, service, _ ->
            dao.upsertSnapshot(cached)
            prefs.setOilPriceApiKey("bad_key")
            prefs.setGasPriceStateCode("OH")

            val auth401 = service.syncToday()
            assertTrue(auth401 is GasPriceSyncResult.AuthError && auth401.code == 401)
            assertEquals(listOf(cached), dao.getAllSnapshotsList())
            assertTrue(prefs.getLastGasPriceSyncStatus()!!.contains("401"))

            nextHandler = { 402 to """{"message":"Payment required"}""" }
            val auth402 = service.syncToday()
            assertTrue(auth402 is GasPriceSyncResult.AuthError && auth402.code == 402)
            assertEquals(listOf(cached), dao.getAllSnapshotsList())

            nextHandler = { 429 to """{"message":"Too many requests"}""" }
            val rateLimited = service.syncToday()
            assertTrue(rateLimited is GasPriceSyncResult.RateLimited)
            assertEquals(listOf(cached), dao.getAllSnapshotsList())
            assertTrue(prefs.getLastGasPriceSyncStatus()!!.contains("Rate limited", ignoreCase = true))

            nextHandler = { 503 to """{"message":"Service unavailable"}""" }
            val transient503 = service.syncToday()
            assertTrue(transient503 is GasPriceSyncResult.TransientError)
            assertEquals(listOf(cached), dao.getAllSnapshotsList())

            nextHandler = { throw IOException("Network unreachable") }
            val transientIo = service.syncToday()
            assertTrue(transientIo is GasPriceSyncResult.TransientError)
            assertEquals(listOf(cached), dao.getAllSnapshotsList())

            nextHandler = { 200 to """{"status":"success","data":{"price":0.0}}""" }
            val invalidPrice = service.syncToday()
            assertTrue(invalidPrice is GasPriceSyncResult.TransientError)
            assertEquals(listOf(cached), dao.getAllSnapshotsList())
        }
    }

    @Test
    fun `CancellationException is always rethrown`() =
        withDeps(
            httpHandler = { throw CancellationException("Cancelled") }
        ) { prefs, _, service, _ ->
            prefs.setOilPriceApiKey("oil_key")
            prefs.setGasPriceStateCode("OH")
            try {
                service.syncToday()
                fail("Expected CancellationException to be rethrown")
            } catch (e: CancellationException) {
                assertEquals("Cancelled", e.message)
            }
        }

    @Test
    fun `isErrorSyncStatus and formatSyncStatusSubtitle handle error, stale, custom, and missing config states`() {
        assertFalse(GasPriceSyncService.isErrorSyncStatus(null))
        assertFalse(GasPriceSyncService.isErrorSyncStatus("Synced OH ($3.15/gal)"))
        assertTrue(GasPriceSyncService.isErrorSyncStatus("Auth error (401): Invalid token"))
        assertTrue(GasPriceSyncService.isErrorSyncStatus("Rate limited (429): Too many requests"))
        assertTrue(GasPriceSyncService.isErrorSyncStatus("Sync failed (HTTP 503): Unavailable"))

        val fixedNowMs = 1_800_000_000_000L
        val twoHoursAgoMs = fixedNowMs - (2 * 3_600_000L)

        assertEquals(
            "Add your OilPriceAPI key in Settings to enable daily state pricing.",
            GasPriceSyncService.formatSyncStatusSubtitle(
                GasPriceSyncStatusDisplay(
                    oilPriceApiKeyConfigured = false,
                    stateCode = "OH",
                    lastSyncTimeMs = null,
                    lastSyncStatus = null,
                    includeMissingKeyShortCircuit = true
                ),
                nowMs = fixedNowMs
            )
        )

        assertEquals(
            "Cached as of Nov 18 · Synced OH ($3.15/gal) · 2h ago",
            GasPriceSyncService.formatSyncStatusSubtitle(
                GasPriceSyncStatusDisplay(
                    oilPriceApiKeyConfigured = true,
                    stateCode = "OH",
                    lastSyncTimeMs = twoHoursAgoMs,
                    lastSyncStatus = "Synced OH ($3.15/gal)",
                    isStale = true,
                    asOfDateIso = "2026-11-18",
                    separator = " · "
                ),
                nowMs = fixedNowMs
            )
        )

        assertEquals(
            "$3.15/gal (2026-11-20) • Synced OH ($3.15/gal) • 2h ago • Custom override active",
            GasPriceSyncService.formatSyncStatusSubtitle(
                GasPriceSyncStatusDisplay(
                    oilPriceApiKeyConfigured = true,
                    stateCode = "OH",
                    lastSyncTimeMs = twoHoursAgoMs,
                    lastSyncStatus = "Synced OH ($3.15/gal)",
                    latestPricePerGallon = 3.15,
                    latestSnapshotDateIso = "2026-11-20",
                    useCustomGasPrice = true,
                    separator = " • "
                ),
                nowMs = fixedNowMs
            )
        )

        assertEquals(
            "Ready to sync OH daily at 7:00 AM",
            GasPriceSyncService.formatSyncStatusSubtitle(
                GasPriceSyncStatusDisplay(
                    oilPriceApiKeyConfigured = true,
                    stateCode = "oh",
                    lastSyncTimeMs = 0L,
                    lastSyncStatus = null
                ),
                nowMs = fixedNowMs
            )
        )
    }

    private data class MockHttpResponse(
        val code: Int,
        val body: String,
        val headers: Map<String, String> = emptyMap()
    )

    private fun withHistoricalDeps(
        fixedNowMs: Long = 1_795_176_000_000L, // 2026-11-20T12:00:00Z
        zoneId: ZoneId = ZoneId.of("America/New_York"),
        earliestHistoryDateProvider: (suspend () -> LocalDate?)? = null,
        httpHandler: (okhttp3.Request) -> MockHttpResponse,
        block: suspend (
            prefs: PreferencesManager,
            dao: FakeGasPriceSnapshotDao,
            service: GasPriceSyncService,
            capturedRequests: List<okhttp3.Request>
        ) -> Unit
    ) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder("gas_hist_${System.nanoTime()}"), "prefs.preferences_pb") }
            )
            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())
            val dao = FakeGasPriceSnapshotDao()
            val requests = mutableListOf<okhttp3.Request>()
            val client = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val req = chain.request()
                    requests += req
                    val mock = httpHandler(req)
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(mock.code)
                        .message("HTTP ${mock.code}")
                        .apply {
                            mock.headers.forEach { (name, value) -> header(name, value) }
                        }
                        .body(mock.body.toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build()
            val service = GasPriceSyncService(
                preferencesManager = prefs,
                gasPriceSnapshotDao = dao,
                httpClient = client,
                clock = { fixedNowMs },
                zoneId = zoneId,
                earliestHistoryDateProvider = earliestHistoryDateProvider
            )
            block(prefs, dao, service, requests)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `trial backfill paginates historical prices, preserves existing snapshots, and runs only once`() {
        val fixedMs = 1_795_176_000_000L // 2026-11-20 in America/New_York
        withHistoricalDeps(
            fixedNowMs = fixedMs,
            httpHandler = { req ->
                val url = req.url.toString()
                when {
                    url.contains("/v1/prices/latest") -> MockHttpResponse(
                        code = 200,
                        body = """{"status":"success","data":{"price":3.25}}"""
                    )
                    url.contains("/v1/prices/historical") && req.url.queryParameter("page") == "1" -> MockHttpResponse(
                        code = 200,
                        headers = mapOf("X-Total-Pages" to "2"),
                        body = """
                            {
                              "status": "success",
                              "data": {
                                "prices": [
                                  {"price": 3.99, "created_at": "2026-11-20T00:00:00.000Z"},
                                  {"price": 3.21, "source_date": "2026-11-19"},
                                  {"price": 3.18, "created_at": "2026-11-18T00:00:00.000Z"}
                                ]
                              }
                            }
                        """.trimIndent()
                    )
                    url.contains("/v1/prices/historical") && req.url.queryParameter("page") == "2" -> MockHttpResponse(
                        code = 200,
                        headers = mapOf("X-Total-Pages" to "2"),
                        body = """
                            {
                              "status": "success",
                              "data": {
                                "prices": [
                                  {"price": 3.10, "observed_at": "2026-11-17T15:30:00.000Z"},
                                  {"price": 3.05, "created_at": "2026-11-16T00:00:00.000Z"},
                                  {"price": 0.0, "created_at": "2026-11-15T00:00:00.000Z"}
                                ]
                              }
                            }
                        """.trimIndent()
                    )
                    else -> MockHttpResponse(404, "{}")
                }
            }
        ) { prefs, dao, service, requests ->
            // Existing snapshot for 2026-11-18 from prior state must remain untouched.
            val existingPrior = GasPriceSnapshotEntity(
                dateIso = "2026-11-18",
                epochDay = LocalDate.of(2026, 11, 18).toEpochDay(),
                stateCode = "CA",
                pricePerGallon = 4.65,
                fetchedAtMs = 1_795_000_000_000L
            )
            dao.upsertSnapshot(existingPrior)
            prefs.setOilPriceApiKey("trial_key_1")
            prefs.setGasPriceStateCode("OH")

            val firstResult = service.syncTodayWithTrialBackfill() as GasPriceSyncResult.Synced
            assertEquals(3.25, firstResult.snapshot.pricePerGallon, 0.0001)
            assertEquals(3, firstResult.backfilledCount)
            assertTrue(prefs.isGasPriceTrialBackfillCompleted())
            assertEquals(3, requests.size)

            val page1Url = requests[1].url
            assertEquals("GASOLINE_RETAIL_STATE_OH_USD", page1Url.queryParameter("by_code"))
            assertEquals("daily", page1Url.queryParameter("interval"))
            assertEquals("500", page1Url.queryParameter("per_page"))
            assertEquals("2025-11-20", page1Url.queryParameter("start_date"))
            assertEquals("2026-11-19", page1Url.queryParameter("end_date"))

            val all = dao.getAllSnapshotsList()
            assertEquals(listOf("2026-11-20", "2026-11-19", "2026-11-18", "2026-11-17", "2026-11-16"), all.map { it.dateIso })
            assertEquals("OH", all[0].stateCode)
            assertEquals(3.25, all[0].pricePerGallon, 0.0001)
            assertEquals("CA", all[2].stateCode)
            assertEquals(4.65, all[2].pricePerGallon, 0.0001)
            assertTrue(GasPriceSyncService.formatSyncResultMessage(firstResult).contains("backfilled 3 days"))
            assertFalse(GasPriceSyncService.isErrorSyncStatus(prefs.getLastGasPriceSyncStatus()))

            // Second sync skips /v1/prices/historical completely (1 request for /latest only).
            val secondResult = service.syncTodayWithTrialBackfill() as GasPriceSyncResult.Synced
            assertEquals(0, secondResult.backfilledCount)
            assertEquals(4, requests.size)
            assertTrue(requests.last().url.toString().contains("/v1/prices/latest"))
        }
    }

    @Test
    fun `402 UPGRADE_REQUIRED on historical endpoint settles backfill without failing daily sync`() {
        withHistoricalDeps(
            httpHandler = { req ->
                if (req.url.toString().contains("/v1/prices/latest")) {
                    MockHttpResponse(200, """{"status":"success","data":{"price":3.33}}""")
                } else {
                    MockHttpResponse(
                        402,
                        """
                        {
                          "error": "Historical data requires paid access",
                          "error_code": "UPGRADE_REQUIRED",
                          "reason": "trial_ended"
                        }
                        """.trimIndent()
                    )
                }
            }
        ) { prefs, dao, service, requests ->
            prefs.setOilPriceApiKey("expired_trial_key")
            prefs.setGasPriceStateCode("OH")

            val firstResult = service.syncTodayWithTrialBackfill() as GasPriceSyncResult.Synced
            assertEquals(0, firstResult.backfilledCount)
            assertEquals(3.33, firstResult.snapshot.pricePerGallon, 0.0001)
            assertEquals(1, dao.getAllSnapshotsList().size)
            assertTrue(prefs.isGasPriceTrialBackfillCompleted())
            assertFalse(GasPriceSyncService.isErrorSyncStatus(prefs.getLastGasPriceSyncStatus()))
            assertEquals(2, requests.size)

            // Subsequent syncs do not waste daily free-tier calls on /v1/prices/historical.
            service.syncTodayWithTrialBackfill()
            assertEquals(3, requests.size)
            assertTrue(requests.last().url.toString().contains("/v1/prices/latest"))
        }
    }

    @Test
    fun `transient 503 on historical endpoint keeps today synced and allows retry on next sync`() {
        var failHistory = true
        withHistoricalDeps(
            httpHandler = { req ->
                when {
                    req.url.toString().contains("/v1/prices/latest") ->
                        MockHttpResponse(200, """{"status":"success","data":{"price":3.40}}""")
                    failHistory ->
                        MockHttpResponse(503, """{"message":"Temporarily unavailable"}""")
                    else ->
                        MockHttpResponse(
                            200,
                            """{"status":"success","data":{"prices":[{"price":3.35,"source_date":"2026-11-19"}]}}"""
                        )
                }
            }
        ) { prefs, dao, service, requests ->
            prefs.setOilPriceApiKey("trial_key_retry")
            prefs.setGasPriceStateCode("OH")

            val first = service.syncTodayWithTrialBackfill() as GasPriceSyncResult.Synced
            assertEquals(0, first.backfilledCount)
            assertFalse(prefs.isGasPriceTrialBackfillCompleted())
            assertEquals(1, dao.getAllSnapshotsList().size)

            failHistory = false
            val second = service.syncTodayWithTrialBackfill() as GasPriceSyncResult.Synced
            assertEquals(1, second.backfilledCount)
            assertTrue(prefs.isGasPriceTrialBackfillCompleted())
            assertEquals(2, dao.getAllSnapshotsList().size)
            assertEquals(4, requests.size)
        }
    }

    @Test
    fun `earliestHistoryDateProvider extends backfill start_date and clamps at five years`() {
        val fixedMs = 1_795_176_000_000L // 2026-11-20
        withHistoricalDeps(
            fixedNowMs = fixedMs,
            earliestHistoryDateProvider = { LocalDate.of(2019, 1, 1) },
            httpHandler = { req ->
                if (req.url.toString().contains("/v1/prices/latest")) {
                    MockHttpResponse(200, """{"status":"success","data":{"price":3.12}}""")
                } else {
                    MockHttpResponse(200, """{"status":"success","data":{"prices":[]}}""")
                }
            }
        ) { prefs, _, service, requests ->
            prefs.setOilPriceApiKey("trial_key_clamp")
            prefs.setGasPriceStateCode("OH")

            val result = service.syncTodayWithTrialBackfill() as GasPriceSyncResult.Synced
            assertEquals(0, result.backfilledCount)
            assertTrue(prefs.isGasPriceTrialBackfillCompleted())

            val historyReq = requests[1].url
            assertEquals("2021-11-20", historyReq.queryParameter("start_date"))
            assertEquals("2026-11-19", historyReq.queryParameter("end_date"))
        }
    }

    @Test
    fun `updateApiKeyAndScheduleSync resets trial backfill flag only when key changes`() = withDeps { prefs, _, _, _ ->
        val noOpScheduler = object : com.example.car_logger.services.SyncSchedulerController {
            override fun scheduleDailyOdometerPoll() = Unit
            override fun cancelDailyOdometerPoll() = Unit
            override fun scheduleChargerSync(targetHour: Int, targetMinute: Int) = Unit
            override fun cancelChargerSync() = Unit
            override fun scheduleWorkChargingSync(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) = Unit
            override fun cancelWorkChargingSync() = Unit
            override fun scheduleDailyGasPriceSync() = Unit
            override fun cancelDailyGasPriceSync() = Unit
        }
        prefs.setGasPriceStateCode("OH")

        GasPriceSyncService.updateApiKeyAndScheduleSync("key_alpha", prefs, noOpScheduler)
        prefs.setGasPriceTrialBackfillCompleted(true)

        // Saving the same key keeps backfill completed.
        GasPriceSyncService.updateApiKeyAndScheduleSync("  key_alpha  ", prefs, noOpScheduler)
        assertTrue(prefs.isGasPriceTrialBackfillCompleted())

        // Switching to a new trial key resets backfill so it can run once for the new key.
        GasPriceSyncService.updateApiKeyAndScheduleSync("key_beta", prefs, noOpScheduler)
        assertFalse(prefs.isGasPriceTrialBackfillCompleted())
    }

    @Test
    fun `CancellationException during historical backfill is rethrown`() {
        withHistoricalDeps(
            httpHandler = { req ->
                if (req.url.toString().contains("/v1/prices/latest")) {
                    MockHttpResponse(200, """{"status":"success","data":{"price":3.20}}""")
                } else {
                    throw CancellationException("Cancelled backfill")
                }
            }
        ) { prefs, _, service, _ ->
            prefs.setOilPriceApiKey("trial_key_cancel")
            prefs.setGasPriceStateCode("OH")
            try {
                service.syncTodayWithTrialBackfill()
                fail("Expected CancellationException to be rethrown")
            } catch (e: CancellationException) {
                assertEquals("Cancelled backfill", e.message)
            }
        }
    }

    class FakeGasPriceSnapshotDao : GasPriceSnapshotDao {
        val snapshots = linkedMapOf<String, GasPriceSnapshotEntity>()
        private val flow = MutableStateFlow<List<GasPriceSnapshotEntity>>(emptyList())

        private fun publish() {
            flow.value = snapshots.values.sortedByDescending { it.epochDay }
        }

        override fun getAllSnapshots(): Flow<List<GasPriceSnapshotEntity>> = flow

        override suspend fun getAllSnapshotsList(): List<GasPriceSnapshotEntity> =
            snapshots.values.sortedByDescending { it.epochDay }

        override fun getRecentSnapshots(limit: Int): Flow<List<GasPriceSnapshotEntity>> =
            flow.map { it.take(limit) }

        override suspend fun getLatestSnapshot(): GasPriceSnapshotEntity? =
            snapshots.values.maxByOrNull { it.epochDay }

        override suspend fun upsertSnapshot(snapshot: GasPriceSnapshotEntity) {
            snapshots[snapshot.dateIso] = snapshot
            publish()
        }

        override suspend fun upsertSnapshots(snapshots: List<GasPriceSnapshotEntity>) {
            snapshots.forEach { this.snapshots[it.dateIso] = it }
            publish()
        }

        override suspend fun deleteAllSnapshots() {
            snapshots.clear()
            publish()
        }
    }
}
