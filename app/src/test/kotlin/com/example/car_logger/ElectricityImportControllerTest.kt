package com.example.car_logger

import android.net.Uri
import android.net.testUri
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.UriContentReader
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.telemetry.TelemetryTestFixtures.FakeChargingSessionDao
import com.example.car_logger.telemetry.TelemetryTestFixtures.createMockClient
import com.example.car_logger.telemetry.TelemetryTestFixtures.createTestPreferencesManager
import com.example.car_logger.ui.screens.home.ElectricityImportController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ElectricityImportControllerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var controllerScope: CoroutineScope

    @Before
    fun setUp() {
        controllerScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        controllerScope.cancel()
    }

    private fun createPrefs(apiKey: String? = "test-key"): PreferencesManager {
        val prefs = createTestPreferencesManager(tempFolder, "elec_ctrl_${System.nanoTime()}")
        if (apiKey != null) {
            runBlocking { prefs.setGeminiApiKey(apiKey) }
        }
        return prefs
    }

    private fun mockGeminiClient(code: Int = 200, innerJson: String): OkHttpClient {
        val body = if (code in 200..299) {
            val escaped = Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(innerJson))
            """{"candidates":[{"content":{"parts":[{"text":$escaped}]}}]}"""
        } else {
            innerJson
        }
        return createMockClient { _, _ -> code to body }
    }

    private data class Harness(
        val controller: ElectricityImportController,
        val billDao: InMemoryUtilityBillDao,
        val sessionDao: FakeChargingSessionDao,
        val prefs: PreferencesManager,
        val toasts: Channel<String>
    )

    private fun createHarness(
        reader: UriContentReader = FakeUriContentReader(),
        geminiCode: Int = 200,
        geminiJson: String = "{}",
        prefs: PreferencesManager = createPrefs()
    ): Harness {
        val billDao = InMemoryUtilityBillDao()
        val sessionDao = FakeChargingSessionDao()
        val toasts = Channel<String>(Channel.UNLIMITED)
        val controller = ElectricityImportController(
            scope = controllerScope,
            utilityBillDao = billDao,
            chargingSessionDao = sessionDao,
            preferencesManager = prefs,
            geminiAiService = GeminiAiService(
                preferencesManager = prefs,
                client = mockGeminiClient(geminiCode, geminiJson)
            ),
            uriContentReader = reader,
            emitToast = { toasts.send(it) }
        )
        return Harness(controller, billDao, sessionDao, prefs, toasts)
    }

    private suspend fun awaitToast(toasts: Channel<String>): String =
        withTimeout(5_000) { toasts.receive() }

    @Test
    fun `manual sheet controls and venue state transitions update flows cleanly`() {
        val (ctrl) = createHarness()

        assertEquals(ChargingVenue.HOME, ctrl.insightsChargingVenue.value)
        ctrl.setInsightsChargingVenue(ChargingVenue.WORK)
        assertEquals(ChargingVenue.WORK, ctrl.insightsChargingVenue.value)

        ctrl.openManualUtilityBillSheet()
        assertTrue(ctrl.showUtilityBillSheet.value)
        assertNull(ctrl.pendingUtilityBillDraft.value)
        ctrl.dismissUtilityBillSheet()
        assertFalse(ctrl.showUtilityBillSheet.value)

        ctrl.openManualChargerUsageSheet()
        assertTrue(ctrl.showChargerUsageSheet.value)
        assertNull(ctrl.pendingChargerImport.value)
        ctrl.dismissChargerUsageSheet()
        assertFalse(ctrl.showChargerUsageSheet.value)
    }

    @Test
    fun `parseUtilityBillUri handles Gemini success, HTTP failure fallback, and unreadable file`() = runBlocking {
        val billJson = """
            {
              "providerName": "DTE Energy",
              "billingStartDate": "2026-10-01",
              "billingEndDate": "2026-10-31",
              "totalKwh": 1000.0,
              "totalAmount": 170.0,
              "fixedCharges": 10.0
            }
        """.trimIndent()
        val reader = FakeUriContentReader(
            fileNames = mapOf("good" to "dte_oct.pdf", "missing" to "missing_bill.pdf"),
            mimeTypes = mapOf("good" to "application/pdf", "missing" to "application/pdf"),
            bytes = mapOf("good" to "%PDF-1.4".toByteArray())
        )
        val (ctrl) = createHarness(reader = reader, geminiJson = billJson)

        ctrl.parseUtilityBillUri(testUri("content://test/good"))
        withTimeout(5_000) { ctrl.showUtilityBillSheet.first { it } }
        assertFalse(ctrl.isParsingElectricityFile.value)
        val draft = ctrl.pendingUtilityBillDraft.value
        assertNotNull(draft)
        assertEquals("gemini", draft!!.source)
        assertEquals("DTE Energy", draft.providerName)
        assertEquals(1000.0, draft.totalKwh, 0.001)
        assertNull(draft.error)
        ctrl.dismissUtilityBillSheet()

        ctrl.parseUtilityBillUri(testUri("content://test/missing"))
        withTimeout(5_000) { ctrl.showUtilityBillSheet.first { it } }
        assertFalse(ctrl.isParsingElectricityFile.value)
        val errDraft = ctrl.pendingUtilityBillDraft.value
        assertNotNull(errDraft)
        assertEquals("manual", errDraft!!.source)
        assertTrue(errDraft.error!!.contains("missing_bill.pdf"))

        val (failingCtrl) = createHarness(
            reader = reader,
            geminiCode = 500,
            geminiJson = """{"error":{"message":"Gemini unavailable"}}"""
        )
        failingCtrl.parseUtilityBillUri(testUri("content://test/good"))
        withTimeout(5_000) { failingCtrl.showUtilityBillSheet.first { it } }
        val fallbackDraft = failingCtrl.pendingUtilityBillDraft.value
        assertNotNull(fallbackDraft)
        assertEquals("manual", fallbackDraft!!.source)
        assertTrue(!fallbackDraft.error.isNullOrBlank())
    }

    @Test
    fun `parseChargerUsageUri parses CSV, rejects bad CSV, delegates image to Gemini, and handles errors`() = runBlocking {
        val geminiSessionsJson = """
            {
              "sessions": [
                {
                  "startDate": "2026-10-01",
                  "endDate": "2026-10-31",
                  "kwh": 320.0,
                  "venue": "HOME",
                  "chargerName": "Tesla Charge Stats",
                  "isSummary": true
                }
              ]
            }
        """.trimIndent()
        val reader = FakeUriContentReader(
            fileNames = mapOf(
                "csv_ok" to "wall_connector.csv",
                "csv_bad" to "unknown.csv",
                "img" to "charge_stats.png",
                "empty" to "unreadable.png"
            ),
            mimeTypes = mapOf(
                "csv_ok" to "text/csv",
                "csv_bad" to "text/csv",
                "img" to "image/png",
                "empty" to "image/png"
            ),
            bytes = mapOf(
                "csv_ok" to "Date,Energy (kWh)\n2026-10-12,18.4\n".toByteArray(),
                "csv_bad" to "ColA,ColB\nfoo,bar\n".toByteArray(),
                "img" to "png-bytes".toByteArray()
            )
        )
        val (ctrl) = createHarness(reader = reader, geminiJson = geminiSessionsJson)

        ctrl.parseChargerUsageUri(testUri("content://test/csv_ok"))
        withTimeout(5_000) { ctrl.showChargerUsageSheet.first { it } }
        assertEquals("csv", ctrl.pendingChargerImport.value!!.source)
        assertEquals(18.4, ctrl.pendingChargerImport.value!!.sessions.single().kwh, 0.001)
        ctrl.dismissChargerUsageSheet()

        ctrl.parseChargerUsageUri(testUri("content://test/csv_bad"))
        withTimeout(5_000) { ctrl.showChargerUsageSheet.first { it } }
        assertEquals("csv", ctrl.pendingChargerImport.value!!.source)
        assertTrue(ctrl.pendingChargerImport.value!!.sessions.isEmpty())
        assertTrue(ctrl.pendingChargerImport.value!!.error!!.contains("unknown.csv"))
        ctrl.dismissChargerUsageSheet()

        ctrl.parseChargerUsageUri(testUri("content://test/img"))
        withTimeout(5_000) { ctrl.showChargerUsageSheet.first { it } }
        assertEquals("gemini", ctrl.pendingChargerImport.value!!.source)
        assertEquals(320.0, ctrl.pendingChargerImport.value!!.sessions.single().kwh, 0.001)
        ctrl.dismissChargerUsageSheet()

        ctrl.parseChargerUsageUri(testUri("content://test/empty"))
        withTimeout(5_000) { ctrl.showChargerUsageSheet.first { it } }
        assertEquals("manual", ctrl.pendingChargerImport.value!!.source)
        assertTrue(ctrl.pendingChargerImport.value!!.error!!.contains("unreadable.png"))

        val (failingCtrl) = createHarness(
            reader = reader,
            geminiCode = 500,
            geminiJson = """{"error":{"message":"Service unavailable"}}"""
        )
        failingCtrl.parseChargerUsageUri(testUri("content://test/img"))
        withTimeout(5_000) { failingCtrl.showChargerUsageSheet.first { it } }
        assertEquals("manual", failingCtrl.pendingChargerImport.value!!.source)
        assertTrue(failingCtrl.pendingChargerImport.value!!.sessions.isEmpty())
        assertTrue(!failingCtrl.pendingChargerImport.value!!.error.isNullOrBlank())
    }

    @Test
    fun `saveUtilityBill persists computed and override rates, replaces existing, updates prefs, and emits toast`() = runBlocking {
        val (ctrl, billDao, _, prefs, toasts) = createHarness()
        prefs.setUseCustomElectricityRate(true)
        billDao.bills.add(
            UtilityBillEntity(
                id = "old-bill",
                providerName = "DTE",
                startDateMs = 1_000L,
                endDateMs = 2_000L,
                totalKwh = 500.0,
                totalAmount = 100.0,
                fixedCharges = 10.0,
                calculatedRate = 0.18,
                effectiveRate = 0.18,
                uploadedAtMs = 500L
            )
        )

        ctrl.openManualUtilityBillSheet()
        ctrl.saveUtilityBill(
            providerName = "DTE Energy",
            startDateMs = 1_000L,
            endDateMs = 2_000L,
            totalKwh = 1000.0,
            totalAmount = 190.0,
            fixedCharges = 10.0,
            overrideRate = 0.145,
            replaceExistingId = "old-bill"
        )
        assertEquals("Saved electric bill ($0.145/kWh)", awaitToast(toasts))
        assertFalse(ctrl.showUtilityBillSheet.value)
        assertEquals(1, billDao.bills.size)
        val replaced = billDao.bills.single()
        assertEquals("DTE Energy", replaced.providerName)
        assertEquals(0.18, replaced.calculatedRate, 0.0001)
        assertEquals(0.145, replaced.overrideRate ?: 0.0, 0.0001)
        assertEquals(0.145, replaced.effectiveRate, 0.0001)
        assertEquals(0.145f, prefs.defaultElectricityRateFlow.first(), 0.0001f)
        assertFalse(prefs.useCustomElectricityRateFlow.first())

        ctrl.saveUtilityBill(
            providerName = "Consumers Energy",
            startDateMs = 3_000L,
            endDateMs = 4_000L,
            totalKwh = 500.0,
            totalAmount = 110.0,
            fixedCharges = 10.0,
            overrideRate = null,
            replaceExistingId = null
        )
        assertEquals("Saved electric bill ($0.200/kWh)", awaitToast(toasts))
        assertEquals(2, billDao.bills.size)
        val computed = billDao.bills.last()
        assertNull(computed.overrideRate)
        assertEquals(0.20, computed.effectiveRate, 0.0001)
        assertEquals(0.20f, prefs.defaultElectricityRateFlow.first(), 0.0001f)
    }

    @Test
    fun `saveChargingSessions deduplicates fingerprints, assigns batch id, and emits accurate toasts`() = runBlocking {
        val (ctrl, _, sessionDao, _, toasts) = createHarness()
        sessionDao.sessions.add(session(id = "existing-1", fingerprint = "fp-dup", batchId = "old-batch", uploadedAtMs = 100L))

        val sNew1 = session(id = "s1", fingerprint = "fp-1")
        val sNew2 = session(id = "s2", fingerprint = "fp-2")
        val sBatchDup = session(id = "s3", fingerprint = "fp-1")
        val sDbDup = session(id = "s4", fingerprint = "fp-dup")

        ctrl.saveChargingSessions(listOf(sNew1, sNew2, sBatchDup, sDbDup), skippedFromUi = 1)
        assertEquals("Added 2 charging sessions (3 duplicates skipped)", awaitToast(toasts))
        assertEquals(3, sessionDao.sessions.size)
        val batchIds = sessionDao.sessions.filter { it.id in setOf("s1", "s2") }.map { it.uploadBatchId }.toSet()
        assertEquals(1, batchIds.size)
        assertTrue(batchIds.single()!!.startsWith("batch_"))

        ctrl.saveChargingSessions(listOf(sDbDup), skippedFromUi = 0)
        assertEquals("All 1 sessions were already saved", awaitToast(toasts))

        ctrl.saveChargingSessions(emptyList(), skippedFromUi = 0)
        assertEquals("No charging sessions saved", awaitToast(toasts))
    }

    @Test
    fun `undoLastChargingUpload removes latest batch, supports retag reopening, and handles empty`() = runBlocking {
        val (ctrl, _, sessionDao, _, toasts) = createHarness()

        ctrl.undoLastChargingUpload(reopenForRetag = false)
        assertEquals("No charging import to undo", awaitToast(toasts))

        sessionDao.sessions.addAll(
            listOf(
                session(id = "b1", fingerprint = "fp-b1", batchId = "batch-1", uploadedAtMs = 1_000L),
                session(id = "b2-a", fingerprint = "fp-b2a", batchId = "batch-2", uploadedAtMs = 2_000L),
                session(id = "b2-b", fingerprint = "fp-b2b", batchId = "batch-2", uploadedAtMs = 2_000L)
            )
        )

        ctrl.undoLastChargingUpload(reopenForRetag = true)
        assertEquals("Removed 2 sessions — choose a vehicle to save again", awaitToast(toasts))
        assertEquals(listOf("b1"), sessionDao.sessions.map { it.id })
        assertTrue(ctrl.showChargerUsageSheet.value)
        assertEquals(2, ctrl.pendingChargerImport.value?.sessions?.size)

        ctrl.dismissChargerUsageSheet()
        ctrl.undoLastChargingUpload(reopenForRetag = false)
        assertEquals("Removed 1 charging session", awaitToast(toasts))
        assertTrue(sessionDao.sessions.isEmpty())
    }

    @Test
    fun `delete, rate toggles, and direct cost updates persist and clamp negative costs`() = runBlocking {
        val (ctrl, billDao, sessionDao, prefs, toasts) = createHarness()
        billDao.bills.add(
            UtilityBillEntity("bill-1", "DTE", 10L, 20L, 100.0, 20.0, 2.0, 0.18, null, 0.18, 1L)
        )
        sessionDao.sessions.add(session(id = "sess-1", fingerprint = "fp-1", directCost = 10.0))

        ctrl.deleteUtilityBill("bill-1")
        assertEquals("Deleted electric bill", awaitToast(toasts))
        assertTrue(billDao.bills.isEmpty())

        ctrl.updateDefaultElectricityRate(0.215f)
        assertEquals("Home rate set to $0.215/kWh", awaitToast(toasts))
        assertTrue(prefs.useCustomElectricityRateFlow.first())
        assertEquals(0.215f, prefs.defaultElectricityRateFlow.first(), 0.0001f)

        ctrl.useSavedBillRate()
        assertEquals("Using rates from saved bills", awaitToast(toasts))
        assertFalse(prefs.useCustomElectricityRateFlow.first())

        ctrl.updateChargingSessionDirectCost("sess-1", -4.50)
        assertEquals("Updated session cost to $0.00", awaitToast(toasts))
        assertEquals(0.0, sessionDao.sessions.single().directCost ?: -1.0, 0.0001)

        ctrl.deleteChargingSession("sess-1")
        assertEquals("Deleted charging session", awaitToast(toasts))
        assertTrue(sessionDao.sessions.isEmpty())
    }

    private fun session(
        id: String,
        fingerprint: String,
        batchId: String? = null,
        uploadedAtMs: Long = 0L,
        directCost: Double? = null
    ) = ChargingSessionEntity(
        id = id,
        carId = "car-1",
        startDateMs = 1_700_000_000_000L,
        endDateMs = 1_700_000_000_000L,
        kwh = 25.0,
        venue = ElectricityImportParser.VENUE_HOME,
        directCost = directCost,
        chargerName = "Charger",
        isSummary = false,
        fingerprint = fingerprint,
        uploadBatchId = batchId,
        uploadedAtMs = uploadedAtMs
    )

    private class FakeUriContentReader(
        private val fileNames: Map<String, String> = emptyMap(),
        private val mimeTypes: Map<String, String> = emptyMap(),
        private val bytes: Map<String, ByteArray> = emptyMap()
    ) : UriContentReader {
        private fun key(uri: Uri): String = uri.lastPathSegment ?: uri.toString()
        override fun resolveFileName(uri: Uri): String? = fileNames[key(uri)]
        override fun resolveMimeType(uri: Uri, fileName: String): String = mimeTypes[key(uri)] ?: "application/octet-stream"
        override fun readBytes(uri: Uri): ByteArray? = bytes[key(uri)]
    }

    private class InMemoryUtilityBillDao : UtilityBillDao {
        val bills = mutableListOf<UtilityBillEntity>()
        override fun getAllBills(): Flow<List<UtilityBillEntity>> = flowOf(bills.toList())
        override suspend fun getAllBillsList(): List<UtilityBillEntity> = bills.toList()
        override suspend fun findByPeriod(startDateMs: Long, endDateMs: Long): UtilityBillEntity? = null
        override suspend fun insertBill(bill: UtilityBillEntity) {
            bills.removeAll { it.id == bill.id }
            bills.add(bill)
        }
        override suspend fun insertBills(bills: List<UtilityBillEntity>) {
            bills.forEach { insertBill(it) }
        }
        override suspend fun deleteBillById(id: String) {
            bills.removeAll { it.id == id }
        }
        override suspend fun deleteAllBills() {
            bills.clear()
        }
    }
}
