package com.example.car_logger

import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.example.car_logger.data.activity.ActivityCategory
import com.example.car_logger.data.activity.CarActivityItem
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.UriContentReader
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.dao.FuelFillUpDao
import com.example.car_logger.data.local.dao.GloveboxDao
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.dao.TireDao
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GloveboxEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.data.vehicle.VehicleImageRepository
import com.example.car_logger.services.ChargingSessionActionService
import com.example.car_logger.services.DriveReceiptSyncUseCase
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.FuelEconomyApiClient
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.telemetry.TelemetryTestFixtures
import com.example.car_logger.ui.screens.home.HomeViewModel
import com.example.car_logger.ui.screens.vehicledetails.VehicleDetailsEvent
import com.example.car_logger.ui.screens.vehicledetails.VehicleDetailsViewModel
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var viewModelStore: ViewModelStore
    private val trackedViewModels = mutableListOf<ViewModel>()

    private val zone = ZoneId.systemDefault()
    private fun ms(dateIso: String): Long = LocalDate.parse(dateIso).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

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

    private fun createPrefs(name: String): PreferencesManager {
        val prefsFile = File(tempFolder.newFolder("act_prefs_$name"), "test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = testScope) { prefsFile }
        return PreferencesManager(dataStore)
    }

    @Test
    fun `homeViewModel activityFeed filters across categories and executes charging tire and odometer actions`() = runTest {
        val carDao = MutableCarDao()
        val recordDao = MutableRecordDao()
        val tireDao = MutableTireDao()
        val odometerLogDao = MutableOdometerLogDao()
        val chargingDao = MutableChargingSessionDao()
        val fuelDao = MutableFuelFillUpDao()
        val utilityDao = MutableUtilityBillDao()
        val prefs = createPrefs("home_activity")
        val reader = NoOpUriContentReader()
        val snapshotDao = GasPriceSyncServiceTest.FakeGasPriceSnapshotDao()

        carDao.carsFlow.value = listOf(
            CarEntity(id = "ev1", make = "Tesla", model = "Model 3", year = 2023, isEv = true, odometer = 25000),
            CarEntity(id = "ev2", make = "Rivian", model = "R1S", year = 2025, isEv = true, odometer = 8000),
            CarEntity(id = "gas1", make = "Honda", model = "Civic", year = 2020, isEv = false, odometer = 58000)
        )
        recordDao.recordsFlow.value = listOf(
            MaintenanceRecordEntity(id = "r1", carId = "gas1", title = "Oil Change", date = "2026-09-01", odometer = 57000)
        )
        fuelDao.fillUpsFlow.value = listOf(
            FuelFillUpEntity(id = "f1", carId = "gas1", date = "2026-09-05", timestampMs = ms("2026-09-05"), gallons = 10.0, totalCost = 35.0, pricePerGallon = 3.5)
        )
        chargingDao.sessionsFlow.value = listOf(
            ChargingSessionEntity(id = "c1", carId = null, startDateMs = ms("2026-09-10"), endDateMs = ms("2026-09-10"), kwh = 30.0, venue = ElectricityImportParser.VENUE_HOME, fingerprint = "fp_c1")
        )
        val tireEntity = TireEntity(id = "t1", carId = "ev1", manufacturer = "Michelin", model = "Pilot Sport", dateInstalled = "2026-08-01", odometerInstalled = 22000, estimatedTreadLifeMiles = 45000)
        tireDao.tiresFlow.value = listOf(tireEntity)
        odometerLogDao.logsFlow.value = listOf(
            OdometerLogEntity(id = "o1", carId = "ev1", odometer = 25000, timestamp = ms("2026-09-12"), source = "TESLA")
        )

        val mockClient = TelemetryTestFixtures.createMockClient { _, _ -> 500 to "{}" }
        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { java.io.ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = mockClient)
        )
        val vm = registerInStore("home_act", HomeViewModel::class.java) {
            HomeViewModel(
                carDao = carDao,
                recordDao = recordDao,
                tireDao = tireDao,
                odometerLogDao = odometerLogDao,
                utilityBillDao = utilityDao,
                chargingSessionDao = chargingDao,
                gasPriceSnapshotDao = snapshotDao,
                fuelFillUpDao = fuelDao,
                comparisonBenchmarkDao = StubComparisonBenchmarkDao(),
                preferencesManager = prefs,
                odometerSyncService = OdometerSyncService(prefs, carDao, odometerLogDao, chargingDao),
                vehicleImageRepository = VehicleImageRepository(tempFolder.newFolder("h_img"), reader, carDao),
                localReceiptAttachmentRepository = LocalReceiptAttachmentRepository(tempFolder.newFolder("h_rec"), reader),
                geminiAiService = GeminiAiService(prefs),
                uriContentReader = reader,
                comparisonVehicleCatalog = catalog,
                gasPriceSyncService = GasPriceSyncService(prefs, snapshotDao, mockClient),
                syncSchedulerController = NoOpSyncScheduler()
            )
        }

        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(dispatcher) { vm.cars.collect {} }
        backgroundScope.launch(dispatcher) { vm.activityFeed.collect {} }

        suspend fun awaitFeed(
            predicate: (com.example.car_logger.data.activity.ActivityFeedResult) -> Boolean
        ) = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) { vm.activityFeed.first(predicate) }
        }

        val full = awaitFeed { it.allItems.size == 5 }
        assertEquals(listOf("odo_o1", "charging_c1", "fuel_f1", "service_r1", "tire_t1"), full.filteredItems.map { it.key })

        vm.setActivityCategory(ActivityCategory.TIRES)
        assertEquals(listOf("tire_t1"), awaitFeed { it.effectiveCategory == ActivityCategory.TIRES }.filteredItems.map { it.key })

        vm.setActivityVehicleFilter("gas1")
        val gasFiltered = awaitFeed { it.effectiveSelectedCarId == "gas1" }
        assertFalse(gasFiltered.allItems.any { it.key == "charging_c1" })
        assertEquals(ActivityCategory.ALL, gasFiltered.effectiveCategory)

        vm.setActivityVehicleFilter(null)
        vm.setActivityCategory(ActivityCategory.ALL)
        vm.setActivitySearchQuery("Oil")
        assertEquals(listOf("service_r1"), awaitFeed { it.filteredItems.size == 1 && it.filteredItems.first().key == "service_r1" }.filteredItems.map { it.key })
        vm.clearActivityFilters()
        assertEquals(5, awaitFeed { it.filteredItems.size == 5 }.filteredItems.size)

        suspend fun awaitAndConsumeToast(expected: String) {
            val toast = withContext(Dispatchers.Default.limitedParallelism(1)) {
                withTimeout(5_000) { vm.pendingToasts.first { it.isNotEmpty() }.first() }
            }
            assertEquals(expected, toast.message)
            vm.consumeToast(toast.id)
        }

        vm.reassignChargingSessionCar("c1", "ev2")
        awaitAndConsumeToast("Assigned session to R1S")
        assertEquals("ev2", chargingDao.sessionsFlow.value.first().carId)

        vm.deleteTire(tireEntity.toModel())
        awaitAndConsumeToast("Deleted tire set")
        assertTrue(tireDao.tiresFlow.value.isEmpty())

        vm.deleteOdometerLog("o1")
        awaitAndConsumeToast("Deleted odometer reading")
        assertTrue(odometerLogDao.logsFlow.value.isEmpty())
    }

    @Test
    fun `vehicleDetailsViewModel scopes activityFeed to car and executes charging tire and odometer actions`() = runTest {
        val carDao = MutableCarDao()
        val recordDao = MutableRecordDao()
        val tireDao = MutableTireDao()
        val odometerLogDao = MutableOdometerLogDao()
        val chargingDao = MutableChargingSessionDao()
        val fuelDao = MutableFuelFillUpDao()
        val utilityDao = MutableUtilityBillDao()
        val prefs = createPrefs("details_activity")
        val reader = NoOpUriContentReader()
        val googleDriveService = GoogleDriveService(initialUser = null)
        val geminiAiService = GeminiAiService(prefs)

        val ev1 = Car(id = "ev1", make = "Tesla", model = "Model 3", year = 2023, isEv = true)
        carDao.carsFlow.value = listOf(
            CarEntity(id = "ev1", make = "Tesla", model = "Model 3", year = 2023, isEv = true),
            CarEntity(id = "ev2", make = "Rivian", model = "R1S", year = 2025, isEv = true),
            CarEntity(id = "gas1", make = "Honda", model = "Civic", year = 2020, isEv = false)
        )
        chargingDao.sessionsFlow.value = listOf(
            ChargingSessionEntity(id = "c_shared", carId = null, startDateMs = ms("2026-10-01"), endDateMs = ms("2026-10-01"), kwh = 20.0, venue = ElectricityImportParser.VENUE_HOME, fingerprint = "fp_s"),
            ChargingSessionEntity(id = "c_ev2", carId = "ev2", startDateMs = ms("2026-10-02"), endDateMs = ms("2026-10-02"), kwh = 40.0, venue = ElectricityImportParser.VENUE_PUBLIC, directCost = 16.0, fingerprint = "fp_2")
        )
        val ev1Tire = TireEntity(id = "t_ev1", carId = "ev1", manufacturer = "Michelin", model = "AS4", dateInstalled = "2026-07-01", odometerInstalled = 15000, estimatedTreadLifeMiles = 45000)
        tireDao.tiresFlow.value = listOf(ev1Tire)
        odometerLogDao.logsFlow.value = listOf(
            OdometerLogEntity(id = "o_ev1", carId = "ev1", odometer = 20000, timestamp = ms("2026-10-03"), source = "MANUAL"),
            OdometerLogEntity(id = "o_gas1", carId = "gas1", odometer = 50000, timestamp = ms("2026-10-03"), source = "MANUAL")
        )

        val vm = registerInStore("det_act", VehicleDetailsViewModel::class.java) {
            VehicleDetailsViewModel(
                carId = "ev1",
                initialCar = ev1,
                carDao = carDao,
                recordDao = recordDao,
                tireDao = tireDao,
                gloveboxDao = NoOpGloveboxDao(),
                odometerLogDao = odometerLogDao,
                utilityBillDao = utilityDao,
                chargingSessionDao = chargingDao,
                gasPriceSnapshotDao = GasPriceSyncServiceTest.FakeGasPriceSnapshotDao(),
                fuelFillUpDao = fuelDao,
                preferencesManager = prefs,
                googleDriveService = googleDriveService,
                odometerSyncService = OdometerSyncService(prefs, carDao, odometerLogDao, chargingDao),
                vehicleImageRepository = VehicleImageRepository(tempFolder.newFolder("d_img"), reader, carDao),
                localReceiptAttachmentRepository = LocalReceiptAttachmentRepository(tempFolder.newFolder("d_rec"), reader),
                geminiAiService = geminiAiService,
                driveReceiptSyncUseCase = DriveReceiptSyncUseCase(googleDriveService, prefs, geminiAiService, recordDao, carDao, odometerLogDao)
            )
        }

        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(dispatcher) { vm.activityFeed.collect {} }

        val scoped = withTimeout(5_000) { vm.activityFeed.first { it.allItems.size == 3 } }
        assertEquals(listOf("odo_o_ev1", "charging_c_shared", "tire_t_ev1"), scoped.allItems.map { it.key })

        suspend fun awaitToast(expected: String) {
            val ev = withContext(Dispatchers.Default.limitedParallelism(1)) {
                withTimeout(5_000) { vm.events.first() }
            }
            assertEquals(VehicleDetailsEvent.ShowToast(expected), ev)
        }

        vm.reassignChargingSessionVenue("c_shared", ChargingVenue.PUBLIC)
        awaitToast("Moved session to Public")
        assertEquals(ElectricityImportParser.VENUE_PUBLIC, chargingDao.sessionsFlow.value.first { it.id == "c_shared" }.venue)

        vm.updateChargingSessionDirectCost("c_shared", 12.50)
        awaitToast("Updated session cost to $12.50")
        assertEquals(12.50, chargingDao.sessionsFlow.value.first { it.id == "c_shared" }.directCost!!, 0.001)

        val actionService = ChargingSessionActionService(chargingDao)
        assertEquals(null, actionService.updateDirectCost("c_shared", Double.NaN))
        assertEquals(null, actionService.updateDirectCost("c_shared", Double.POSITIVE_INFINITY))
        assertEquals(null, actionService.updateDirectCost("c_shared", Double.NEGATIVE_INFINITY))
        assertEquals(12.50, chargingDao.sessionsFlow.value.first { it.id == "c_shared" }.directCost!!, 0.001)

        vm.reassignChargingSessionCar("c_shared", "ev1")
        awaitToast("Assigned session to Model 3")
        assertEquals("ev1", chargingDao.sessionsFlow.value.first { it.id == "c_shared" }.carId)
        assertTrue(vm.activityFeed.first().allItems.filterIsInstance<CarActivityItem.Charging>().any { it.session.carId == "ev1" })

        vm.reassignChargingSessionVenue("c_shared", ChargingVenue.HOME)
        awaitToast("Moved session to Home")
        vm.reassignChargingSessionCar("c_shared", null)
        awaitToast("Assigned session to Shared Charger Usage")

        vm.deleteChargingSession("c_shared")
        awaitToast("Deleted charging session")

        vm.deleteTire(ev1Tire.toModel())
        awaitToast("Deleted tire set")

        vm.deleteOdometerLog("o_ev1")
        awaitToast("Deleted odometer reading")
        assertTrue(vm.activityFeed.first { it.allItems.isEmpty() }.allItems.isEmpty())
    }

    private class NoOpSyncScheduler : SyncSchedulerController {
        override fun scheduleDailyOdometerPoll() = Unit
        override fun cancelDailyOdometerPoll() = Unit
        override fun scheduleChargerSync(targetHour: Int, targetMinute: Int) = Unit
        override fun cancelChargerSync() = Unit
        override fun scheduleWorkChargingSync(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) = Unit
        override fun cancelWorkChargingSync() = Unit
        override fun scheduleDailyGasPriceSync() = Unit
        override fun cancelDailyGasPriceSync() = Unit
    }

    private class MutableCarDao : StubCarDao() {
        val carsFlow = MutableStateFlow<List<CarEntity>>(emptyList())
        override fun getAllCars(): Flow<List<CarEntity>> = carsFlow
        override suspend fun getAllCarsList(): List<CarEntity> = carsFlow.value
        override suspend fun getCarById(carId: String): CarEntity? = carsFlow.value.firstOrNull { it.id == carId }
        override fun observeCarById(carId: String): Flow<CarEntity?> = carsFlow.map { it.firstOrNull { c -> c.id == carId } }
        override suspend fun getCarCount(): Int = carsFlow.value.size
    }

    private class MutableRecordDao : MaintenanceRecordDao {
        val recordsFlow = MutableStateFlow<List<MaintenanceRecordEntity>>(emptyList())
        override fun getAllRecords(): Flow<List<MaintenanceRecordEntity>> = recordsFlow
        override suspend fun getAllRecordsList(): List<MaintenanceRecordEntity> = recordsFlow.value
        override fun getRecordsForCar(carId: String): Flow<List<MaintenanceRecordEntity>> = recordsFlow.map { it.filter { r -> r.carId == carId } }
        override suspend fun getRecordsListForCar(carId: String): List<MaintenanceRecordEntity> = recordsFlow.value.filter { it.carId == carId }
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
        override suspend fun deleteAllRecords() {
            recordsFlow.value = emptyList()
        }
    }

    private class MutableTireDao : TireDao {
        val tiresFlow = MutableStateFlow<List<TireEntity>>(emptyList())
        override fun getActiveTireForCar(carId: String): Flow<TireEntity?> = tiresFlow.map { it.firstOrNull { t -> t.carId == carId } }
        override fun getAllTiresForCar(carId: String): Flow<List<TireEntity>> = tiresFlow.map { it.filter { t -> t.carId == carId } }
        override fun getAllTires(): Flow<List<TireEntity>> = tiresFlow
        override suspend fun getAllTiresList(): List<TireEntity> = tiresFlow.value
        override suspend fun insertTire(tire: TireEntity) {
            tiresFlow.value = tiresFlow.value.filterNot { it.id == tire.id } + tire
        }
        override suspend fun insertTires(tires: List<TireEntity>) = Unit
        override suspend fun updateTire(tire: TireEntity) = Unit
        override suspend fun deleteTire(tire: TireEntity) {
            tiresFlow.value = tiresFlow.value.filterNot { it.id == tire.id }
        }
        override suspend fun deleteAllTires() {
            tiresFlow.value = emptyList()
        }
    }

    private class MutableOdometerLogDao : OdometerLogDao {
        val logsFlow = MutableStateFlow<List<OdometerLogEntity>>(emptyList())
        override fun getAllLogs(): Flow<List<OdometerLogEntity>> = logsFlow
        override suspend fun getAllLogsList(): List<OdometerLogEntity> = logsFlow.value
        override fun getLogsForCar(carId: String): Flow<List<OdometerLogEntity>> = logsFlow.map { it.filter { l -> l.carId == carId } }
        override suspend fun getLogsForCarList(carId: String): List<OdometerLogEntity> = logsFlow.value.filter { it.carId == carId }
        override suspend fun getLatestLogForCar(carId: String): OdometerLogEntity? = logsFlow.value.lastOrNull { it.carId == carId }
        override suspend fun deleteNonTelemetryLogs() = Unit
        override suspend fun getLogCount(): Int = logsFlow.value.size
        override suspend fun insertLog(log: OdometerLogEntity) {
            logsFlow.value = logsFlow.value.filterNot { it.id == log.id } + log
        }
        override suspend fun insertLogs(logs: List<OdometerLogEntity>) = Unit
        override suspend fun deleteLogById(id: String) {
            logsFlow.value = logsFlow.value.filterNot { it.id == id }
        }
        override suspend fun deleteLogsForCar(carId: String) = Unit
        override suspend fun deleteAllLogs() {
            logsFlow.value = emptyList()
        }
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
            sessionsFlow.value = sessionsFlow.value.filterNot { it.id == session.id } + session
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
        override suspend fun deleteSessionsByBatchId(batchId: String) = Unit
        override suspend fun deleteAllSessions() {
            sessionsFlow.value = emptyList()
        }
    }

    private class MutableFuelFillUpDao : FuelFillUpDao {
        val fillUpsFlow = MutableStateFlow<List<FuelFillUpEntity>>(emptyList())
        override fun getAllFillUps(): Flow<List<FuelFillUpEntity>> = fillUpsFlow
        override suspend fun getAllFillUpsList(): List<FuelFillUpEntity> = fillUpsFlow.value
        override fun getFillUpsForCar(carId: String): Flow<List<FuelFillUpEntity>> = fillUpsFlow.map { it.filter { f -> f.carId == carId } }
        override suspend fun getFillUpById(id: String): FuelFillUpEntity? = fillUpsFlow.value.firstOrNull { it.id == id }
        override suspend fun insertFillUp(fillUp: FuelFillUpEntity) {
            fillUpsFlow.value = fillUpsFlow.value.filterNot { it.id == fillUp.id } + fillUp
        }
        override suspend fun insertFillUps(fillUps: List<FuelFillUpEntity>) = Unit
        override suspend fun deleteFillUpById(id: String) {
            fillUpsFlow.value = fillUpsFlow.value.filterNot { it.id == id }
        }
        override suspend fun deleteAllFillUps() {
            fillUpsFlow.value = emptyList()
        }
    }

    private class MutableUtilityBillDao : UtilityBillDao {
        val billsFlow = MutableStateFlow<List<UtilityBillEntity>>(emptyList())
        override fun getAllBills(): Flow<List<UtilityBillEntity>> = billsFlow
        override suspend fun getAllBillsList(): List<UtilityBillEntity> = billsFlow.value
        override suspend fun findByPeriod(startDateMs: Long, endDateMs: Long): UtilityBillEntity? = null
        override suspend fun insertBill(bill: UtilityBillEntity) = Unit
        override suspend fun insertBills(bills: List<UtilityBillEntity>) = Unit
        override suspend fun deleteBillById(id: String) = Unit
        override suspend fun deleteAllBills() = Unit
    }

    private class NoOpGloveboxDao : GloveboxDao {
        override fun getGloveboxForCar(carId: String): Flow<GloveboxEntity?> = flowOf(null)
        override suspend fun getGloveboxDirect(carId: String): GloveboxEntity? = null
        override suspend fun getAllGloveboxesList(): List<GloveboxEntity> = emptyList()
        override suspend fun upsertGlovebox(glovebox: GloveboxEntity) = Unit
        override suspend fun upsertGloveboxes(gloveboxes: List<GloveboxEntity>) = Unit
        override suspend fun deleteAllGloveboxes() = Unit
    }

    private class NoOpUriContentReader : UriContentReader {
        override fun resolveFileName(uri: Uri): String? = null
        override fun resolveMimeType(uri: Uri, fileName: String): String = "application/octet-stream"
        override fun readBytes(uri: Uri): ByteArray? = null
    }
}
