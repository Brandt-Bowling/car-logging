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
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.data.vehicle.VehicleImageRepository
import com.example.car_logger.services.FuelEconomyApiClient
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.telemetry.TelemetryTestFixtures
import com.example.car_logger.ui.screens.home.HomeFabAction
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
class FuelFillUpViewModelTest {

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

    @Test
    fun phaseTwoHomeFabResolvesGasOnlyMixedEvOnlyAndArchivedOnlyGarages() = runBlocking {
        val prefs = createPrefs("fab_phase2")
        val carDao = MutableCarDao()
        val vm = buildHomeViewModel(prefs = prefs, carDao = carDao, uriContentReader = FakeUriContentReader(), receiptsDir = tempFolder.newFolder("fab_r"), geminiClient = mockGeminiClient(500, "{}"))
        val collector1 = launch { vm.cars.collect {} }
        val collector2 = launch { vm.homeFabState.collect {} }
        try {
            // Empty garage
            assertTrue(vm.homeFabState.first { it.directAddVehicleOnTap }.directAddVehicleOnTap)

            // Archived-only garage -> still direct Add Vehicle
            carDao.carsFlow.value = listOf(CarEntity(id = "g-arch", make = "Honda", model = "Civic", year = 2020, isEv = false, isArchived = true))
            val archivedState = vm.homeFabState.first { it.isVisible }
            assertTrue(archivedState.directAddVehicleOnTap)

            // Gas-only active garage -> 4 pills with Log fuel
            carDao.carsFlow.value = listOf(CarEntity(id = "g1", make = "Honda", model = "Civic", year = 2021, isEv = false))
            val gasOnly = vm.homeFabState.first { !it.directAddVehicleOnTap && it.actions.size == 4 }
            assertEquals(
                listOf(HomeFabAction.ADD_VEHICLE, HomeFabAction.LOG_FUEL, HomeFabAction.LOG_SERVICE, HomeFabAction.SCAN_DOCUMENT),
                gasOnly.actions
            )

            // Mixed garage -> 5 pills
            carDao.carsFlow.value = listOf(
                CarEntity(id = "e1", make = "Tesla", model = "Model 3", year = 2024, isEv = true),
                CarEntity(id = "g1", make = "Honda", model = "Civic", year = 2021, isEv = false)
            )
            val mixed = vm.homeFabState.first { it.actions.size == 5 }
            assertEquals(
                listOf(HomeFabAction.ADD_VEHICLE, HomeFabAction.LOG_FUEL, HomeFabAction.LOG_CHARGING, HomeFabAction.LOG_SERVICE, HomeFabAction.SCAN_DOCUMENT),
                mixed.actions
            )

            // EV-only garage -> 4 pills without Log fuel
            carDao.carsFlow.value = listOf(CarEntity(id = "e1", make = "Tesla", model = "Model 3", year = 2024, isEv = true))
            val evOnly = vm.homeFabState.first { it.actions.size == 4 && HomeFabAction.LOG_FUEL !in it.actions }
            assertEquals(
                listOf(HomeFabAction.ADD_VEHICLE, HomeFabAction.LOG_CHARGING, HomeFabAction.LOG_SERVICE, HomeFabAction.SCAN_DOCUMENT),
                evOnly.actions
            )
        } finally {
            collector1.cancel()
            collector2.cancel()
        }
    }

    @Test
    fun fuelReceiptScanRespectsPrivacyBoundarySavesFillUpUpdatesOdometerAndIsolatesEvPreferences() = runBlocking {
        val prefs = createPrefs("fuel_scan_save")
        prefs.setGeminiApiKey("gemini-key")
        prefs.setGasPrice(3.85f)
        prefs.setBaselineMpg(30.0f)

        val carDao = MutableCarDao().apply {
            carsFlow.value = listOf(
                CarEntity(id = "ev-1", make = "Tesla", model = "Model Y", year = 2024, vin = "7SAYGDEE5PF000111", licensePlate = "EV-PLATE", isEv = true, odometer = 12_000),
                CarEntity(id = "gas-1", make = "Subaru", model = "Outback", year = 2022, vin = "4S4BTANC5N3000222", licensePlate = "GAS-PLATE", isEv = false, odometer = 34_100),
                CarEntity(id = "gas-arch", make = "Ford", model = "Focus", year = 2015, vin = "1FADP3F29FL000333", licensePlate = "OLD-PLATE", isEv = false, isArchived = true)
            )
        }
        val fuelDao = MutableFuelFillUpDao()
        val odometerDao = RecordingOdometerLogDao()
        val receiptsDir = tempFolder.newFolder("fuel_receipts")
        val receiptUri = testUri("content://com.example/scans/shell_pump.jpg")
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(receiptUri.toString() to byteArrayOf(11, 22, 33)),
            namesByUri = mapOf(receiptUri.toString() to "shell_pump.jpg"),
            mimesByUri = mapOf(receiptUri.toString() to "image/jpeg")
        )
        val capturedBodies = mutableListOf<String>()
        val innerJson = """
            {
              "documentType": "FUEL_RECEIPT",
              "matchedVehicleId": "ev-1",
              "fuelReceipt": {
                "date": "2026-11-22",
                "gallons": 13.45,
                "totalCost": 44.25,
                "pricePerGallon": 3.29,
                "odometer": 34450,
                "stationName": "Shell",
                "isFullTank": true,
                "notes": "Regular 87"
              }
            }
        """.trimIndent()
        val client = mockGeminiClient(200, geminiCandidateResponseJson(innerJson)) { body ->
            capturedBodies += body
        }

