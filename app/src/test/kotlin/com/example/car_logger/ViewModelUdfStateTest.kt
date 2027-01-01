package com.example.car_logger

import android.net.Uri
import android.net.testUri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.UriContentReader
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.dao.FuelFillUpDao
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.dao.GloveboxDao
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.dao.TireDao
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.GloveboxEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.data.vehicle.VehicleImageRepository
import com.example.car_logger.services.AutoDevService
import com.example.car_logger.services.DriveReceiptSyncUseCase
import com.example.car_logger.services.FuelEconomyApiClient
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.PrimaryBenchmarkRequest
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.telemetry.TelemetryTestFixtures
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.components.VehicleSubView
import com.example.car_logger.ui.screens.addcar.AddCarViewModel
import com.example.car_logger.ui.screens.home.HomeToastMessage
import com.example.car_logger.ui.screens.home.HomeViewModel
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeHeaderResolver
import com.example.car_logger.ui.screens.vehicledetails.VehicleDetailsViewModel
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
class ViewModelUdfStateTest {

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
        kotlinx.coroutines.runBlocking {
            children.forEach { it.join() }
        }
        trackedViewModels.clear()
        testScope.cancel()
        Dispatchers.resetMain()
    }

    private fun <T : ViewModel> registerInStore(key: String, modelClass: Class<T>, creator: () -> T): T {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
        }
        return ViewModelProvider(viewModelStore, factory)[key, modelClass].also {
            trackedViewModels.add(it)
        }
    }

    @Test
    fun addCarViewModelIntentSettersUpdateStateFlowsAndBuildCar() {
        val prefs = createPrefs("add_car")
        val vm = registerInStore("add_car", AddCarViewModel::class.java) {
            AddCarViewModel(AutoDevService(prefs))
        }

        assertNull(vm.buildCar())

        vm.onVinChange("5yj3e1ea7jf000001")
        assertEquals("5YJ3E1EA7JF000001", vm.vinInput.value)

        vm.onMakeSelected("Tesla")
        vm.onModelSelected("Model 3")
        vm.onImageUrlSelected("https://example.com/model3.png")
        vm.onYearChange(2025)
        vm.onOdometerChange(14_250)
        vm.onLicensePlateChange("  EV 2025  ")
        vm.onIsEvChange(true)
        vm.onTireRotationIntervalChange(null)

        val built = vm.buildCar()
        assertNotNull(built)
        assertEquals("Tesla", built!!.make)
        assertEquals("Model 3", built.model)
        assertEquals(2025, built.year)
        assertEquals("https://example.com/model3.png", built.imageUrl)
        assertEquals(14_250, built.odometer)
        assertEquals("EV 2025", built.licensePlate)
        assertEquals("5YJ3E1EA7JF000001", built.vin)
        assertTrue(built.isEv)
        assertEquals(7500, built.tireRotationInterval)

        vm.onTireRotationIntervalChange(6000)
        assertEquals(6000, vm.buildCar()!!.tireRotationInterval)

        vm.onVinChange("short")
        vm.decodeVin()
        assertEquals("Enter a 17-character VIN", vm.vinError.value)
        vm.onVinChange("123")
        assertNull(vm.vinError.value)
    }

    @Test
    fun homeViewModelUdfIntentsAndMappedFlowsEmitWithoutTabCombine() = runTest {
        val prefs = createPrefs("home_udf")
        val carDao = MutableCarDao()
        val recordDao = MutableRecordDao()
        val odometerLogDao = NoOpOdometerLogDao()
        val chargingSessionDao = NoOpChargingSessionDao()
        val uriContentReader = NoOpUriContentReader()

        val vm = registerInStore("home_udf", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = recordDao,
                odometerLogDao = odometerLogDao,
                chargingSessionDao = chargingSessionDao,
                uriContentReader = uriContentReader,
                imagesFolderName = "home_images"
            )
        }

        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(dispatcher) { vm.cars.collect {} }
        backgroundScope.launch(dispatcher) { vm.homeFabState.collect {} }
        backgroundScope.launch(dispatcher) { vm.isSpeedDialOpen.collect {} }
        backgroundScope.launch(dispatcher) { vm.allRecords.collect {} }
        backgroundScope.launch(dispatcher) { vm.scheduledServices.collect {} }
        backgroundScope.launch(dispatcher) { vm.hasUrgentService.collect {} }

        // Empty garage: direct Add Vehicle on tap, so toggleSpeedDial stays closed
        assertTrue(vm.homeFabState.value.directAddVehicleOnTap)
        vm.toggleSpeedDial()
        assertFalse(vm.isSpeedDialOpen.value)

        vm.setTab(GarageNavigationTab.INSIGHTS)
        assertEquals(GarageNavigationTab.INSIGHTS, vm.currentTab.value)
        assertFalse(vm.homeFabState.value.isVisible)
        assertFalse(vm.isSpeedDialOpen.value)
        vm.toggleSpeedDial()
        assertFalse(vm.isSpeedDialOpen.value)
        vm.setTab(GarageNavigationTab.GARAGE)

        vm.setInsightsVehicleFilter("car-1")
        assertEquals("car-1", vm.insightsVehicleFilter.value)
        vm.navigateInsightsPreviousPeriod()
        assertEquals(-1, vm.insightsPeriodOffset.value)
        vm.navigateInsightsNextPeriod()
        assertEquals(0, vm.insightsPeriodOffset.value)
        vm.navigateInsightsNextPeriod()
        assertEquals(0, vm.insightsPeriodOffset.value)
        vm.navigateInsightsPreviousPeriod()
        vm.setInsightsGranularity(InsightsTimeGranularity.MONTHLY)
        assertEquals(InsightsTimeGranularity.MONTHLY, vm.insightsGranularity.value)
        assertEquals(0, vm.insightsPeriodOffset.value)
        vm.navigateInsightsPreviousPeriod()
        vm.resetInsightsPeriod()
        assertEquals(0, vm.insightsPeriodOffset.value)
        vm.setInsightsChargingVenue(ChargingVenue.PUBLIC)
        assertEquals(ChargingVenue.PUBLIC, vm.insightsChargingVenue.value)

        carDao.carsFlow.value = listOf(
            CarEntity(id = "car-1", make = "Honda", model = "Civic", year = 2020, odometer = 4_800, isEv = false)
        )
        recordDao.recordsFlow.value = listOf(
            MaintenanceRecordEntity(
                id = "rec-1",
                carId = "car-1",
                title = "Initial Check",
                date = "2026-01-10",
                odometer = 100
            )
        )

        withTimeout(5_000) {
            vm.cars.first { it.size == 1 }
            vm.allRecords.first { it.size == 1 }
            vm.hasUrgentService.first { it }
            vm.homeFabState.first { !it.directAddVehicleOnTap }
        }
        assertEquals(1, vm.cars.value.size)
        assertEquals(1, vm.allRecords.value.size)
        assertTrue(vm.hasUrgentService.value)

        // With an active non-EV vehicle, speed dial toggles open and closes on tab switch
        vm.toggleSpeedDial()
        assertTrue(vm.isSpeedDialOpen.first { it })
        vm.setTab(GarageNavigationTab.ACTIVITY)
        assertFalse(vm.isSpeedDialOpen.first { !it })
        assertTrue(vm.homeFabState.first { it.isVisible }.isVisible)
    }

    @Test
    fun homeViewModelDeleteMaintenanceRecordRemovesRecordLocalReceiptAndEmitsToast() = runTest {
        val prefs = createPrefs("home_delete_rec")
        val carDao = MutableCarDao()
        val recordDao = MutableRecordDao()
        val odometerLogDao = NoOpOdometerLogDao()
        val chargingSessionDao = NoOpChargingSessionDao()
        val uriContentReader = NoOpUriContentReader()
        val receiptsDir = tempFolder.newFolder("home_delete_receipts")
        val receiptRepo = LocalReceiptAttachmentRepository(receiptsDir, uriContentReader)
        val receiptPath = receiptRepo.saveReceiptBytes(
            prefix = "service",
            bytes = byteArrayOf(1, 2, 3),
            fileName = "invoice.pdf",
            mimeType = "application/pdf"
        ).getOrThrow()
        assertTrue(File(receiptPath).exists())

        recordDao.recordsFlow.value = listOf(
            MaintenanceRecordEntity(
                id = "rec-1",
                carId = "car-1",
                title = "Cabin Air Filter",
                date = "2026-02-14",
                odometer = 12_000,
                localReceiptPath = receiptPath
            )
        )

        val vm = registerInStore("home_delete_rec", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = recordDao,
                odometerLogDao = odometerLogDao,
                chargingSessionDao = chargingSessionDao,
                uriContentReader = uriContentReader,
                imagesFolderName = "home_delete_images",
                localReceiptAttachmentRepository = receiptRepo
            )
        }

        vm.deleteMaintenanceRecord("rec-1")

        val pending = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) { vm.pendingToasts.first { it.isNotEmpty() } }
        }
        val toast = pending.first()
        assertEquals("Deleted service record", toast.message)
        vm.consumeToast(toast.id)
        assertTrue(vm.pendingToasts.value.isEmpty())
        assertEquals(listOf("rec-1"), recordDao.deletedIds)
        assertTrue(recordDao.recordsFlow.value.isEmpty())
        assertFalse(File(receiptPath).exists())
    }

    @Test
    fun homeViewModelRetainsToastWhileUncollectedAndDoesNotReplayAfterConsume() = runTest {
        val recordDao = MutableRecordDao()
        recordDao.recordsFlow.value = listOf(
            MaintenanceRecordEntity(
                id = "rec-pause",
                carId = "car-1",
                title = "Oil Change",
                date = "2026-03-01",
                odometer = 15_000
            )
        )
        val vm = registerInStore("home_toast_pause", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = createPrefs("home_toast_pause"),
                carDao = MutableCarDao(),
                recordDao = recordDao,
                odometerLogDao = NoOpOdometerLogDao(),
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_toast_pause_images"
            )
        }

        // Emit while no UI collector is active (simulating lifecycle pause/stop).
        vm.deleteMaintenanceRecord("rec-pause")
        assertTrue(recordDao.recordsFlow.value.isEmpty())

        // Resume / first collector observes the retained toast once.
        val firstBatch = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) { vm.pendingToasts.first { it.isNotEmpty() } }
        }
        assertEquals(1, firstBatch.size)
        val delivered = firstBatch.first()
        assertEquals("Deleted service record", delivered.message)

        // Explicit consumption clears the toast before a subsequent collector subscribes.
        vm.consumeToast(delivered.id)
        assertTrue(vm.pendingToasts.value.isEmpty())

        val replayedEmissions = mutableListOf<List<HomeToastMessage>>()
        val resumeCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.pendingToasts.collect { replayedEmissions.add(it) }
        }
        assertEquals(listOf(emptyList<HomeToastMessage>()), replayedEmissions)
        resumeCollector.cancel()
    }

    @Test
    fun homeViewModelQueuesMultipleToastsInFifoOrderWithMonotonicIds() = runTest {
        val recordDao = MutableRecordDao()
        recordDao.recordsFlow.value = listOf(
            MaintenanceRecordEntity(id = "rec-a", carId = "car-1", title = "Wiper Blades", date = "2026-03-01", odometer = 10_000),
            MaintenanceRecordEntity(id = "rec-b", carId = "car-1", title = "Tire Rotation", date = "2026-03-02", odometer = 10_100)
        )
        val vm = registerInStore("home_toast_fifo", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = createPrefs("home_toast_fifo"),
                carDao = MutableCarDao(),
                recordDao = recordDao,
                odometerLogDao = NoOpOdometerLogDao(),
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_toast_fifo_images"
            )
        }

        suspend fun awaitToastCount(expectedSize: Int): List<HomeToastMessage> = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) { vm.pendingToasts.first { it.size == expectedSize } }
        }

        // Queue two identical Service Record delete toasts followed by Fuel Fill-Up save and delete toasts.
        // Wait for each emission in order because receipt cleanup runs on Dispatchers.IO.
        vm.deleteMaintenanceRecord("rec-a")
        awaitToastCount(1)
        vm.deleteMaintenanceRecord("rec-b")
        awaitToastCount(2)
        vm.saveFuelFillUp(
            FuelFillUp(
                id = "fuel-1",
                carId = "car-1",
                date = "2026-03-03",
                timestampMs = 1_772_500_000_000L,
                gallons = 12.5,
                totalCost = 42.50,
                pricePerGallon = 3.40,
                odometer = 10_350
            )
        )
        awaitToastCount(3)
        vm.deleteFuelFillUp("fuel-1")
        val queued = awaitToastCount(4)
        assertEquals(
            listOf(
                "Deleted service record",
                "Deleted service record",
                "Saved fuel fill-up",
                "Deleted fuel fill-up"
            ),
            queued.map { it.message }
        )
        val ids = queued.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.zipWithNext().all { (first, second) -> first < second })

        // Consuming the head removes only the first identical toast and advances to the next.
        vm.consumeToast(queued[0].id)
        assertEquals(queued.drop(1), vm.pendingToasts.value)

        vm.consumeToast(queued[1].id)
        assertEquals(queued.drop(2), vm.pendingToasts.value)

        vm.consumeToast(queued[2].id)
        assertEquals(queued.drop(3), vm.pendingToasts.value)

        vm.consumeToast(queued[3].id)
        assertTrue(vm.pendingToasts.value.isEmpty())
    }

    @Test
    fun homeViewModelConsumeUnknownOrAlreadyConsumedToastIdIsNoOp() = runTest {
        val vm = registerInStore("home_toast_noop", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = createPrefs("home_toast_noop"),
                carDao = MutableCarDao(),
                recordDao = MutableRecordDao(),
                odometerLogDao = NoOpOdometerLogDao(),
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_toast_noop_images"
            )
        }

        // Consuming against an empty queue is a no-op.
        vm.consumeToast(999L)
        assertTrue(vm.pendingToasts.value.isEmpty())

        vm.deleteMaintenanceRecord("rec-1")
        vm.deleteMaintenanceRecord("rec-2")
        val initialQueue = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) { vm.pendingToasts.first { it.size == 2 } }
        }
        assertEquals(2, initialQueue.size)

        // Unknown ID leaves existing queued toasts intact.
        vm.consumeToast(initialQueue.last().id + 100L)
        assertEquals(initialQueue, vm.pendingToasts.value)

        // Already-consumed ID leaves remaining toasts intact.
        val consumedId = initialQueue.first().id
        vm.consumeToast(consumedId)
        val remaining = vm.pendingToasts.value
        assertEquals(listOf(initialQueue.last()), remaining)

        vm.consumeToast(consumedId)
        assertEquals(remaining, vm.pendingToasts.value)
    }

    @Test
    fun homeViewModelVehiclePhotoAndReceiptAttachmentToastsQueueAndConsume() = runTest {
        val vm = registerInStore("home_photo_receipt_toasts", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = createPrefs("home_photo_receipt_toasts"),
                carDao = MutableCarDao(),
                recordDao = MutableRecordDao(),
                odometerLogDao = NoOpOdometerLogDao(),
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_photo_receipt_images"
            )
        }
        val car = Car(id = "car-photo", make = "Rivian", model = "R1S", year = 2025, isEv = true)

        suspend fun awaitAndConsumeToast(expectedMessage: String) {
            val toast = withContext(Dispatchers.Default.limitedParallelism(1)) {
                withTimeout(5_000) { vm.pendingToasts.first { it.isNotEmpty() }.first() }
            }
            assertEquals(expectedMessage, toast.message)
            vm.consumeToast(toast.id)
            assertTrue(vm.pendingToasts.value.isEmpty())
        }

        vm.saveCustomVehicleImage(car, byteArrayOf(1, 2, 3))
        awaitAndConsumeToast("Updated photo for ${car.displayName}")

        vm.saveVehicleImageFromUri(car, testUri("content://com.example.car_logger/missing-photo.jpg"))
        awaitAndConsumeToast("Couldn't import photo")

        vm.openManualFuelFillUpSheet()
        vm.attachReceiptToOpenFuelSheet(testUri("content://com.example.car_logger/missing-receipt.jpg"))
        awaitAndConsumeToast("Couldn't attach receipt")
    }

    @Test
    fun homeViewModelUpdatesAndClearsPerVehicleComparisonVehicle() = runTest {
        val prefs = createPrefs("home_comp_vehicle")
        val carDao = MutableCarDao()
        carDao.carsFlow.value = listOf(
            CarEntity(
                id = "ev-1",
                make = "Tesla",
                model = "Model 3",
                year = 2024,
                isEv = true,
                comparisonVehicleName = "null",
                comparisonVehicleSource = "   "
            )
        )
        val recordDao = MutableRecordDao()
        val odometerLogDao = NoOpOdometerLogDao()
        val chargingSessionDao = NoOpChargingSessionDao()
        val uriContentReader = NoOpUriContentReader()

        val vm = registerInStore("home_comp_vehicle", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = recordDao,
                odometerLogDao = odometerLogDao,
                chargingSessionDao = chargingSessionDao,
                uriContentReader = uriContentReader,
                imagesFolderName = "home_comp_images"
            )
        }

        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(dispatcher) { vm.cars.collect {} }

        val initialCar = withTimeout(5_000) { vm.cars.first { it.isNotEmpty() } }.first()
        assertNull(initialCar.comparisonVehicleName)
        assertNull(initialCar.comparisonVehicleSource)
        assertNull(initialCar.effectiveComparisonVehicleDisplay)
        assertEquals(28.0f, initialCar.effectiveBaselineMpg(28.0f), 0.001f)

        vm.updateVehicleComparisonVehicle(
            com.example.car_logger.services.PrimaryBenchmarkRequest(
                carId = "ev-1",
                name = "Toyota Camry",
                mpg = 32.5f,
                year = 2022,
                rawSource = "CUSTOM",
                powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
                winterLossPct = null
            )
        )
        val assigned = withTimeout(5_000) {
            vm.cars.first { list -> list.firstOrNull()?.comparisonVehicleName == "Toyota Camry" }
        }.first()
        assertEquals("2022 Toyota Camry", assigned.effectiveComparisonVehicleDisplay)
        assertEquals(32.5f, assigned.effectiveBaselineMpg(28.0f), 0.001f)
        assertEquals("CUSTOM", assigned.comparisonVehicleSource)

        vm.updateVehicleComparisonVehicle(
            com.example.car_logger.services.PrimaryBenchmarkRequest(
                carId = "ev-1",
                name = "2022 Toyota Camry",
                mpg = 32.5f,
                year = 2022,
                rawSource = "EPA",
                powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
                winterLossPct = null
            )
        )
        val alreadyPrefixed = withTimeout(5_000) {
            vm.cars.first { list -> list.firstOrNull()?.comparisonVehicleSource == "EPA" }
        }.first()
        assertEquals("2022 Toyota Camry", alreadyPrefixed.effectiveComparisonVehicleDisplay)

        vm.clearVehicleComparisonVehicle("ev-1")
        val cleared = withTimeout(5_000) {
            vm.cars.first { list -> list.firstOrNull()?.comparisonVehicleName == null && list.firstOrNull()?.comparisonVehicleMpg == null }
        }.first()
        assertNull(cleared.comparisonVehicleYear)
        assertNull(cleared.comparisonVehicleSource)
        assertNull(cleared.effectiveComparisonVehicleDisplay)
        assertEquals(28.0f, cleared.effectiveBaselineMpg(28.0f), 0.001f)
    }

    @Test
    fun homeViewModelDrivesComparisonCatalogSearchAndLiveLookupStates() = runTest {
        val prefs = createPrefs("home_picker_state")
        val carDao = MutableCarDao()
        val recordDao = MutableRecordDao()
        val odometerLogDao = NoOpOdometerLogDao()
        val chargingSessionDao = NoOpChargingSessionDao()
        val uriContentReader = NoOpUriContentReader()

        var failYears = true
        val catalogJson = """
            [
              {"year": 2024, "make": "Ford", "model": "Escape", "trim": "HEV FWD", "combinedMpg": 39.0},
              {"year": 2024, "make": "Honda", "model": "Odyssey", "trim": "3.5L V6 FWD", "combinedMpg": 22.0}
            ]
        """.trimIndent()
        val mockClient = TelemetryTestFixtures.createMockClient { url, _ ->
            when {
                url.endsWith("/vehicle/menu/year") && failYears -> 503 to """{}"""
                url.endsWith("/vehicle/menu/year") ->
                    200 to """{"menuItem":[{"text":"2026","value":"2026"}]}"""
                url.contains("/vehicle/menu/make?year=2026") ->
                    200 to """{"menuItem":{"text":"Honda","value":"Honda"}}"""
                url.contains("/vehicle/menu/model?year=2026&make=Honda") ->
                    200 to """{"menuItem":{"text":"Odyssey","value":"Odyssey"}}"""
                url.contains("/vehicle/menu/options?year=2026&make=Honda&model=Odyssey") ->
                    200 to """{"menuItem":{"text":"10-Speed Auto, 3.5L V6","value":"50123"}}"""
                url.endsWith("/vehicle/50123") ->
                    200 to """{"id":"50123","year":"2026","make":"Honda","model":"Odyssey","comb08":"22","drive":"Front-Wheel Drive"}"""
                else -> 404 to """{}"""
            }
        }
        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { java.io.ByteArrayInputStream(catalogJson.toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = mockClient)
        )

        val vm = registerInStore("home_picker_state", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = recordDao,
                odometerLogDao = odometerLogDao,
                chargingSessionDao = chargingSessionDao,
                uriContentReader = uriContentReader,
                imagesFolderName = "home_picker_images",
                comparisonVehicleCatalog = catalog
            )
        }

        suspend fun awaitState(
            predicate: (com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerUiState) -> Boolean
        ) = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) { vm.comparisonPickerState.first(predicate) }
        }

        vm.openComparisonVehiclePicker()
        val initialResults = awaitState { it.searchResults.size == 2 }.searchResults
        assertEquals(2, initialResults.size)

        vm.searchComparisonCatalog("Escape Hybrid")
        val filtered = awaitState { it.searchQuery == "Escape Hybrid" && it.searchResults.size == 1 }.searchResults
        assertEquals("HEV FWD", filtered.first().trim)

        vm.openLiveComparisonLookup()
        val errorState = awaitState { !it.isLoadingYears && it.liveErrorMessage != null }
        assertNotNull(errorState.liveErrorMessage)

        failYears = false
        vm.retryLiveComparisonLookup()
        val yearsState = awaitState { it.availableYears == listOf(2026) }
        assertNull(yearsState.liveErrorMessage)

        vm.selectLiveComparisonYear(2026)
        awaitState { it.availableMakes == listOf("Honda") }

        vm.selectLiveComparisonMake("Honda")
        awaitState { it.availableModels == listOf("Odyssey") }

        // Single-option model automatically resolves vehicle detail
        vm.selectLiveComparisonModel("Odyssey")
        val resolved = awaitState { it.resolvedVehicle != null }.resolvedVehicle!!
        assertEquals(22.0f, resolved.combinedMpg, 0.001f)
        assertEquals("Honda Odyssey FWD", resolved.comparisonDisplayName())
    }

    @Test
    fun vehicleDetailsViewModelEncapsulatedFlowsFilterRecordsAndUpdateSubView() = runTest {
        val prefs = createPrefs("details_udf")
        val carDao = MutableCarDao()
        val recordDao = MutableRecordDao()
        val odometerLogDao = NoOpOdometerLogDao()
        val chargingSessionDao = NoOpChargingSessionDao()
        val uriContentReader = NoOpUriContentReader()

        recordDao.recordsFlow.value = listOf(
            MaintenanceRecordEntity(
                id = "r1",
                carId = "car-1",
                title = "Tire Rotation",
                date = "2025-04-01",
                odometer = 10_000,
                description = "Rotated all four tires"
            ),
            MaintenanceRecordEntity(
                id = "r2",
                carId = "car-1",
                title = "Brake Fluid Flush",
                date = "2026-02-15",
                odometer = 18_500,
                description = "DOT 4 service"
            )
        )

        val googleDriveService = GoogleDriveService(initialUser = null)
        val geminiAiService = GeminiAiService(prefs)

        val vm = registerInStore("details_udf", VehicleDetailsViewModel::class.java) {
            VehicleDetailsViewModel(
                carId = "car-1",
                initialCar = Car(id = "car-1", make = "Tesla", model = "Model 3", year = 2024, isEv = true),
                carDao = carDao,
                recordDao = recordDao,
                tireDao = NoOpTireDao(),
                gloveboxDao = NoOpGloveboxDao(),
                odometerLogDao = odometerLogDao,
                utilityBillDao = NoOpUtilityBillDao(),
                chargingSessionDao = chargingSessionDao,
                gasPriceSnapshotDao = GasPriceSyncServiceTest.FakeGasPriceSnapshotDao(),
                fuelFillUpDao = NoOpFuelFillUpDao(),
                preferencesManager = prefs,
                googleDriveService = googleDriveService,
                odometerSyncService = OdometerSyncService(prefs, carDao, odometerLogDao, chargingSessionDao),
                vehicleImageRepository = VehicleImageRepository(
                    imagesDir = tempFolder.newFolder("details_images"),
                    uriContentReader = uriContentReader,
                    carDao = carDao
                ),
                localReceiptAttachmentRepository = LocalReceiptAttachmentRepository(
                    receiptsDir = tempFolder.newFolder("details_receipts"),
                    uriContentReader = uriContentReader
                ),
                geminiAiService = geminiAiService,
                driveReceiptSyncUseCase = DriveReceiptSyncUseCase(
                    googleDriveService = googleDriveService,
                    preferencesManager = prefs,
                    geminiAiService = geminiAiService,
                    recordDao = recordDao,
                    carDao = carDao,
                    odometerLogDao = odometerLogDao
                )
            )
        }

        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(dispatcher) { vm.records.collect {} }
        backgroundScope.launch(dispatcher) { vm.filteredRecords.collect {} }

        vm.setSubView(VehicleSubView.GLOVEBOX)
        assertEquals(VehicleSubView.GLOVEBOX, vm.currentSubView.value)

        vm.setBentoGranularity(InsightsTimeGranularity.YTD)
        assertEquals(InsightsTimeGranularity.YTD, vm.bentoGranularity.value)

        assertEquals(2, vm.filteredRecords.first { it.size == 2 }.size)

        vm.setSearchQuery("brake")
        assertEquals(listOf("r2"), vm.filteredRecords.first { it.size == 1 }.map { it.id })

        vm.setSearchQuery("")
        vm.setSelectedYearFilter(2025)
        assertEquals(listOf("r1"), vm.filteredRecords.first { it.size == 1 && it.first().id == "r1" }.map { it.id })
    }

    @Test
    fun homeViewModelDrivesLocalGasPriceStateAutoVsCustomToggleAndManualSync() = kotlinx.coroutines.runBlocking {
        val prefs = createPrefs("home_gas_price")
        prefs.setOilPriceApiKey("oil-secret-key")
        val carDao = MutableCarDao()
        val snapshotDao = GasPriceSyncServiceTest.FakeGasPriceSnapshotDao()
        val scheduler = RecordingGasScheduler()
        val mockClient = TelemetryTestFixtures.createMockClient { url, _ ->
            if (url.contains("GASOLINE_RETAIL_STATE_OH_USD")) {
                200 to """{"status":"success","data":{"code":"GASOLINE_RETAIL_STATE_OH_USD","price":3.18}}"""
            } else {
                404 to "{}"
            }
        }
        val fixedClockMs = LocalDate.now().atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val gasSyncService = GasPriceSyncService(
            preferencesManager = prefs,
            gasPriceSnapshotDao = snapshotDao,
            httpClient = mockClient,
            clock = { fixedClockMs }
        )
        val vm = registerInStore("home_gas_price", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = NoOpOdometerLogDao(),
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_gas_images",
                gasPriceSnapshotDao = snapshotDao,
                gasPriceSyncService = gasSyncService,
                syncSchedulerController = scheduler
            )
        }

        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.insightsUiState.collect {} }
        try {
            withTimeout(5_000) { vm.insightsUiState.first { it.oilPriceApiKeyConfigured } }

            // 1. State change persists code and schedules daily sync
            vm.setGasPriceStateCode("oh")
            val afterState = withTimeout(5_000) {
                val state = vm.insightsUiState.first { it.gasPriceStateCode == "OH" }
                while (scheduler.scheduleGasSyncCalls == 0) kotlinx.coroutines.delay(10)
                state
            }
            assertEquals("OH", afterState.gasPriceStateCode)
            assertEquals(1, scheduler.scheduleGasSyncCalls)

            // 2. Manual sync fetches snapshot and updates InsightsUiState
            vm.syncLocalGasPriceNow()
            val toast = withTimeout(5_000) {
                vm.pendingToasts.first { it.isNotEmpty() }.first()
            }
            assertTrue(toast.message.contains("OH"))
            vm.consumeToast(toast.id)
            assertTrue(vm.pendingToasts.value.isEmpty())
            val afterSync = withTimeout(5_000) {
                vm.insightsUiState.first { it.recentGasPriceSnapshots.size == 1 && !it.isSyncingGasPrice }
            }
            assertEquals(3.18, afterSync.effectiveGasPrice, 0.001)
            assertEquals("OH · Week", afterSync.gasPriceAreaLabel)
            assertFalse(afterSync.gasPriceIsStale)
            assertNotNull(afterSync.lastGasPriceSyncTimeMs)

            // 3. Custom Fixed toggle overrides snapshot, and toggling back restores Auto
            vm.updateComparisonGasPrice(4.45f)
            vm.setUseCustomGasPrice(true)
            val customState = withTimeout(5_000) {
                vm.insightsUiState.first { it.useCustomGasPrice && kotlin.math.abs(it.effectiveGasPrice - 4.45) < 0.01 }
            }
            assertEquals("Custom fixed", customState.gasPriceAreaLabel)

            vm.setUseCustomGasPrice(false)
            val autoRestored = withTimeout(5_000) {
                vm.insightsUiState.first { !it.useCustomGasPrice && kotlin.math.abs(it.effectiveGasPrice - 3.18) < 0.01 }
            }
            assertEquals("OH · Week", autoRestored.gasPriceAreaLabel)

            // 4. Updating garage-wide fallback baseline MPG persists and updates Insights state
            vm.updateComparisonBaselineMpg(35.0f)
            val updatedMpg = withTimeout(5_000) {
                vm.insightsUiState.first { kotlin.math.abs(it.baselineMpg - 35.0f) < 0.001f }
            }
            assertEquals(35.0f, updatedMpg.baselineMpg, 0.001f)
            assertEquals(35.0f, prefs.getBaselineMpg(), 0.001f)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun vehicleDetailsViewModelCombinesGasSnapshotsAndCustomToggleIntoBentoState() = kotlinx.coroutines.runBlocking {
        val prefs = createPrefs("details_gas_parity")
        val carDao = MutableCarDao()
        carDao.carsFlow.value = listOf(
            CarEntity(id = "car-1", make = "Tesla", model = "Model 3", year = 2024, isEv = true)
        )
        val snapshotDao = GasPriceSyncServiceTest.FakeGasPriceSnapshotDao()
        val today = LocalDate.now()
        snapshotDao.upsertSnapshot(
            GasPriceSnapshotEntity(
                dateIso = today.toString(),
                epochDay = today.toEpochDay(),
                stateCode = "OH",
                pricePerGallon = 3.22,
                fetchedAtMs = 1_000L
            )
        )
        prefs.setGasPriceStateCode("OH")

        val googleDriveService = GoogleDriveService(initialUser = null)
        val geminiAiService = GeminiAiService(prefs)
        val odometerLogDao = NoOpOdometerLogDao()
        val chargingSessionDao = NoOpChargingSessionDao()
        val recordDao = MutableRecordDao()

        val vm = registerInStore("details_gas_parity", VehicleDetailsViewModel::class.java) {
            VehicleDetailsViewModel(
                carId = "car-1",
                initialCar = Car(id = "car-1", make = "Tesla", model = "Model 3", year = 2024, isEv = true),
                carDao = carDao,
                recordDao = recordDao,
                tireDao = NoOpTireDao(),
                gloveboxDao = NoOpGloveboxDao(),
                odometerLogDao = odometerLogDao,
                utilityBillDao = NoOpUtilityBillDao(),
                chargingSessionDao = chargingSessionDao,
                gasPriceSnapshotDao = snapshotDao,
                fuelFillUpDao = NoOpFuelFillUpDao(),
                preferencesManager = prefs,
                googleDriveService = googleDriveService,
                odometerSyncService = OdometerSyncService(prefs, carDao, odometerLogDao, chargingSessionDao),
                vehicleImageRepository = VehicleImageRepository(
                    imagesDir = tempFolder.newFolder("details_gas_images"),
                    uriContentReader = NoOpUriContentReader(),
                    carDao = carDao
                ),
                localReceiptAttachmentRepository = LocalReceiptAttachmentRepository(
                    receiptsDir = tempFolder.newFolder("details_gas_receipts"),
                    uriContentReader = NoOpUriContentReader()
                ),
                geminiAiService = geminiAiService,
                driveReceiptSyncUseCase = DriveReceiptSyncUseCase(
                    googleDriveService = googleDriveService,
                    preferencesManager = prefs,
                    geminiAiService = geminiAiService,
                    recordDao = recordDao,
                    carDao = carDao,
                    odometerLogDao = odometerLogDao
                )
            )
        }

        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.vehicleBentoState.collect {} }
        try {
            val bentoAuto = withTimeout(5_000) {
                vm.vehicleBentoState.first { kotlin.math.abs(it.weekly.effectiveGasPrice - 3.22) < 0.01 }
            }
            assertEquals("OH · Week", bentoAuto.weekly.gasPriceSourceLabel)
            assertTrue(bentoAuto.weekly.winterAdjustmentEnabled)

            prefs.setGasPrice(4.10f)
            prefs.setUseCustomGasPrice(true)
            val bentoCustom = withTimeout(5_000) {
                vm.vehicleBentoState.first { kotlin.math.abs(it.weekly.effectiveGasPrice - 4.10) < 0.01 }
            }
            assertEquals("Custom fixed", bentoCustom.weekly.gasPriceSourceLabel)

            prefs.setWinterMpgAdjustmentEnabled(false)
            val bentoWinterOff = withTimeout(5_000) {
                vm.vehicleBentoState.first { !it.weekly.winterAdjustmentEnabled }
            }
            assertFalse(bentoWinterOff.weekly.winterAdjustmentEnabled)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun homeViewModelUpdatesWinterToggleAndPerVehicleComparisonWinterSettings() = kotlinx.coroutines.runBlocking {
        val prefs = createPrefs("home_winter_settings")
        val carDao = MutableCarDao()
        carDao.carsFlow.value = listOf(
            CarEntity(
                id = "ev-winter",
                make = "Chevrolet",
                model = "Blazer EV",
                year = 2024,
                isEv = true
            )
        )
        val vm = registerInStore("home_winter_settings", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = NoOpOdometerLogDao(),
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_winter_images"
            )
        }

        val carsCollector = launch(start = CoroutineStart.UNDISPATCHED) { vm.cars.collect {} }
        val insightsCollector = launch(start = CoroutineStart.UNDISPATCHED) { vm.insightsUiState.collect {} }
        try {
            val initial = withTimeout(5_000) { vm.insightsUiState.first { it.winterMpgAdjustmentEnabled } }
            assertTrue(initial.winterMpgAdjustmentEnabled)
            assertTrue(initial.gasComparison.winterAdjustmentEnabled)

            vm.setWinterMpgAdjustmentEnabled(false)
            val disabled = withTimeout(5_000) { vm.insightsUiState.first { !it.winterMpgAdjustmentEnabled } }
            assertFalse(disabled.gasComparison.winterAdjustmentEnabled)

            vm.updateVehicleComparisonVehicle(
                PrimaryBenchmarkRequest(
                    carId = "ev-winter",
                    name = "Ford Escape HEV FWD",
                    mpg = 39.0f,
                    year = 2025,
                    rawSource = "EPA_CATALOG",
                    powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.HYBRID,
                    winterLossPct = 24.0f
                )
            )
            val updatedCar = withTimeout(5_000) {
                vm.cars.first { list -> list.firstOrNull()?.comparisonVehicleName == "Ford Escape HEV FWD" }
            }.first()
            assertEquals("HYBRID", updatedCar.comparisonVehiclePowertrain)
            assertEquals(24.0f, updatedCar.comparisonVehicleWinterLossPct!!, 0.001f)

            vm.updateVehicleComparisonWinterSettings(
                carId = "ev-winter",
                powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
                winterLossPct = 15.0f
            )
            val tunedCar = withTimeout(5_000) {
                vm.cars.first { list -> list.firstOrNull()?.comparisonVehiclePowertrain == "GAS" }
            }.first()
            assertEquals(15.0f, tunedCar.comparisonVehicleWinterLossPct!!, 0.001f)

            vm.clearVehicleComparisonVehicle("ev-winter")
            val clearedCar = withTimeout(5_000) {
                vm.cars.first { list ->
                    list.firstOrNull()?.comparisonVehicleName == null &&
                        list.firstOrNull()?.comparisonVehiclePowertrain == null
                }
            }.first()
            assertNull(clearedCar.comparisonVehicleWinterLossPct)
        } finally {
            carsCollector.cancel()
            insightsCollector.cancel()
        }
    }

    @Test
    fun homeViewModelUpdatesPhevEvSharePctAndMaterializesDefaultLineup() = kotlinx.coroutines.runBlocking {
        val prefs = createPrefs("home_phev_share")
        val carDao = MutableCarDao()
        carDao.carsFlow.value = listOf(
            CarEntity(
                id = "ev-phev",
                make = "Tesla",
                model = "Model 3",
                year = 2024,
                isEv = true
            )
        )
        val todayStartMs = LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val odometerDao = MutableOdometerLogDao().apply {
            logsFlow.value = listOf(
                OdometerLogEntity("l1", "ev-phev", 10_000, todayStartMs, "TELEMETRY"),
                OdometerLogEntity("l2", "ev-phev", 10_100, todayStartMs + 1_000L, "TELEMETRY")
            )
        }
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val vm = registerInStore("home_phev_share", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = odometerDao,
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_phev_share_images",
                comparisonBenchmarkDao = benchmarkDao
            )
        }

        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.insightsUiState.collect {} }
        try {
            val initial = withTimeout(5_000) {
                vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 3 }
            }
            val defaultPhev = initial.gasComparison.benchmarkEvaluations[2]
            assertEquals("default_ev-phev_phev", defaultPhev.benchmark.id)
            assertEquals(65, defaultPhev.phevBreakdown!!.evMileSharePct)

            vm.updatePhevEvSharePct(
                carId = "ev-phev",
                benchmarkId = defaultPhev.benchmark.id,
                evMileSharePct = 85
            )
            val updated = withTimeout(5_000) {
                vm.insightsUiState.first { state ->
                    state.gasComparison.benchmarkEvaluations.getOrNull(2)?.phevBreakdown?.evMileSharePct == 85
                }
            }
            assertFalse(updated.gasComparison.benchmarkEvaluations[2].isDefaultGenerated)
            assertEquals(85, benchmarkDao.getBenchmarksListForCar("ev-phev")[2].evMileSharePct)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun homeViewModelManagesComparisonBenchmarkLineupActions() = kotlinx.coroutines.runBlocking {
        val prefs = createPrefs("home_benchmark_lineup")
        val carDao = MutableCarDao()
        carDao.carsFlow.value = listOf(
            CarEntity(
                id = "ev-lineup",
                make = "Tesla",
                model = "Model Y",
                year = 2025,
                isEv = true
            )
        )
        val todayStartMs = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val odometerDao = MutableOdometerLogDao().apply {
            logsFlow.value = listOf(
                OdometerLogEntity("l1", "ev-lineup", 5_000, todayStartMs, "TELEMETRY"),
                OdometerLogEntity("l2", "ev-lineup", 5_150, todayStartMs + 1_000L, "TELEMETRY")
            )
        }
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val vm = registerInStore("home_benchmark_lineup", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = odometerDao,
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_benchmark_lineup_images",
                comparisonBenchmarkDao = benchmarkDao
            )
        }

        val carsCollector = launch(start = CoroutineStart.UNDISPATCHED) { vm.cars.collect {} }
        val insightsCollector = launch(start = CoroutineStart.UNDISPATCHED) { vm.insightsUiState.collect {} }
        try {
            withTimeout(5_000) {
                vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 3 }
            }

            // Add new benchmark (materializes defaults + appends)
            val civic = com.example.car_logger.data.vehicle.ComparisonVehicleSelection(
                name = "Honda Civic 1.5L Turbo Sedan",
                mpg = 36f,
                year = 2025,
                source = com.example.car_logger.data.vehicle.ComparisonVehicleSource.EPA_CATALOG,
                powertrain = com.example.car_logger.data.insights.ComparisonPowertrain.GAS
            )
            vm.addComparisonBenchmark("ev-lineup", civic)
            val afterAdd = withTimeout(5_000) {
                vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 4 }
            }.gasComparison.benchmarkEvaluations
            assertEquals("Honda Civic 1.5L Turbo Sedan", afterAdd[3].benchmark.name)

            // Duplicate add is rejected and surfaces toast
            vm.addComparisonBenchmark("ev-lineup", civic.copy(name = "2025 honda civic 1.5L turbo sedan"))
            val dupToast = withTimeout(5_000) {
                vm.pendingToasts.first { queue -> queue.any { it.message.contains("Already", ignoreCase = true) } }
            }
            vm.consumeToast(dupToast.first().id)
            assertEquals(4, benchmarkDao.getBenchmarksListForCar("ev-lineup").size)

            // Swap slot 0 to match slot 1 -> deduplicates cleanly & mirrors slot 0 onto car
            val slot0 = afterAdd[0].benchmark
            val slot1 = afterAdd[1].benchmark
            vm.swapComparisonBenchmark(
                carId = "ev-lineup",
                targetBenchmarkId = slot0.id,
                selection = com.example.car_logger.data.vehicle.ComparisonVehicleSelection(
                    name = slot1.name,
                    mpg = slot1.ratedMpg,
                    year = slot1.year,
                    source = slot1.source,
                    powertrain = slot1.powertrain
                )
            )
            val afterSwapDedup = withTimeout(5_000) {
                vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 3 }
            }.gasComparison.benchmarkEvaluations
            assertEquals(slot0.id, afterSwapDedup[0].benchmark.id)
            assertEquals(slot1.name, afterSwapDedup[0].benchmark.name)
            val mirroredAfterSwap = withTimeout(5_000) {
                vm.cars.first { it.firstOrNull()?.comparisonVehicleName == slot1.name }
            }.first()
            assertEquals(slot1.name, mirroredAfterSwap.comparisonVehicleName)

            // Apply SUV & Truck Pack preset
            vm.applyComparisonPresetPack(
                carId = "ev-lineup",
                pack = com.example.car_logger.services.ComparisonPresetPack.SUV_AND_TRUCK
            )
            val afterPreset = withTimeout(5_000) {
                vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 4 }
            }.gasComparison.benchmarkEvaluations
            assertEquals("Chevrolet Tahoe 5.3L V8 4WD", afterPreset[0].benchmark.name)

            // Remove down to 1 and verify min-1 guard
            vm.removeComparisonBenchmark("ev-lineup", afterPreset[3].benchmark.id)
            withTimeout(5_000) { vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 3 } }
            vm.removeComparisonBenchmark("ev-lineup", afterPreset[2].benchmark.id)
            withTimeout(5_000) { vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 2 } }
            vm.removeComparisonBenchmark("ev-lineup", afterPreset[0].benchmark.id)
            val single = withTimeout(5_000) {
                vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 1 }
            }.gasComparison.benchmarkEvaluations
            assertEquals("Chevrolet Silverado 1500 5.3L V8 4WD", single[0].benchmark.name)

            vm.removeComparisonBenchmark("ev-lineup", single[0].benchmark.id)
            val minOneToast = withTimeout(5_000) {
                vm.pendingToasts.first { queue -> queue.any { it.message.contains("at least one", ignoreCase = true) } }
            }
            vm.consumeToast(minOneToast.first().id)
            assertEquals(1, benchmarkDao.getBenchmarksListForCar("ev-lineup").size)

            // Quick archetype add + reset to default
            vm.addComparisonArchetype("ev-lineup", com.example.car_logger.data.insights.ComparisonPowertrain.PHEV)
            val afterArchetype = withTimeout(5_000) {
                vm.insightsUiState.first { it.gasComparison.benchmarkEvaluations.size == 2 }
            }.gasComparison.benchmarkEvaluations
            assertEquals(
                com.example.car_logger.data.insights.ComparisonPowertrain.PHEV,
                afterArchetype[1].benchmark.powertrain
            )

            vm.resetComparisonBenchmarks("ev-lineup")
            val afterReset = withTimeout(5_000) {
                vm.insightsUiState.first { state ->
                    state.gasComparison.benchmarkEvaluations.size == 3 &&
                        state.gasComparison.benchmarkEvaluations[0].benchmark.name == "Ford Explorer 2.3L EcoBoost AWD"
                }
            }.gasComparison.benchmarkEvaluations
            assertEquals(
                listOf(
                    com.example.car_logger.data.insights.ComparisonPowertrain.GAS,
                    com.example.car_logger.data.insights.ComparisonPowertrain.HYBRID,
                    com.example.car_logger.data.insights.ComparisonPowertrain.PHEV
                ),
                afterReset.map { it.benchmark.powertrain }
            )
            val mirroredReset = withTimeout(5_000) {
                vm.cars.first { it.firstOrNull()?.comparisonVehicleName == "Ford Explorer 2.3L EcoBoost AWD" }
            }.first()
            assertEquals(23f, mirroredReset.comparisonVehicleMpg)
        } finally {
            carsCollector.cancel()
            insightsCollector.cancel()
        }
    }

    @Test
    fun homeViewModelInsightsVehicleFilterSessionScopedAndPreservedAcrossTabs() = kotlinx.coroutines.runBlocking {
        val prefs = createPrefs("home_vehicle_filter")
        val carDao = MutableCarDao()
        carDao.carsFlow.value = listOf(
            CarEntity(id = "car-1", make = "Tesla", model = "Model 3", year = 2024, odometer = 10_120, isEv = true),
            CarEntity(id = "car-2", make = "Chevrolet", model = "Bolt EUV", year = 2023, odometer = 5_080, isEv = true)
        )
        val weekStart = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val zoneId = ZoneId.systemDefault()
        val morningMs = weekStart.atTime(10, 0).atZone(zoneId).toInstant().toEpochMilli()
        val eveningMs = weekStart.atTime(18, 0).atZone(zoneId).toInstant().toEpochMilli()

        val odometerLogDao = MutableOdometerLogDao()
        odometerLogDao.logsFlow.value = listOf(
            OdometerLogEntity("log-1a", "car-1", 10_000, morningMs, "TESLA"),
            OdometerLogEntity("log-1b", "car-1", 10_120, eveningMs, "TESLA"),
            OdometerLogEntity("log-2a", "car-2", 5_000, morningMs, "SMARTCAR"),
            OdometerLogEntity("log-2b", "car-2", 5_080, eveningMs, "SMARTCAR")
        )

        val vm1 = registerInStore("home_vehicle_filter_1", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = odometerLogDao,
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_vehicle_filter_images_1"
            )
        }

        val collector1 = launch(start = CoroutineStart.UNDISPATCHED) { vm1.insightsUiState.collect {} }
        try {
            assertNull(vm1.insightsVehicleFilter.value)
            val initialInsights = withTimeout(5_000) {
                vm1.insightsUiState.first { it.hasOdometerData && it.totalMiles == 200 }
            }
            assertNull(initialInsights.selectedCarId)
            assertEquals(200, initialInsights.totalMiles)

            vm1.setTab(GarageNavigationTab.INSIGHTS)
            vm1.setInsightsVehicleFilter("car-1")
            assertEquals("car-1", vm1.insightsVehicleFilter.value)
            val car1Insights = withTimeout(5_000) {
                vm1.insightsUiState.first { it.selectedCarId == "car-1" && it.totalMiles == 120 }
            }
            assertEquals("car-1", car1Insights.selectedCarId)
            assertEquals(120, car1Insights.totalMiles)

            // Preserved across INSIGHTS -> GARAGE -> ACTIVITY -> SETTINGS -> INSIGHTS
            vm1.setTab(GarageNavigationTab.GARAGE)
            assertEquals("car-1", vm1.insightsVehicleFilter.value)
            assertEquals("car-1", vm1.insightsUiState.value.selectedCarId)

            vm1.setTab(GarageNavigationTab.ACTIVITY)
            assertEquals("car-1", vm1.insightsVehicleFilter.value)
            assertEquals("car-1", vm1.insightsUiState.value.selectedCarId)

            vm1.setTab(GarageNavigationTab.SETTINGS)
            assertEquals("car-1", vm1.insightsVehicleFilter.value)
            assertEquals("car-1", vm1.insightsUiState.value.selectedCarId)

            vm1.setTab(GarageNavigationTab.INSIGHTS)
            assertEquals("car-1", vm1.insightsVehicleFilter.value)
            assertEquals("car-1", vm1.insightsUiState.value.selectedCarId)
            assertEquals(120, vm1.insightsUiState.value.totalMiles)

            // Switching to second vehicle and back to All updates filtered totalMiles
            vm1.setInsightsVehicleFilter("car-2")
            val car2Insights = withTimeout(5_000) {
                vm1.insightsUiState.first { it.selectedCarId == "car-2" && it.totalMiles == 80 }
            }
            assertEquals(80, car2Insights.totalMiles)

            vm1.setInsightsVehicleFilter(null)
            val allInsights = withTimeout(5_000) {
                vm1.insightsUiState.first { it.selectedCarId == null && it.totalMiles == 200 }
            }
            assertEquals(200, allInsights.totalMiles)

            // Leave vm1 on a non-null vehicle filter before cold-launch check
            vm1.setInsightsVehicleFilter("car-2")
            withTimeout(5_000) {
                vm1.insightsUiState.first { it.selectedCarId == "car-2" }
            }
        } finally {
            collector1.cancel()
        }

        // Fresh HomeViewModel sharing the same PreferencesManager must reset vehicle filter to null (All)
        val vm2 = registerInStore("home_vehicle_filter_2", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = odometerLogDao,
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_vehicle_filter_images_2"
            )
        }
        assertNull(vm2.insightsVehicleFilter.value)

        val collector2 = launch(start = CoroutineStart.UNDISPATCHED) { vm2.insightsUiState.collect {} }
        try {
            val freshInsights = withTimeout(5_000) {
                vm2.insightsUiState.first { it.hasOdometerData && it.totalMiles == 200 }
            }
            assertNull(freshInsights.selectedCarId)
            assertEquals(200, freshInsights.totalMiles)
        } finally {
            collector2.cancel()
        }
    }

    @Test
    fun homeViewModelObservationWindowTransitionsDriveOdometerInsightsAndPersistAcrossTabs() = kotlinx.coroutines.runBlocking {
        val prefs = createPrefs("home_obs_window_odo")
        val carDao = MutableCarDao()
        carDao.carsFlow.value = listOf(
            CarEntity(id = "car-1", make = "Tesla", model = "Model 3", year = 2024, odometer = 9_420, isEv = true),
            CarEntity(id = "car-2", make = "Chevrolet", model = "Bolt EUV", year = 2023, odometer = 5_080, isEv = true)
        )

        val today = LocalDate.now()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val prevWeekDay = weekStart.minusDays(4)
        val prevMonthDay = today.withDayOfMonth(1).minusMonths(1).withDayOfMonth(5)
        val prevYearDay = today.withDayOfYear(1).minusMonths(6)
        val expectedPrevYearMiles = 150 +
            (if (prevMonthDay.year == today.year - 1) 60 else 0) +
            (if (prevWeekDay.year == today.year - 1) 90 else 0) +
            (if (weekStart.year == today.year - 1) 200 else 0)
        val zoneId = ZoneId.systemDefault()
        fun ms(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zoneId).toInstant().toEpochMilli()

        val odometerLogDao = MutableOdometerLogDao()
        odometerLogDao.logsFlow.value = listOf(
            OdometerLogEntity("y1", "car-1", 9_000, ms(prevYearDay, 10), "TESLA"),
            OdometerLogEntity("y2", "car-1", 9_150, ms(prevYearDay, 18), "TESLA"),
            OdometerLogEntity("m1", "car-1", 9_150, ms(prevMonthDay, 10), "TESLA"),
            OdometerLogEntity("m2", "car-1", 9_210, ms(prevMonthDay, 18), "TESLA"),
            OdometerLogEntity("pw1", "car-1", 9_210, ms(prevWeekDay, 10), "TESLA"),
            OdometerLogEntity("pw2", "car-1", 9_300, ms(prevWeekDay, 18), "TESLA"),
            OdometerLogEntity("cw1a", "car-1", 9_300, ms(weekStart, 10), "TESLA"),
            OdometerLogEntity("cw1b", "car-1", 9_420, ms(weekStart, 18), "TESLA"),
            OdometerLogEntity("cw2a", "car-2", 5_000, ms(weekStart, 10), "SMARTCAR"),
            OdometerLogEntity("cw2b", "car-2", 5_080, ms(weekStart, 18), "SMARTCAR")
        )

        val vm1 = registerInStore("home_obs_window_odo_1", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = odometerLogDao,
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_obs_odo_images_1"
            )
        }

        val collector1 = launch(start = CoroutineStart.UNDISPATCHED) { vm1.insightsUiState.collect {} }
        try {
            vm1.setTab(GarageNavigationTab.INSIGHTS)
            val initial = withTimeout(5_000) {
                vm1.insightsUiState.first { it.hasOdometerData && it.totalMiles == 200 }
            }
            assertEquals(InsightsTimeGranularity.WEEKLY, initial.granularity)
            assertEquals(0, initial.periodOffset)
            assertTrue(initial.canGoPrevious)
            assertFalse(initial.canGoNext)
            val currentWeekLabel = InsightsCalculationEngine.formatObservationWindowText(InsightsTimeGranularity.WEEKLY, 0, today)
            assertEquals(currentWeekLabel, initial.observationWindowText)

            // Navigate to previous week -> past window activates reset affordance
            vm1.navigateInsightsPreviousPeriod()
            val prevWeek = withTimeout(5_000) {
                vm1.insightsUiState.first { it.periodOffset == -1 && it.totalMiles == 90 }
            }
            assertTrue(prevWeek.canGoNext)
            val prevWeekLabel = InsightsCalculationEngine.formatObservationWindowText(InsightsTimeGranularity.WEEKLY, -1, today)
            assertEquals(prevWeekLabel, prevWeek.observationWindowText)
            assertEquals(prevWeekLabel, InsightsCalculationEngine.resolveObservationWindowLabel(prevWeek))
            val prevHeader = InsightsScopeHeaderResolver.resolve(
                currentTab = vm1.currentTab.value,
                cars = vm1.cars.value,
                hasOdometerData = prevWeek.hasOdometerData,
                hasChargingData = prevWeek.electricityCost.hasAnyData,
                selectedCarId = prevWeek.selectedCarId,
                canGoNext = prevWeek.canGoNext
            )
            assertTrue(prevHeader.showObservationWindowRow)
            assertTrue(prevHeader.showResetAffordance)

            // Session-scoped Observation Window persists across tab switches
            vm1.setTab(GarageNavigationTab.GARAGE)
            vm1.setTab(GarageNavigationTab.ACTIVITY)
            vm1.setTab(GarageNavigationTab.SETTINGS)
            vm1.setTab(GarageNavigationTab.INSIGHTS)
            assertEquals(InsightsTimeGranularity.WEEKLY, vm1.insightsUiState.value.granularity)
            assertEquals(-1, vm1.insightsUiState.value.periodOffset)
            assertTrue(vm1.insightsUiState.value.canGoNext)
            assertEquals(90, vm1.insightsUiState.value.totalMiles)

            // Navigate next returns to current week
            vm1.navigateInsightsNextPeriod()
            val backToCurrWeek = withTimeout(5_000) {
                vm1.insightsUiState.first { it.periodOffset == 0 && it.totalMiles == 200 }
            }
            assertFalse(backToCurrWeek.canGoNext)

            // Reset jumps directly from past week to current week
            vm1.navigateInsightsPreviousPeriod()
            withTimeout(5_000) { vm1.insightsUiState.first { it.periodOffset == -1 } }
            vm1.resetInsightsPeriod()
            val resetWeek = withTimeout(5_000) {
                vm1.insightsUiState.first { it.periodOffset == 0 && !it.canGoNext }
            }
            assertEquals(200, resetWeek.totalMiles)

            // Switching granularity resets periodOffset to 0; YTD navigates into previous year
            vm1.navigateInsightsPreviousPeriod()
            withTimeout(5_000) { vm1.insightsUiState.first { it.periodOffset == -1 } }
            vm1.setInsightsGranularity(InsightsTimeGranularity.MONTHLY)
            val monthlyCurr = withTimeout(5_000) {
                vm1.insightsUiState.first { it.granularity == InsightsTimeGranularity.MONTHLY && it.periodOffset == 0 }
            }
            assertFalse(monthlyCurr.canGoNext)
            assertTrue(monthlyCurr.canGoPrevious)

            vm1.navigateInsightsPreviousPeriod()
            val monthlyPrev = withTimeout(5_000) {
                vm1.insightsUiState.first { it.granularity == InsightsTimeGranularity.MONTHLY && it.periodOffset == -1 }
            }
            assertTrue(monthlyPrev.canGoNext)

            vm1.setInsightsGranularity(InsightsTimeGranularity.YTD)
            val ytdCurr = withTimeout(5_000) {
                vm1.insightsUiState.first { it.granularity == InsightsTimeGranularity.YTD && it.periodOffset == 0 }
            }
            assertFalse(ytdCurr.canGoNext)
            assertEquals(today.year.toString(), ytdCurr.observationWindowText)

            vm1.navigateInsightsPreviousPeriod()
            val ytdPrev = withTimeout(5_000) {
                vm1.insightsUiState.first {
                    it.granularity == InsightsTimeGranularity.YTD && it.periodOffset == -1 && it.totalMiles == expectedPrevYearMiles
                }
            }
            assertTrue(ytdPrev.canGoNext)
            assertEquals((today.year - 1).toString(), ytdPrev.observationWindowText)

            vm1.resetInsightsPeriod()
            withTimeout(5_000) {
                vm1.insightsUiState.first { it.granularity == InsightsTimeGranularity.YTD && it.periodOffset == 0 && !it.canGoNext }
            }

            vm1.navigateInsightsPreviousPeriod()
            withTimeout(5_000) { vm1.insightsUiState.first { it.periodOffset == -1 } }
            vm1.setInsightsGranularity(InsightsTimeGranularity.THREE_MONTHS)
            val threeMonthsCurr = withTimeout(5_000) {
                vm1.insightsUiState.first {
                    it.granularity == InsightsTimeGranularity.THREE_MONTHS && it.periodOffset == 0
                }
            }
            assertFalse(threeMonthsCurr.canGoNext)
            assertTrue(threeMonthsCurr.canGoPrevious)
            assertEquals(13, threeMonthsCurr.activityBars.size)

            vm1.navigateInsightsPreviousPeriod()
            val threeMonthsPrev = withTimeout(5_000) {
                vm1.insightsUiState.first {
                    it.granularity == InsightsTimeGranularity.THREE_MONTHS && it.periodOffset == -1
                }
            }
            assertTrue(threeMonthsPrev.canGoNext)

            vm1.resetInsightsPeriod()
            withTimeout(5_000) {
                vm1.insightsUiState.first {
                    it.granularity == InsightsTimeGranularity.THREE_MONTHS && it.periodOffset == 0 && !it.canGoNext
                }
            }
        } finally {
            collector1.cancel()
        }

        // Fresh HomeViewModel does not persist Observation Window across cold restart
        val vm2 = registerInStore("home_obs_window_odo_2", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = odometerLogDao,
                chargingSessionDao = NoOpChargingSessionDao(),
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_obs_odo_images_2"
            )
        }
        val collector2 = launch(start = CoroutineStart.UNDISPATCHED) { vm2.insightsUiState.collect {} }
        try {
            val fresh = withTimeout(5_000) {
                vm2.insightsUiState.first { it.hasOdometerData && it.totalMiles == 200 }
            }
            assertEquals(InsightsTimeGranularity.WEEKLY, fresh.granularity)
            assertEquals(0, fresh.periodOffset)
            assertFalse(fresh.canGoNext)
        } finally {
            collector2.cancel()
        }
    }

    @Test
    fun homeViewModelObservationWindowTransitionsDriveChargingOnlyInsightsState() = kotlinx.coroutines.runBlocking {
        val prefs = createPrefs("home_obs_window_charging")
        val carDao = MutableCarDao()
        carDao.carsFlow.value = listOf(
            CarEntity(id = "ev-1", make = "Tesla", model = "Model 3", year = 2024, odometer = 10_000, isEv = true)
        )

        val today = LocalDate.now()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val prevWeekDay = weekStart.minusDays(4)
        val prevYearDay = today.withDayOfYear(1).minusMonths(6)
        val expectedPrevYearKwh = 12.0 +
            (if (prevWeekDay.year == today.year - 1) 18.5 else 0.0) +
            (if (weekStart.year == today.year - 1) 24.0 else 0.0)
        val zoneId = ZoneId.systemDefault()
        fun ms(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zoneId).toInstant().toEpochMilli()

        val chargingSessionDao = MutableChargingSessionDao()
        chargingSessionDao.sessionsFlow.value = listOf(
            ChargingSessionEntity(
                id = "cs-prev-year",
                carId = "ev-1",
                startDateMs = ms(prevYearDay, 12),
                endDateMs = ms(prevYearDay, 14),
                kwh = 12.0,
                venue = "HOME",
                fingerprint = "fp-prev-year"
            ),
            ChargingSessionEntity(
                id = "cs-prev-week",
                carId = "ev-1",
                startDateMs = ms(prevWeekDay, 12),
                endDateMs = ms(prevWeekDay, 14),
                kwh = 18.5,
                venue = "HOME",
                fingerprint = "fp-prev-week"
            ),
            ChargingSessionEntity(
                id = "cs-curr-week",
                carId = "ev-1",
                startDateMs = ms(weekStart, 12),
                endDateMs = ms(weekStart, 14),
                kwh = 24.0,
                venue = "HOME",
                fingerprint = "fp-curr-week"
            )
        )

        val vm = registerInStore("home_obs_window_charging", HomeViewModel::class.java) {
            createHomeViewModel(
                prefs = prefs,
                carDao = carDao,
                recordDao = MutableRecordDao(),
                odometerLogDao = NoOpOdometerLogDao(),
                chargingSessionDao = chargingSessionDao,
                uriContentReader = NoOpUriContentReader(),
                imagesFolderName = "home_obs_charging_images"
            )
        }

        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.insightsUiState.collect {} }
        try {
            vm.setTab(GarageNavigationTab.INSIGHTS)
            val initial = withTimeout(5_000) {
                vm.insightsUiState.first { it.electricityCost.hasAnyData && it.electricityCost.homeTotalKwh > 20.0 }
            }
            assertFalse(initial.hasOdometerData)
            assertTrue(initial.observationWindowText.contains("No odometer readings"))
            assertEquals(24.0, initial.electricityCost.homeTotalKwh, 0.01)
            assertTrue(initial.canGoPrevious)
            assertFalse(initial.canGoNext)
            val currWeekLabel = InsightsCalculationEngine.formatObservationWindowText(InsightsTimeGranularity.WEEKLY, 0, today)
            assertEquals(currWeekLabel, InsightsCalculationEngine.resolveObservationWindowLabel(initial))

            // Navigate to previous week in charging-only mode
            vm.navigateInsightsPreviousPeriod()
            val prevWeek = withTimeout(5_000) {
                vm.insightsUiState.first { it.periodOffset == -1 && kotlin.math.abs(it.electricityCost.homeTotalKwh - 18.5) < 0.01 }
            }
            assertTrue(prevWeek.canGoNext)
            val prevWeekLabel = InsightsCalculationEngine.formatObservationWindowText(InsightsTimeGranularity.WEEKLY, -1, today)
            assertEquals(prevWeekLabel, InsightsCalculationEngine.resolveObservationWindowLabel(prevWeek))
            val prevHeader = InsightsScopeHeaderResolver.resolve(
                currentTab = vm.currentTab.value,
                cars = vm.cars.value,
                hasOdometerData = prevWeek.hasOdometerData,
                hasChargingData = prevWeek.electricityCost.hasAnyData,
                selectedCarId = prevWeek.selectedCarId,
                canGoNext = prevWeek.canGoNext
            )
            assertTrue(prevHeader.showObservationWindowRow)
            assertTrue(prevHeader.showResetAffordance)

            // Preserved across tab switches
            vm.setTab(GarageNavigationTab.GARAGE)
            vm.setTab(GarageNavigationTab.INSIGHTS)
            assertEquals(-1, vm.insightsUiState.value.periodOffset)
            assertTrue(vm.insightsUiState.value.canGoNext)

            // Next returns to current week
            vm.navigateInsightsNextPeriod()
            val nextCurr = withTimeout(5_000) {
                vm.insightsUiState.first { it.periodOffset == 0 && kotlin.math.abs(it.electricityCost.homeTotalKwh - 24.0) < 0.01 }
            }
            assertFalse(nextCurr.canGoNext)

            // Granularity switch resets offset, YTD navigates to previous year and resets cleanly
            vm.navigateInsightsPreviousPeriod()
            withTimeout(5_000) { vm.insightsUiState.first { it.periodOffset == -1 } }
            vm.setInsightsGranularity(InsightsTimeGranularity.MONTHLY)
            val monthlyCurr = withTimeout(5_000) {
                vm.insightsUiState.first { it.granularity == InsightsTimeGranularity.MONTHLY && it.periodOffset == 0 }
            }
            assertFalse(monthlyCurr.canGoNext)
            assertEquals(
                InsightsCalculationEngine.formatObservationWindowText(InsightsTimeGranularity.MONTHLY, 0, today),
                InsightsCalculationEngine.resolveObservationWindowLabel(monthlyCurr)
            )

            vm.setInsightsGranularity(InsightsTimeGranularity.YTD)
            withTimeout(5_000) {
                vm.insightsUiState.first { it.granularity == InsightsTimeGranularity.YTD && it.periodOffset == 0 }
            }
            vm.navigateInsightsPreviousPeriod()
            val prevYear = withTimeout(5_000) {
                vm.insightsUiState.first {
                    it.granularity == InsightsTimeGranularity.YTD &&
                        it.periodOffset == -1 &&
                        kotlin.math.abs(it.electricityCost.homeTotalKwh - expectedPrevYearKwh) < 0.01
                }
            }
            assertTrue(prevYear.canGoNext)
            assertEquals((today.year - 1).toString(), InsightsCalculationEngine.resolveObservationWindowLabel(prevYear))

            vm.resetInsightsPeriod()
            val resetYtd = withTimeout(5_000) {
                vm.insightsUiState.first { it.granularity == InsightsTimeGranularity.YTD && it.periodOffset == 0 && !it.canGoNext }
            }
            assertEquals(today.year.toString(), InsightsCalculationEngine.resolveObservationWindowLabel(resetYtd))
        } finally {
            collector.cancel()
        }
    }

    private fun createHomeViewModel(
        prefs: PreferencesManager,
        carDao: CarDao,
        recordDao: MaintenanceRecordDao,
        odometerLogDao: OdometerLogDao,
        chargingSessionDao: ChargingSessionDao,
        uriContentReader: UriContentReader,
        imagesFolderName: String,
        comparisonVehicleCatalog: ComparisonVehicleCatalog = createTestComparisonCatalog(),
        gasPriceSnapshotDao: GasPriceSnapshotDao = GasPriceSyncServiceTest.FakeGasPriceSnapshotDao(),
        gasPriceSyncService: GasPriceSyncService = GasPriceSyncService(
            preferencesManager = prefs,
            gasPriceSnapshotDao = gasPriceSnapshotDao,
            httpClient = TelemetryTestFixtures.createMockClient { _, _ -> 500 to "{}" }
        ),
        syncSchedulerController: SyncSchedulerController = RecordingGasScheduler(),
        localReceiptAttachmentRepository: LocalReceiptAttachmentRepository = LocalReceiptAttachmentRepository(
            receiptsDir = tempFolder.newFolder("${imagesFolderName}_receipts"),
            uriContentReader = uriContentReader
        ),
        comparisonBenchmarkDao: com.example.car_logger.data.local.dao.ComparisonBenchmarkDao = StubComparisonBenchmarkDao()
    ): HomeViewModel = HomeViewModel(
        carDao = carDao,
        recordDao = recordDao,
        tireDao = NoOpTireDao(),
        odometerLogDao = odometerLogDao,
        utilityBillDao = NoOpUtilityBillDao(),
        chargingSessionDao = chargingSessionDao,
        gasPriceSnapshotDao = gasPriceSnapshotDao,
        fuelFillUpDao = NoOpFuelFillUpDao(),
        comparisonBenchmarkDao = comparisonBenchmarkDao,
        preferencesManager = prefs,
        odometerSyncService = OdometerSyncService(prefs, carDao, odometerLogDao, chargingSessionDao),
        vehicleImageRepository = VehicleImageRepository(
            imagesDir = tempFolder.newFolder(imagesFolderName),
            uriContentReader = uriContentReader,
            carDao = carDao
        ),
        localReceiptAttachmentRepository = localReceiptAttachmentRepository,
        geminiAiService = GeminiAiService(prefs),
        uriContentReader = uriContentReader,
        comparisonVehicleCatalog = comparisonVehicleCatalog,
        gasPriceSyncService = gasPriceSyncService,
        syncSchedulerController = syncSchedulerController
    )

    private class RecordingGasScheduler : SyncSchedulerController {
        var scheduleGasSyncCalls = 0
        override fun scheduleDailyOdometerPoll() = Unit
        override fun cancelDailyOdometerPoll() = Unit
        override fun scheduleChargerSync(targetHour: Int, targetMinute: Int) = Unit
        override fun cancelChargerSync() = Unit
        override fun scheduleWorkChargingSync(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) = Unit
        override fun cancelWorkChargingSync() = Unit
        override fun scheduleDailyGasPriceSync() {
            scheduleGasSyncCalls += 1
        }
        override fun cancelDailyGasPriceSync() = Unit
    }

    private fun createPrefs(name: String): PreferencesManager {
        val prefsFile = File(tempFolder.newFolder("prefs_$name"), "test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = testScope) { prefsFile }
        return PreferencesManager(dataStore)
    }

    private fun createTestComparisonCatalog(): ComparisonVehicleCatalog {
        val mockClient = TelemetryTestFixtures.createMockClient { _, _ -> 500 to "{}" }
        return ComparisonVehicleCatalog(
            bundledEntriesLoader = { java.io.ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = mockClient)
        )
    }

    private class MutableCarDao : StubCarDao() {
        val carsFlow = MutableStateFlow<List<CarEntity>>(emptyList())
        override fun getAllCars(): Flow<List<CarEntity>> = carsFlow
        override suspend fun getAllCarsList(): List<CarEntity> = carsFlow.value
        override suspend fun getCarById(carId: String): CarEntity? = carsFlow.value.firstOrNull { it.id == carId }
        override fun observeCarById(carId: String): Flow<CarEntity?> = carsFlow.map { list -> list.firstOrNull { it.id == carId } }
        override suspend fun updateComparisonVehicle(
            carId: String,
            name: String?,
            mpg: Float?,
            year: Int?,
            source: String?,
            powertrain: String?,
            winterLossPct: Float?
        ) {
            carsFlow.value = carsFlow.value.map { car ->
                if (car.id == carId) {
                    car.copy(
                        comparisonVehicleName = name,
                        comparisonVehicleMpg = mpg,
                        comparisonVehicleYear = year,
                        comparisonVehicleSource = source,
                        comparisonVehiclePowertrain = powertrain,
                        comparisonVehicleWinterLossPct = winterLossPct
                    )
                } else {
                    car
                }
            }
        }
        override suspend fun updateComparisonWinterSettings(
            carId: String,
            powertrain: String?,
            winterLossPct: Float?
        ) {
            carsFlow.value = carsFlow.value.map { car ->
                if (car.id == carId) {
                    car.copy(
                        comparisonVehiclePowertrain = powertrain,
                        comparisonVehicleWinterLossPct = winterLossPct
                    )
                } else {
                    car
                }
            }
        }
        override suspend fun deleteAllCars() {
            carsFlow.value = emptyList()
        }
        override suspend fun getCarCount(): Int = carsFlow.value.size
    }

    private class MutableRecordDao : MaintenanceRecordDao {
        val recordsFlow = MutableStateFlow<List<MaintenanceRecordEntity>>(emptyList())
        val deletedIds = mutableListOf<String>()
        override fun getAllRecords(): Flow<List<MaintenanceRecordEntity>> = recordsFlow
        override suspend fun getAllRecordsList(): List<MaintenanceRecordEntity> = recordsFlow.value
        override fun getRecordsForCar(carId: String): Flow<List<MaintenanceRecordEntity>> = recordsFlow
        override suspend fun getRecordsListForCar(carId: String): List<MaintenanceRecordEntity> = recordsFlow.value
        override suspend fun getRecordByDriveFileId(driveFileId: String): MaintenanceRecordEntity? = recordsFlow.value.firstOrNull { it.driveFileId == driveFileId }
        override suspend fun getRecordById(id: String): MaintenanceRecordEntity? = recordsFlow.value.firstOrNull { it.id == id }
        override suspend fun insertRecord(record: MaintenanceRecordEntity) {
            recordsFlow.value = recordsFlow.value.filterNot { it.id == record.id } + record
        }
        override suspend fun insertRecords(records: List<MaintenanceRecordEntity>) = Unit
        override suspend fun updateRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecordById(id: String) {
            deletedIds.add(id)
            recordsFlow.value = recordsFlow.value.filterNot { it.id == id }
        }
        override suspend fun deleteRecordsForCar(carId: String) = Unit
        override suspend fun deleteAllRecords() {
            recordsFlow.value = emptyList()
        }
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

    private class NoOpGloveboxDao : GloveboxDao {
        override fun getGloveboxForCar(carId: String): Flow<GloveboxEntity?> = flowOf(null)
        override suspend fun getGloveboxDirect(carId: String): GloveboxEntity? = null
        override suspend fun getAllGloveboxesList(): List<GloveboxEntity> = emptyList()
        override suspend fun upsertGlovebox(glovebox: GloveboxEntity) = Unit
        override suspend fun upsertGloveboxes(gloveboxes: List<GloveboxEntity>) = Unit
        override suspend fun deleteAllGloveboxes() = Unit
    }

    private class NoOpOdometerLogDao : OdometerLogDao {
        override fun getAllLogs(): Flow<List<OdometerLogEntity>> = flowOf(emptyList())
        override suspend fun getAllLogsList(): List<OdometerLogEntity> = emptyList()
        override fun getLogsForCar(carId: String): Flow<List<OdometerLogEntity>> = flowOf(emptyList())
        override suspend fun getLogsForCarList(carId: String): List<OdometerLogEntity> = emptyList()
        override suspend fun getLatestLogForCar(carId: String): OdometerLogEntity? = null
        override suspend fun deleteNonTelemetryLogs() = Unit
        override suspend fun getLogCount(): Int = 0
        override suspend fun insertLog(log: OdometerLogEntity) = Unit
        override suspend fun insertLogs(logs: List<OdometerLogEntity>) = Unit
        override suspend fun deleteLogById(id: String) = Unit
        override suspend fun deleteLogsForCar(carId: String) = Unit
        override suspend fun deleteAllLogs() = Unit
    }

    private class MutableOdometerLogDao : OdometerLogDao {
        val logsFlow = MutableStateFlow<List<OdometerLogEntity>>(emptyList())
        override fun getAllLogs(): Flow<List<OdometerLogEntity>> = logsFlow
        override suspend fun getAllLogsList(): List<OdometerLogEntity> = logsFlow.value
        override fun getLogsForCar(carId: String): Flow<List<OdometerLogEntity>> = logsFlow.map { list -> list.filter { it.carId == carId } }
        override suspend fun getLogsForCarList(carId: String): List<OdometerLogEntity> = logsFlow.value.filter { it.carId == carId }
        override suspend fun getLatestLogForCar(carId: String): OdometerLogEntity? = logsFlow.value.lastOrNull { it.carId == carId }
        override suspend fun deleteNonTelemetryLogs() = Unit
        override suspend fun getLogCount(): Int = logsFlow.value.size
        override suspend fun insertLog(log: OdometerLogEntity) {
            logsFlow.value = logsFlow.value + log
        }
        override suspend fun insertLogs(logs: List<OdometerLogEntity>) {
            logsFlow.value = logsFlow.value + logs
        }
        override suspend fun deleteLogById(id: String) {
            logsFlow.value = logsFlow.value.filterNot { it.id == id }
        }
        override suspend fun deleteLogsForCar(carId: String) {
            logsFlow.value = logsFlow.value.filterNot { it.carId == carId }
        }
        override suspend fun deleteAllLogs() {
            logsFlow.value = emptyList()
        }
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

    private class MutableChargingSessionDao : ChargingSessionDao {
        val sessionsFlow = MutableStateFlow<List<ChargingSessionEntity>>(emptyList())
        override fun getAllSessions(): Flow<List<ChargingSessionEntity>> = sessionsFlow
        override suspend fun getAllSessionsList(): List<ChargingSessionEntity> = sessionsFlow.value
        override suspend fun getAllFingerprints(): List<String> = sessionsFlow.value.map { it.fingerprint }
        override suspend fun insertSessions(sessions: List<ChargingSessionEntity>) {
            sessionsFlow.value = sessionsFlow.value + sessions
        }
        override suspend fun insertSession(session: ChargingSessionEntity) {
            sessionsFlow.value = sessionsFlow.value + session
        }
        override suspend fun replaceSessions(sessions: List<ChargingSessionEntity>) {
            sessionsFlow.value = sessions
        }
        override suspend fun deleteSessionById(id: String) {
            sessionsFlow.value = sessionsFlow.value.filterNot { it.id == id }
        }
        override suspend fun deleteSessionsByIds(ids: List<String>) {
            sessionsFlow.value = sessionsFlow.value.filterNot { it.id in ids }
        }
        override suspend fun deleteSessionsByBatchId(batchId: String) {
            sessionsFlow.value = sessionsFlow.value.filterNot { it.uploadBatchId == batchId }
        }
        override suspend fun deleteAllSessions() {
            sessionsFlow.value = emptyList()
        }
    }

    private class NoOpUriContentReader : UriContentReader {
        override fun resolveFileName(uri: Uri): String? = null
        override fun resolveMimeType(uri: Uri, fileName: String): String = "application/octet-stream"
        override fun readBytes(uri: Uri): ByteArray? = null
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
