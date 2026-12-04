package com.example.car_logger.ui.screens.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.insights.ScheduledServiceCalculator
import com.example.car_logger.data.insights.ScheduledServiceItem
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.UriContentReader
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.dao.TireDao
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.data.vehicle.VehicleImageRepository
import com.example.car_logger.services.FuelEconomyMenuOption
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.ParsedChargerImportResult
import com.example.car_logger.services.ParsedUtilityBillDraft
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class HomeViewModel(
    private val carDao: CarDao,
    private val recordDao: MaintenanceRecordDao,
    private val tireDao: TireDao,
    internal val odometerLogDao: OdometerLogDao,
    internal val utilityBillDao: UtilityBillDao,
    internal val chargingSessionDao: ChargingSessionDao,
    internal val gasPriceSnapshotDao: GasPriceSnapshotDao,
    internal val preferencesManager: PreferencesManager,
    internal val odometerSyncService: OdometerSyncService,
    internal val vehicleImageRepository: VehicleImageRepository,
    internal val geminiAiService: GeminiAiService,
    private val uriContentReader: UriContentReader,
    private val comparisonVehicleCatalog: ComparisonVehicleCatalog,
    internal val gasPriceSyncService: GasPriceSyncService,
    private val syncSchedulerController: SyncSchedulerController
) : ViewModel() {

    private var initialTelemetryChecked = false

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _currentTab = MutableStateFlow(GarageNavigationTab.GARAGE)
    val currentTab: StateFlow<GarageNavigationTab> = _currentTab.asStateFlow()

    private val _isSpeedDialOpen = MutableStateFlow(false)
    val isSpeedDialOpen: StateFlow<Boolean> = _isSpeedDialOpen.asStateFlow()

    val garageName: StateFlow<String> = preferencesManager.garageNameFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        PreferencesManager.DEFAULT_GARAGE_NAME
    )

    val cars: StateFlow<List<Car>> = carDao.getAllCars().map { entities ->
        val models = entities.map { it.toModel() }
        if (!initialTelemetryChecked && models.isNotEmpty()) {
            initialTelemetryChecked = true
            viewModelScope.launch {
                odometerSyncService.refreshSmartcarConnectionStatus()
                odometerSyncService.syncAllEligibleVehicles(models)
            }
        }
        models
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allRecords: StateFlow<List<MaintenanceRecord>> = recordDao.getAllRecords().map { entities ->
        entities.map { it.toModel() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scheduledServices: StateFlow<List<ScheduledServiceItem>> = combine(
        cars,
        allRecords,
        tireDao.getAllTires()
    ) { carList, records, tireEntities ->
        ScheduledServiceCalculator.calculateScheduledServices(carList, records, tireEntities)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hasUrgentService: StateFlow<Boolean> = scheduledServices.map { services ->
        services.any { it.isUrgent }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _insightsVehicleFilter = MutableStateFlow<String?>(null)
    val insightsVehicleFilter: StateFlow<String?> = _insightsVehicleFilter.asStateFlow()

    private val _insightsGranularity = MutableStateFlow(InsightsTimeGranularity.WEEKLY)
    val insightsGranularity: StateFlow<InsightsTimeGranularity> = _insightsGranularity.asStateFlow()

    private val _insightsPeriodOffset = MutableStateFlow(0)
    val insightsPeriodOffset: StateFlow<Int> = _insightsPeriodOffset.asStateFlow()

    private val _comparisonPickerState = MutableStateFlow(ComparisonVehiclePickerUiState())
    val comparisonPickerState: StateFlow<ComparisonVehiclePickerUiState> = _comparisonPickerState.asStateFlow()

    private val _isSyncingGasPrice = MutableStateFlow(false)

    private var catalogSearchJob: Job? = null
    private var liveLookupJob: Job? = null

    private val electricityImportController = ElectricityImportController(
        scope = viewModelScope,
        utilityBillDao = utilityBillDao,
        chargingSessionDao = chargingSessionDao,
        preferencesManager = preferencesManager,
        geminiAiService = geminiAiService,
        uriContentReader = uriContentReader,
        emitToast = { _toastMessage.emit(it) }
    )

    private val telemetryController = HomeTelemetryController(
        scope = viewModelScope,
        carDao = carDao,
        preferencesManager = preferencesManager,
        odometerSyncService = odometerSyncService,
        cars = cars,
        insightsGranularity = insightsGranularity,
        insightsPeriodOffset = insightsPeriodOffset,
        tryEmitToast = { _toastMessage.tryEmit(it) },
        emitToast = { _toastMessage.emit(it) }
    )

    val insightsChargingVenue: StateFlow<ChargingVenue> = electricityImportController.insightsChargingVenue
    val isParsingElectricityFile: StateFlow<Boolean> = electricityImportController.isParsingElectricityFile
    val pendingUtilityBillDraft: StateFlow<ParsedUtilityBillDraft?> = electricityImportController.pendingUtilityBillDraft
    val showUtilityBillSheet: StateFlow<Boolean> = electricityImportController.showUtilityBillSheet
    val pendingChargerImport: StateFlow<ParsedChargerImportResult?> = electricityImportController.pendingChargerImport
    val showChargerUsageSheet: StateFlow<Boolean> = electricityImportController.showChargerUsageSheet

    private data class PricingPreferences(
        val gasPrice: Float,
        val baselineMpg: Float,
        val defaultElectricityRate: Float,
        val useCustomElectricityRate: Boolean
    )

    private data class GasPricePreferencesState(
        val snapshots: List<GasPriceSnapshotEntity>,
        val useCustomGasPrice: Boolean,
        val stateCode: String?,
        val lastSyncTimeMs: Long,
        val lastSyncStatus: String?,
        val isSyncing: Boolean,
        val oilPriceApiKeyConfigured: Boolean
    )

    private val gasPricePreferencesFlow = combine(
        gasPriceSnapshotDao.getAllSnapshots(),
        combine(
            preferencesManager.useCustomGasPriceFlow,
            preferencesManager.gasPriceStateCodeFlow,
            preferencesManager.lastGasPriceSyncTimeMsFlow,
            preferencesManager.lastGasPriceSyncStatusFlow
        ) { useCustom, stateCode, lastTime, lastStatus ->
            Quad(useCustom, stateCode, lastTime, lastStatus)
        },
        combine(_isSyncingGasPrice, preferencesManager.oilPriceApiKeyFlow, ::Pair)
    ) { snapshots, (useCustom, stateCode, lastTime, lastStatus), (isSyncing, apiKey) ->
        GasPricePreferencesState(
            snapshots = snapshots,
            useCustomGasPrice = useCustom,
            stateCode = stateCode,
            lastSyncTimeMs = lastTime,
            lastSyncStatus = lastStatus,
            isSyncing = isSyncing,
            oilPriceApiKeyConfigured = !apiKey.isNullOrBlank()
        )
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    val insightsUiState: StateFlow<InsightsUiState> = combine(
        cars,
        odometerLogDao.getAllLogs(),
        combine(insightsGranularity, insightsVehicleFilter, insightsPeriodOffset, ::Triple),
        combine(
            combine(
                preferencesManager.gasPriceFlow,
                preferencesManager.baselineMpgFlow,
                preferencesManager.defaultElectricityRateFlow,
                preferencesManager.useCustomElectricityRateFlow,
                ::PricingPreferences
            ),
            gasPricePreferencesFlow,
            ::Pair
        ),
        combine(utilityBillDao.getAllBills(), chargingSessionDao.getAllSessions(), ::Pair)
    ) { carList, logs, (gran, selectedCar, offset), (pricing, gasState), (bills, sessions) ->
        InsightsCalculationEngine.computeUiState(
            cars = carList,
            allLogs = logs,
            granularity = gran,
            selectedCarId = selectedCar,
            gasPrice = pricing.gasPrice,
            baselineMpg = pricing.baselineMpg,
            periodOffset = offset,
            utilityBills = bills,
            chargingSessions = sessions,
            defaultElectricityRate = pricing.defaultElectricityRate,
            useCustomElectricityRate = pricing.useCustomElectricityRate,
            gasPriceSnapshots = gasState.snapshots,
            useCustomGasPrice = gasState.useCustomGasPrice,
            gasPriceStateCode = gasState.stateCode
        ).copy(
            lastGasPriceSyncTimeMs = gasState.lastSyncTimeMs.takeIf { it > 0L },
            lastGasPriceSyncStatus = gasState.lastSyncStatus,
            isSyncingGasPrice = gasState.isSyncing,
            oilPriceApiKeyConfigured = gasState.oilPriceApiKeyConfigured
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InsightsUiState())

    fun setInsightsChargingVenue(venue: ChargingVenue) = electricityImportController.setInsightsChargingVenue(venue)
    fun openManualUtilityBillSheet() = electricityImportController.openManualUtilityBillSheet()
    fun dismissUtilityBillSheet() = electricityImportController.dismissUtilityBillSheet()
    fun openManualChargerUsageSheet() = electricityImportController.openManualChargerUsageSheet()
    fun dismissChargerUsageSheet() = electricityImportController.dismissChargerUsageSheet()
    fun parseUtilityBillUri(uri: Uri) = electricityImportController.parseUtilityBillUri(uri)
    fun parseChargerUsageUri(uri: Uri) = electricityImportController.parseChargerUsageUri(uri)

    fun saveUtilityBill(
        providerName: String,
        startDateMs: Long,
        endDateMs: Long,
        totalKwh: Double,
        totalAmount: Double,
        fixedCharges: Double,
        overrideRate: Double?,
        replaceExistingId: String?
    ) = electricityImportController.saveUtilityBill(
        providerName, startDateMs, endDateMs, totalKwh, totalAmount, fixedCharges, overrideRate, replaceExistingId
    )

    fun saveChargingSessions(sessions: List<ChargingSessionEntity>, skippedFromUi: Int) =
        electricityImportController.saveChargingSessions(sessions, skippedFromUi)

    fun undoLastChargingUpload(reopenForRetag: Boolean = false) =
        electricityImportController.undoLastChargingUpload(reopenForRetag)

    fun deleteUtilityBill(billId: String) = electricityImportController.deleteUtilityBill(billId)
    fun deleteChargingSession(sessionId: String) = electricityImportController.deleteChargingSession(sessionId)
    fun reassignChargingSessionVenue(sessionId: String, venue: ChargingVenue) =
        electricityImportController.reassignChargingSessionVenue(sessionId, venue)
    fun updateDefaultElectricityRate(rate: Float) = electricityImportController.updateDefaultElectricityRate(rate)
    fun useSavedBillRate() = electricityImportController.useSavedBillRate()
    fun updateChargingSessionDirectCost(sessionId: String, newCost: Double) =
        electricityImportController.updateChargingSessionDirectCost(sessionId, newCost)

    fun setInsightsVehicleFilter(carId: String?) {
        _insightsVehicleFilter.value = carId
    }

    fun setInsightsGranularity(granularity: InsightsTimeGranularity) {
        _insightsGranularity.value = granularity
        _insightsPeriodOffset.value = 0
    }

    fun navigateInsightsPreviousPeriod() {
        _insightsPeriodOffset.value -= 1
    }

    fun navigateInsightsNextPeriod() {
        if (_insightsPeriodOffset.value < 0) _insightsPeriodOffset.value += 1
    }

    fun resetInsightsPeriod() {
        _insightsPeriodOffset.value = 0
    }

    fun updateComparisonGasPrice(price: Float) {
        viewModelScope.launch { preferencesManager.setGasPrice(price) }
    }

    fun setGasPriceStateCode(code: String) {
        val state = UsStateCatalog.findByCode(code) ?: return
        viewModelScope.launch {
            preferencesManager.setGasPriceStateCode(state.code)
            if (!preferencesManager.getOilPriceApiKey().isNullOrBlank()) {
                syncSchedulerController.scheduleDailyGasPriceSync()
            }
        }
    }

    fun setUseCustomGasPrice(useCustom: Boolean) {
        viewModelScope.launch { preferencesManager.setUseCustomGasPrice(useCustom) }
    }

    fun syncLocalGasPriceNow() {
        if (_isSyncingGasPrice.value) return
        viewModelScope.launch {
            _isSyncingGasPrice.value = true
            try {
                val result = gasPriceSyncService.syncToday()
                _toastMessage.emit(GasPriceSyncService.formatSyncResultMessage(result))
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isSyncingGasPrice.value = false
            }
        }
    }

    fun updateComparisonBaselineMpg(mpg: Float) {
        viewModelScope.launch { preferencesManager.setBaselineMpg(mpg) }
    }

    fun updateVehicleComparisonVehicle(
        carId: String,
        name: String,
        mpg: Float,
        year: Int?,
        source: String
    ) {
        val trimmedName = name.trim().takeIf { it.isNotEmpty() } ?: return
        val clampedMpg = mpg.takeIf { it > 0f } ?: return
        viewModelScope.launch {
            carDao.updateComparisonVehicle(
                carId = carId,
                name = trimmedName,
                mpg = clampedMpg,
                year = year,
                source = source.trim().takeIf { it.isNotEmpty() }
            )
        }
    }

    fun clearVehicleComparisonVehicle(carId: String) {
        viewModelScope.launch {
            carDao.updateComparisonVehicle(
                carId = carId,
                name = null,
                mpg = null,
                year = null,
                source = null
            )
        }
    }

    fun openComparisonVehiclePicker() {
        _comparisonPickerState.update { it.copy(liveErrorMessage = null) }
        searchComparisonCatalog("")
    }

    fun searchComparisonCatalog(query: String) {
        _comparisonPickerState.update { it.copy(searchQuery = query) }
        catalogSearchJob?.cancel()
        catalogSearchJob = viewModelScope.launch {
            val results = withContext(Dispatchers.IO) {
                comparisonVehicleCatalog.searchBundled(query)
            }
            _comparisonPickerState.update { state ->
                if (state.searchQuery == query) state.copy(searchResults = results) else state
            }
        }
    }

    fun openLiveComparisonLookup() {
        val current = _comparisonPickerState.value
        if (current.availableYears.isEmpty() && !current.isLoadingYears) {
            loadLiveYears()
        }
    }

    fun selectLiveComparisonYear(year: Int) {
        runLiveLookup(
            onStart = {
                it.copy(
                    selectedYear = year,
                    availableMakes = emptyList(),
                    selectedMake = null,
                    availableModels = emptyList(),
                    selectedModel = null,
                    availableOptions = emptyList(),
                    selectedOption = null,
                    resolvedVehicle = null,
                    isLoadingYears = false,
                    isLoadingMakes = true,
                    isLoadingModels = false,
                    isLoadingOptions = false,
                    isLoadingVehicleDetail = false,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveMakes(year) },
            onSuccess = { state, makes ->
                state.copy(
                    availableMakes = makes,
                    isLoadingMakes = false,
                    liveErrorMessage = if (makes.isEmpty()) "No makes found for $year." else null
                )
            },
            onError = { state, message -> state.copy(isLoadingMakes = false, liveErrorMessage = message) }
        )
    }

    fun selectLiveComparisonMake(make: String) {
        val year = _comparisonPickerState.value.selectedYear ?: return
        runLiveLookup(
            onStart = {
                it.copy(
                    selectedMake = make,
                    availableModels = emptyList(),
                    selectedModel = null,
                    availableOptions = emptyList(),
                    selectedOption = null,
                    resolvedVehicle = null,
                    isLoadingModels = true,
                    isLoadingOptions = false,
                    isLoadingVehicleDetail = false,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveModels(year, make) },
            onSuccess = { state, models ->
                state.copy(
                    availableModels = models,
                    isLoadingModels = false,
                    liveErrorMessage = if (models.isEmpty()) "No models found for $year $make." else null
                )
            },
            onError = { state, message -> state.copy(isLoadingModels = false, liveErrorMessage = message) }
        )
    }

    fun selectLiveComparisonModel(model: String) {
        val year = _comparisonPickerState.value.selectedYear ?: return
        val make = _comparisonPickerState.value.selectedMake ?: return
        runLiveLookup(
            onStart = {
                it.copy(
                    selectedModel = model,
                    availableOptions = emptyList(),
                    selectedOption = null,
                    resolvedVehicle = null,
                    isLoadingOptions = true,
                    isLoadingVehicleDetail = false,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveOptions(year, make, model) },
            onSuccess = { state, options ->
                state.copy(
                    availableOptions = options,
                    isLoadingOptions = false,
                    liveErrorMessage = if (options.isEmpty()) "No EPA trims found for $year $make $model." else null
                )
            },
            onError = { state, message -> state.copy(isLoadingOptions = false, liveErrorMessage = message) },
            onAfterSuccess = { options ->
                if (options.size == 1) {
                    selectLiveComparisonOption(options.first())
                }
            }
        )
    }

    fun selectLiveComparisonOption(option: FuelEconomyMenuOption) {
        runLiveLookup(
            onStart = {
                it.copy(
                    selectedOption = option,
                    resolvedVehicle = null,
                    isLoadingVehicleDetail = true,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveVehicleDetail(option.value) },
            onSuccess = { state, detail ->
                if (detail != null && detail.combinedMpg > 0f) {
                    state.copy(
                        resolvedVehicle = detail,
                        isLoadingVehicleDetail = false,
                        liveErrorMessage = null
                    )
                } else {
                    state.copy(
                        resolvedVehicle = null,
                        isLoadingVehicleDetail = false,
                        liveErrorMessage = "EPA combined MPG is unavailable for this configuration."
                    )
                }
            },
            onError = { state, message ->
                state.copy(isLoadingVehicleDetail = false, liveErrorMessage = message)
            }
        )
    }

    fun retryLiveComparisonLookup() {
        val state = _comparisonPickerState.value
        val option = state.selectedOption
        val model = state.selectedModel
        val make = state.selectedMake
        val year = state.selectedYear
        when {
            option != null && state.resolvedVehicle == null -> selectLiveComparisonOption(option)
            model != null && state.availableOptions.isEmpty() -> selectLiveComparisonModel(model)
            make != null && state.availableModels.isEmpty() -> selectLiveComparisonMake(make)
            year != null && state.availableMakes.isEmpty() -> selectLiveComparisonYear(year)
            else -> loadLiveYears()
        }
    }

    private fun loadLiveYears() {
        runLiveLookup(
            onStart = {
                it.copy(
                    isLoadingYears = true,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveYears() },
            onSuccess = { state, years ->
                state.copy(
                    availableYears = years,
                    isLoadingYears = false,
                    liveErrorMessage = if (years.isEmpty()) "No EPA model years returned." else null
                )
            },
            onError = { state, message -> state.copy(isLoadingYears = false, liveErrorMessage = message) }
        )
    }

    private fun <T> runLiveLookup(
        onStart: (ComparisonVehiclePickerUiState) -> ComparisonVehiclePickerUiState,
        fetch: suspend () -> Result<T>,
        onSuccess: (ComparisonVehiclePickerUiState, T) -> ComparisonVehiclePickerUiState,
        onError: (ComparisonVehiclePickerUiState, String) -> ComparisonVehiclePickerUiState,
        onAfterSuccess: ((T) -> Unit)? = null
    ) {
        liveLookupJob?.cancel()
        _comparisonPickerState.update(onStart)
        liveLookupJob = viewModelScope.launch {
            val result = fetch()
            _comparisonPickerState.update { state ->
                result.fold(
                    onSuccess = { value -> onSuccess(state, value) },
                    onFailure = { error ->
                        onError(state, error.message?.takeIf { it.isNotBlank() } ?: "Unable to reach FuelEconomy.gov.")
                    }
                )
            }
            result.onSuccess { value -> onAfterSuccess?.invoke(value) }
        }
    }

    fun setTab(tab: GarageNavigationTab) {
        _currentTab.value = tab
        _isSpeedDialOpen.value = false
    }

    fun toggleSpeedDial() {
        _isSpeedDialOpen.value = !_isSpeedDialOpen.value
    }

    fun closeSpeedDial() {
        _isSpeedDialOpen.value = false
    }

    fun updateGarageName(newName: String) {
        viewModelScope.launch { preferencesManager.setGarageName(newName) }
    }

    fun toggleArchiveCar(carId: String) {
        viewModelScope.launch { carDao.toggleArchive(carId) }
    }

    fun deleteCar(carId: String) {
        viewModelScope.launch { carDao.deleteCarById(carId) }
    }

    fun updateCar(car: Car) {
        viewModelScope.launch { carDao.updateCar(CarEntity.fromModel(car)) }
    }

    fun addCar(car: Car) {
        viewModelScope.launch {
            carDao.insertCar(CarEntity.fromModel(car))
            val odo = car.odometer
            if (odo != null && odo > 0) {
                odometerLogDao.insertLog(
                    OdometerLogEntity(
                        id = UUID.randomUUID().toString(),
                        carId = car.id,
                        odometer = odo,
                        timestamp = System.currentTimeMillis(),
                        source = "INITIAL"
                    )
                )
            }
        }
    }

    fun addMaintenanceRecord(record: MaintenanceRecord) {
        viewModelScope.launch {
            recordDao.insertRecord(MaintenanceRecordEntity.fromModel(record))
            val car = carDao.getCarById(record.carId)
            if (car != null && (car.odometer == null || record.odometer > car.odometer)) {
                carDao.updateOdometer(record.carId, record.odometer)
            }
            if (record.odometer > 0) {
                val ts = try {
                    LocalDate.parse(record.date.take(10))
                        .atStartOfDay(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                } catch (_: Exception) {
                    System.currentTimeMillis()
                }
                odometerLogDao.insertLog(
                    OdometerLogEntity(
                        id = "rec_${record.id}",
                        carId = record.carId,
                        odometer = record.odometer,
                        timestamp = ts,
                        source = "MAINTENANCE"
                    )
                )
            }
        }
    }

    fun deleteMaintenanceRecord(recordId: String) {
        viewModelScope.launch {
            recordDao.deleteRecordById(recordId)
            _toastMessage.emit("Deleted maintenance record")
        }
    }

    fun syncCarOdometer(car: Car, forceWake: Boolean = false) = telemetryController.syncCarOdometer(car, forceWake)
    fun syncWallConnectorCharging() = telemetryController.syncWallConnectorCharging()
    fun syncWorkCharging() = telemetryController.syncWorkCharging()
    fun syncPublicCharging() = telemetryController.syncPublicCharging()
    fun handleOAuthCallback(uri: Uri) = telemetryController.handleOAuthCallback(uri)

    suspend fun generateVehicleAiImage(
        year: Int,
        make: String,
        model: String,
        color: String,
        trim: String? = null,
        environment: String? = null
    ): Result<ByteArray> {
        val prompt = geminiAiService.buildVehiclePrompt(
            year = year,
            make = make,
            model = model,
            color = color,
            trim = trim,
            environment = environment ?: "clean paved driveway"
        )
        return geminiAiService.generateVehicleImage(prompt)
    }

    fun saveCustomVehicleImage(car: Car, imageBytes: ByteArray, onComplete: ((Car) -> Unit)? = null) {
        viewModelScope.launch {
            vehicleImageRepository.saveCustomImage(car, imageBytes)
                .onSuccess { updatedCar ->
                    _toastMessage.emit("Updated photo for ${car.displayName}")
                    onComplete?.invoke(updatedCar)
                }.onFailure { _toastMessage.emit("Couldn't save photo") }
        }
    }

    fun saveVehicleImageFromUri(car: Car, uri: Uri, onComplete: ((Car) -> Unit)? = null) {
        viewModelScope.launch {
            vehicleImageRepository.saveImageFromUri(car, uri)
                .onSuccess { updatedCar ->
                    _toastMessage.emit("Updated photo for ${car.displayName}")
                    onComplete?.invoke(updatedCar)
                }.onFailure { _toastMessage.emit("Couldn't import photo") }
        }
    }

    fun resetVehicleImage(car: Car, onComplete: ((Car) -> Unit)? = null) {
        viewModelScope.launch {
            vehicleImageRepository.resetToDefaultImage(car)
                .onSuccess { updatedCar ->
                    _toastMessage.emit("Reset photo for ${car.displayName}")
                    onComplete?.invoke(updatedCar)
                }.onFailure { _toastMessage.emit("Couldn't reset photo") }
        }
    }
}
