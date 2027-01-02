package com.example.car_logger.ui.screens.vehicledetails

import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.car_logger.data.activity.ActivityCategory
import com.example.car_logger.data.activity.ActivityFeedFilter
import com.example.car_logger.data.activity.ActivityFeedResult
import com.example.car_logger.data.activity.ActivityFeedStreams
import com.example.car_logger.data.activity.combineActivityFeed
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.FuelMetricsCalculator
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.VehicleCostHistory
import com.example.car_logger.data.insights.VehicleCostHistoryCalculator
import com.example.car_logger.data.insights.VehicleFuelMetrics
import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.dao.ComparisonBenchmarkDao
import com.example.car_logger.data.local.dao.FuelFillUpDao
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.dao.GloveboxDao
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.dao.TireDao
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.GloveboxEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.Glovebox
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.data.model.TireRotationCalculator
import com.example.car_logger.data.vehicle.VehicleImageRepository
import com.example.car_logger.services.ChargingSessionActionService
import com.example.car_logger.services.DriveAuthState
import com.example.car_logger.services.DriveAuthorizationRequestResult
import com.example.car_logger.services.DriveFileItem
import com.example.car_logger.services.DriveReceiptSyncUseCase
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.OdometerSyncResult
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.ui.components.VehicleSubView
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoCalculator
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoState
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface VehicleDetailsEvent {
    data class LaunchConsent(val intentSender: IntentSender) : VehicleDetailsEvent
    data class ShowToast(val message: String) : VehicleDetailsEvent
}

