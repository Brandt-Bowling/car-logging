package com.example.car_logger.ui.screens.home.tabs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.screens.home.tabs.insights.ChargerUsageReviewSheet
import com.example.car_logger.ui.screens.home.tabs.insights.CompactElectricityPeriodBar
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonPickerCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerSheet
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerUiState
import com.example.car_logger.ui.screens.home.tabs.insights.DrivingActivityCard
import com.example.car_logger.ui.screens.home.tabs.insights.EvElectricityCostCard
import com.example.car_logger.ui.screens.home.tabs.insights.FleetShareCard
import com.example.car_logger.ui.screens.home.tabs.insights.GasComparisonCard
import com.example.car_logger.ui.screens.home.tabs.insights.GasComparisonDisplayFormatter
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsActions
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsElectricityImportState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsListKeys
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeHeaderResolver
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScrollAnchorResolver
import com.example.car_logger.ui.screens.home.tabs.insights.LocalGasPriceSheet
import com.example.car_logger.ui.screens.home.tabs.insights.ManageElectricityDataSheet
import com.example.car_logger.ui.screens.home.tabs.insights.NoVehiclesInsightsEmptyState
import com.example.car_logger.ui.screens.home.tabs.insights.PeriodChargingLogsSheet
import com.example.car_logger.ui.screens.home.tabs.insights.UtilityBillReviewSheet
import com.example.car_logger.ui.screens.home.tabs.insights.WaitingForMileageCard

private class InsightsScrollAnchorTracker(
    var keys: List<String>,
    var firstVisibleIndex: Int = 0,
    var firstVisibleKey: String? = null,
    var firstVisibleScrollOffset: Int = 0
)

private data class InsightsVisibleAnchorSnapshot(
    val index: Int,
    val key: String?,
    val scrollOffset: Int
)

@Composable
fun InsightsTab(
    state: InsightsUiState,
    cars: List<Car>,
    actions: InsightsActions,
    modifier: Modifier = Modifier,
    importState: InsightsElectricityImportState = InsightsElectricityImportState(),
    comparisonPickerState: ComparisonVehiclePickerUiState = ComparisonVehiclePickerUiState()
) {
    if (cars.isEmpty()) {
        NoVehiclesInsightsEmptyState(modifier = modifier)
        return
    }

    var showEditSheet by remember { mutableStateOf(false) }
    var comparisonPickerCarId by remember { mutableStateOf<String?>(null) }
    var showManageElectricitySheet by remember { mutableStateOf(false) }
    var openManageSessionsDirectly by remember { mutableStateOf(false) }
    var periodLogsVenue by remember { mutableStateOf<ChargingVenue?>(null) }

    val activeCars = remember(cars) { InsightsScopeHeaderResolver.resolveActiveCars(cars) }
    val headerState = remember(
        cars,
        state.hasOdometerData,
        state.electricityCost.hasAnyData,
        state.selectedCarId,
        state.canGoNext
    ) {
        InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = state.hasOdometerData,
            hasChargingData = state.electricityCost.hasAnyData,
            selectedCarId = state.selectedCarId,
            canGoNext = state.canGoNext
        )
    }
    val lastUploadBatch = remember(state.chargingSessions) {
        ElectricityImportParser.resolveLastUploadBatch(state.chargingSessions)
    }

    val billFilePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) actions.onUploadUtilityBillUri(uri)
    }
    val chargerFilePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) actions.onUploadChargerUsageUri(uri)
    }

    val launchBillPicker = { billFilePickerLauncher.launch(arrayOf("application/pdf", "image/*")) }
    val launchChargerPicker = {
        chargerFilePickerLauncher.launch(
            arrayOf("text/csv", "text/comma-separated-values", "application/csv", "text/plain", "application/pdf", "image/*")
        )
    }

    InsightsTabLazyContent(
        state = state,
        showMileageSplitCard = headerState.showMileageSplitCard,
        importState = importState,
        actions = actions,
        onLaunchChargerPicker = launchChargerPicker,
        onOpenEditGasSheet = { showEditSheet = true },
        onOpenComparisonVehiclePicker = { carId ->
            actions.onOpenComparisonPicker()
            comparisonPickerCarId = carId
        },
        onOpenManageElectricity = { showManageElectricitySheet = true },
        onOpenPeriodLogs = { periodLogsVenue = it },
        modifier = modifier
    )

    InsightsTabSheetsHost(
        state = state,
        activeCars = activeCars,
        importState = importState,
        comparisonPickerState = comparisonPickerState,
        actions = actions,
        sheetsState = InsightsSheetsState(
            lastUploadBatch = lastUploadBatch,
            showEditSheet = showEditSheet,
            comparisonPickerCarId = comparisonPickerCarId,
            showManageElectricitySheet = showManageElectricitySheet,
            openManageSessionsDirectly = openManageSessionsDirectly,
            periodLogsVenue = periodLogsVenue
        ),
        sheetsCallbacks = InsightsSheetsCallbacks(
            onDismissEditSheet = { showEditSheet = false },
            onDismissComparisonVehiclePicker = { comparisonPickerCarId = null },
            onDismissManageSheet = {
                showManageElectricitySheet = false
                openManageSessionsDirectly = false
            },
            onOpenManageAllSessions = {
                periodLogsVenue = null
                openManageSessionsDirectly = true
                showManageElectricitySheet = true
            },
            onDismissPeriodLogs = { periodLogsVenue = null },
            onLaunchBillPicker = launchBillPicker,
            onLaunchChargerPicker = launchChargerPicker
        )
    )
}

