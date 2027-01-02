package com.example.car_logger.ui.screens.home.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.services.ComparisonPresetPack
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonPickerCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonPickerTarget
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerSheet
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerUiState
import com.example.car_logger.ui.screens.home.tabs.insights.DrivingActivityCard
import com.example.car_logger.ui.screens.home.tabs.insights.ElectricityCostCardCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.EvElectricityCostCard
import com.example.car_logger.ui.screens.home.tabs.insights.EvElectricityScope
import com.example.car_logger.ui.screens.home.tabs.insights.FleetShareCard
import com.example.car_logger.ui.screens.home.tabs.insights.FuelEconomyInsightsCard
import com.example.car_logger.ui.screens.home.tabs.insights.GasComparisonCard
import com.example.car_logger.ui.screens.home.tabs.insights.GasComparisonCardCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.GasComparisonDisplayFormatter
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsActions
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsElectricityImportState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsListKeys
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScrollAnchorResolver
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsVisibleAnchorSnapshot
import com.example.car_logger.ui.screens.home.tabs.insights.LocalGasPriceSheet
import com.example.car_logger.ui.screens.home.tabs.insights.ManageElectricityCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.ManageElectricityDataSheet
import com.example.car_logger.ui.screens.home.tabs.insights.NoVehiclesInsightsEmptyState
import com.example.car_logger.ui.screens.home.tabs.insights.PeriodChargingLogsCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.PeriodChargingLogsSheet
import com.example.car_logger.ui.screens.home.tabs.insights.PeriodChargingLogsWindow
import com.example.car_logger.ui.screens.home.tabs.insights.UtilityBillDetailSheet
import com.example.car_logger.ui.screens.home.tabs.insights.WaitingForMileageCard

@Immutable
private data class InsightsLazyCallbacks(
    val onOpenEditGasSheet: () -> Unit,
    val onOpenAddComparisonPicker: (String) -> Unit,
    val onOpenSwapComparisonPicker: (String, ComparisonBenchmark) -> Unit,
    val onOpenManageElectricity: () -> Unit,
    val onOpenBillDetail: (String) -> Unit,
    val onOpenPeriodLogs: (ChargingVenue) -> Unit
)

private sealed interface InsightsElectricitySheet {
    data object None : InsightsElectricitySheet
    data class Manage(val showSessionsTab: Boolean = false) : InsightsElectricitySheet
    data class PeriodLogs(val venue: ChargingVenue) : InsightsElectricitySheet
    data class BillDetail(val billId: String) : InsightsElectricitySheet
}

private val InsightsElectricitySheetSaver: Saver<InsightsElectricitySheet, String> = Saver(
    save = { sheet ->
        when (sheet) {
            InsightsElectricitySheet.None -> "none"
            is InsightsElectricitySheet.Manage -> "manage:${sheet.showSessionsTab}"
            is InsightsElectricitySheet.PeriodLogs -> "logs:${sheet.venue.name}"
            is InsightsElectricitySheet.BillDetail -> "bill:${sheet.billId}"
        }
    },
    restore = { encoded ->
        when {
            encoded == "none" -> InsightsElectricitySheet.None
            encoded.startsWith("manage:") ->
                InsightsElectricitySheet.Manage(showSessionsTab = encoded.removePrefix("manage:").toBoolean())
            encoded.startsWith("logs:") -> {
                val venue = runCatching { ChargingVenue.valueOf(encoded.removePrefix("logs:")) }.getOrNull()
                if (venue != null) InsightsElectricitySheet.PeriodLogs(venue) else InsightsElectricitySheet.None
            }
            encoded.startsWith("bill:") -> {
                val billId = encoded.removePrefix("bill:")
                if (billId.isNotEmpty()) InsightsElectricitySheet.BillDetail(billId) else InsightsElectricitySheet.None
            }
            else -> InsightsElectricitySheet.None
        }
    }
)

private class InsightsScrollAnchorTracker(
    var keys: List<String>,
    var anchor: InsightsVisibleAnchorSnapshot = InsightsVisibleAnchorSnapshot()
)

