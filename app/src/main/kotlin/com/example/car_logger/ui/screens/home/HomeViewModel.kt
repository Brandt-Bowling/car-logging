package com.example.car_logger.ui.screens.home

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.car_logger.data.activity.ActivityCategory
import com.example.car_logger.data.activity.ActivityFeedFilter
import com.example.car_logger.data.activity.ActivityFeedResult
import com.example.car_logger.data.activity.ActivityFeedStreams
import com.example.car_logger.data.activity.combineActivityFeed
import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.FuelFillUpCalculator
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.insights.ScheduledServiceCalculator
import com.example.car_logger.data.insights.ScheduledServiceItem
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.UriContentReader
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.dao.ComparisonBenchmarkDao
import com.example.car_logger.data.local.dao.FuelFillUpDao
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.dao.TireDao
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.data.vehicle.ComparisonVehicleSelection
import com.example.car_logger.data.vehicle.VehicleImageRepository
import com.example.car_logger.services.ChargingSessionActionService
import com.example.car_logger.services.ComparisonBenchmarkService
import com.example.car_logger.services.FuelEconomyMenuOption
import com.example.car_logger.services.FuelFillUpPersistenceService
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.ParsedChargerImportResult
import com.example.car_logger.services.ParsedFuelReceiptDraft
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.services.UtilityBillSaveRequest
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerUiState
import com.example.car_logger.ui.screens.home.tabs.insights.UtilityBillSheetMode
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class HomeToastMessage(
    val id: Long,
    val message: String
)

@Immutable
data class FuelFillUpSheetState(
    val editingFillUp: FuelFillUp? = null,
    val draft: FuelFillUp? = null,
    val initialCarId: String? = null,
    val attachmentPath: String? = editingFillUp?.localReceiptPath ?: draft?.localReceiptPath,
    val stagedLocalReceiptPaths: Set<String> = emptySet()
)

