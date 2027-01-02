package com.example.car_logger.ui.screens.home.tabs.insights

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSelection
import com.example.car_logger.data.vehicle.EpaCatalogVehicle
import com.example.car_logger.services.ComparisonPresetPack
import com.example.car_logger.services.FuelEconomyMenuOption
import com.example.car_logger.services.FuelEconomyVehicleDetail
import com.example.car_logger.services.ParsedChargerImportResult
import com.example.car_logger.services.ParsedUtilityBillDraft
import com.example.car_logger.services.UtilityBillSaveRequest

@Immutable
sealed interface ComparisonPickerTarget {
    val carId: String

    @Immutable
    data class Add(override val carId: String) : ComparisonPickerTarget

    @Immutable
    data class Replace(
        override val carId: String,
        val targetBenchmarkId: String,
        val currentBenchmark: ComparisonBenchmark
    ) : ComparisonPickerTarget
}

@Immutable
data class ComparisonVehiclePickerUiState(
    val searchQuery: String = "",
    val searchResults: List<EpaCatalogVehicle> = emptyList(),
    val availableYears: List<Int> = emptyList(),
    val selectedYear: Int? = null,
    val availableMakes: List<String> = emptyList(),
    val selectedMake: String? = null,
    val availableModels: List<String> = emptyList(),
    val selectedModel: String? = null,
    val availableOptions: List<FuelEconomyMenuOption> = emptyList(),
    val selectedOption: FuelEconomyMenuOption? = null,
    val resolvedVehicle: FuelEconomyVehicleDetail? = null,
    val isLoadingYears: Boolean = false,
    val isLoadingMakes: Boolean = false,
    val isLoadingModels: Boolean = false,
    val isLoadingOptions: Boolean = false,
    val isLoadingVehicleDetail: Boolean = false,
    val liveErrorMessage: String? = null
) {
    val isLiveLoading: Boolean
        get() = isLoadingYears || isLoadingMakes || isLoadingModels || isLoadingOptions || isLoadingVehicleDetail
}

@Immutable
data class ComparisonPickerCallbacks(
    val onSearchQueryChange: (String) -> Unit = {},
    val onOpenLiveLookup: () -> Unit = {},
    val onSelectLiveYear: (Int) -> Unit = {},
    val onSelectLiveMake: (String) -> Unit = {},
    val onSelectLiveModel: (String) -> Unit = {},
    val onSelectLiveOption: (FuelEconomyMenuOption) -> Unit = {},
    val onRetryLiveLookup: () -> Unit = {},
    val onDismiss: () -> Unit = {},
    val onSaveSelection: (ComparisonVehicleSelection) -> Unit = {},
    val onResetToFallback: () -> Unit = {},
    val onUpdateFallbackBaselineMpg: (Float) -> Unit = {},
    val onToggleWinterMpgAdjustment: (Boolean) -> Unit = {},
    val onUpdateVehicleWinterSettings: (powertrain: ComparisonPowertrain, winterLossPct: Float?) -> Unit = { _, _ -> }
)

@Immutable
sealed interface UtilityBillSheetMode {
    @Immutable
    data object Closed : UtilityBillSheetMode

    @Immutable
    sealed interface Open : UtilityBillSheetMode

    @Immutable
    data object Manual : Open

    @Immutable
    data class ReviewDraft(
        val draft: ParsedUtilityBillDraft,
        val editingBill: UtilityBillEntity? = null
    ) : Open

    @Immutable
    data class EditSaved(
        val bill: UtilityBillEntity,
        val scanError: String? = null
    ) : Open
}

@Immutable
data class ManageElectricityCallbacks(
    val onUpdateDefaultRate: (Float) -> Unit = {},
    val onSelectBill: (UtilityBillEntity) -> Unit = {},
    val onDeleteBill: (String) -> Unit = {},
    val onDeleteSession: (String) -> Unit = {},
    val onReassignSession: (String, ChargingVenue) -> Unit = { _, _ -> },
    val onUndoLastChargerUpload: () -> Unit = {},
    val onUndoAndRetagLastChargerUpload: () -> Unit = {},
    val onOpenAddBill: () -> Unit = {},
    val onOpenAddCharger: () -> Unit = {},
    val onUseSavedBillRate: () -> Unit = {},
    val onDismiss: () -> Unit = {}
)

@Immutable
data class ElectricityCostCardCallbacks(
    val onUploadChargerUsage: () -> Unit = {},
    val onOpenManualChargerSheet: () -> Unit = {},
    val onOpenManualBillSheet: () -> Unit = {},
    val onOpenManageSheet: () -> Unit = {},
    val onOpenSourceBill: (String) -> Unit = {},
    val onSaveCustomRate: (Float) -> Unit = {},
    val onSyncWallConnectors: () -> Unit = {},
    val onSyncWorkCharging: () -> Unit = {},
    val onSyncPublicCharging: () -> Unit = {},
    val onOpenPeriodLogs: (ChargingVenue) -> Unit = {}
)

