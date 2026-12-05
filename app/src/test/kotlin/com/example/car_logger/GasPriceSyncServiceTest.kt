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