@Composable
private fun InsightsTabLazyContent(
    state: InsightsUiState,
    showMileageSplitCard: Boolean,
    importState: InsightsElectricityImportState,
    actions: InsightsActions,
    onLaunchChargerPicker: () -> Unit,
    onOpenEditGasSheet: () -> Unit,
    onOpenComparisonVehiclePicker: (String) -> Unit,
    onOpenManageElectricity: () -> Unit,
    onOpenPeriodLogs: (ChargingVenue) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val itemKeys = remember(state.hasOdometerData, showMileageSplitCard) {
        InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = state.hasOdometerData,
            showMileageSplitCard = showMileageSplitCard
        )
    }
    val anchorTracker = remember { InsightsScrollAnchorTracker(keys = itemKeys) }
    val currentKeysState = rememberUpdatedState(itemKeys)

    LaunchedEffect(listState) {
        snapshotFlow {
            InsightsVisibleAnchorSnapshot(
                index = listState.firstVisibleItemIndex,
                key = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String,
                scrollOffset = listState.firstVisibleItemScrollOffset
            )
        }.collect { snapshot ->
            if (anchorTracker.keys == currentKeysState.value) {
                anchorTracker.firstVisibleIndex = snapshot.index
                anchorTracker.firstVisibleKey = snapshot.key
                anchorTracker.firstVisibleScrollOffset = snapshot.scrollOffset
            }
        }
    }

    LaunchedEffect(itemKeys) {
        val previousKeys = anchorTracker.keys
        if (previousKeys != itemKeys) {
            val target = InsightsScrollAnchorResolver.resolveTarget(
                previousKeys = previousKeys,
                nextKeys = itemKeys,
                firstVisibleIndex = anchorTracker.firstVisibleIndex,
                firstVisibleKey = anchorTracker.firstVisibleKey,
                firstVisibleScrollOffset = anchorTracker.firstVisibleScrollOffset
            )
            if (target != null) {
                listState.scrollToItem(target.index, target.scrollOffset)
                anchorTracker.firstVisibleIndex = target.index
                anchorTracker.firstVisibleKey = itemKeys.getOrNull(target.index)
                anchorTracker.firstVisibleScrollOffset = target.scrollOffset
            }
            anchorTracker.keys = itemKeys
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (state.hasOdometerData) {
            if (showMileageSplitCard) {
                item(key = InsightsListKeys.FLEET) { FleetShareSection(state = state) }
            }
            item(key = InsightsListKeys.ACTIVITY) { DrivingActivitySection(state = state, actions = actions) }
            item(key = InsightsListKeys.ELECTRICITY) {
                ElectricityCostSection(
                    state = state,
                    importState = importState,
                    actions = actions,
                    onLaunchChargerPicker = onLaunchChargerPicker,
                    onOpenManageElectricity = onOpenManageElectricity,
                    onOpenPeriodLogs = onOpenPeriodLogs
                )
            }
            item(key = InsightsListKeys.GAS) {
                GasComparisonSection(
                    state = state,
                    onOpenEditSheet = onOpenEditGasSheet,
                    onOpenComparisonVehiclePicker = onOpenComparisonVehiclePicker
                )
            }
        } else {
            if (state.electricityCost.hasAnyData) {
                item(key = "period_bar") {
                    CompactElectricityPeriodBar(
                        granularity = state.granularity,
                        periodText = InsightsCalculationEngine.formatObservationWindowText(state.granularity, state.periodOffset),
                        canGoPrevious = state.canGoPrevious,
                        canGoNext = state.canGoNext,
                        onSelectGranularity = actions.onSelectGranularity,
                        onPreviousPeriod = actions.onPreviousPeriod,
                        onNextPeriod = actions.onNextPeriod
                    )
                }
            }
            item(key = InsightsListKeys.ELECTRICITY) {
                ElectricityCostSection(
                    state = state,
                    importState = importState,
                    actions = actions,
                    onLaunchChargerPicker = onLaunchChargerPicker,
                    onOpenManageElectricity = onOpenManageElectricity,
                    onOpenPeriodLogs = onOpenPeriodLogs
                )
            }
            item(key = InsightsListKeys.WAITING) { WaitingForMileageCard() }
        }

        item(key = InsightsListKeys.BOTTOM_SPACER) { Spacer(modifier = Modifier.height(88.dp)) }
    }
}

