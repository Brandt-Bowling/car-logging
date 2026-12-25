package com.example.car_logger

import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.net.testUri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.example.car_logger.data.backup.BackupSummary
import com.example.car_logger.data.backup.GarageBackupController
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.WakeProtectionPolicy
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.DriveAccount
import com.example.car_logger.services.DriveAuthorizationClient
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeocodedWorkLocation
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.NoOpDriveApiClient
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.PlatformDriveAuthResult
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.services.WallConnectorType
import com.example.car_logger.services.WorkLocationGeocodeResult
import com.example.car_logger.services.WorkLocationGeocoder
import com.example.car_logger.ui.screens.home.tabs.settings.PendingSettingsUiEvent
import com.example.car_logger.ui.screens.home.tabs.settings.SettingsDialogState
import com.example.car_logger.ui.screens.home.tabs.settings.SettingsUiEvent
import com.example.car_logger.ui.screens.home.tabs.settings.SettingsViewModel
import java.io.File
import java.time.ZoneId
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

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

    private fun createViewModel(
        scheduler: RecordingScheduler = RecordingScheduler(),
        cars: List<CarEntity> = listOf(
            CarEntity(id = "ev-tesla", make = "Tesla", model = "Model 3", year = 2024, isEv = true),
            CarEntity(id = "ev-gm", make = "Chevrolet", model = "Blazer EV", year = 2025, isEv = true)
        ),
        googleDriveService: GoogleDriveService = GoogleDriveService(initialUser = null),
        garageBackupController: GarageBackupController? = null,
        gasPriceSnapshotDao: GasPriceSnapshotDao? = null,
        workLocationGeocoder: WorkLocationGeocoder = FakeWorkLocationGeocoder { WorkLocationGeocodeResult.NotFound },
        httpHandler: ((okhttp3.Request) -> Pair<Int, String>)? = null
    ): Pair<SettingsViewModel, PreferencesManager> {
        val prefsFile = File(tempFolder.newFolder("settings_vm_${System.nanoTime()}"), "prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = testScope) { prefsFile }
        val prefs = PreferencesManager(dataStore)
        val carDao = InMemoryCarDao(cars)
        val odometerSyncService = OdometerSyncService(preferencesManager = prefs, carDao = carDao)
        val snapshotDao = gasPriceSnapshotDao ?: GasPriceSyncServiceTest.FakeGasPriceSnapshotDao()
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val (code, body) = httpHandler?.invoke(req) ?: (200 to "{}")
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("HTTP $code")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            )
            .build()
        val gasPriceSyncService = GasPriceSyncService(
            preferencesManager = prefs,
            gasPriceSnapshotDao = snapshotDao,
            httpClient = mockHttpClient,
            clock = { 1_795_176_000_000L },
            zoneId = ZoneId.of("America/New_York")
        )
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(
                carDao = carDao,
                preferencesManager = prefs,
                googleDriveService = googleDriveService,
                odometerSyncService = odometerSyncService,
                syncSchedulerController = scheduler,
                garageBackupController = garageBackupController,
                gasPriceSnapshotDao = snapshotDao,
                gasPriceSyncService = gasPriceSyncService,
                workLocationGeocoder = workLocationGeocoder
            ) as T
        }
        val vm = ViewModelProvider(viewModelStore, factory)[SettingsViewModel::class.java]
        trackedViewModels.add(vm)
        return vm to prefs
    }

    private fun CoroutineScope.collectAndConsumeEvents(
        vm: SettingsViewModel,
        sink: MutableList<SettingsUiEvent>
    ): Job = launch(start = CoroutineStart.UNDISPATCHED) {
        vm.pendingEvents.collect { queue ->
            val head = queue.firstOrNull() ?: return@collect
            sink.add(head.event)
            vm.consumeEvent(head.id)
        }
    }

    @Test
    fun `garage name and api keys dialog save updates uiState and clears dialog`() = runBlocking {
        val (vm, _) = createViewModel()
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        try {
            vm.openGarageNameDialog()
            withTimeout(5_000) {
                vm.uiState.first { it.dialog is SettingsDialogState.GarageName }
            }
            vm.saveGarageName("NorthSide Garage")

            val updated = withTimeout(5_000) {
                vm.uiState.first {
                    it.generalBackup.garageName == "NorthSide Garage" && it.dialog == SettingsDialogState.None
                }
            }
            assertEquals("NorthSide Garage", updated.generalBackup.garageName)

            vm.openGeminiKeyDialog()
            withTimeout(5_000) {
                vm.uiState.first { it.dialog is SettingsDialogState.GeminiKey }
            }
            vm.saveGeminiKey("ai-key-123")

            val withKey = withTimeout(5_000) {
                vm.uiState.first { it.generalBackup.geminiKey == "ai-key-123" && it.dialog == SettingsDialogState.None }
            }
            assertEquals("ai-key-123", withKey.generalBackup.geminiKey)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `sync policy cooldown and schedulers delegate cleanly without Context`() = runBlocking {
        val scheduler = RecordingScheduler()
        val (vm, _) = createViewModel(scheduler = scheduler)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        try {
            vm.setWakePolicy(WakeProtectionPolicy.MANUAL_ONLY)
            vm.setCooldownHours(72)
            withTimeout(5_000) {
                vm.uiState.first {
                    it.vehicleSync.wakePolicy == WakeProtectionPolicy.MANUAL_ONLY &&
                        it.vehicleSync.cooldownHours == 72
                }
            }

            vm.setDailyPollEnabled(false)
            withTimeout(5_000) {
                vm.uiState.first { !it.vehicleSync.dailyPollEnabled }
                while (!scheduler.events.contains("cancelDaily")) kotlinx.coroutines.delay(10)
            }
            vm.setDailyPollEnabled(true)
            withTimeout(5_000) {
                vm.uiState.first { it.vehicleSync.dailyPollEnabled }
                while (!scheduler.events.contains("scheduleDaily")) kotlinx.coroutines.delay(10)
            }
            assertEquals(listOf("cancelDaily", "scheduleDaily"), scheduler.events)

            vm.openChargerSyncTimePicker()
            withTimeout(5_000) { vm.uiState.first { it.dialog is SettingsDialogState.ChargerSyncTimePicker } }
            vm.saveChargerSyncTime(6, 45)
            val afterCharger = withTimeout(5_000) {
                val s = vm.uiState.first { it.homeCharging.chargerSyncHour == 6 && it.homeCharging.chargerSyncMinute == 45 }
                while (!scheduler.events.contains("scheduleCharger:6:45")) kotlinx.coroutines.delay(10)
                s
            }
            assertEquals(45, afterCharger.homeCharging.chargerSyncMinute)
            assertTrue(scheduler.events.contains("scheduleCharger:6:45"))

            vm.setChargerSyncEnabled(false)
            withTimeout(5_000) {
                vm.uiState.first { !it.homeCharging.chargerSyncEnabled }
                while (!scheduler.events.contains("cancelCharger")) kotlinx.coroutines.delay(10)
            }
            assertTrue(scheduler.events.contains("cancelCharger"))

            vm.toggleWorkChargingWeekdaysOnly()
            val afterWeekdays = withTimeout(5_000) { vm.uiState.first { !it.workCharging.workChargingWeekdaysOnly } }
            assertFalse(afterWeekdays.workCharging.workChargingWeekdaysOnly)

            vm.saveWorkChargingWindow(isStart = true, hour = 10, minute = 15)
            val afterWindow = withTimeout(5_000) {
                val s = vm.uiState.first { it.workCharging.workWindowStartHour == 10 && it.workCharging.workWindowStartMinute == 15 }
                while (scheduler.events.none { it.startsWith("scheduleWork:10:15:") }) kotlinx.coroutines.delay(10)
                s
            }
            assertEquals(15, afterWindow.workCharging.workWindowStartMinute)
            assertTrue(scheduler.events.any { it.startsWith("scheduleWork:10:15:") })
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `requestGoogleSignIn wallConnectorMapping and externalUrl emit events`() = runBlocking {
        val sender = newTestIntentSender()
        val authClient = object : DriveAuthorizationClient {
            override suspend fun authorize(accountEmail: String?) = PlatformDriveAuthResult.NeedsResolution(sender)
            override fun parseActivityResult(resultCode: Int, data: Intent?) = PlatformDriveAuthResult.Cancelled
        }
        val driveService = GoogleDriveService(
            authClient = authClient,
            apiClient = NoOpDriveApiClient,
            initialUser = null
        )
        val (vm, prefs) = createViewModel(googleDriveService = driveService)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        val events = mutableListOf<SettingsUiEvent>()
        val eventCollector = collectAndConsumeEvents(vm, events)
        try {
            vm.requestGoogleSignIn()
            vm.openExternalUrl("https://developer.tesla.com/dashboard")
            vm.assignWallConnector(
                WallConnectorType.GEN_3,
                Car(
                    id = "ev-gm",
                    make = "Chevrolet",
                    model = "Blazer EV",
                    year = 2025,
                    isEv = true
                )
            )
            withTimeout(5_000) {
                while (events.size < 3 || prefs.wallConnectorGen3CarIdFlow.first() != "ev-gm") {
                    kotlinx.coroutines.delay(20)
                }
            }
            assertTrue(events.any { it is SettingsUiEvent.LaunchGoogleDriveConsent && it.intentSender === sender })
            assertTrue(events.contains(SettingsUiEvent.OpenExternalUrl("https://developer.tesla.com/dashboard")))
            assertTrue(events.any { it is SettingsUiEvent.ShowToast && it.message.contains("Blazer EV") })
        } finally {
            collector.cancel()
            eventCollector.cancel()
        }
    }

    @Test
    fun `connected and reauth Drive states propagate to SettingsUiState`() = runBlocking {
        val connectedDrive = GoogleDriveService(initialUser = DriveAccount("owner@example.com", "Owner"))
        val (vm, _) = createViewModel(googleDriveService = connectedDrive)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        try {
            val connectedState = withTimeout(5_000) {
                vm.uiState.first { it.generalBackup.isDriveConnected }
            }
            assertEquals("owner@example.com", connectedState.generalBackup.driveEmail)
            assertFalse(connectedState.generalBackup.isDriveReauthRequired)

            vm.signOutGoogleDrive()
            val disconnectedState = withTimeout(5_000) {
                vm.uiState.first { !it.generalBackup.isDriveConnected }
            }
            assertEquals("", disconnectedState.generalBackup.driveEmail)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `local gas price key, state selection, manual sync, and clearing key update uiState and scheduler`() = runBlocking {
        val scheduler = RecordingScheduler()
        val snapshotDao = GasPriceSyncServiceTest.FakeGasPriceSnapshotDao()
        val (vm, prefs) = createViewModel(
            scheduler = scheduler,
            gasPriceSnapshotDao = snapshotDao,
            httpHandler = {
                200 to """{"status":"success","data":{"price":3.29}}"""
            }
        )
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        val events = mutableListOf<SettingsUiEvent>()
        val eventCollector = collectAndConsumeEvents(vm, events)
        try {
            vm.openOilPriceApiKeyDialog()
            withTimeout(5_000) { vm.uiState.first { it.dialog is SettingsDialogState.OilPriceApiKey } }
            vm.saveOilPriceApiKey("oil_key_abc")
            withTimeout(5_000) {
                vm.uiState.first {
                    it.localGasPrice.oilPriceApiKey == "oil_key_abc" && it.dialog == SettingsDialogState.None
                }
            }

            vm.openGasPriceStatePickerDialog()
            withTimeout(5_000) { vm.uiState.first { it.dialog is SettingsDialogState.GasPriceStatePicker } }
            vm.selectGasPriceState("OH")
            withTimeout(5_000) {
                vm.uiState.first {
                    it.localGasPrice.stateCode == "OH" && it.dialog == SettingsDialogState.None
                }
                while (!scheduler.events.contains("scheduleGasPrice")) kotlinx.coroutines.delay(10)
            }

            vm.syncLocalGasPriceNow()
            val syncedState = withTimeout(5_000) {
                vm.uiState.first {
                    it.localGasPrice.latestPricePerGallon != null && !it.localGasPrice.isSyncing
                }
            }
            assertEquals(3.29, syncedState.localGasPrice.latestPricePerGallon!!, 0.0001)
            assertEquals("2026-11-20", syncedState.localGasPrice.latestSnapshotDateIso)
            withTimeout(5_000) {
                while (events.none { it is SettingsUiEvent.ShowToast && it.message.contains("OH") }) {
                    kotlinx.coroutines.delay(10)
                }
            }
            assertTrue(events.any { it is SettingsUiEvent.ShowToast && it.message.contains("OH") })

            vm.saveOilPriceApiKey("")
            withTimeout(5_000) {
                vm.uiState.first { it.localGasPrice.oilPriceApiKey.isEmpty() }
                while (!scheduler.events.contains("cancelGasPrice")) kotlinx.coroutines.delay(10)
            }
            assertNull(prefs.getOilPriceApiKey())

            vm.openFallbackBaselineMpgDialog()
            val dialogState = withTimeout(5_000) {
                vm.uiState.first { it.dialog is SettingsDialogState.FallbackBaselineMpg }
            }.dialog as SettingsDialogState.FallbackBaselineMpg
            assertEquals(PreferencesManager.DEFAULT_BASELINE_MPG, dialogState.currentMpg, 0.001f)

            vm.saveFallbackBaselineMpg(32.5f)
            val updatedMpgState = withTimeout(5_000) {
                vm.uiState.first {
                    kotlin.math.abs(it.localGasPrice.fallbackBaselineMpg - 32.5f) < 0.001f &&
                        it.dialog == SettingsDialogState.None
                }
            }
            assertEquals(32.5f, updatedMpgState.localGasPrice.fallbackBaselineMpg, 0.001f)
            assertEquals(32.5f, prefs.getBaselineMpg(), 0.001f)

            assertTrue(updatedMpgState.localGasPrice.winterMpgAdjustmentEnabled)
            assertTrue(prefs.getWinterMpgAdjustmentEnabled())

            vm.setWinterMpgAdjustmentEnabled(false)
            val winterOffState = withTimeout(5_000) {
                vm.uiState.first { !it.localGasPrice.winterMpgAdjustmentEnabled }
            }
            assertFalse(winterOffState.localGasPrice.winterMpgAdjustmentEnabled)
            assertFalse(prefs.getWinterMpgAdjustmentEnabled())

            vm.setWinterMpgAdjustmentEnabled(true)
            val winterOnState = withTimeout(5_000) {
                vm.uiState.first { it.localGasPrice.winterMpgAdjustmentEnabled }
            }
            assertTrue(winterOnState.localGasPrice.winterMpgAdjustmentEnabled)
            assertTrue(prefs.getWinterMpgAdjustmentEnabled())
        } finally {
            collector.cancel()
            eventCollector.cancel()
        }
    }

    @Test
    fun `work location dialog opens unset, searches multi-match candidates, saves selected radius and address, and clears`() = runBlocking {
        val candidateA = GeocodedWorkLocation("100 Main St, Detroit, MI", 42.3314, -83.0458)
        val candidateB = GeocodedWorkLocation("100 Main St, Royal Oak, MI", 42.4895, -83.1446)
        val geocoder = FakeWorkLocationGeocoder { _ ->
            WorkLocationGeocodeResult.Matches(listOf(candidateA, candidateB))
        }
        val (vm, prefs) = createViewModel(workLocationGeocoder = geocoder)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        val events = mutableListOf<SettingsUiEvent>()
        val eventCollector = collectAndConsumeEvents(vm, events)
        try {
            vm.openWorkLocationDialog()
            val unsetDialog = withTimeout(5_000) {
                vm.uiState.first { it.dialog is SettingsDialogState.WorkLocation }.dialog as SettingsDialogState.WorkLocation
            }
            assertEquals("", unsetDialog.query)
            assertEquals(PreferencesManager.DEFAULT_WORK_LOCATION_RADIUS_METERS, unsetDialog.radiusMeters)
            assertNull(unsetDialog.selectedLocation)
            assertFalse(unsetDialog.hasSavedLocation)
            assertFalse(unsetDialog.isLegacyCoordinateOnly)

            vm.updateWorkLocationQuery("100 Main St")
            vm.searchWorkLocationAddress()

            val searchedDialog = withTimeout(5_000) {
                vm.uiState.first {
                    val d = it.dialog as? SettingsDialogState.WorkLocation
                    d != null && !d.isSearching && d.candidates.size == 2
                }.dialog as SettingsDialogState.WorkLocation
            }
            assertEquals(candidateA, searchedDialog.selectedLocation)
            assertEquals("Multiple matches found — select your workplace", searchedDialog.infoMessage)

            vm.selectWorkLocationCandidate(candidateB)
            vm.updateWorkLocationRadius(1000)
            val chosenDialog = withTimeout(5_000) {
                vm.uiState.first {
                    val d = it.dialog as? SettingsDialogState.WorkLocation
                    d?.selectedLocation == candidateB && d.radiusMeters == 1000
                }.dialog as SettingsDialogState.WorkLocation
            }
            assertNull(chosenDialog.infoMessage)

            vm.saveWorkLocation()
            val savedState = withTimeout(5_000) {
                vm.uiState.first {
                    it.dialog == SettingsDialogState.None &&
                        it.workCharging.workLocationAddress == candidateB.formattedAddress
                }
            }
            assertEquals(candidateB.latitude, savedState.workCharging.workLocationLat!!, 0.0001)
            assertEquals(candidateB.longitude, savedState.workCharging.workLocationLng!!, 0.0001)
            assertEquals(1000, savedState.workCharging.workLocationRadiusMeters)
            assertEquals(candidateB.formattedAddress, prefs.getWorkLocationAddress())
            val (lat, lng, radius) = prefs.getWorkLocation()
            assertEquals(candidateB.latitude, lat!!, 0.0001)
            assertEquals(candidateB.longitude, lng!!, 0.0001)
            assertEquals(1000, radius)
            withTimeout(5_000) {
                while (events.none { it is SettingsUiEvent.ShowToast && it.message.contains("Saved work location") }) {
                    kotlinx.coroutines.delay(10)
                }
            }

            vm.clearWorkLocation()
            val clearedState = withTimeout(5_000) {
                vm.uiState.first {
                    it.workCharging.workLocationLat == null &&
                        it.workCharging.workLocationLng == null &&
                        it.workCharging.workLocationAddress == null
                }
            }
            assertNull(clearedState.workCharging.workLocationAddress)
            assertNull(prefs.getWorkLocationAddress())
            assertNull(prefs.getWorkLocation().first)
            assertNull(prefs.getWorkLocation().second)
            withTimeout(5_000) {
                while (events.none { it is SettingsUiEvent.ShowToast && it.message == "Cleared work location" }) {
                    kotlinx.coroutines.delay(10)
                }
            }
        } finally {
            collector.cancel()
            eventCollector.cancel()
        }
    }

    @Test
    fun `work location direct save handles unambiguous single match and keeps multi-match open for confirmation`() = runBlocking {
        val singleMatch = GeocodedWorkLocation("1600 Amphitheatre Pkwy, Mountain View, CA", 37.4220, -122.0841)
        val multiA = GeocodedWorkLocation("500 Oak St, Town A", 40.0, -80.0)
        val multiB = GeocodedWorkLocation("500 Oak St, Town B", 41.0, -81.0)
        val geocoder = FakeWorkLocationGeocoder { query ->
            if (query.contains("Amphitheatre")) {
                WorkLocationGeocodeResult.Matches(listOf(singleMatch))
            } else {
                WorkLocationGeocodeResult.Matches(listOf(multiA, multiB))
            }
        }
        val (vm, prefs) = createViewModel(workLocationGeocoder = geocoder)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        try {
            vm.openWorkLocationDialog()
            vm.updateWorkLocationQuery("1600 Amphitheatre Pkwy")
            vm.updateWorkLocationRadius(250)
            vm.saveWorkLocation()

            val afterSingleSave = withTimeout(5_000) {
                vm.uiState.first {
                    it.dialog == SettingsDialogState.None &&
                        it.workCharging.workLocationAddress == singleMatch.formattedAddress
                }
            }
            assertEquals(250, afterSingleSave.workCharging.workLocationRadiusMeters)
            assertEquals(37.4220, prefs.getWorkLocation().first!!, 0.0001)

            vm.openWorkLocationDialog()
            vm.updateWorkLocationQuery("500 Oak St")
            vm.saveWorkLocation()

            val multiDialog = withTimeout(5_000) {
                vm.uiState.first {
                    val d = it.dialog as? SettingsDialogState.WorkLocation
                    d != null && !d.isSearching && d.candidates.size == 2
                }.dialog as SettingsDialogState.WorkLocation
            }
            assertEquals(multiA, multiDialog.selectedLocation)
            assertEquals("Multiple matches found — confirm your workplace and tap Save", multiDialog.infoMessage)
            // Still hasn't overwritten previous saved location until user confirms Save
            assertEquals(singleMatch.formattedAddress, prefs.getWorkLocationAddress())

            vm.saveWorkLocation()
            withTimeout(5_000) {
                vm.uiState.first {
                    it.dialog == SettingsDialogState.None &&
                        it.workCharging.workLocationAddress == multiA.formattedAddress
                }
            }
            assertEquals(multiA.formattedAddress, prefs.getWorkLocationAddress())
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `work location NotFound, Error, and query edit invalidation behave safely`() = runBlocking {
        val candidate = GeocodedWorkLocation("2000 Brush St, Detroit, MI", 42.3400, -83.0456)
        var mode = "not_found"
        val geocoder = FakeWorkLocationGeocoder { _ ->
            when (mode) {
                "not_found" -> WorkLocationGeocodeResult.NotFound
                "error" -> WorkLocationGeocodeResult.Error("Network unavailable")
                else -> WorkLocationGeocodeResult.Matches(listOf(candidate))
            }
        }
        val (vm, prefs) = createViewModel(workLocationGeocoder = geocoder)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        try {
            vm.openWorkLocationDialog()
            vm.updateWorkLocationQuery("Nonexistent Blvd")
            vm.searchWorkLocationAddress()

            val notFoundDialog = withTimeout(5_000) {
                vm.uiState.first {
                    val d = it.dialog as? SettingsDialogState.WorkLocation
                    d != null && !d.isSearching && d.errorMessage != null
                }.dialog as SettingsDialogState.WorkLocation
            }
            assertTrue(notFoundDialog.errorMessage!!.contains("No matching address found"))
            assertNull(notFoundDialog.selectedLocation)

            mode = "error"
            vm.saveWorkLocation()
            val errorDialog = withTimeout(5_000) {
                vm.uiState.first {
                    val d = it.dialog as? SettingsDialogState.WorkLocation
                    d != null && !d.isSearching && d.errorMessage == "Network unavailable"
                }.dialog as SettingsDialogState.WorkLocation
            }
            assertNull(errorDialog.selectedLocation)

            // Search finds a candidate, then editing the query invalidates selectedLocation & candidates
            mode = "found"
            vm.searchWorkLocationAddress()
            withTimeout(5_000) {
                vm.uiState.first {
                    val d = it.dialog as? SettingsDialogState.WorkLocation
                    d?.selectedLocation == candidate
                }
            }

            vm.updateWorkLocationQuery("Different street")
            val invalidatedDialog = withTimeout(5_000) {
                vm.uiState.first {
                    val d = it.dialog as? SettingsDialogState.WorkLocation
                    d?.query == "Different street"
                }.dialog as SettingsDialogState.WorkLocation
            }
            assertNull(invalidatedDialog.selectedLocation)
            assertTrue(invalidatedDialog.candidates.isEmpty())
            assertNull(prefs.getWorkLocation().first)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `editing radius only on saved address-backed and legacy coord-only work locations skips geocoding`() = runBlocking {
        val geocoder = FakeWorkLocationGeocoder {
            error("Geocoder should not be called when only radius changes")
        }
        val (vm, prefs) = createViewModel(workLocationGeocoder = geocoder)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }
        try {
            // 1. Legacy coordinate-only saved location
            prefs.setWorkLocation(42.3314, -83.0458, 500)
            withTimeout(5_000) {
                vm.uiState.first {
                    it.workCharging.workLocationLat == 42.3314 && it.workCharging.workLocationAddress == null
                }
            }

            vm.openWorkLocationDialog()
            val legacyDialog = withTimeout(5_000) {
                vm.uiState.first { it.dialog is SettingsDialogState.WorkLocation }.dialog as SettingsDialogState.WorkLocation
            }
            assertTrue(legacyDialog.hasSavedLocation)
            assertTrue(legacyDialog.isLegacyCoordinateOnly)
            assertEquals("", legacyDialog.query)
            assertEquals("42.3314, -83.0458", legacyDialog.selectedLocation?.formattedAddress)

            vm.updateWorkLocationRadius(2000)
            vm.saveWorkLocation()
            withTimeout(5_000) {
                vm.uiState.first {
                    it.dialog == SettingsDialogState.None && it.workCharging.workLocationRadiusMeters == 2000
                }
            }
            assertNull(prefs.getWorkLocationAddress())
            assertEquals(2000, prefs.getWorkLocation().third)
            assertEquals(0, geocoder.callCount)

            // 2. Address-backed saved location
            prefs.setWorkLocation(37.4220, -122.0841, 500, address = "1600 Amphitheatre Pkwy, Mountain View, CA")
            withTimeout(5_000) {
                vm.uiState.first {
                    it.workCharging.workLocationAddress == "1600 Amphitheatre Pkwy, Mountain View, CA" &&
                        it.workCharging.workLocationRadiusMeters == 500
                }
            }

            vm.openWorkLocationDialog()
            val addressDialog = withTimeout(5_000) {
                vm.uiState.first { it.dialog is SettingsDialogState.WorkLocation }.dialog as SettingsDialogState.WorkLocation
            }
            assertTrue(addressDialog.hasSavedLocation)
            assertFalse(addressDialog.isLegacyCoordinateOnly)
            assertEquals("1600 Amphitheatre Pkwy, Mountain View, CA", addressDialog.query)

            vm.updateWorkLocationRadius(250)
            vm.saveWorkLocation()
            withTimeout(5_000) {
                vm.uiState.first {
                    it.dialog == SettingsDialogState.None && it.workCharging.workLocationRadiusMeters == 250
                }
            }
            assertEquals("1600 Amphitheatre Pkwy, Mountain View, CA", prefs.getWorkLocationAddress())
            assertEquals(250, prefs.getWorkLocation().third)
            assertEquals(0, geocoder.callCount)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `pendingEvents retain all event types in FIFO order when emitted without a collector`() = runBlocking {
        val sender = newTestIntentSender()
        val authClient = object : DriveAuthorizationClient {
            override suspend fun authorize(accountEmail: String?) = PlatformDriveAuthResult.NeedsResolution(sender)
            override fun parseActivityResult(resultCode: Int, data: Intent?) = PlatformDriveAuthResult.Cancelled
        }
        val driveService = GoogleDriveService(
            authClient = authClient,
            apiClient = NoOpDriveApiClient,
            initialUser = null
        )
        val summary = BackupSummary(
            carCount = 2,
            maintenanceRecordCount = 5,
            tireCount = 2,
            gloveboxCount = 1,
            odometerLogCount = 3,
            utilityBillCount = 1,
            chargingSessionCount = 4
        )
        val backupController = FakeGarageBackupController(
            onExport = { summary },
            onImport = { summary },
            onLoadMockData = { summary },
            onReset = {}
        )
        val (vm, _) = createViewModel(
            googleDriveService = driveService,
            garageBackupController = backupController
        )

        val backupUri = testUri("content://com.example.car_logger/backup.json")
        vm.exportBackup(backupUri)
        vm.confirmImportBackup(backupUri)
        vm.confirmLoadMockData()
        vm.confirmResetDatabase()
        vm.syncWallConnectors().join()
        vm.requestGoogleSignIn()
        vm.openExternalUrl("https://developer.tesla.com/dashboard")

        val queued = withTimeout(5_000) {
            vm.pendingEvents.first { it.size >= 8 }
        }

        val deliveredEvents = queued.map(PendingSettingsUiEvent::event)
        assertEquals(8, queued.size)
        assertTrue(queued.zipWithNext().all { (a, b) -> a.id < b.id })
        assertEquals(
            SettingsUiEvent.ShowToast("Exported backup (${summary.formatSummary()})"),
            deliveredEvents[0]
        )
        assertEquals(
            SettingsUiEvent.ShowToast("Restored backup (${summary.formatSummary()})"),
            deliveredEvents[1]
        )
        assertEquals(
            SettingsUiEvent.ShowToast("Loaded mock garage (${summary.formatSummary()})"),
            deliveredEvents[2]
        )
        assertEquals(
            SettingsUiEvent.ShowToast("Cleared beta database"),
            deliveredEvents[3]
        )
        assertEquals(
            SettingsUiEvent.ShowToast("Syncing Wall Connectors..."),
            deliveredEvents[4]
        )
        assertTrue(deliveredEvents[5] is SettingsUiEvent.ShowToast)
        assertTrue(deliveredEvents[6] is SettingsUiEvent.LaunchGoogleDriveConsent)
        assertTrue((deliveredEvents[6] as SettingsUiEvent.LaunchGoogleDriveConsent).intentSender === sender)
        assertEquals(
            SettingsUiEvent.OpenExternalUrl("https://developer.tesla.com/dashboard"),
            deliveredEvents[7]
        )
    }

    @Test
    fun `consumeEvent removes only consumed event, advances head, and prevents replay on resubscribe`() = runBlocking {
        val backupController = FakeGarageBackupController(onReset = {})
        val (vm, _) = createViewModel(garageBackupController = backupController)

        vm.openExternalUrl("https://first.example")
        vm.confirmResetDatabase()
        vm.openExternalUrl("https://second.example")

        withTimeout(5_000) {
            vm.pendingEvents.first { it.size >= 3 }
        }

        val firstDelivered = mutableListOf<PendingSettingsUiEvent>()
        val firstCollector = launch(start = CoroutineStart.UNDISPATCHED) {
            val head = vm.pendingEvents.first { it.isNotEmpty() }.first()
            firstDelivered.add(head)
            vm.consumeEvent(head.id)
        }
        firstCollector.join()

        assertEquals(
            listOf(SettingsUiEvent.OpenExternalUrl("https://first.example")),
            firstDelivered.map(PendingSettingsUiEvent::event)
        )
        assertEquals(
            listOf(
                SettingsUiEvent.ShowToast("Cleared beta database"),
                SettingsUiEvent.OpenExternalUrl("https://second.example")
            ),
            vm.pendingEvents.value.map(PendingSettingsUiEvent::event)
        )

        val secondDelivered = mutableListOf<SettingsUiEvent>()
        val secondCollector = collectAndConsumeEvents(vm, secondDelivered)
        try {
            withTimeout(5_000) {
                vm.pendingEvents.first { it.isEmpty() }
            }
        } finally {
            secondCollector.cancel()
        }
        assertEquals(
            listOf(
                SettingsUiEvent.ShowToast("Cleared beta database"),
                SettingsUiEvent.OpenExternalUrl("https://second.example")
            ),
            secondDelivered
        )

        val replayed = mutableListOf<SettingsUiEvent>()
        val thirdCollector = collectAndConsumeEvents(vm, replayed)
        try {
            kotlinx.coroutines.delay(50)
        } finally {
            thirdCollector.cancel()
        }
        assertTrue(replayed.isEmpty())
        assertTrue(vm.pendingEvents.value.isEmpty())
    }

    @Test
    fun `duplicate toast messages get distinct IDs and consuming unknown or stale ID is a no-op`() = runBlocking {
        val backupController = FakeGarageBackupController(onReset = {})
        val (vm, _) = createViewModel(garageBackupController = backupController)

        vm.confirmResetDatabase()
        vm.confirmResetDatabase()

        val queued = withTimeout(5_000) {
            vm.pendingEvents.first { it.size >= 2 }
        }

        val first = queued[0]
        val second = queued[1]
        assertEquals(SettingsUiEvent.ShowToast("Cleared beta database"), first.event)
        assertEquals(SettingsUiEvent.ShowToast("Cleared beta database"), second.event)
        assertTrue(first.id != second.id)

        vm.consumeEvent(999_999L)
        assertEquals(queued, vm.pendingEvents.value)

        vm.consumeEvent(first.id)
        assertEquals(listOf(second), vm.pendingEvents.value)

        vm.consumeEvent(first.id)
        assertEquals(listOf(second), vm.pendingEvents.value)

        vm.consumeEvent(second.id)
        assertTrue(vm.pendingEvents.value.isEmpty())
    }

    @Test
    fun `work and public charging sync events queue in pendingEvents and clear on consumeEvent`() = runBlocking {
        val (vm, _) = createViewModel()

        vm.syncWorkCharging().join()
        vm.syncSuperchargers().join()

        val queued = withTimeout(5_000) {
            vm.pendingEvents.first { it.size >= 4 }
        }
        assertEquals(
            listOf(
                SettingsUiEvent.ShowToast("Checking Tesla for work charge..."),
                SettingsUiEvent.ShowToast("Work charge sync failed: Charging database unavailable", longDuration = true),
                SettingsUiEvent.ShowToast("Syncing Tesla Superchargers..."),
                SettingsUiEvent.ShowToast("Supercharger sync failed: Charging database unavailable", longDuration = true)
            ),
            queued.map(PendingSettingsUiEvent::event)
        )
        queued.forEach { pending -> vm.consumeEvent(pending.id) }
        assertTrue(vm.pendingEvents.value.isEmpty())
    }

    @Test
    fun `CancellationException in backup and debug actions is propagated without emitting error toast`() = runBlocking {
        var calls = 0
        val backupController = FakeGarageBackupController(
            onExport = {
                calls++
                throw kotlinx.coroutines.CancellationException("export cancelled")
            },
            onImport = {
                calls++
                throw kotlinx.coroutines.CancellationException("import cancelled")
            },
            onLoadMockData = {
                calls++
                throw kotlinx.coroutines.CancellationException("mock cancelled")
            },
            onReset = {
                calls++
                throw kotlinx.coroutines.CancellationException("reset cancelled")
            }
        )
        val (vm, _) = createViewModel(garageBackupController = backupController)
        val backupUri = testUri("content://com.example.car_logger/backup.json")

        val initialJobs = vm.viewModelScope.coroutineContext[Job]?.children?.toSet().orEmpty()
        vm.exportBackup(backupUri)
        vm.confirmImportBackup(backupUri)
        vm.confirmLoadMockData()
        vm.confirmResetDatabase()

        withTimeout(5_000) {
            val newJobs = vm.viewModelScope.coroutineContext[Job]?.children
                ?.toList()
                .orEmpty()
                .filterNot { it in initialJobs }
            newJobs.forEach { it.join() }
        }

        assertEquals(4, calls)
        assertTrue(
            "Expected no error toast for CancellationException, got ${vm.pendingEvents.value}",
            vm.pendingEvents.value.isEmpty()
        )
    }

    private fun newTestIntentSender(): IntentSender = IntentSender::class.java
        .getDeclaredConstructor()
        .apply { isAccessible = true }
        .newInstance()

    private class FakeGarageBackupController(
        private val onExport: suspend (Uri) -> BackupSummary = { error("Unexpected export") },
        private val onImport: suspend (Uri) -> BackupSummary = { error("Unexpected import") },
        private val onLoadMockData: suspend () -> BackupSummary = { error("Unexpected mock load") },
        private val onReset: suspend () -> Unit = { error("Unexpected reset") }
    ) : GarageBackupController {
        override suspend fun exportBackup(uri: Uri): BackupSummary = onExport(uri)
        override suspend fun importBackup(uri: Uri): BackupSummary = onImport(uri)
        override suspend fun loadMockData(): BackupSummary = onLoadMockData()
        override suspend fun resetDatabase() = onReset()
    }

    private class FakeWorkLocationGeocoder(
        private val onGeocode: suspend (String) -> WorkLocationGeocodeResult
    ) : WorkLocationGeocoder {
        var callCount: Int = 0
            private set

        override suspend fun geocodeAddress(query: String, maxResults: Int): WorkLocationGeocodeResult {
            callCount++
            return onGeocode(query)
        }
    }

    private class RecordingScheduler : SyncSchedulerController {
        val events = mutableListOf<String>()
        override fun scheduleDailyOdometerPoll() {
            events += "scheduleDaily"
        }
        override fun cancelDailyOdometerPoll() {
            events += "cancelDaily"
        }
        override fun scheduleChargerSync(targetHour: Int, targetMinute: Int) {
            events += "scheduleCharger:$targetHour:$targetMinute"
        }
        override fun cancelChargerSync() {
            events += "cancelCharger"
        }
        override fun scheduleWorkChargingSync(startHour: Int, startMinute: Int, endHour: Int, endMinute: Int) {
            events += "scheduleWork:$startHour:$startMinute:$endHour:$endMinute"
        }
        override fun cancelWorkChargingSync() {
            events += "cancelWork"
        }
        override fun scheduleDailyGasPriceSync() {
            events += "scheduleGasPrice"
        }
        override fun cancelDailyGasPriceSync() {
            events += "cancelGasPrice"
        }
    }

    private class InMemoryCarDao(initial: List<CarEntity>) : StubCarDao() {
        private val flow = MutableStateFlow(initial)
        override fun getAllCars(): Flow<List<CarEntity>> = flow
        override suspend fun getAllCarsList(): List<CarEntity> = flow.value
        override suspend fun getCarById(carId: String): CarEntity? = flow.value.find { it.id == carId }
        override fun observeCarById(carId: String): Flow<CarEntity?> = MutableStateFlow(flow.value.firstOrNull())
        override suspend fun getCarCount(): Int = flow.value.size
    }
}
