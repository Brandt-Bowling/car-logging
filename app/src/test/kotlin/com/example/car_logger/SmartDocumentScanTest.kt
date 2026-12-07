package com.example.car_logger

import android.net.Uri
import android.net.testUri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.UriContentReader
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.dao.FuelFillUpDao
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.dao.TireDao
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.data.vehicle.VehicleImageRepository
import com.example.car_logger.services.FuelEconomyApiClient
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.ScanVehicleHint
import com.example.car_logger.services.SmartScanDocumentType
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.telemetry.TelemetryTestFixtures
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.HomeViewModel
import com.example.car_logger.ui.screens.home.SmartScanFallbackReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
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
import java.io.ByteArrayInputStream
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SmartDocumentScanTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var viewModelStore: ViewModelStore
    private val trackedViewModels = mutableListOf<ViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        viewModelStore = ViewModelStore()
        trackedViewModels.clear()
    }

    @After
    fun tearDown() {
        val children = trackedViewModels.flatMap { vm ->
            vm.viewModelScope.coroutineContext[Job]?.children?.toList().orEmpty()
        }
        viewModelStore.clear()
        runBlocking {
            children.forEach { it.join() }
        }
        trackedViewModels.clear()
        testScope.cancel()
        Dispatchers.resetMain()
    }

    private suspend fun awaitDeleted(path: String) {
        withTimeout(5_000) {
            while (File(path).exists()) {
                delay(10)
            }
        }
    }

    @Test
    fun csvScanShortCircuitsOfflineWithoutGeminiKeyAndOpensChargerSheetWithoutTabSwitch() = runBlocking {
        val prefs = createPrefs("scan_csv_offline")
        val csvUri = testUri("content://com.example/exports/wall_connector.csv")
        val csvBytes = "Date,Energy (kWh)\n2026-11-02,31.4\n".toByteArray()
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(csvUri.toString() to csvBytes),
            namesByUri = mapOf(csvUri.toString() to "wall_connector.csv"),
            mimesByUri = mapOf(csvUri.toString() to "text/csv")
        )
        var httpCalled = false
        val mockClient = mockGeminiClient(200, "{}") { httpCalled = true }
        val receiptsDir = tempFolder.newFolder("csv_receipts")

        val vm = buildHomeViewModel(
            prefs = prefs,
            uriContentReader = reader,
            receiptsDir = receiptsDir,
            geminiClient = mockClient
        )
        vm.setTab(GarageNavigationTab.GARAGE)

        vm.scanDocumentUri(csvUri)

        val chargerOpen = withTimeout(5_000) { vm.showChargerUsageSheet.first { it } }
        assertTrue(chargerOpen)
        assertFalse(httpCalled)
        assertEquals(GarageNavigationTab.GARAGE, vm.currentTab.value)
        assertEquals("csv", vm.pendingChargerImport.value?.source)
        assertEquals(1, vm.pendingChargerImport.value?.sessions?.size)
        assertTrue(receiptsDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun photoScanWithoutGeminiKeyStagesReceiptOffersFallbackAndCleansUpOnDismiss() = runBlocking {
        val prefs = createPrefs("scan_no_key")
        val photoUri = testUri("content://com.example/camera/receipt.jpg")
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(photoUri.toString() to byteArrayOf(1, 2, 3, 4)),
            namesByUri = mapOf(photoUri.toString() to "receipt.jpg"),
            mimesByUri = mapOf(photoUri.toString() to "image/jpeg")
        )
        val receiptsDir = tempFolder.newFolder("no_key_receipts")
        val carDao = MutableCarDao().apply {
            carsFlow.value = listOf(
                CarEntity(id = "ev-1", make = "Tesla", model = "Model 3", year = 2024, isEv = true)
            )
        }

        val vm = buildHomeViewModel(
            prefs = prefs,
            carDao = carDao,
            uriContentReader = reader,
            receiptsDir = receiptsDir,
            geminiClient = mockGeminiClient(500, "{}")
        )
        val collector = launch { vm.cars.collect {} }
        try {
            withTimeout(5_000) { vm.cars.first { it.size == 1 } }
            vm.setTab(GarageNavigationTab.ACTIVITY)

            vm.scanDocumentUri(photoUri)

            val fallback = withTimeout(5_000) { vm.smartScanFallbackState.first { it != null } }!!
            assertEquals(SmartScanFallbackReason.NO_API_KEY, fallback.reason)
            assertNotNull(fallback.stagedLocalReceiptPath)
            assertTrue(File(fallback.stagedLocalReceiptPath!!).exists())
            assertEquals(GarageNavigationTab.ACTIVITY, vm.currentTab.value)

            // Route to manual Service Record preserving attachment, then dismiss to verify file cleanup
            vm.selectFallbackServiceRecord()
            assertNull(vm.smartScanFallbackState.value)
            val draft = withTimeout(5_000) { vm.pendingScannedServiceDraft.first { it != null } }!!
            assertEquals("ev-1", draft.draft.carId)
            assertEquals(fallback.stagedLocalReceiptPath, draft.draft.localReceiptPath)
            assertTrue(File(draft.stagedLocalReceiptPath!!).exists())

            vm.dismissPendingServiceDraft()
            assertNull(vm.pendingScannedServiceDraft.value)
            awaitDeleted(fallback.stagedLocalReceiptPath!!)
            assertFalse(File(fallback.stagedLocalReceiptPath!!).exists())
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun geminiDocumentScanRespectsPrivacyBoundaryAndRoutesServiceUtilityAndCharger() = runBlocking {
        val prefs = createPrefs("scan_privacy_and_route")
        prefs.setGeminiApiKey("gemini-secret-key")
        val carDao = MutableCarDao().apply {
            carsFlow.value = listOf(
                CarEntity(
                    id = "car-active-1",
                    make = "Honda",
                    model = "Civic",
                    year = 2021,
                    vin = "1HGCV1F30MA000123",
                    licensePlate = "PRIV-999",
                    odometer = 40_000,
                    isEv = false,
                    isArchived = false
                ),
                CarEntity(
                    id = "car-archived-2",
                    make = "Subaru",
                    model = "Outback",
                    year = 2018,
                    vin = "4S4BSANC9J3999999",
                    licensePlate = "ARCH-777",
                    isEv = false,
                    isArchived = true
                )
            )
        }
        val recordDao = MutableRecordDao()
        val odometerLogDao = RecordingOdometerLogDao()
        val receiptsDir = tempFolder.newFolder("scan_route_receipts")

        val serviceUri = testUri("content://com.example/scans/brake_invoice.pdf")
        val billUri = testUri("content://com.example/scans/dte_bill.pdf")
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(
                serviceUri.toString() to "%PDF-1.4 brake invoice".toByteArray(),
                billUri.toString() to "%PDF-1.4 electric bill".toByteArray()
            ),
            namesByUri = mapOf(
                serviceUri.toString() to "brake_invoice.pdf",
                billUri.toString() to "dte_bill.pdf"
            ),
            mimesByUri = mapOf(
                serviceUri.toString() to "application/pdf",
                billUri.toString() to "application/pdf"
            )
        )

        val capturedBodies = mutableListOf<String>()
        var nextInnerJson = """
            {
              "documentType": "SERVICE_RECEIPT",
              "matchedVehicleId": "car-active-1",
              "serviceReceipt": {
                "title": "Brake Pad Replacement",
                "date": "2026-11-18",
                "odometer": 44500,
                "cost": 389.50,
                "description": "Replaced front pads and rotors."
              }
            }
        """.trimIndent()

        val mockClient = mockGeminiClient(200, { geminiCandidateResponseJson(nextInnerJson) }) { body ->
            capturedBodies += body
        }

        val vm = buildHomeViewModel(
            prefs = prefs,
            carDao = carDao,
            recordDao = recordDao,
            odometerLogDao = odometerLogDao,
            uriContentReader = reader,
            receiptsDir = receiptsDir,
            geminiClient = mockClient
        )
        val collector = launch { vm.cars.collect {} }
        try {
            withTimeout(5_000) { vm.cars.first { it.size == 2 } }
            vm.setTab(GarageNavigationTab.ACTIVITY)

            // 1. Scan service receipt PDF
            vm.scanDocumentUri(serviceUri)

            val serviceDraft = withTimeout(5_000) { vm.pendingScannedServiceDraft.first { it != null } }!!
            assertEquals("car-active-1", serviceDraft.draft.carId)
            assertEquals("Brake Pad Replacement", serviceDraft.draft.title)
            assertEquals("2026-11-18", serviceDraft.draft.date)
            assertEquals(44_500, serviceDraft.draft.odometer)
            assertEquals(389.50, serviceDraft.draft.cost ?: 0.0, 0.001)
            val localPath = serviceDraft.draft.localReceiptPath!!
            assertTrue(File(localPath).exists())
            assertEquals(GarageNavigationTab.ACTIVITY, vm.currentTab.value)

            // Assert strict ADR-0003 privacy boundary on outbound Gemini HTTP body
            val outboundBody = capturedBodies.single()
            assertTrue(outboundBody.contains("2021"))
            assertTrue(outboundBody.contains("Honda"))
            assertTrue(outboundBody.contains("Civic"))
            assertFalse("VIN leaked to Gemini", outboundBody.contains("1HGCV1F30MA000123"))
            assertFalse("License plate leaked to Gemini", outboundBody.contains("PRIV-999"))
            assertFalse("Archived vehicle leaked to Gemini", outboundBody.contains("Outback"))
            assertFalse("Archived VIN leaked to Gemini", outboundBody.contains("4S4BSANC9J3999999"))
            assertFalse("Archived plate leaked to Gemini", outboundBody.contains("ARCH-777"))

            // Save scanned service record and verify persistence + odometer + deletion cleanup
            vm.saveScannedServiceRecord(serviceDraft.draft)
            withTimeout(5_000) { recordDao.recordsFlow.first { it.size == 1 } }
            assertNull(vm.pendingScannedServiceDraft.value)
            assertEquals(localPath, recordDao.recordsFlow.value.single().localReceiptPath)
            assertEquals(44_500, carDao.updatedOdometers["car-active-1"])
            assertEquals("MAINTENANCE", odometerLogDao.insertedLogs.single().source)
            assertEquals(44_500, odometerLogDao.insertedLogs.single().odometer)
            assertTrue(File(localPath).exists())

            vm.deleteMaintenanceRecord(serviceDraft.draft.id)
            withTimeout(5_000) { recordDao.recordsFlow.first { it.isEmpty() } }
            awaitDeleted(localPath)
            assertFalse(File(localPath).exists())

            // 2. Scan utility bill PDF on ACTIVITY tab -> opens UtilityBillReviewSheet without switching tabs
            nextInnerJson = """
                {
                  "documentType": "UTILITY_BILL",
                  "matchedVehicleId": null,
                  "utilityBill": {
                    "providerName": "DTE Energy",
                    "billingStartDate": "2026-10-01",
                    "billingEndDate": "2026-10-31",
                    "totalKwh": 900.0,
                    "totalAmount": 165.0,
                    "fixedCharges": 15.0
                  }
                }
            """.trimIndent()
            vm.scanDocumentUri(billUri)
            val billSheetOpen = withTimeout(5_000) { vm.showUtilityBillSheet.first { it } }
            assertTrue(billSheetOpen)
            assertEquals("DTE Energy", vm.pendingUtilityBillDraft.value?.providerName)
            assertEquals(GarageNavigationTab.ACTIVITY, vm.currentTab.value)
            assertTrue(receiptsDir.listFiles().orEmpty().isEmpty())
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun geminiChargerUsageScanRoutesToChargerReviewSheetWithPrivacyBoundary() = runBlocking {
        val prefs = createPrefs("scan_gemini_charger_usage")
        prefs.setGeminiApiKey("gemini-secret-key")
        val carDao = MutableCarDao().apply {
            carsFlow.value = listOf(
                CarEntity(
                    id = "car-ev-1",
                    make = "Rivian",
                    model = "R1S",
                    year = 2025,
                    vin = "7PDSGABA5SN000123",
                    licensePlate = "EV-RIV",
                    odometer = 5_000,
                    isEv = true,
                    isArchived = false
                ),
                CarEntity(
                    id = "car-arch-ev",
                    make = "Nissan",
                    model = "Leaf",
                    year = 2019,
                    vin = "1N4AZ1CP4KC000999",
                    licensePlate = "OLD-EV",
                    isEv = true,
                    isArchived = true
                )
            )
        }
        val receiptsDir = tempFolder.newFolder("charger_scan_receipts")
        val chargerPhotoUri = testUri("content://com.example/scans/supercharger.jpg")
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(chargerPhotoUri.toString() to byteArrayOf(7, 8, 9, 10)),
            namesByUri = mapOf(chargerPhotoUri.toString() to "supercharger.jpg"),
            mimesByUri = mapOf(chargerPhotoUri.toString() to "image/jpeg")
        )
        val capturedBodies = mutableListOf<String>()
        val innerJson = """
            {
              "documentType": "CHARGER_USAGE",
              "matchedVehicleId": "car-ev-1",
              "chargerUsage": {
                "chargerName": "Tesla Supercharger",
                "venue": "PUBLIC",
                "sessions": [
                  {
                    "startDateIso": "2026-11-20",
                    "endDateIso": "2026-11-20",
                    "kwh": 54.2,
                    "directCost": 21.68
                  }
                ]
              }
            }
        """.trimIndent()
        val vm = buildHomeViewModel(
            prefs = prefs,
            carDao = carDao,
            uriContentReader = reader,
            receiptsDir = receiptsDir,
            geminiClient = mockGeminiClient(200, { geminiCandidateResponseJson(innerJson) }) { body ->
                capturedBodies += body
            }
        )
        val collector = launch { vm.cars.collect {} }
        try {
            withTimeout(5_000) { vm.cars.first { it.size == 2 } }
            vm.setTab(GarageNavigationTab.GARAGE)

            vm.scanDocumentUri(chargerPhotoUri)

            val sheetOpen = withTimeout(5_000) { vm.showChargerUsageSheet.first { it } }
            assertTrue(sheetOpen)
            val parsed = vm.pendingChargerImport.value!!
            assertEquals(1, parsed.sessions.size)
            assertEquals(54.2, parsed.sessions.single().kwh, 0.001)
            assertEquals(21.68, parsed.sessions.single().directCost ?: 0.0, 0.001)
            assertEquals(GarageNavigationTab.GARAGE, vm.currentTab.value)
            assertTrue(receiptsDir.listFiles().orEmpty().isEmpty())

            val outbound = capturedBodies.single()
            assertTrue(outbound.contains("Rivian"))
            assertTrue(outbound.contains("R1S"))
            assertFalse("VIN leaked to Gemini", outbound.contains("7PDSGABA5SN000123"))
            assertFalse("License plate leaked to Gemini", outbound.contains("EV-RIV"))
            assertFalse("Archived vehicle leaked to Gemini", outbound.contains("Leaf"))
            assertFalse("Archived VIN leaked to Gemini", outbound.contains("1N4AZ1CP4KC000999"))
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun geminiServiceClassifyReturnsUnknownOnHttpFailureAndFallbackSwitchesToSettingsCleanly() = runBlocking {
        val prefs = createPrefs("scan_error_fallback")
        prefs.setGeminiApiKey("gemini-secret-key")
        val service = GeminiAiService(
            preferencesManager = prefs,
            client = mockGeminiClient(500, """{"error":{"message":"Service unavailable"}}""")
        )

        val directResult = service.classifyAndExtractDocument(
            fileName = "mystery.jpg",
            mimeType = "image/jpeg",
            fileBytes = byteArrayOf(9, 8, 7),
            activeVehicles = listOf(ScanVehicleHint("car-1", 2024, "Tesla", "Model 3"))
        )
        assertEquals(SmartScanDocumentType.UNKNOWN, directResult.documentType)
        assertNotNull(directResult.error)

        val scanUri = testUri("content://com.example/scans/mystery.jpg")
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(scanUri.toString() to byteArrayOf(9, 8, 7)),
            namesByUri = mapOf(scanUri.toString() to "mystery.jpg"),
            mimesByUri = mapOf(scanUri.toString() to "image/jpeg")
        )
        val receiptsDir = tempFolder.newFolder("error_receipts")
        val vm = buildHomeViewModel(
            prefs = prefs,
            uriContentReader = reader,
            receiptsDir = receiptsDir,
            geminiClient = mockGeminiClient(500, """{"error":{"message":"Service unavailable"}}""")
        )

        vm.scanDocumentUri(scanUri)
        val fallback = withTimeout(5_000) { vm.smartScanFallbackState.first { it != null } }!!
        assertEquals(SmartScanFallbackReason.AI_ERROR, fallback.reason)
        assertTrue(File(fallback.stagedLocalReceiptPath!!).exists())

        vm.openSettingsFromSmartScanFallback()
        assertNull(vm.smartScanFallbackState.value)
        assertEquals(GarageNavigationTab.SETTINGS, vm.currentTab.value)
        awaitDeleted(fallback.stagedLocalReceiptPath!!)
        assertFalse(File(fallback.stagedLocalReceiptPath!!).exists())
    }

    private fun buildHomeViewModel(
        prefs: PreferencesManager,
        carDao: MutableCarDao = MutableCarDao(),
        recordDao: MutableRecordDao = MutableRecordDao(),
        odometerLogDao: OdometerLogDao = RecordingOdometerLogDao(),
        uriContentReader: UriContentReader,
        receiptsDir: File,
        geminiClient: OkHttpClient
    ): HomeViewModel {
        val snapshotDao = NoOpGasPriceSnapshotDao()
        val chargingDao = NoOpChargingSessionDao()
        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = TelemetryTestFixtures.createMockClient { _, _ -> 500 to "{}" })
        )
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(
                carDao = carDao,
                recordDao = recordDao,
                tireDao = NoOpTireDao(),
                odometerLogDao = odometerLogDao,
                utilityBillDao = NoOpUtilityBillDao(),
                chargingSessionDao = chargingDao,
                gasPriceSnapshotDao = snapshotDao,
                fuelFillUpDao = NoOpFuelFillUpDao(),
                preferencesManager = prefs,
                odometerSyncService = OdometerSyncService(prefs, carDao, odometerLogDao, chargingDao),
                vehicleImageRepository = VehicleImageRepository(
                    imagesDir = tempFolder.newFolder("imgs_${System.nanoTime()}"),
                    uriContentReader = uriContentReader,
                    carDao = carDao
                ),
                localReceiptAttachmentRepository = LocalReceiptAttachmentRepository(receiptsDir, uriContentReader),
                geminiAiService = GeminiAiService(preferencesManager = prefs, client = geminiClient),
                uriContentReader = uriContentReader,
                comparisonVehicleCatalog = catalog,
                gasPriceSyncService = GasPriceSyncService(
                    preferencesManager = prefs,
                    gasPriceSnapshotDao = snapshotDao,
                    httpClient = TelemetryTestFixtures.createMockClient { _, _ -> 500 to "{}" }
                ),
                syncSchedulerController = NoOpSyncSchedulerController()
            ) as T
        }
        return ViewModelProvider(viewModelStore, factory)["vm_${System.nanoTime()}", HomeViewModel::class.java].also {
            trackedViewModels.add(it)
        }
    }

    private fun createPrefs(name: String): PreferencesManager {
        val prefsFile = File(tempFolder.newFolder("prefs_$name"), "test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = testScope) { prefsFile }
        return PreferencesManager(dataStore)
    }

    private fun geminiCandidateResponseJson(innerText: String): String {
        val escaped = Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(innerText))
        return """{"candidates":[{"content":{"parts":[{"text":$escaped}]}}]}"""
    }

    private fun mockGeminiClient(
        code: Int,
        responseBody: String,
        onRequest: (String) -> Unit = {}
    ): OkHttpClient = mockGeminiClient(code, { responseBody }, onRequest)

    private fun mockGeminiClient(
        code: Int,
        responseBodyProvider: () -> String,
        onRequest: (String) -> Unit = {}
    ): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buffer = Buffer()
            req.body?.writeTo(buffer)
            onRequest(buffer.readUtf8())
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(responseBodyProvider().toResponseBody("application/json".toMediaType()))
                .build()
        }
        return OkHttpClient.Builder().addInterceptor(interceptor).build()
    }

    private class FakeUriContentReader(
        private val bytesByUri: Map<String, ByteArray> = emptyMap(),
        private val namesByUri: Map<String, String> = emptyMap(),
        private val mimesByUri: Map<String, String> = emptyMap()
    ) : UriContentReader {
        override fun resolveFileName(uri: Uri): String? = namesByUri[uri.toString()] ?: uri.lastPathSegment
        override fun resolveMimeType(uri: Uri, fileName: String): String =
            mimesByUri[uri.toString()] ?: "application/octet-stream"
        override fun readBytes(uri: Uri): ByteArray? = bytesByUri[uri.toString()]
    }

    private class MutableCarDao : CarDao {
        val carsFlow = MutableStateFlow<List<CarEntity>>(emptyList())
        val updatedOdometers = mutableMapOf<String, Int>()
        override fun getAllCars(): Flow<List<CarEntity>> = carsFlow
        override suspend fun getAllCarsList(): List<CarEntity> = carsFlow.value
        override suspend fun getCarById(carId: String): CarEntity? = carsFlow.value.firstOrNull { it.id == carId }
        override fun observeCarById(carId: String): Flow<CarEntity?> = carsFlow.map { it.firstOrNull { c -> c.id == carId } }
        override suspend fun insertCar(car: CarEntity) = Unit
        override suspend fun insertCars(cars: List<CarEntity>) = Unit
        override suspend fun updateCar(car: CarEntity) = Unit
        override suspend fun toggleArchive(carId: String) = Unit
        override suspend fun updateOdometer(carId: String, odometer: Int) {
            updatedOdometers[carId] = odometer
            carsFlow.value = carsFlow.value.map { if (it.id == carId) it.copy(odometer = odometer) else it }
        }
        override suspend fun updateOdometerFromTelemetry(carId: String, odometer: Int, provider: String, status: String, syncTime: Long) = Unit
        override suspend fun updateTelemetryStatus(carId: String, provider: String, status: String) = Unit
        override suspend fun updateDriveFolder(carId: String, folderId: String?, folderName: String?) = Unit
        override suspend fun updateComparisonVehicle(carId: String, name: String?, mpg: Float?, year: Int?, source: String?) = Unit
        override suspend fun deleteCar(car: CarEntity) = Unit
        override suspend fun deleteCarById(carId: String) = Unit
        override suspend fun deleteAllCars() = Unit
        override suspend fun getCarCount(): Int = carsFlow.value.size
    }

    private class MutableRecordDao : MaintenanceRecordDao {
        val recordsFlow = MutableStateFlow<List<MaintenanceRecordEntity>>(emptyList())
        override fun getAllRecords(): Flow<List<MaintenanceRecordEntity>> = recordsFlow
        override suspend fun getAllRecordsList(): List<MaintenanceRecordEntity> = recordsFlow.value
        override fun getRecordsForCar(carId: String): Flow<List<MaintenanceRecordEntity>> = recordsFlow
        override suspend fun getRecordsListForCar(carId: String): List<MaintenanceRecordEntity> = recordsFlow.value
        override suspend fun getRecordByDriveFileId(driveFileId: String): MaintenanceRecordEntity? = null
        override suspend fun getRecordById(id: String): MaintenanceRecordEntity? = recordsFlow.value.firstOrNull { it.id == id }
        override suspend fun insertRecord(record: MaintenanceRecordEntity) {
            recordsFlow.value = recordsFlow.value.filterNot { it.id == record.id } + record
        }
        override suspend fun insertRecords(records: List<MaintenanceRecordEntity>) = Unit
        override suspend fun updateRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecordById(id: String) {
            recordsFlow.value = recordsFlow.value.filterNot { it.id == id }
        }
        override suspend fun deleteRecordsForCar(carId: String) = Unit
        override suspend fun deleteAllRecords() = Unit
    }

    private class RecordingOdometerLogDao : OdometerLogDao {
        val insertedLogs = mutableListOf<OdometerLogEntity>()
        override fun getAllLogs(): Flow<List<OdometerLogEntity>> = flowOf(insertedLogs)
        override suspend fun getAllLogsList(): List<OdometerLogEntity> = insertedLogs
        override fun getLogsForCar(carId: String): Flow<List<OdometerLogEntity>> = flowOf(insertedLogs)
        override suspend fun getLogsForCarList(carId: String): List<OdometerLogEntity> = insertedLogs
        override suspend fun getLatestLogForCar(carId: String): OdometerLogEntity? = null
        override suspend fun deleteNonTelemetryLogs() = Unit
        override suspend fun getLogCount(): Int = insertedLogs.size
        override suspend fun insertLog(log: OdometerLogEntity) { insertedLogs += log }
        override suspend fun insertLogs(logs: List<OdometerLogEntity>) { insertedLogs += logs }
        override suspend fun deleteLogById(id: String) { insertedLogs.removeAll { it.id == id } }
        override suspend fun deleteLogsForCar(carId: String) = Unit
        override suspend fun deleteAllLogs() = Unit
    }

    private class NoOpTireDao : TireDao {
        override fun getActiveTireForCar(carId: String): Flow<TireEntity?> = flowOf(null)
        override fun getAllTiresForCar(carId: String): Flow<List<TireEntity>> = flowOf(emptyList())
        override fun getAllTires(): Flow<List<TireEntity>> = flowOf(emptyList())
        override suspend fun getAllTiresList(): List<TireEntity> = emptyList()
        override suspend fun insertTire(tire: TireEntity) = Unit
        override suspend fun insertTires(tires: List<TireEntity>) = Unit
        override suspend fun updateTire(tire: TireEntity) = Unit
        override suspend fun deleteTire(tire: TireEntity) = Unit
        override suspend fun deleteAllTires() = Unit
    }

    private class NoOpUtilityBillDao : UtilityBillDao {
        override fun getAllBills(): Flow<List<UtilityBillEntity>> = flowOf(emptyList())
        override suspend fun getAllBillsList(): List<UtilityBillEntity> = emptyList()
        override suspend fun findByPeriod(startDateMs: Long, endDateMs: Long): UtilityBillEntity? = null
        override suspend fun insertBill(bill: UtilityBillEntity) = Unit
        override suspend fun insertBills(bills: List<UtilityBillEntity>) = Unit
        override suspend fun deleteBillById(id: String) = Unit
        override suspend fun deleteAllBills() = Unit
    }

    private class NoOpChargingSessionDao : ChargingSessionDao {
        override fun getAllSessions(): Flow<List<ChargingSessionEntity>> = flowOf(emptyList())
        override suspend fun getAllSessionsList(): List<ChargingSessionEntity> = emptyList()
        override suspend fun getAllFingerprints(): List<String> = emptyList()
        override suspend fun insertSessions(sessions: List<ChargingSessionEntity>) = Unit
        override suspend fun insertSession(session: ChargingSessionEntity) = Unit
        override suspend fun replaceSessions(sessions: List<ChargingSessionEntity>) = Unit
        override suspend fun deleteSessionById(id: String) = Unit
        override suspend fun deleteSessionsByIds(ids: List<String>) = Unit
        override suspend fun deleteSessionsByBatchId(batchId: String) = Unit
        override suspend fun deleteAllSessions() = Unit
    }

    private class NoOpGasPriceSnapshotDao : GasPriceSnapshotDao {
        override fun getAllSnapshots(): Flow<List<GasPriceSnapshotEntity>> = flowOf(emptyList())
        override suspend fun getAllSnapshotsList(): List<GasPriceSnapshotEntity> = emptyList()
        override fun getRecentSnapshots(limit: Int): Flow<List<GasPriceSnapshotEntity>> = flowOf(emptyList())
        override suspend fun getLatestSnapshot(): GasPriceSnapshotEntity? = null
        override suspend fun upsertSnapshot(snapshot: GasPriceSnapshotEntity) = Unit
        override suspend fun upsertSnapshots(snapshots: List<GasPriceSnapshotEntity>) = Unit
        override suspend fun deleteAllSnapshots() = Unit
    }

    private class NoOpSyncSchedulerController : SyncSchedulerController {
        override fun scheduleDailyOdometerPoll() = Unit
        override fun cancelDailyOdometerPoll() = Unit
        override fun scheduleChargerSync(targetHour: Int, targetMinute: Int) = Unit
        override fun cancelChargerSync() = Unit
        override fun scheduleWorkChargingSync(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) = Unit
        override fun cancelWorkChargingSync() = Unit
        override fun scheduleDailyGasPriceSync() = Unit
        override fun cancelDailyGasPriceSync() = Unit
    }

    private class NoOpFuelFillUpDao : FuelFillUpDao {
        override fun getAllFillUps(): Flow<List<FuelFillUpEntity>> = flowOf(emptyList())
        override suspend fun getAllFillUpsList(): List<FuelFillUpEntity> = emptyList()
        override fun getFillUpsForCar(carId: String): Flow<List<FuelFillUpEntity>> = flowOf(emptyList())
        override suspend fun getFillUpById(id: String): FuelFillUpEntity? = null
        override suspend fun insertFillUp(fillUp: FuelFillUpEntity) = Unit
        override suspend fun insertFillUps(fillUps: List<FuelFillUpEntity>) = Unit
        override suspend fun deleteFillUpById(id: String) = Unit
        override suspend fun deleteAllFillUps() = Unit
    }
}