@Composable
fun InsightsTab(
    state: InsightsUiState,
    cars: List<Car>,
    actions: InsightsActions,
    modifier: Modifier = Modifier,
    showMileageSplitCard: Boolean = state.hasOdometerData && state.selectedCarId == null,
    importState: InsightsElectricityImportState = InsightsElectricityImportState(),
    comparisonPickerState: ComparisonVehiclePickerUiState = ComparisonVehiclePickerUiState()
) {
    if (cars.isEmpty()) {
        NoVehiclesInsightsEmptyState(modifier = modifier)
        return
    }

    var showEditSheet by remember { mutableStateOf(false) }
    var comparisonPickerTarget by remember { mutableStateOf<ComparisonPickerTarget?>(null) }
    var electricitySheet by rememberSaveable(stateSaver = InsightsElectricitySheetSaver) {
        mutableStateOf<InsightsElectricitySheet>(InsightsElectricitySheet.None)
    }

    val activeCars = remember(cars) { InsightsCalculationEngine.resolveActiveCars(cars) }
    val lastUploadBatch = remember(state.chargingSessions) {
        ElectricityImportParser.resolveLastUploadBatch(state.chargingSessions)
    }
    val lazyCallbacks = remember(actions) {
        InsightsLazyCallbacks(
            onOpenEditGasSheet = { showEditSheet = true },
            onOpenAddComparisonPicker = { carId ->
                actions.onOpenComparisonPicker()
                comparisonPickerTarget = ComparisonPickerTarget.Add(carId)
            },
            onOpenSwapComparisonPicker = { carId, benchmark ->
                actions.onOpenComparisonPicker()
                comparisonPickerTarget = ComparisonPickerTarget.Replace(
                    carId = carId,
                    targetBenchmarkId = benchmark.id,
                    currentBenchmark = benchmark
                )
            },
            onOpenManageElectricity = { electricitySheet = InsightsElectricitySheet.Manage(showSessionsTab = false) },
            onOpenBillDetail = { billId -> electricitySheet = InsightsElectricitySheet.BillDetail(billId) },
            onOpenPeriodLogs = { venue -> electricitySheet = InsightsElectricitySheet.PeriodLogs(venue) }
        )
    }

    InsightsTabLazyContent(
        state = state,
        showMileageSplitCard = showMileageSplitCard,
        importState = importState,
        actions = actions,
        callbacks = lazyCallbacks,
        modifier = modifier
    )

    InsightsTabSheetsHost(
        state = state,
        activeCars = activeCars,
        comparisonPickerState = comparisonPickerState,
        actions = actions,
        sheetsState = InsightsSheetsState(
            lastUploadBatch = lastUploadBatch,
            showEditSheet = showEditSheet,
            comparisonPickerTarget = comparisonPickerTarget,
            electricitySheet = electricitySheet
        ),
        sheetsCallbacks = InsightsSheetsCallbacks(
            onDismissEditSheet = { showEditSheet = false },
            onDismissComparisonVehiclePicker = { comparisonPickerTarget = null },
            onDismissElectricitySheet = { electricitySheet = InsightsElectricitySheet.None },
            onOpenManageBills = { electricitySheet = InsightsElectricitySheet.Manage(showSessionsTab = false) },
            onOpenManageAllSessions = { electricitySheet = InsightsElectricitySheet.Manage(showSessionsTab = true) },
            onOpenBillDetail = { billId -> electricitySheet = InsightsElectricitySheet.BillDetail(billId) }
        )
    )
}