@Composable
private fun FleetShareSection(state: InsightsUiState) {
    FleetShareCard(
        totalMiles = state.fleetTotalMiles,
        car1Name = state.car1Name,
        car1Miles = state.car1Miles,
        car1SharePct = state.car1SharePct,
        car1DailyRate = state.car1DailyRate,
        hasTwoCars = !state.car2Id.isNullOrBlank(),
        car2Name = state.car2Name,
        car2Miles = state.car2Miles,
        car2SharePct = state.car2SharePct,
        car2DailyRate = state.car2DailyRate
    )
}

@Composable
private fun DrivingActivitySection(state: InsightsUiState, actions: InsightsActions) {
    val activeDailyRate = when (state.selectedCarId) {
        state.car1Id -> state.car1DailyRate
        state.car2Id -> state.car2DailyRate
        else -> state.car1DailyRate + state.car2DailyRate
    }
    DrivingActivityCard(
        granularity = state.granularity,
        activityBars = state.activityBars,
        observationWindowText = state.observationWindowText,
        totalMiles = state.totalMiles,
        dailyRate = activeDailyRate,
        canGoPrevious = state.canGoPrevious,
        canGoNext = state.canGoNext,
        canReset = state.canGoNext,
        onSelectGranularity = actions.onSelectGranularity,
        onPreviousPeriod = actions.onPreviousPeriod,
        onNextPeriod = actions.onNextPeriod,
        onResetPeriod = actions.onResetPeriod,
        car1Name = state.car1Name,
        car2Name = state.car2Name,
        selectedCarId = state.selectedCarId,
        car1Id = state.car1Id,
        car2Id = state.car2Id
    )
}

@Composable
private fun ElectricityCostSection(
    state: InsightsUiState,
    importState: InsightsElectricityImportState,
    actions: InsightsActions,
    onLaunchChargerPicker: () -> Unit,
    onOpenManageElectricity: () -> Unit,
    onOpenPeriodLogs: (ChargingVenue) -> Unit
) {
    EvElectricityCostCard(
        data = state.electricityCost,
        selectedVenue = importState.selectedVenue,
        onSelectVenue = actions.onSelectVenue,
        selectedCarId = state.selectedCarId,
        car1Id = state.car1Id,
        car1Name = state.car1Name,
        car2Id = state.car2Id,
        car2Name = state.car2Name,
        isParsingFile = importState.isParsingElectricityFile,
        billCount = state.utilityBills.size,
        sessionCount = state.chargingSessions.size,
        onUploadChargerUsage = onLaunchChargerPicker,
        onOpenManualChargerSheet = actions.onOpenManualChargerUsageSheet,
        onOpenManualBillSheet = actions.onOpenManualUtilityBillSheet,
        onOpenManageSheet = onOpenManageElectricity,
        onSaveCustomRate = actions.onUpdateDefaultElectricityRate,
        onSyncWallConnectors = actions.onSyncWallConnectors,
        onSyncWorkCharging = actions.onSyncWorkCharging,
        onSyncPublicCharging = actions.onSyncPublicCharging,
        onOpenPeriodLogs = onOpenPeriodLogs
    )
}