class VehicleDetailsViewModel(
    val carId: String,
    initialCar: Car? = null,
    private val carDao: CarDao,
    private val recordDao: MaintenanceRecordDao,
    private val tireDao: TireDao,
    private val gloveboxDao: GloveboxDao,
    private val odometerLogDao: OdometerLogDao,
    private val utilityBillDao: UtilityBillDao,
    private val chargingSessionDao: ChargingSessionDao,
    private val gasPriceSnapshotDao: GasPriceSnapshotDao,
    private val fuelFillUpDao: FuelFillUpDao,
    private val preferencesManager: PreferencesManager,
    private val googleDriveService: GoogleDriveService,
    internal val odometerSyncService: OdometerSyncService,
    internal val vehicleImageRepository: VehicleImageRepository,
    internal val localReceiptAttachmentRepository: LocalReceiptAttachmentRepository,
    internal val geminiAiService: GeminiAiService,
    internal val driveReceiptSyncUseCase: DriveReceiptSyncUseCase,
    private val comparisonBenchmarkDao: ComparisonBenchmarkDao? = null,
    private val nowMsProvider: () -> Long = System::currentTimeMillis
) : ViewModel() {

    private val chargingActionService = ChargingSessionActionService(chargingSessionDao)

    val isSyncingOdometer: StateFlow<Boolean> = odometerSyncService.isSyncing
    val isDriveSignedIn: StateFlow<Boolean> = combine(
        googleDriveService.currentUser,
        googleDriveService.authState
    ) { user, authState ->
        authState is DriveAuthState.Connected || user != null
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val driveAccountEmail: StateFlow<String?> = combine(
        googleDriveService.currentUser,
        googleDriveService.authState
    ) { user, authState ->
        when (authState) {
            is DriveAuthState.Connected -> authState.account.email
            is DriveAuthState.ReauthorizationRequired -> authState.account?.email ?: user?.email
            DriveAuthState.Disconnected -> user?.email
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val isDriveReauthRequired: StateFlow<Boolean> = googleDriveService.authState
        .map { it is DriveAuthState.ReauthorizationRequired }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _events = Channel<VehicleDetailsEvent>(Channel.BUFFERED)
    val events: Flow<VehicleDetailsEvent> = _events.receiveAsFlow()

    val cooldownHoursFlow: StateFlow<Int> = preferencesManager.syncCooldownHoursFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        PreferencesManager.DEFAULT_COOLDOWN_HOURS
    )

    private val _currentSubView = MutableStateFlow(VehicleSubView.VEHICLE)
    val currentSubView: StateFlow<VehicleSubView> = _currentSubView.asStateFlow()

    private val _bentoGranularity = MutableStateFlow(InsightsTimeGranularity.WEEKLY)
    val bentoGranularity: StateFlow<InsightsTimeGranularity> = _bentoGranularity.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedYearFilter = MutableStateFlow<Int?>(null)
    val selectedYearFilter: StateFlow<Int?> = _selectedYearFilter.asStateFlow()

    private val _selectedActivityCategory = MutableStateFlow(ActivityCategory.ALL)

    private val _onlyActivityAttachments = MutableStateFlow(false)
    val onlyActivityAttachments: StateFlow<Boolean> = _onlyActivityAttachments.asStateFlow()

    private val _isSyncingDrive = MutableStateFlow(false)
    val isSyncingDrive: StateFlow<Boolean> = _isSyncingDrive.asStateFlow()

    val allCars: StateFlow<List<Car>> = carDao.getAllCars().map { list -> list.map { it.toModel() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOfNotNull(initialCar))

    val car: StateFlow<Car?> = carDao.observeCarById(carId).map { it?.toModel() }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        initialCar
    )

    val records: StateFlow<List<MaintenanceRecord>> = recordDao.getRecordsForCar(carId).map { list ->
        list.map { it.toModel() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fuelFillUps: StateFlow<List<FuelFillUp>> = fuelFillUpDao.getFillUpsForCar(carId).map { list ->
        list.map { it.toModel() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val costHistory: StateFlow<VehicleCostHistory> = combine(
        records,
        car,
        fuelFillUpDao.getFillUpsForCar(carId).map { list -> list.map { it.toModel() } }
    ) { recordsList, carItem, fillUps ->
        VehicleCostHistoryCalculator.calculate(
            records = recordsList,
            car = carItem,
            fuelFillUps = fillUps
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VehicleCostHistory(0.0, null, emptyList(), 0.0))

    val fuelMetrics: StateFlow<VehicleFuelMetrics?> = combine(car, fuelFillUps) { carItem, fillUps ->
        val target = carItem ?: return@combine null
        if (target.isEv) return@combine null
        FuelMetricsCalculator.computeFuelInsights(
            cars = listOf(target),
            selectedCarId = target.id,
            fillUps = fillUps,
            windowStartMs = null,
            windowEndMs = null
        ).vehicleMetrics.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private data class BentoPricingPrefs(
        val gasPrice: Float,
        val baselineMpg: Float,
        val defaultElectricityRate: Float,
        val useCustomElectricityRate: Boolean,
        val useCustomGasPrice: Boolean,
        val gasPriceStateCode: String?,
        val winterMpgAdjustmentEnabled: Boolean
    )

    val vehicleBentoState: StateFlow<VehicleInsightsBentoState> = combine(
        combine(
            car,
            allCars,
            odometerLogDao.getAllLogs(),
            ::Triple
        ),
        combine(records, costHistory, ::Pair),
        combine(
            utilityBillDao.getAllBills(),
            chargingSessionDao.getAllSessions(),
            gasPriceSnapshotDao.getAllSnapshots(),
            comparisonBenchmarkDao?.getAllBenchmarks() ?: kotlinx.coroutines.flow.flowOf(emptyList())
        ) { bills, sessions, snapshots, benchmarks ->
            Pair(Triple(bills, sessions, snapshots), benchmarks)
        },
        combine(
            combine(
                preferencesManager.gasPriceFlow,
                preferencesManager.baselineMpgFlow,
                preferencesManager.defaultElectricityRateFlow,
                preferencesManager.useCustomElectricityRateFlow,
                preferencesManager.winterMpgAdjustmentEnabledFlow
            ) { gasPrice, baselineMpg, defaultRate, useCustomRate, winterEnabled ->
                BentoPricingPrefs(
                    gasPrice = gasPrice,
                    baselineMpg = baselineMpg,
                    defaultElectricityRate = defaultRate,
                    useCustomElectricityRate = useCustomRate,
                    useCustomGasPrice = false,
                    gasPriceStateCode = null,
                    winterMpgAdjustmentEnabled = winterEnabled
                )
            },
            preferencesManager.useCustomGasPriceFlow,
            preferencesManager.gasPriceStateCodeFlow
        ) { base, useCustomGas, stateCode ->
            base.copy(
                useCustomGasPrice = useCustomGas,
                gasPriceStateCode = stateCode
            )
        }
    ) { (targetCar, garageCars, allLogs), (carRecords, carCostHistory), (utilityTriple, benchmarks), pricing ->
        val (bills, sessions, snapshots) = utilityTriple
        VehicleInsightsBentoCalculator.compute(
            targetCar = targetCar,
            allCars = garageCars,
            allLogs = allLogs,
            records = carRecords,
            costHistory = carCostHistory,
            utilityBills = bills,
            chargingSessions = sessions,
            gasPrice = pricing.gasPrice,
            baselineMpg = pricing.baselineMpg,
            defaultElectricityRate = pricing.defaultElectricityRate,
            useCustomElectricityRate = pricing.useCustomElectricityRate,
            nowMs = nowMsProvider(),
            gasPriceSnapshots = snapshots,
            useCustomGasPrice = pricing.useCustomGasPrice,
            gasPriceStateCode = pricing.gasPriceStateCode,
            winterMpgAdjustmentEnabled = pricing.winterMpgAdjustmentEnabled,
            comparisonBenchmarks = benchmarks.map { it.toModel() }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VehicleInsightsBentoState())

    private val activityFilterFlow = combine(
        combine(_selectedActivityCategory, _selectedYearFilter, ::Pair),
        combine(_onlyActivityAttachments, _searchQuery, ::Pair)
    ) { (category, year), (onlyAttachments, query) ->
        ActivityFeedFilter(
            selectedCarId = carId,
            category = category,
            selectedYear = year,
            onlyAttachments = onlyAttachments,
            searchQuery = query,
            strictCarScope = true
        )
    }

    private val activityCarsFlow = combine(allCars, car) { garageCars, currentCar ->
        if (currentCar != null && garageCars.none { it.id == currentCar.id }) {
            garageCars + currentCar
        } else {
            garageCars
        }
    }

    val activityFeed: StateFlow<ActivityFeedResult> = combineActivityFeed(
        streams = ActivityFeedStreams(
            cars = activityCarsFlow,
            records = records,
            fuelFillUps = fuelFillUps,
            chargingSessions = chargingSessionDao.getAllSessions(),
            tires = tireDao.getAllTiresForCar(carId).map { list -> list.map { it.toModel() } },
            odometerLogs = odometerLogDao.getLogsForCar(carId),
            utilityBills = utilityBillDao.getAllBills(),
            defaultElectricityRate = preferencesManager.defaultElectricityRateFlow,
            useCustomElectricityRate = preferencesManager.useCustomElectricityRateFlow
        ),
        filterFlow = activityFilterFlow
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActivityFeedResult.EMPTY)

    val filteredRecords: StateFlow<List<MaintenanceRecord>> =
        combine(records, searchQuery, selectedYearFilter) { recs, query, year ->
            recs.filter { rec ->
                val matchesSearch = query.isBlank() ||
                    rec.title.contains(query, ignoreCase = true) ||
                    rec.description?.contains(query, ignoreCase = true) == true
                val recYear = rec.date.take(4).toIntOrNull()
                val matchesYear = year == null || recYear == year
                matchesSearch && matchesYear
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTire: StateFlow<Tire?> = tireDao.getActiveTireForCar(carId).map { it?.toModel() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val glovebox: StateFlow<Glovebox?> = gloveboxDao.getGloveboxForCar(carId).map { it?.toModel() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setBentoGranularity(granularity: InsightsTimeGranularity) {
        _bentoGranularity.value = granularity
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedYearFilter(year: Int?) {
        _selectedYearFilter.value = year
    }

    fun setSelectedActivityCategory(category: ActivityCategory) {
        _selectedActivityCategory.value = category
    }

    fun setOnlyActivityAttachments(onlyAttachments: Boolean) {
        _onlyActivityAttachments.value = onlyAttachments
    }

    fun clearActivityFilters() {
        _selectedActivityCategory.value = ActivityCategory.ALL
        _selectedYearFilter.value = null
        _onlyActivityAttachments.value = false
        _searchQuery.value = ""
    }

    fun setSubView(subView: VehicleSubView) {
        _currentSubView.value = subView
    }

    suspend fun generateVehicleAiImage(
        color: String,
        trim: String? = null,
        environment: String? = null
    ): Result<ByteArray> {
        val c = car.value ?: return Result.failure(IllegalStateException("Vehicle data not loaded"))
        val prompt = geminiAiService.buildVehiclePrompt(
            year = c.year,
            make = c.make,
            model = c.model,
            color = color,
            trim = trim ?: c.trim,
            environment = environment ?: "clean paved driveway"
        )
        return geminiAiService.generateVehicleImage(prompt)
    }

    fun saveCustomVehicleImage(bytes: ByteArray, onComplete: ((Car) -> Unit)? = null) {
        val c = car.value ?: return
        viewModelScope.launch {
            vehicleImageRepository.saveCustomImage(c, bytes).onSuccess { onComplete?.invoke(it) }
        }
    }

    fun saveVehicleImageFromUri(uri: Uri, onComplete: ((Car) -> Unit)? = null) {
        val c = car.value ?: return
        viewModelScope.launch {
            vehicleImageRepository.saveImageFromUri(c, uri).onSuccess { onComplete?.invoke(it) }
        }
    }

    fun resetVehicleImage(onComplete: ((Car) -> Unit)? = null) {
        val c = car.value ?: return
        viewModelScope.launch {
            vehicleImageRepository.resetToDefaultImage(c).onSuccess { onComplete?.invoke(it) }
        }
    }

    fun toggleArchive() {
        viewModelScope.launch { carDao.toggleArchive(carId) }
    }

    fun updateCar(updatedCar: Car) {
        viewModelScope.launch { carDao.updateCar(CarEntity.fromModel(updatedCar)) }
    }

    fun updateOdometer(newOdometer: Int) {
        viewModelScope.launch {
            val prevOdo = carDao.getCarById(carId)?.odometer
            carDao.updateOdometer(carId, newOdometer)
            try {
                val latest = odometerLogDao.getLatestLogForCar(carId)
                val now = nowMsProvider()
                if (latest == null) {
                    if (prevOdo != null && prevOdo > 0 && prevOdo < newOdometer) {
                        odometerLogDao.insertLog(
                            OdometerLogEntity(
                                id = UUID.randomUUID().toString(),
                                carId = carId,
                                odometer = prevOdo,
                                timestamp = now - 86_400_000L,
                                source = "INITIAL"
                            )
                        )
                    }
                    odometerLogDao.insertLog(
                        OdometerLogEntity(
                            id = UUID.randomUUID().toString(),
                            carId = carId,
                            odometer = newOdometer,
                            timestamp = now,
                            source = "MANUAL"
                        )
                    )
                } else if (latest.odometer < newOdometer) {
                    odometerLogDao.insertLog(
                        OdometerLogEntity(
                            id = UUID.randomUUID().toString(),
                            carId = carId,
                            odometer = newOdometer,
                            timestamp = now,
                            source = "MANUAL"
                        )
                    )
                }
            } catch (_: Exception) {}
        }
    }

    fun syncLiveOdometer(forceWake: Boolean = false, onResult: ((OdometerSyncResult) -> Unit)? = null) {
        val currentCar = car.value ?: return
        viewModelScope.launch {
            val result = odometerSyncService.syncVehicle(currentCar, isManual = true, forceWake = forceWake)
            onResult?.invoke(result)
        }
    }

    suspend fun listDriveFolders(parentId: String? = null, searchName: String? = null): List<DriveFileItem> = if (!searchName.isNullOrBlank()) {
        googleDriveService.listFolders(searchName = searchName)
    } else {
        googleDriveService.listFolders(parentId = parentId ?: "root")
    }

    fun updateDriveFolder(folderId: String?, folderName: String?) {
        viewModelScope.launch {
            carDao.updateDriveFolder(carId, folderId, folderName)
            if (!folderId.isNullOrBlank()) {
                syncDriveFolder(folderIdOverride = folderId)
            }
        }
    }

    fun syncDriveFolder(folderIdOverride: String? = null) {
        val targetFolderId = folderIdOverride ?: car.value?.driveFolderId ?: return
        if (_isSyncingDrive.value) return

        viewModelScope.launch {
            _isSyncingDrive.value = true
            try {
                driveReceiptSyncUseCase.syncFolder(
                    carId = carId,
                    folderId = targetFolderId,
                    fallbackOdometer = car.value?.odometer,
                    existingRecords = records.value
                )
            } finally {
                _isSyncingDrive.value = false
            }
        }
    }

    fun requestDriveReconnect() {
        val pendingSender = (googleDriveService.authState.value as? DriveAuthState.ReauthorizationRequired)?.intentSender
        if (pendingSender != null) {
            _events.trySend(VehicleDetailsEvent.LaunchConsent(pendingSender))
            return
        }
        viewModelScope.launch {
            when (val result = googleDriveService.requestAuthorization()) {
                is DriveAuthorizationRequestResult.ResolutionRequired -> {
                    _events.send(VehicleDetailsEvent.LaunchConsent(result.intentSender))
                }
                is DriveAuthorizationRequestResult.Failed -> {
                    _events.send(VehicleDetailsEvent.ShowToast(result.message))
                }
                else -> Unit
            }
        }
    }

    fun handleDriveAuthResult(resultCode: Int, data: Intent?) {
        viewModelScope.launch {
            val result = googleDriveService.handleAuthorizationActivityResult(resultCode, data)
            if (result is DriveAuthorizationRequestResult.Failed) {
                _events.send(VehicleDetailsEvent.ShowToast(result.message))
            }
        }
    }

    fun deleteChargingSession(sessionId: String) {
        viewModelScope.launch { _events.send(VehicleDetailsEvent.ShowToast(chargingActionService.deleteSession(sessionId))) }
    }

    fun reassignChargingSessionVenue(sessionId: String, targetVenue: ChargingVenue) {
        viewModelScope.launch {
            chargingActionService.reassignVenue(sessionId, targetVenue)?.let { _events.send(VehicleDetailsEvent.ShowToast(it)) }
        }
    }

    fun reassignChargingSessionCar(sessionId: String, targetCarId: String?) {
        viewModelScope.launch {
            chargingActionService.reassignCar(sessionId, targetCarId, allCars.value)?.let { _events.send(VehicleDetailsEvent.ShowToast(it)) }
        }
    }

    fun updateChargingSessionDirectCost(sessionId: String, newCost: Double) {
        viewModelScope.launch {
            chargingActionService.updateDirectCost(sessionId, newCost)?.let { _events.send(VehicleDetailsEvent.ShowToast(it)) }
        }
    }

    fun deleteTire(tire: Tire) {
        viewModelScope.launch {
            tireDao.deleteTire(TireEntity.fromModel(tire))
            _events.send(VehicleDetailsEvent.ShowToast("Deleted tire set"))
        }
    }

    fun deleteOdometerLog(logId: String) {
        viewModelScope.launch {
            odometerLogDao.deleteLogById(logId)
            _events.send(VehicleDetailsEvent.ShowToast("Deleted odometer reading"))
        }
    }

    fun logTireRotation(date: String, odometer: Int) {
        viewModelScope.launch {
            val current = activeTire.value
            if (current != null) {
                tireDao.updateTire(
                    TireEntity.fromModel(current.copy(lastRotationDate = date, lastRotationOdometer = odometer))
                )
            } else {
                tireDao.insertTire(
                    TireEntity.fromModel(
                        TireRotationCalculator.createDefaultTireForRotation(
                            carId = carId,
                            date = date,
                            rotationOdometer = odometer
                        )
                    )
                )
            }
            recordDao.insertRecord(
                MaintenanceRecordEntity(
                    id = UUID.randomUUID().toString(),
                    carId = carId,
                    title = "Tire Rotation",
                    date = date,
                    odometer = odometer
                )
            )
            val currentCarOdo = carDao.getCarById(carId)?.odometer
            if (odometer > 0 && (currentCarOdo == null || odometer > currentCarOdo)) {
                carDao.updateOdometer(carId, odometer)
            }
        }
    }

    fun installNewTireSet(tire: Tire) {
        viewModelScope.launch { tireDao.insertTire(TireEntity.fromModel(tire)) }
    }

    fun updateGloveboxDocument(registrationUrl: String? = null, insuranceUrl: String? = null, manualUrl: String? = null) {
        viewModelScope.launch {
            val existing = glovebox.value
            gloveboxDao.upsertGlovebox(
                GloveboxEntity.fromModel(
                    Glovebox(
                        carId = carId,
                        registrationUrl = registrationUrl ?: existing?.registrationUrl,
                        insuranceUrl = insuranceUrl ?: existing?.insuranceUrl,
                        manualUrl = manualUrl ?: existing?.manualUrl
                    )
                )
            )
        }
    }
}