@Immutable
data class InsightsElectricityImportState(
    val selectedVenue: ChargingVenue = ChargingVenue.HOME,
    val isParsingElectricityFile: Boolean = false,
    val utilityBillSheetMode: UtilityBillSheetMode = UtilityBillSheetMode.Closed,
    val pendingChargerImport: ParsedChargerImportResult? = null,
    val showChargerUsageSheet: Boolean = false
)

@Immutable
data class InsightsActions(
    val onPreviousPeriod: () -> Unit = {},
    val onNextPeriod: () -> Unit = {},
    val onUpdateGasPrice: (Float) -> Unit = {},
    val onSetGasPriceStateCode: (String) -> Unit = {},
    val onSetUseCustomGasPrice: (Boolean) -> Unit = {},
    val onSyncGasPriceNow: () -> Unit = {},
    val onUpdateBaselineMpg: (Float) -> Unit = {},
    val onSetWinterMpgAdjustmentEnabled: (Boolean) -> Unit = {},
    val onUpdateVehicleComparisonVehicle: (carId: String, selection: ComparisonVehicleSelection) -> Unit = { _, _ -> },
    val onUpdateVehicleComparisonWinterSettings: (
        carId: String,
        powertrain: ComparisonPowertrain,
        winterLossPct: Float?
    ) -> Unit = { _, _, _ -> },
    val onUpdatePhevEvSharePct: (carId: String, benchmarkId: String, evMileSharePct: Int) -> Unit = { _, _, _ -> },
    val onAddComparisonBenchmark: (carId: String, selection: ComparisonVehicleSelection) -> Unit = { _, _ -> },
    val onSwapComparisonBenchmark: (
        carId: String,
        targetBenchmarkId: String,
        selection: ComparisonVehicleSelection
    ) -> Unit = { _, _, _ -> },
    val onRemoveComparisonBenchmark: (carId: String, targetBenchmarkId: String) -> Unit = { _, _ -> },
    val onApplyComparisonPresetPack: (carId: String, pack: ComparisonPresetPack) -> Unit = { _, _ -> },
    val onAddComparisonArchetype: (carId: String, powertrain: ComparisonPowertrain) -> Unit = { _, _ -> },
    val onResetComparisonBenchmarks: (carId: String) -> Unit = {},
    val onClearVehicleComparisonVehicle: (carId: String) -> Unit = {},
    val onOpenComparisonPicker: () -> Unit = {},
    val onSearchComparisonCatalog: (String) -> Unit = {},
    val onOpenLiveComparisonLookup: () -> Unit = {},
    val onSelectLiveComparisonYear: (Int) -> Unit = {},
    val onSelectLiveComparisonMake: (String) -> Unit = {},
    val onSelectLiveComparisonModel: (String) -> Unit = {},
    val onSelectLiveComparisonOption: (FuelEconomyMenuOption) -> Unit = {},
    val onRetryLiveComparisonLookup: () -> Unit = {},
    val onSelectVenue: (ChargingVenue) -> Unit = {},
    val onUploadUtilityBillUri: (Uri) -> Unit = {},
    val onUploadChargerUsageUri: (Uri) -> Unit = {},
    val onLaunchChargerPicker: () -> Unit = {},
    val onOpenManualUtilityBillSheet: () -> Unit = {},
    val onEditUtilityBill: (UtilityBillEntity) -> Unit = {},
    val onDismissUtilityBillSheet: () -> Unit = {},
    val onSaveUtilityBill: (UtilityBillSaveRequest) -> Unit = {},
    val onOpenManualChargerUsageSheet: () -> Unit = {},
    val onDismissChargerUsageSheet: () -> Unit = {},
    val onSaveChargingSessions: (List<ChargingSessionEntity>, Int) -> Unit = { _, _ -> },
    val onUndoLastChargingUpload: () -> Unit = {},
    val onUndoAndRetagChargingUpload: () -> Unit = {},
    val onDeleteUtilityBill: (String) -> Unit = {},
    val onDeleteChargingSession: (String) -> Unit = {},
    val onReassignChargingSession: (String, ChargingVenue) -> Unit = { _, _ -> },
    val onUpdateChargingSessionCost: (String, Double) -> Unit = { _, _ -> },
    val onUpdateDefaultElectricityRate: (Float) -> Unit = {},
    val onUseSavedBillRate: () -> Unit = {},
    val onSyncWallConnectors: () -> Unit = {},
    val onSyncWorkCharging: () -> Unit = {},
    val onSyncPublicCharging: () -> Unit = {},
    val onOpenLogFuel: () -> Unit = {}
)