@Composable
private fun GasComparisonSection(
    state: InsightsUiState,
    onOpenEditSheet: () -> Unit,
    onOpenComparisonVehiclePicker: (String) -> Unit
) {
    val gasPriceSubtitle = remember(
        state.gasPriceAreaLabel,
        state.gasPriceIsStale,
        state.gasPriceAsOfDateIso
    ) {
        GasComparisonDisplayFormatter.formatLocalGasPriceChipSubtitle(
            areaLabel = state.gasPriceAreaLabel,
            isStale = state.gasPriceIsStale,
            asOfDateIso = state.gasPriceAsOfDateIso
        )
    }
    GasComparisonCard(
        gasComparison = state.gasComparison,
        gasPrice = state.effectiveGasPrice.toFloat(),
        selectedCarId = state.selectedCarId,
        onOpenEditSheet = onOpenEditSheet,
        car1Id = state.car1Id,
        car2Id = state.car2Id,
        gasPriceSubtitle = gasPriceSubtitle,
        onOpenComparisonVehiclePicker = onOpenComparisonVehiclePicker
    )
}

@Immutable
private data class InsightsSheetsState(
    val lastUploadBatch: List<ChargingSessionEntity>,
    val showEditSheet: Boolean,
    val comparisonPickerCarId: String?,
    val showManageElectricitySheet: Boolean,
    val openManageSessionsDirectly: Boolean,
    val periodLogsVenue: ChargingVenue?
)

@Immutable
private data class InsightsSheetsCallbacks(
    val onDismissEditSheet: () -> Unit,
    val onDismissComparisonVehiclePicker: () -> Unit,
    val onDismissManageSheet: () -> Unit,
    val onOpenManageAllSessions: () -> Unit,
    val onDismissPeriodLogs: () -> Unit,
    val onLaunchBillPicker: () -> Unit,
    val onLaunchChargerPicker: () -> Unit
)