@Composable
private fun InsightsTabLazyContent(
    state: InsightsUiState,
    showMileageSplitCard: Boolean,
    importState: InsightsElectricityImportState,
    actions: InsightsActions,
    callbacks: InsightsLazyCallbacks,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val showFuelEconomyCard = state.fuelInsights.hasGasVehicles || state.fuelInsights.hasAnyData
    val itemKeys = remember(state.hasOdometerData, showMileageSplitCard, showFuelEconomyCard) {
        InsightsScrollAnchorResolver.buildItemKeys(
            hasOdometerData = state.hasOdometerData,
            showMileageSplitCard = showMileageSplitCard,
            showFuelEconomyCard = showFuelEconomyCard
        )
    }
    val anchorTracker = remember { InsightsScrollAnchorTracker(keys = itemKeys) }
    val currentKeysState = rememberUpdatedState(itemKeys)

    LaunchedEffect(listState) {
        snapshotFlow {
            val firstIndex = listState.firstVisibleItemIndex
            val firstKey = InsightsScrollAnchorResolver.resolveVisibleAnchorKey(
                visibleItems = listState.layoutInfo.visibleItemsInfo.map { item ->
                    item.index to (item.key as? String)
                },
                firstVisibleIndex = firstIndex
            )
            InsightsVisibleAnchorSnapshot(
                index = firstIndex,
                key = firstKey,
                scrollOffset = listState.firstVisibleItemScrollOffset
            )
        }.collect { snapshot ->
            if (anchorTracker.keys == currentKeysState.value) {
                anchorTracker.anchor = snapshot
            }
        }
    }

    LaunchedEffect(itemKeys) {
        val previousKeys = anchorTracker.keys
        if (previousKeys != itemKeys) {
            val target = InsightsScrollAnchorResolver.resolveTarget(
                previousKeys = previousKeys,
                nextKeys = itemKeys,
                anchor = anchorTracker.anchor
            )
            if (target != null) {
                listState.scrollToItem(target.index, target.scrollOffset)
                anchorTracker.anchor = InsightsVisibleAnchorSnapshot(
                    index = target.index,
                    key = itemKeys.getOrNull(target.index),
                    scrollOffset = target.scrollOffset
                )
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
        items(items = itemKeys, key = { it }) { itemKey ->
            when (itemKey) {
                InsightsListKeys.FLEET -> FleetShareSection(state = state)
                InsightsListKeys.ACTIVITY -> DrivingActivitySection(state = state)
                InsightsListKeys.ELECTRICITY -> ElectricityCostSection(
                    state = state,
                    importState = importState,
                    actions = actions,
                    lazyCallbacks = callbacks
                )
                InsightsListKeys.GAS -> GasComparisonSection(
                    state = state,
                    onOpenEditSheet = callbacks.onOpenEditGasSheet,
                    onOpenAddComparisonPicker = callbacks.onOpenAddComparisonPicker,
                    onOpenSwapComparisonPicker = callbacks.onOpenSwapComparisonPicker,
                    actions = actions
                )
                InsightsListKeys.FUEL_ECONOMY -> FuelEconomyInsightsCard(
                    data = state.fuelInsights,
                    onOpenLogFuel = actions.onOpenLogFuel
                )
                InsightsListKeys.WAITING -> WaitingForMileageCard()
                InsightsListKeys.BOTTOM_SPACER -> Spacer(modifier = Modifier.height(88.dp))
            }
        }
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
private fun DrivingActivitySection(state: InsightsUiState) {
    val activeDailyRate = when (state.selectedCarId) {
        state.car1Id -> state.car1DailyRate
        state.car2Id -> state.car2DailyRate
        else -> state.car1DailyRate + state.car2DailyRate
    }
    DrivingActivityCard(
        activityBars = state.activityBars,
        observationWindowText = state.observationWindowText,
        totalMiles = state.totalMiles,
        dailyRate = activeDailyRate,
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
    lazyCallbacks: InsightsLazyCallbacks
) {
    val callbacks = remember(actions, lazyCallbacks) {
        ElectricityCostCardCallbacks(
            onUploadChargerUsage = actions.onLaunchChargerPicker,
            onOpenManualChargerSheet = actions.onOpenManualChargerUsageSheet,
            onOpenManualBillSheet = actions.onOpenManualUtilityBillSheet,
            onOpenManageSheet = lazyCallbacks.onOpenManageElectricity,
            onOpenSourceBill = lazyCallbacks.onOpenBillDetail,
            onSaveCustomRate = actions.onUpdateDefaultElectricityRate,
            onSyncWallConnectors = actions.onSyncWallConnectors,
            onSyncWorkCharging = actions.onSyncWorkCharging,
            onSyncPublicCharging = actions.onSyncPublicCharging,
            onOpenPeriodLogs = lazyCallbacks.onOpenPeriodLogs
        )
    }
    EvElectricityCostCard(
        data = state.electricityCost,
        selectedVenue = importState.selectedVenue,
        onSelectVenue = actions.onSelectVenue,
        scope = EvElectricityScope(
            selectedCarId = state.selectedCarId,
            car1Id = state.car1Id,
            car1Name = state.car1Name,
            car2Id = state.car2Id,
            car2Name = state.car2Name
        ),
        isParsingFile = importState.isParsingElectricityFile,
        billCount = state.utilityBills.size,
        sessionCount = state.chargingSessions.size,
        callbacks = callbacks
    )
}

@Composable
private fun GasComparisonSection(
    state: InsightsUiState,
    onOpenEditSheet: () -> Unit,
    onOpenAddComparisonPicker: (String) -> Unit,
    onOpenSwapComparisonPicker: (String, ComparisonBenchmark) -> Unit,
    actions: InsightsActions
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
    val callbacks = remember(
        onOpenEditSheet,
        onOpenAddComparisonPicker,
        onOpenSwapComparisonPicker,
        actions
    ) {
        GasComparisonCardCallbacks(
            onOpenEditSheet = onOpenEditSheet,
            onToggleWinterMpgAdjustment = actions.onSetWinterMpgAdjustmentEnabled,
            onUpdatePhevEvSharePct = actions.onUpdatePhevEvSharePct,
            onOpenAddComparisonPicker = onOpenAddComparisonPicker,
            onOpenSwapComparisonPicker = onOpenSwapComparisonPicker,
            onRemoveComparisonBenchmark = actions.onRemoveComparisonBenchmark,
            onApplyComparisonPresetPack = { carId: String, pack: ComparisonPresetPack ->
                actions.onApplyComparisonPresetPack(carId, pack)
            },
            onAddComparisonArchetype = actions.onAddComparisonArchetype,
            onResetComparisonBenchmarks = actions.onResetComparisonBenchmarks
        )
    }
    GasComparisonCard(
        gasComparison = state.gasComparison,
        gasPrice = state.effectiveGasPrice.toFloat(),
        selectedCarId = state.selectedCarId,
        callbacks = callbacks,
        car1Id = state.car1Id,
        gasPriceSubtitle = gasPriceSubtitle,
        gasPriceStateCode = state.gasPriceStateCode
    )
}

@Immutable
private data class InsightsSheetsState(
    val lastUploadBatch: List<ChargingSessionEntity>,
    val showEditSheet: Boolean,
    val comparisonPickerTarget: ComparisonPickerTarget?,
    val electricitySheet: InsightsElectricitySheet
)

@Immutable
private data class InsightsSheetsCallbacks(
    val onDismissEditSheet: () -> Unit,
    val onDismissComparisonVehiclePicker: () -> Unit,
    val onDismissElectricitySheet: () -> Unit,
    val onOpenManageBills: () -> Unit,
    val onOpenManageAllSessions: () -> Unit,
    val onOpenBillDetail: (String) -> Unit
)

@Composable
private fun InsightsTabSheetsHost(
    state: InsightsUiState,
    activeCars: List<Car>,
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

    sheetsState.comparisonPickerTarget?.let { rawPickerTarget ->
        val targetCar = activeCars.find { it.id == rawPickerTarget.carId }
        if (targetCar != null) {
            val effectivePickerTarget = remember(rawPickerTarget, state.gasComparison.benchmarkEvaluations) {
                if (rawPickerTarget is ComparisonPickerTarget.Replace) {
                    val liveBenchmark = state.gasComparison.benchmarkEvaluations
                        .firstOrNull { it.benchmark.id == rawPickerTarget.targetBenchmarkId }
                        ?.benchmark
                        ?: rawPickerTarget.currentBenchmark
                    rawPickerTarget.copy(currentBenchmark = liveBenchmark)
                } else {
                    rawPickerTarget
                }
            }
            val pickerCallbacks = remember(effectivePickerTarget, actions, sheetsCallbacks) {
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
                        when (effectivePickerTarget) {
                            is ComparisonPickerTarget.Add ->
                                actions.onAddComparisonBenchmark(effectivePickerTarget.carId, selection)
                            is ComparisonPickerTarget.Replace ->
                                actions.onSwapComparisonBenchmark(
                                    effectivePickerTarget.carId,
                                    effectivePickerTarget.targetBenchmarkId,
                                    selection
                                )
                        }
                        sheetsCallbacks.onDismissComparisonVehiclePicker()
                    },
                    onResetToFallback = {
                        actions.onClearVehicleComparisonVehicle(effectivePickerTarget.carId)
                        sheetsCallbacks.onDismissComparisonVehiclePicker()
                    },
                    onUpdateFallbackBaselineMpg = actions.onUpdateBaselineMpg,
                    onToggleWinterMpgAdjustment = actions.onSetWinterMpgAdjustmentEnabled,
                    onUpdateVehicleWinterSettings = { powertrain, winterLossPct ->
                        actions.onUpdateVehicleComparisonWinterSettings(
                            effectivePickerTarget.carId,
                            powertrain,
                            winterLossPct
                        )
                    }
                )
            }
            ComparisonVehiclePickerSheet(
                car = targetCar,
                fallbackBaselineMpg = state.baselineMpg,
                pickerState = comparisonPickerState,
                callbacks = pickerCallbacks,
                gasPriceStateCode = state.gasPriceStateCode,
                winterAdjustmentEnabled = state.winterMpgAdjustmentEnabled,
                pickerTarget = effectivePickerTarget
            )
        }
    }

    InsightsElectricitySheetsHost(
        sheet = sheetsState.electricitySheet,
        state = state,
        activeCars = activeCars,
        actions = actions,
        sheetsCallbacks = sheetsCallbacks
    )
}

@Composable
private fun InsightsElectricitySheetsHost(
    sheet: InsightsElectricitySheet,
    state: InsightsUiState,
    activeCars: List<Car>,
    actions: InsightsActions,
    sheetsCallbacks: InsightsSheetsCallbacks
) {
    when (sheet) {
        InsightsElectricitySheet.None -> Unit
        is InsightsElectricitySheet.Manage -> {
            val manageCallbacks = remember(actions, sheetsCallbacks) {
                ManageElectricityCallbacks(
                    onUpdateDefaultRate = actions.onUpdateDefaultElectricityRate,
                    onSelectBill = { bill -> sheetsCallbacks.onOpenBillDetail(bill.id) },
                    onDeleteBill = actions.onDeleteUtilityBill,
                    onDeleteSession = actions.onDeleteChargingSession,
                    onReassignSession = actions.onReassignChargingSession,
                    onUndoLastChargerUpload = actions.onUndoLastChargingUpload,
                    onUndoAndRetagLastChargerUpload = {
                        sheetsCallbacks.onDismissElectricitySheet()
                        actions.onUndoAndRetagChargingUpload()
                    },
                    onOpenAddBill = {
                        sheetsCallbacks.onDismissElectricitySheet()
                        actions.onOpenManualUtilityBillSheet()
                    },
                    onOpenAddCharger = {
                        sheetsCallbacks.onDismissElectricitySheet()
                        actions.onOpenManualChargerUsageSheet()
                    },
                    onUseSavedBillRate = actions.onUseSavedBillRate,
                    onDismiss = sheetsCallbacks.onDismissElectricitySheet
                )
            }
            ManageElectricityDataSheet(
                utilityBills = state.utilityBills,
                chargingSessions = state.chargingSessions,
                cars = activeCars,
                currentDefaultRate = state.defaultElectricityRate,
                callbacks = manageCallbacks,
                initialShowSessionsTab = sheet.showSessionsTab,
                useCustomRate = state.useCustomElectricityRate
            )
        }
        is InsightsElectricitySheet.PeriodLogs -> {
            val periodText = InsightsCalculationEngine.formatObservationWindowText(state.granularity, state.periodOffset)
            PeriodChargingLogsSheet(
                venue = sheet.venue,
                data = state.electricityCost,
                window = PeriodChargingLogsWindow(
                    granularity = state.granularity,
                    periodText = periodText,
                    canGoPrevious = state.canGoPrevious,
                    canGoNext = state.canGoNext
                ),
                selectedCarId = state.selectedCarId,
                cars = activeCars,
                callbacks = PeriodChargingLogsCallbacks(
                    onPreviousPeriod = actions.onPreviousPeriod,
                    onNextPeriod = actions.onNextPeriod,
                    onDeleteSession = actions.onDeleteChargingSession,
                    onReassignSession = actions.onReassignChargingSession,
                    onUpdateSessionCost = actions.onUpdateChargingSessionCost,
                    onOpenAddCharger = {
                        sheetsCallbacks.onDismissElectricitySheet()
                        actions.onOpenManualChargerUsageSheet()
                    },
                    onOpenAllHistory = sheetsCallbacks.onOpenManageAllSessions,
                    onDismiss = sheetsCallbacks.onDismissElectricitySheet
                )
            )
        }
        is InsightsElectricitySheet.BillDetail -> {
            val bill = state.utilityBills.firstOrNull { it.id == sheet.billId }
            if (bill != null) {
                UtilityBillDetailSheet(
                    bill = bill,
                    onEdit = {
                        sheetsCallbacks.onDismissElectricitySheet()
                        actions.onEditUtilityBill(bill)
                    },
                    onOpenAllBills = sheetsCallbacks.onOpenManageBills,
                    onDismiss = sheetsCallbacks.onDismissElectricitySheet
                )
            }
        }
    }
}