class HomeViewModel(
    private val carDao: CarDao,
    private val recordDao: MaintenanceRecordDao,
    private val tireDao: TireDao,
    internal val odometerLogDao: OdometerLogDao,
    internal val utilityBillDao: UtilityBillDao,
    internal val chargingSessionDao: ChargingSessionDao,
    internal val gasPriceSnapshotDao: GasPriceSnapshotDao,
    internal val fuelFillUpDao: FuelFillUpDao,
    private val comparisonBenchmarkDao: ComparisonBenchmarkDao,
    internal val preferencesManager: PreferencesManager,
    internal val odometerSyncService: OdometerSyncService,
    internal val vehicleImageRepository: VehicleImageRepository,
    internal val localReceiptAttachmentRepository: LocalReceiptAttachmentRepository,
    internal val geminiAiService: GeminiAiService,
    private val uriContentReader: UriContentReader,
    private val comparisonVehicleCatalog: ComparisonVehicleCatalog,
    internal val gasPriceSyncService: GasPriceSyncService,
    private val syncSchedulerController: SyncSchedulerController
) : ViewModel() {

    private var initialTelemetryChecked = false
    private val fuelPersistenceService = FuelFillUpPersistenceService(
        carDao = carDao,
        fuelFillUpDao = fuelFillUpDao,
        odometerLogDao = odometerLogDao,
        localReceiptAttachmentRepository = localReceiptAttachmentRepository
    )
    private val chargingActionService = ChargingSessionActionService(chargingSessionDao)
    private val comparisonBenchmarkService = ComparisonBenchmarkService(
        carDao = carDao,
        comparisonBenchmarkDao = comparisonBenchmarkDao
    )

    private val nextToastId = AtomicLong(1L)
    private val _pendingToasts = MutableStateFlow<List<HomeToastMessage>>(emptyList())
    val pendingToasts: StateFlow<List<HomeToastMessage>> = _pendingToasts.asStateFlow()

    private fun enqueueToast(message: String) {
        _pendingToasts.update { queue ->
            queue + HomeToastMessage(id = nextToastId.getAndIncrement(), message = message)
        }
    }

    fun consumeToast(id: Long) {
        _pendingToasts.update { queue -> queue.filterNot { it.id == id } }
    }

    private val _currentTab = MutableStateFlow(GarageNavigationTab.GARAGE)
    val currentTab: StateFlow<GarageNavigationTab> = _currentTab.asStateFlow()

    private val _isSpeedDialOpen = MutableStateFlow(false)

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

    val homeFabState: StateFlow<HomeFabState> = combine(cars, currentTab) { carList, tab ->
        HomeFabResolver.resolve(carList, tab)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        HomeFabResolver.resolve(emptyList(), GarageNavigationTab.GARAGE)
    )

    val isSpeedDialOpen: StateFlow<Boolean> = combine(_isSpeedDialOpen, homeFabState) { open, fab ->
        open && fab.isVisible && !fab.directAddVehicleOnTap
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val allRecords: StateFlow<List<MaintenanceRecord>> = recordDao.getAllRecords().map { entities ->
        entities.map { it.toModel() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allFuelFillUps: StateFlow<List<FuelFillUp>> = fuelFillUpDao.getAllFillUps().map { entities ->
        entities.map { it.toModel() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activityVehicleFilter = MutableStateFlow<String?>(null)
    private val _activityCategory = MutableStateFlow(ActivityCategory.ALL)
    private val _activitySelectedYear = MutableStateFlow<Int?>(null)

    private val _activityOnlyAttachments = MutableStateFlow(false)
    val activityOnlyAttachments: StateFlow<Boolean> = _activityOnlyAttachments.asStateFlow()

    private val _activitySearchQuery = MutableStateFlow("")
    val activitySearchQuery: StateFlow<String> = _activitySearchQuery.asStateFlow()

    private val activityFilterFlow = combine(
        combine(_activityVehicleFilter, _activityCategory, _activitySelectedYear, ::Triple),
        combine(_activityOnlyAttachments, _activitySearchQuery, ::Pair)
    ) { (carId, category, year), (onlyAttachments, query) ->
        ActivityFeedFilter(
            selectedCarId = carId,
            category = category,
            selectedYear = year,
            onlyAttachments = onlyAttachments,
            searchQuery = query
        )
    }

    val activityFeed: StateFlow<ActivityFeedResult> = combineActivityFeed(
        streams = ActivityFeedStreams(
            cars = cars,
            records = allRecords,
            fuelFillUps = allFuelFillUps,
            chargingSessions = chargingSessionDao.getAllSessions(),
            tires = tireDao.getAllTires().map { entities -> entities.map { it.toModel() } },
            odometerLogs = odometerLogDao.getAllLogs(),
            utilityBills = utilityBillDao.getAllBills(),
            defaultElectricityRate = preferencesManager.defaultElectricityRateFlow,
            useCustomElectricityRate = preferencesManager.useCustomElectricityRateFlow
        ),
        filterFlow = activityFilterFlow
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActivityFeedResult.EMPTY)

    private val _fuelFillUpSheetState = MutableStateFlow<FuelFillUpSheetState?>(null)
    val fuelFillUpSheetState: StateFlow<FuelFillUpSheetState?> = _fuelFillUpSheetState.asStateFlow()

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

    private val _isSyncingGasPrice = MutableStateFlow(false)

    private val comparisonCatalogController = ComparisonCatalogController(
        scope = viewModelScope,
        comparisonVehicleCatalog = comparisonVehicleCatalog
    )

    val comparisonPickerState: StateFlow<ComparisonVehiclePickerUiState> =
        comparisonCatalogController.comparisonPickerState

    private val electricityImportController = ElectricityImportController(
        scope = viewModelScope,
        utilityBillDao = utilityBillDao,
        chargingSessionDao = chargingSessionDao,
        preferencesManager = preferencesManager,
        geminiAiService = geminiAiService,
        uriContentReader = uriContentReader,
        emitToast = { enqueueToast(it) }
    )

    private val telemetryController = HomeTelemetryController(
        scope = viewModelScope,
        carDao = carDao,
        preferencesManager = preferencesManager,
        odometerSyncService = odometerSyncService,
        cars = cars,
        insightsGranularity = insightsGranularity,
        insightsPeriodOffset = insightsPeriodOffset,
        tryEmitToast = { enqueueToast(it) },
        emitToast = { enqueueToast(it) }
    )

    private val smartDocumentScanController = SmartDocumentScanController(
        scope = viewModelScope,
        preferencesManager = preferencesManager,
        uriContentReader = uriContentReader,
        geminiAiService = geminiAiService,
        localReceiptAttachmentRepository = localReceiptAttachmentRepository,
        electricityImportController = electricityImportController,
        onOpenFuelDraft = { parsedFuel, matchedCarId, stagedPath ->
            openScannedFuelDraft(parsedFuel, matchedCarId, stagedPath)
        }
    )

    val insightsChargingVenue: StateFlow<ChargingVenue> = electricityImportController.insightsChargingVenue
    val isParsingElectricityFile: StateFlow<Boolean> = electricityImportController.isParsingElectricityFile
    val utilityBillSheetMode: StateFlow<UtilityBillSheetMode> = electricityImportController.utilityBillSheetMode
    val pendingChargerImport: StateFlow<ParsedChargerImportResult?> = electricityImportController.pendingChargerImport
    val showChargerUsageSheet: StateFlow<Boolean> = electricityImportController.showChargerUsageSheet

    val isScanningDocument: StateFlow<Boolean> = smartDocumentScanController.isScanningDocument
    val smartScanFallbackState: StateFlow<SmartScanFallbackState?> = smartDocumentScanController.smartScanFallbackState
    val pendingScannedServiceDraft: StateFlow<PendingScannedServiceDraft?> =
        smartDocumentScanController.pendingScannedServiceDraft

    private data class PricingPreferences(
        val gasPrice: Float,
        val baselineMpg: Float,
        val defaultElectricityRate: Float,
        val useCustomElectricityRate: Boolean,
        val winterMpgAdjustmentEnabled: Boolean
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

    private data class GasPriceCalcPrefs(
        val useCustomGasPrice: Boolean,
        val stateCode: String?,
        val lastSyncTimeMs: Long,
        val lastSyncStatus: String?
    )

    private val gasPricePreferencesFlow = combine(
        gasPriceSnapshotDao.getAllSnapshots(),
        combine(
            preferencesManager.useCustomGasPriceFlow,
            preferencesManager.gasPriceStateCodeFlow,
            preferencesManager.lastGasPriceSyncTimeMsFlow,
            preferencesManager.lastGasPriceSyncStatusFlow,
            ::GasPriceCalcPrefs
        ),
        combine(_isSyncingGasPrice, preferencesManager.oilPriceApiKeyFlow, ::Pair)
    ) { snapshots, calcPrefs, (isSyncing, apiKey) ->
        GasPricePreferencesState(
            snapshots = snapshots,
            useCustomGasPrice = calcPrefs.useCustomGasPrice,
            stateCode = calcPrefs.stateCode,
            lastSyncTimeMs = calcPrefs.lastSyncTimeMs,
            lastSyncStatus = calcPrefs.lastSyncStatus,
            isSyncing = isSyncing,
            oilPriceApiKeyConfigured = !apiKey.isNullOrBlank()
        )
    }

    private data class InsightsDataTables(
        val bills: List<UtilityBillEntity>,
        val sessions: List<ChargingSessionEntity>,
        val fillUps: List<FuelFillUpEntity>,
        val benchmarks: List<ComparisonBenchmarkEntity>
    )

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
                preferencesManager.winterMpgAdjustmentEnabledFlow,
                ::PricingPreferences
            ),
            gasPricePreferencesFlow,
            ::Pair
        ),
        combine(
            utilityBillDao.getAllBills(),
            chargingSessionDao.getAllSessions(),
            fuelFillUpDao.getAllFillUps(),
            comparisonBenchmarkDao.getAllBenchmarks(),
            ::InsightsDataTables
        )
    ) { carList, logs, (gran, selectedCar, offset), (pricing, gasState), tables ->
        InsightsCalculationEngine.computeUiState(
            cars = carList,
            allLogs = logs,
            granularity = gran,
            selectedCarId = selectedCar,
            gasPrice = pricing.gasPrice,
            baselineMpg = pricing.baselineMpg,
            periodOffset = offset,
            utilityBills = tables.bills,
            chargingSessions = tables.sessions,
            defaultElectricityRate = pricing.defaultElectricityRate,
            useCustomElectricityRate = pricing.useCustomElectricityRate,
            gasPriceSnapshots = gasState.snapshots,
            useCustomGasPrice = gasState.useCustomGasPrice,
            gasPriceStateCode = gasState.stateCode,
            fuelFillUps = tables.fillUps,
            winterMpgAdjustmentEnabled = pricing.winterMpgAdjustmentEnabled,
            comparisonBenchmarks = tables.benchmarks.map { it.toModel() }
        ).copy(
            lastGasPriceSyncTimeMs = gasState.lastSyncTimeMs.takeIf { it > 0L },
            lastGasPriceSyncStatus = gasState.lastSyncStatus,
            isSyncingGasPrice = gasState.isSyncing,
            oilPriceApiKeyConfigured = gasState.oilPriceApiKeyConfigured
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InsightsUiState())

    fun setInsightsChargingVenue(venue: ChargingVenue) = electricityImportController.setInsightsChargingVenue(venue)
    fun openManualUtilityBillSheet() = electricityImportController.openManualUtilityBillSheet()
    fun openEditUtilityBillSheet(bill: UtilityBillEntity) = electricityImportController.openEditUtilityBillSheet(bill)
    fun dismissUtilityBillSheet() = electricityImportController.dismissUtilityBillSheet()
    fun openManualChargerUsageSheet() = electricityImportController.openManualChargerUsageSheet()
    fun dismissChargerUsageSheet() = electricityImportController.dismissChargerUsageSheet()
    fun parseUtilityBillUri(uri: Uri) = electricityImportController.parseUtilityBillUri(uri)
    fun parseChargerUsageUri(uri: Uri) = electricityImportController.parseChargerUsageUri(uri)

    fun saveUtilityBill(request: UtilityBillSaveRequest) = electricityImportController.saveUtilityBill(request)

    fun saveChargingSessions(sessions: List<ChargingSessionEntity>, skippedFromUi: Int) = electricityImportController.saveChargingSessions(sessions, skippedFromUi)

    fun undoLastChargingUpload(reopenForRetag: Boolean = false) = electricityImportController.undoLastChargingUpload(reopenForRetag)

    fun deleteUtilityBill(billId: String) = electricityImportController.deleteUtilityBill(billId)
    fun deleteChargingSession(sessionId: String) = electricityImportController.deleteChargingSession(sessionId)
    fun reassignChargingSessionVenue(sessionId: String, venue: ChargingVenue) = electricityImportController.reassignChargingSessionVenue(sessionId, venue)
    fun updateDefaultElectricityRate(rate: Float) = electricityImportController.updateDefaultElectricityRate(rate)
    fun useSavedBillRate() = electricityImportController.useSavedBillRate()
    fun updateChargingSessionDirectCost(sessionId: String, newCost: Double) = electricityImportController.updateChargingSessionDirectCost(sessionId, newCost)

    fun reassignChargingSessionCar(sessionId: String, targetCarId: String?) {
        viewModelScope.launch {
            chargingActionService.reassignCar(sessionId, targetCarId, cars.value)?.let { enqueueToast(it) }
        }
    }

    fun setActivityVehicleFilter(carId: String?) {
        _activityVehicleFilter.value = carId
    }

    fun setActivityCategory(category: ActivityCategory) {
        _activityCategory.value = category
    }

    fun setActivitySelectedYear(year: Int?) {
        _activitySelectedYear.value = year
    }

    fun setActivityOnlyAttachments(onlyAttachments: Boolean) {
        _activityOnlyAttachments.value = onlyAttachments
    }

    fun setActivitySearchQuery(query: String) {
        _activitySearchQuery.value = query
    }

    fun clearActivityFilters() {
        _activityCategory.value = ActivityCategory.ALL
        _activitySelectedYear.value = null
        _activityOnlyAttachments.value = false
        _activitySearchQuery.value = ""
    }

    fun deleteTire(tire: Tire) {
        viewModelScope.launch {
            tireDao.deleteTire(TireEntity.fromModel(tire))
            enqueueToast("Deleted tire set")
        }
    }

    fun deleteOdometerLog(logId: String) {
        viewModelScope.launch {
            odometerLogDao.deleteLogById(logId)
            enqueueToast("Deleted odometer reading")
        }
    }

    fun scanDocumentUri(uri: Uri) = smartDocumentScanController.scanDocumentUri(uri, cars.value)

    fun selectFallbackServiceRecord() = smartDocumentScanController.selectFallbackServiceRecord(cars.value)

    fun selectFallbackFuelFillUp() = smartDocumentScanController.selectFallbackFuelFillUp(cars.value)

    fun selectFallbackUtilityBill() = smartDocumentScanController.selectFallbackUtilityBill()

    fun selectFallbackChargingSession() = smartDocumentScanController.selectFallbackChargingSession()

    fun dismissSmartScanFallback() = smartDocumentScanController.dismissFallback()

    fun openSettingsFromSmartScanFallback() {
        smartDocumentScanController.dismissFallback()
        setTab(GarageNavigationTab.SETTINGS)
    }

    fun dismissPendingServiceDraft() = smartDocumentScanController.dismissPendingServiceDraft()

    fun saveScannedServiceRecord(record: MaintenanceRecord) {
        smartDocumentScanController.consumePendingServiceDraftOnSave()
        addMaintenanceRecord(record)
    }

    fun openManualFuelFillUpSheet(initialCarId: String? = null) {
        val activeGasCars = cars.value.filter { !it.isArchived && !it.isEv }
        val resolvedCarId = initialCarId?.takeIf { id -> activeGasCars.any { it.id == id } }
            ?: activeGasCars.firstOrNull()?.id
        _fuelFillUpSheetState.value = FuelFillUpSheetState(
            editingFillUp = null,
            draft = null,
            initialCarId = resolvedCarId,
            attachmentPath = null,
            stagedLocalReceiptPaths = emptySet()
        )
    }

    fun openEditFuelFillUpSheet(fillUp: FuelFillUp) {
        _fuelFillUpSheetState.value = FuelFillUpSheetState(
            editingFillUp = fillUp,
            draft = null,
            initialCarId = fillUp.carId,
            attachmentPath = fillUp.localReceiptPath,
            stagedLocalReceiptPaths = emptySet()
        )
    }

    fun attachReceiptToOpenFuelSheet(uri: Uri) {
        if (_fuelFillUpSheetState.value == null) return
        viewModelScope.launch {
            val savedPath = localReceiptAttachmentRepository.saveReceiptFromUri(prefix = "fuel", uri = uri).getOrNull()
            if (savedPath.isNullOrBlank()) {
                enqueueToast("Couldn't attach receipt")
                return@launch
            }
            val current = _fuelFillUpSheetState.value
            if (current == null) {
                localReceiptAttachmentRepository.deleteReceipt(savedPath)
                return@launch
            }
            val replacedStaged = current.attachmentPath?.takeIf { it in current.stagedLocalReceiptPaths }
            _fuelFillUpSheetState.value = current.copy(
                attachmentPath = savedPath,
                stagedLocalReceiptPaths = (current.stagedLocalReceiptPaths - setOfNotNull(replacedStaged)) + savedPath
            )
            if (replacedStaged != null && replacedStaged != savedPath) {
                localReceiptAttachmentRepository.deleteReceipt(replacedStaged)
            }
        }
    }

    fun removeAttachmentFromOpenFuelSheet() {
        val current = _fuelFillUpSheetState.value ?: return
        val removed = current.attachmentPath
        val removedStaged = removed?.takeIf { it in current.stagedLocalReceiptPaths }
        _fuelFillUpSheetState.value = current.copy(
            attachmentPath = null,
            stagedLocalReceiptPaths = current.stagedLocalReceiptPaths - setOfNotNull(removedStaged)
        )
        if (removedStaged != null) {
            viewModelScope.launch {
                localReceiptAttachmentRepository.deleteReceipt(removedStaged)
            }
        }
    }

    fun dismissFuelFillUpSheet() {
        val current = _fuelFillUpSheetState.value ?: return
        _fuelFillUpSheetState.value = null
        if (current.stagedLocalReceiptPaths.isNotEmpty()) {
            viewModelScope.launch {
                current.stagedLocalReceiptPaths.forEach { path ->
                    localReceiptAttachmentRepository.deleteReceipt(path)
                }
            }
        }
    }

    private fun openScannedFuelDraft(
        parsed: ParsedFuelReceiptDraft,
        matchedGasCarId: String?,
        stagedPath: String?
    ) {
        val activeGasCars = cars.value.filter { !it.isArchived && !it.isEv }
        val resolvedCarId = matchedGasCarId?.takeIf { id -> activeGasCars.any { it.id == id } }
            ?: activeGasCars.firstOrNull()?.id
            ?: ""
        val matchedCar = activeGasCars.firstOrNull { it.id == resolvedCarId }
        val draft = FuelFillUpCalculator.buildDraftFromScan(
            parsed = parsed,
            resolvedCarId = resolvedCarId,
            fallbackCarOdometer = matchedCar?.odometer,
            localReceiptPath = stagedPath
        )
        _fuelFillUpSheetState.value = FuelFillUpSheetState(
            editingFillUp = null,
            draft = draft,
            initialCarId = resolvedCarId.ifBlank { null },
            attachmentPath = stagedPath,
            stagedLocalReceiptPaths = setOfNotNull(stagedPath)
        )
    }

    fun saveFuelFillUp(fillUp: FuelFillUp) {
        val current = _fuelFillUpSheetState.value
        _fuelFillUpSheetState.value = null
        viewModelScope.launch {
            current?.stagedLocalReceiptPaths
                ?.filter { it != fillUp.localReceiptPath }
                ?.forEach { orphaned -> localReceiptAttachmentRepository.deleteReceipt(orphaned) }
            fuelPersistenceService.saveFillUp(fillUp)
            enqueueToast("Saved fuel fill-up")
        }
    }

    fun deleteFuelFillUp(fillUpId: String) {
        val current = _fuelFillUpSheetState.value
        _fuelFillUpSheetState.value = null
        viewModelScope.launch {
            current?.stagedLocalReceiptPaths?.forEach { orphaned ->
                localReceiptAttachmentRepository.deleteReceipt(orphaned)
            }
            fuelPersistenceService.deleteFillUp(fillUpId)
            enqueueToast("Deleted fuel fill-up")
        }
    }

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
        viewModelScope.launch {
            GasPriceSyncService.updateStateCodeAndScheduleSync(
                stateCode = code,
                preferencesManager = preferencesManager,
                syncSchedulerController = syncSchedulerController
            )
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
                val result = gasPriceSyncService.syncTodayWithTrialBackfill()
                enqueueToast(GasPriceSyncService.formatSyncResultMessage(result))
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isSyncingGasPrice.value = false
            }
        }
    }

    fun updateComparisonBaselineMpg(mpg: Float) {
        val sanitized = mpg.takeIf { it.isFinite() && it > 0f } ?: return
        viewModelScope.launch { preferencesManager.setBaselineMpg(sanitized) }
    }

    fun setWinterMpgAdjustmentEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setWinterMpgAdjustmentEnabled(enabled) }
    }

    fun updateVehicleComparisonVehicle(
        carId: String,
        selection: ComparisonVehicleSelection
    ) {
        updateVehicleComparisonVehicle(
            carId = carId,
            name = selection.name,
            mpg = selection.mpg,
            year = selection.year,
            source = selection.source.storageValue,
            powertrain = selection.powertrain.storageValue,
            winterLossPct = selection.winterLossPct,
            electricMiPerKwh = selection.electricMiPerKwh,
            evMileSharePct = selection.evMileSharePct
        )
    }

    fun updateVehicleComparisonVehicle(
        carId: String,
        name: String,
        mpg: Float,
        year: Int?,
        source: String,
        powertrain: String? = ComparisonPowertrain.inferFromText(name).storageValue,
        winterLossPct: Float? = null,
        electricMiPerKwh: Float? = null,
        evMileSharePct: Int? = null
    ) {
        val trimmedName = name.trim().takeIf { it.isNotEmpty() } ?: return
        val clampedMpg = mpg.takeIf { it > 0f } ?: return
        val sanitizedPowertrain = ComparisonPowertrain.fromStorageValue(powertrain)
            ?: ComparisonPowertrain.inferFromText(trimmedName)
        val sanitizedWinterLoss = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(winterLossPct)
        viewModelScope.launch {
            comparisonBenchmarkService.setPrimaryBenchmark(
                com.example.car_logger.services.PrimaryBenchmarkRequest(
                    carId = carId,
                    name = trimmedName,
                    mpg = clampedMpg,
                    year = year,
                    rawSource = source,
                    powertrain = sanitizedPowertrain,
                    winterLossPct = sanitizedWinterLoss,
                    electricMiPerKwh = electricMiPerKwh,
                    evMileSharePct = evMileSharePct
                )
            )
        }
    }

    fun updateVehicleComparisonWinterSettings(
        carId: String,
        powertrain: ComparisonPowertrain,
        winterLossPct: Float?
    ) {
        val sanitizedLoss = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(winterLossPct)
        viewModelScope.launch {
            comparisonBenchmarkService.updatePrimaryWinterSettings(
                carId = carId,
                powertrain = powertrain,
                winterLossPct = sanitizedLoss
            )
        }
    }

    fun updatePhevEvSharePct(
        carId: String,
        benchmarkId: String,
        evMileSharePct: Int
    ) {
        val clamped = evMileSharePct.coerceIn(
            com.example.car_logger.data.model.ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
            com.example.car_logger.data.model.ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
        )
        viewModelScope.launch {
            comparisonBenchmarkService.updateBenchmarkEvSharePct(
                carId = carId,
                benchmarkId = benchmarkId,
                evMileSharePct = clamped
            )
        }
    }

    fun addComparisonBenchmark(
        carId: String,
        selection: ComparisonVehicleSelection
    ) {
        viewModelScope.launch {
            when (comparisonBenchmarkService.addBenchmark(carId, selection)) {
                com.example.car_logger.services.BenchmarkMutationResult.DUPLICATE ->
                    enqueueToast("Already in comparison lineup")
                com.example.car_logger.services.BenchmarkMutationResult.INVALID_INPUT ->
                    enqueueToast("Enter a valid vehicle name and MPG")
                else -> Unit
            }
        }
    }

    fun swapComparisonBenchmark(
        carId: String,
        targetBenchmarkId: String,
        selection: ComparisonVehicleSelection
    ) {
        viewModelScope.launch {
            when (comparisonBenchmarkService.swapBenchmark(carId, targetBenchmarkId, selection)) {
                com.example.car_logger.services.BenchmarkMutationResult.INVALID_INPUT ->
                    enqueueToast("Enter a valid vehicle name and MPG")
                else -> Unit
            }
        }
    }

    fun removeComparisonBenchmark(
        carId: String,
        targetBenchmarkId: String
    ) {
        viewModelScope.launch {
            when (comparisonBenchmarkService.removeBenchmark(carId, targetBenchmarkId)) {
                com.example.car_logger.services.BenchmarkMutationResult.MINIMUM_ONE_REQUIRED ->
                    enqueueToast("Keep at least one comparison vehicle")
                else -> Unit
            }
        }
    }

    fun applyComparisonPresetPack(
        carId: String,
        pack: com.example.car_logger.services.ComparisonPresetPack
    ) {
        viewModelScope.launch {
            comparisonBenchmarkService.applyPresetPack(carId, pack)
        }
    }

    fun addComparisonArchetype(
        carId: String,
        powertrain: ComparisonPowertrain
    ) {
        viewModelScope.launch {
            when (comparisonBenchmarkService.addArchetype(carId, powertrain)) {
                com.example.car_logger.services.BenchmarkMutationResult.NO_CANDIDATE_AVAILABLE ->
                    enqueueToast("All preset ${powertrain.displayLabel} vehicles are already added")
                else -> Unit
            }
        }
    }

    fun resetComparisonBenchmarks(carId: String) {
        viewModelScope.launch {
            comparisonBenchmarkService.resetToDefault(carId)
        }
    }

    fun clearVehicleComparisonVehicle(carId: String) {
        viewModelScope.launch {
            comparisonBenchmarkService.clearBenchmarks(carId)
        }
    }

    fun openComparisonVehiclePicker() = comparisonCatalogController.openComparisonVehiclePicker()
    fun searchComparisonCatalog(query: String) = comparisonCatalogController.searchComparisonCatalog(query)
    fun openLiveComparisonLookup() = comparisonCatalogController.openLiveComparisonLookup()
    fun selectLiveComparisonYear(year: Int) = comparisonCatalogController.selectLiveComparisonYear(year)
    fun selectLiveComparisonMake(make: String) = comparisonCatalogController.selectLiveComparisonMake(make)
    fun selectLiveComparisonModel(model: String) = comparisonCatalogController.selectLiveComparisonModel(model)
    fun selectLiveComparisonOption(option: FuelEconomyMenuOption) = comparisonCatalogController.selectLiveComparisonOption(option)
    fun retryLiveComparisonLookup() = comparisonCatalogController.retryLiveComparisonLookup()

    fun setTab(tab: GarageNavigationTab) {
        _currentTab.value = tab
        _isSpeedDialOpen.value = false
    }

    fun toggleSpeedDial() {
        val fabState = HomeFabResolver.resolve(cars.value, _currentTab.value)
        if (!fabState.isVisible || fabState.directAddVehicleOnTap) {
            _isSpeedDialOpen.value = false
            return
        }
        _isSpeedDialOpen.value = !_isSpeedDialOpen.value
    }

    fun closeSpeedDial() {
        _isSpeedDialOpen.value = false
    }

    fun updateGarageName(newName: String) {
        viewModelScope.launch { preferencesManager.setGarageName(newName) }
    }

    fun toggleArchiveCar(carId: String) {
        _isSpeedDialOpen.value = false
        viewModelScope.launch { carDao.toggleArchive(carId) }
    }

    fun deleteCar(carId: String) {
        _isSpeedDialOpen.value = false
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
            val previous = recordDao.getRecordById(record.id)
            if (previous != null &&
                !previous.localReceiptPath.isNullOrBlank() &&
                previous.localReceiptPath != record.localReceiptPath
            ) {
                localReceiptAttachmentRepository.deleteReceipt(previous.localReceiptPath)
            }
            recordDao.insertRecord(MaintenanceRecordEntity.fromModel(record))
            val car = carDao.getCarById(record.carId)
            if (car != null && (car.odometer == null || record.odometer > car.odometer)) {
                carDao.updateOdometer(record.carId, record.odometer)
            }
            if (record.odometer > 0) {
                val ts = FuelFillUpCalculator.parseIsoDateToEpochMs(record.date)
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
            val existing = recordDao.getRecordById(recordId)
            recordDao.deleteRecordById(recordId)
            localReceiptAttachmentRepository.deleteReceipt(existing?.localReceiptPath)
            enqueueToast("Deleted service record")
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
                    enqueueToast("Updated photo for ${car.displayName}")
                    onComplete?.invoke(updatedCar)
                }.onFailure { enqueueToast("Couldn't save photo") }
        }
    }

    fun saveVehicleImageFromUri(car: Car, uri: Uri, onComplete: ((Car) -> Unit)? = null) {
        viewModelScope.launch {
            vehicleImageRepository.saveImageFromUri(car, uri)
                .onSuccess { updatedCar ->
                    enqueueToast("Updated photo for ${car.displayName}")
                    onComplete?.invoke(updatedCar)
                }.onFailure { enqueueToast("Couldn't import photo") }
        }
    }

    fun resetVehicleImage(car: Car, onComplete: ((Car) -> Unit)? = null) {
        viewModelScope.launch {
            vehicleImageRepository.resetToDefaultImage(car)
                .onSuccess { updatedCar ->
                    enqueueToast("Reset photo for ${car.displayName}")
                    onComplete?.invoke(updatedCar)
                }.onFailure { enqueueToast("Couldn't reset photo") }
        }
    }
}