@Composable
private fun InsightsTabSheetsHost(
    state: InsightsUiState,
    activeCars: List<Car>,
    importState: InsightsElectricityImportState,
    comparisonPickerState: ComparisonVehiclePickerUiState,
    actions: InsightsActions,
    sheetsState: InsightsSheetsState,
    sheetsCallbacks: InsightsSheetsCallbacks
) {
    if (sheetsState.showEditSheet) {
        LocalGasPriceSheet(
            state = state,
            onDismiss = sheetsCallbacks.onDismissEditSheet,
            onSelectStateCode = actions.onSetGasPriceStateCode,
            onSetUseCustomGasPrice = actions.onSetUseCustomGasPrice,
            onSaveCustomGasPrice = { price ->
                actions.onUpdateGasPrice(price)
                actions.onSetUseCustomGasPrice(true)
                sheetsCallbacks.onDismissEditSheet()
            },
            onSyncGasPriceNow = actions.onSyncGasPriceNow
        )
    }

    sheetsState.comparisonPickerCarId?.let { targetCarId ->
        val targetCar = activeCars.find { it.id == targetCarId }
        if (targetCar != null) {
            val pickerCallbacks = remember(targetCar.id, actions, sheetsCallbacks) {
                ComparisonPickerCallbacks(
                    onSearchQueryChange = actions.onSearchComparisonCatalog,
                    onOpenLiveLookup = actions.onOpenLiveComparisonLookup,
                    onSelectLiveYear = actions.onSelectLiveComparisonYear,
                    onSelectLiveMake = actions.onSelectLiveComparisonMake,
                    onSelectLiveModel = actions.onSelectLiveComparisonModel,
                    onSelectLiveOption = actions.onSelectLiveComparisonOption,
                    onRetryLiveLookup = actions.onRetryLiveComparisonLookup,
                    onDismiss = sheetsCallbacks.onDismissComparisonVehiclePicker,
                    onSaveSelection = { selection ->
                        actions.onUpdateVehicleComparisonVehicle(targetCar.id, selection)
                        sheetsCallbacks.onDismissComparisonVehiclePicker()
                    },
                    onResetToFallback = {
                        actions.onClearVehicleComparisonVehicle(targetCar.id)
                        sheetsCallbacks.onDismissComparisonVehiclePicker()
                    },
                    onUpdateFallbackBaselineMpg = actions.onUpdateBaselineMpg
                )
            }
            ComparisonVehiclePickerSheet(
                car = targetCar,
                fallbackBaselineMpg = state.baselineMpg,
                pickerState = comparisonPickerState,
                callbacks = pickerCallbacks
            )
        }
    }

    if (importState.showUtilityBillSheet) {
        UtilityBillReviewSheet(
            initialDraft = importState.pendingUtilityBillDraft,
            existingBills = state.utilityBills,
            onUploadDifferentFile = sheetsCallbacks.onLaunchBillPicker,
            onDismiss = actions.onDismissUtilityBillSheet,
            onSave = actions.onSaveUtilityBill
        )
    }

    if (importState.showChargerUsageSheet) {
        val fingerprints = remember(state.chargingSessions) {
            state.chargingSessions.map { it.fingerprint }.toSet()
        }
        ChargerUsageReviewSheet(
            initialImport = importState.pendingChargerImport,
            cars = activeCars,
            existingFingerprints = fingerprints,
            onUploadFile = sheetsCallbacks.onLaunchChargerPicker,
            onDismiss = actions.onDismissChargerUsageSheet,
            onSaveSessions = actions.onSaveChargingSessions,
            initialSelectedCarId = state.selectedCarId,
            initialVenue = importState.selectedVenue,
            lastUploadBatch = sheetsState.lastUploadBatch,
            onUndoLastUpload = actions.onUndoLastChargingUpload,
            onUndoAndRetagLastUpload = actions.onUndoAndRetagChargingUpload
        )
    }

    if (sheetsState.showManageElectricitySheet) {
        ManageElectricityDataSheet(
            utilityBills = state.utilityBills,
            chargingSessions = state.chargingSessions,
            cars = activeCars,
            currentDefaultRate = state.defaultElectricityRate,
            onUpdateDefaultRate = actions.onUpdateDefaultElectricityRate,
            onDeleteBill = actions.onDeleteUtilityBill,
            onDeleteSession = actions.onDeleteChargingSession,
            onReassignSession = actions.onReassignChargingSession,
            onUndoLastChargerUpload = actions.onUndoLastChargingUpload,
            onUndoAndRetagLastChargerUpload = {
                sheetsCallbacks.onDismissManageSheet()
                actions.onUndoAndRetagChargingUpload()
            },
            onOpenAddBill = {
                sheetsCallbacks.onDismissManageSheet()
                actions.onOpenManualUtilityBillSheet()
            },
            onOpenAddCharger = {
                sheetsCallbacks.onDismissManageSheet()
                actions.onOpenManualChargerUsageSheet()
            },
            onDismiss = sheetsCallbacks.onDismissManageSheet,
            initialShowSessionsTab = sheetsState.openManageSessionsDirectly,
            useCustomRate = state.useCustomElectricityRate,
            onUseSavedBillRate = actions.onUseSavedBillRate
        )
    }

    sheetsState.periodLogsVenue?.let { activeVenue ->
        val periodText = InsightsCalculationEngine.formatObservationWindowText(state.granularity, state.periodOffset)
        PeriodChargingLogsSheet(
            venue = activeVenue,
            data = state.electricityCost,
            granularity = state.granularity,
            periodText = periodText,
            canGoPrevious = state.canGoPrevious,
            canGoNext = state.canGoNext,
            selectedCarId = state.selectedCarId,
            cars = activeCars,
            onPreviousPeriod = actions.onPreviousPeriod,
            onNextPeriod = actions.onNextPeriod,
            onDeleteSession = actions.onDeleteChargingSession,
            onReassignSession = actions.onReassignChargingSession,
            onUpdateSessionCost = actions.onUpdateChargingSessionCost,
            onOpenAddCharger = {
                sheetsCallbacks.onDismissPeriodLogs()
                actions.onOpenManualChargerUsageSheet()
            },
            onOpenAllHistory = sheetsCallbacks.onOpenManageAllSessions,
            onDismiss = sheetsCallbacks.onDismissPeriodLogs
        )
    }
}