        val vm = buildHomeViewModel(
            prefs = prefs,
            carDao = carDao,
            fuelFillUpDao = fuelDao,
            odometerLogDao = odometerDao,
            uriContentReader = reader,
            receiptsDir = receiptsDir,
            geminiClient = client
        )
        val c1 = launch { vm.cars.collect {} }
        val c2 = launch { vm.allFuelFillUps.collect {} }
        try {
            withTimeout(5_000) { vm.cars.first { it.size == 3 } }

            // Opening manual Log fuel selects first active non-EV
            vm.openManualFuelFillUpSheet()
            val manualSheet = withTimeout(5_000) { vm.fuelFillUpSheetState.first { it != null } }!!
            assertEquals("gas-1", manualSheet.initialCarId)
            vm.dismissFuelFillUpSheet()

            // Scanning fuel receipt routes to pre-filled FuelFillUpSheet and prefers active non-EV even if matchedVehicleId pointed to EV
            vm.scanDocumentUri(receiptUri)
            val sheetState = withTimeout(5_000) { vm.fuelFillUpSheetState.first { it != null } }!!
            val draft = sheetState.draft!!
            assertEquals("gas-1", draft.carId)
            assertEquals(13.45, draft.gallons, 0.001)
            assertEquals(44.25, draft.totalCost, 0.001)
            assertEquals(3.29, draft.pricePerGallon, 0.001)
            assertEquals(34_450, draft.odometer)
            assertEquals("Shell", draft.stationName)
            assertTrue(draft.isFullTank)
            val stagedPath = draft.localReceiptPath!!
            assertTrue(File(stagedPath).exists())

            // Privacy assertion on outbound Gemini body
            val outbound = capturedBodies.single()
            assertTrue(outbound.contains("Subaru"))
            assertTrue(outbound.contains("Outback"))
            assertFalse(outbound.contains("4S4BTANC5N3000222"))
            assertFalse(outbound.contains("GAS-PLATE"))
            assertFalse(outbound.contains("7SAYGDEE5PF000111"))
            assertFalse(outbound.contains("EV-PLATE"))
            assertFalse(outbound.contains("Focus"))
            assertFalse(outbound.contains("OLD-PLATE"))

            // Save Fuel Fill-Up -> updates DB, advances Car.odometer, writes FUEL odometer log, leaves EV baselines untouched
            vm.saveFuelFillUp(draft)
            withTimeout(5_000) { fuelDao.fillUpsFlow.first { it.size == 1 } }
            assertNull(vm.fuelFillUpSheetState.value)
            assertEquals(34_450, carDao.updatedOdometers["gas-1"])
            assertEquals("FUEL", odometerDao.insertedLogs.single().source)
            assertEquals("fuel_${draft.id}", odometerDao.insertedLogs.single().id)
            assertEquals(34_450, odometerDao.insertedLogs.single().odometer)
            assertEquals(3.85f, prefs.getGasPrice(), 0.001f)
            assertEquals(30.0f, prefs.getBaselineMpg(), 0.001f)
            assertTrue(File(stagedPath).exists())

            // Delete Fuel Fill-Up -> deletes row, removes FUEL odometer log, and removes local receipt file
            vm.deleteFuelFillUp(draft.id)
            withTimeout(5_000) { fuelDao.fillUpsFlow.first { it.isEmpty() } }
            awaitDeleted(stagedPath)
            assertFalse(File(stagedPath).exists())
            assertTrue(odometerDao.insertedLogs.isEmpty())
        } finally {
            c1.cancel()
            c2.cancel()
        }
    }

    @Test
    fun manualFuelReceiptAttachmentStagesCleansUpOnDismissAndPersistsOnSave() = runBlocking {
        val prefs = createPrefs("manual_fuel_receipt")
        val carDao = MutableCarDao().apply {
            carsFlow.value = listOf(CarEntity(id = "gas-1", make = "Mazda", model = "CX-5", year = 2023, isEv = false, odometer = 18_000))
        }
        val fuelDao = MutableFuelFillUpDao()
        val odometerDao = RecordingOdometerLogDao()
        val receiptsDir = tempFolder.newFolder("manual_fuel_receipts")
        val uri1 = testUri("content://com.example/receipts/first.jpg")
        val uri2 = testUri("content://com.example/receipts/second.jpg")
        val uri3 = testUri("content://com.example/receipts/final.pdf")
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(
                uri1.toString() to byteArrayOf(1, 2, 3),
                uri2.toString() to byteArrayOf(4, 5, 6),
                uri3.toString() to "%PDF-1.4 receipt".toByteArray()
            ),
            namesByUri = mapOf(
                uri1.toString() to "first.jpg",
                uri2.toString() to "second.jpg",
                uri3.toString() to "final.pdf"
            ),
            mimesByUri = mapOf(
                uri1.toString() to "image/jpeg",
                uri2.toString() to "image/jpeg",
                uri3.toString() to "application/pdf"
            )
        )

        val vm = buildHomeViewModel(
            prefs = prefs,
            carDao = carDao,
            fuelFillUpDao = fuelDao,
            odometerLogDao = odometerDao,
            uriContentReader = reader,
            receiptsDir = receiptsDir,
            geminiClient = mockGeminiClient(500, "{}")
        )
        val c1 = launch { vm.cars.collect {} }
        val c2 = launch { vm.allFuelFillUps.collect {} }
        try {
            withTimeout(5_000) { vm.cars.first { it.size == 1 } }

            // Attach -> replace -> dismiss removes both temporary staged files
            vm.openManualFuelFillUpSheet("gas-1")
            vm.attachReceiptToOpenFuelSheet(uri1)
            val firstPath = withTimeout(5_000) {
                vm.fuelFillUpSheetState.first { it?.attachmentPath != null }?.attachmentPath
            }!!
            assertTrue(File(firstPath).exists())

            vm.attachReceiptToOpenFuelSheet(uri2)
            val secondPath = withTimeout(5_000) {
                vm.fuelFillUpSheetState.first {
                    val p = it?.attachmentPath
                    p != null && p != firstPath
                }?.attachmentPath
            }!!
            awaitDeleted(firstPath)
            assertFalse(File(firstPath).exists())
            assertTrue(File(secondPath).exists())

            vm.dismissFuelFillUpSheet()
            awaitDeleted(secondPath)
            assertFalse(File(secondPath).exists())

            // Attach -> save persists path on FuelFillUp & FUEL odometer log
            vm.openManualFuelFillUpSheet("gas-1")
            vm.attachReceiptToOpenFuelSheet(uri3)
            val savedPath = withTimeout(5_000) {
                vm.fuelFillUpSheetState.first { it?.attachmentPath != null }?.attachmentPath
            }!!
            val savedModel = FuelFillUp(
                id = "manual-1",
                carId = "gas-1",
                date = "2026-11-25",
                timestampMs = 1764046800000L,
                gallons = 11.2,
                totalCost = 38.08,
                pricePerGallon = 3.40,
                odometer = 18_350,
                isFullTank = true,
                localReceiptPath = savedPath
            )
            vm.saveFuelFillUp(savedModel)
            withTimeout(5_000) { fuelDao.fillUpsFlow.first { it.size == 1 } }
            assertEquals(savedPath, fuelDao.fillUpsFlow.value.single().localReceiptPath)
            assertEquals(18_350, carDao.updatedOdometers["gas-1"])
            assertEquals("fuel_manual-1", odometerDao.insertedLogs.single().id)
            assertTrue(File(savedPath).exists())

            vm.deleteFuelFillUp("manual-1")
            withTimeout(5_000) { fuelDao.fillUpsFlow.first { it.isEmpty() } }
            awaitDeleted(savedPath)
            assertFalse(File(savedPath).exists())
            assertTrue(odometerDao.insertedLogs.isEmpty())
        } finally {
            c1.cancel()
            c2.cancel()
        }
    }

    @Test
    fun fuelFallbackOptionRespectsNonEvPresenceAndCleansUpStagedFileOnDismiss() = runBlocking {
        val prefs = createPrefs("fuel_fallback")
        val carDao = MutableCarDao().apply {
            carsFlow.value = listOf(CarEntity(id = "gas-1", make = "Honda", model = "Civic", year = 2021, isEv = false))
        }
        val receiptsDir = tempFolder.newFolder("fuel_fb_receipts")
        val photoUri = testUri("content://com.example/scans/pump.jpg")
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(photoUri.toString() to byteArrayOf(5, 6, 7)),
            namesByUri = mapOf(photoUri.toString() to "pump.jpg"),
            mimesByUri = mapOf(photoUri.toString() to "image/jpeg")
        )
        val vm = buildHomeViewModel(
            prefs = prefs,
            carDao = carDao,
            uriContentReader = reader,
            receiptsDir = receiptsDir,
            geminiClient = mockGeminiClient(500, "{}")
        )
        val c1 = launch { vm.cars.collect {} }
        try {
            withTimeout(5_000) { vm.cars.first { it.size == 1 } }
            vm.scanDocumentUri(photoUri)
            val fallback = withTimeout(5_000) { vm.smartScanFallbackState.first { it != null } }!!
            assertEquals(SmartScanFallbackReason.NO_API_KEY, fallback.reason)
            assertTrue(fallback.showFuelOption)
            assertFalse(fallback.showChargingOption)
            val stagedPath = fallback.stagedLocalReceiptPath!!
            assertTrue(File(stagedPath).exists())

            vm.selectFallbackFuelFillUp()
            val sheet = withTimeout(5_000) { vm.fuelFillUpSheetState.first { it != null } }!!
            assertEquals("gas-1", sheet.draft?.carId)
            assertEquals(stagedPath, sheet.draft?.localReceiptPath)

            vm.dismissFuelFillUpSheet()
            assertNull(vm.fuelFillUpSheetState.value)
            awaitDeleted(stagedPath)
            assertFalse(File(stagedPath).exists())
        } finally {
            c1.cancel()
        }
    }

    private suspend fun awaitDeleted(path: String) {
        withTimeout(5_000) {
            while (File(path).exists()) {
                delay(10)
            }
        }
    }

    private fun buildHomeViewModel(
        prefs: PreferencesManager,
        carDao: MutableCarDao = MutableCarDao(),
        fuelFillUpDao: FuelFillUpDao = MutableFuelFillUpDao(),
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
                recordDao = NoOpRecordDao(),
                tireDao = NoOpTireDao(),
                odometerLogDao = odometerLogDao,
                utilityBillDao = NoOpUtilityBillDao(),
                chargingSessionDao = chargingDao,
                gasPriceSnapshotDao = snapshotDao,
                fuelFillUpDao = fuelFillUpDao,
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

    private fun mockGeminiClient(code: Int, responseBody: String, onRequest: (String) -> Unit = {}): OkHttpClient {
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
                .body(responseBody.toResponseBody("application/json".toMediaType()))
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

    private class MutableFuelFillUpDao : FuelFillUpDao {
        val fillUpsFlow = MutableStateFlow<List<FuelFillUpEntity>>(emptyList())
        override fun getAllFillUps(): Flow<List<FuelFillUpEntity>> = fillUpsFlow
        override suspend fun getAllFillUpsList(): List<FuelFillUpEntity> = fillUpsFlow.value
        override fun getFillUpsForCar(carId: String): Flow<List<FuelFillUpEntity>> =
            fillUpsFlow.map { list -> list.filter { it.carId == carId } }
        override suspend fun getFillUpById(id: String): FuelFillUpEntity? =
            fillUpsFlow.value.firstOrNull { it.id == id }
        override suspend fun insertFillUp(fillUp: FuelFillUpEntity) {
            fillUpsFlow.value = fillUpsFlow.value.filterNot { it.id == fillUp.id } + fillUp
        }
        override suspend fun insertFillUps(fillUps: List<FuelFillUpEntity>) {
            val map = fillUpsFlow.value.associateBy { it.id }.toMutableMap()
            fillUps.forEach { map[it.id] = it }
            fillUpsFlow.value = map.values.toList()
        }
        override suspend fun deleteFillUpById(id: String) {
            fillUpsFlow.value = fillUpsFlow.value.filterNot { it.id == id }
        }
        override suspend fun deleteAllFillUps() {
            fillUpsFlow.value = emptyList()
        }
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

    private class NoOpRecordDao : MaintenanceRecordDao {
        override fun getAllRecords(): Flow<List<MaintenanceRecordEntity>> = flowOf(emptyList())
        override suspend fun getAllRecordsList(): List<MaintenanceRecordEntity> = emptyList()
        override fun getRecordsForCar(carId: String): Flow<List<MaintenanceRecordEntity>> = flowOf(emptyList())
        override suspend fun getRecordsListForCar(carId: String): List<MaintenanceRecordEntity> = emptyList()
        override suspend fun getRecordByDriveFileId(driveFileId: String): MaintenanceRecordEntity? = null
        override suspend fun getRecordById(id: String): MaintenanceRecordEntity? = null
        override suspend fun insertRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun insertRecords(records: List<MaintenanceRecordEntity>) = Unit
        override suspend fun updateRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecordById(id: String) = Unit
        override suspend fun deleteRecordsForCar(carId: String) = Unit
        override suspend fun deleteAllRecords() = Unit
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
}
