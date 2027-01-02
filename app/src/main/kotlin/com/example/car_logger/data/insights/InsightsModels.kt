package com.example.car_logger.data.insights

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.model.FuelFillUp
import java.util.Locale

enum class InsightsTimeGranularity(
    val label: String,
    val triggerLabel: String,
    val menuSubtitle: String
) {
    WEEKLY(label = "Week", triggerLabel = "Week", menuSubtitle = "7 days (Mon – Sun)"),
    MONTHLY(label = "Month", triggerLabel = "Month", menuSubtitle = "Calendar month"),
    THREE_MONTHS(label = "3 Months", triggerLabel = "3 Mo", menuSubtitle = "Rolling 3 months"),
    YTD(label = "Year", triggerLabel = "Year", menuSubtitle = "Calendar year")
}

@Immutable
data class ObservationWindowDisplayLabel(
    val primaryRange: String,
    val yearSublabel: String? = null
)

enum class ChargingVenue(val label: String, val shortLabel: String) {
    HOME("Home charging", "Home"),
    WORK("Work charging", "Work"),
    PUBLIC("Public charging", "Public")
}

@Immutable
data class DrivingActivityBar(
    val label: String,
    val shortLabel: String = label,
    val car1Miles: Int,
    val car2Miles: Int,
    val totalMiles: Int,
    val startDateMs: Long,
    val endDateMs: Long
)

@Immutable
data class CarElectricityMetrics(
    val kwh: Double = 0.0,
    val cost: Double = 0.0,
    val sessionCount: Int = 0
)

@Immutable
data class VehicleGasComparisonItem(
    val carId: String,
    val carName: String,
    val isEv: Boolean,
    val miles: Int,
    val comparisonVehicleLabel: String,
    val hasAssignedComparisonVehicle: Boolean,
    val effectiveBaselineMpg: Float,
    val gasEquivalentCost: Double,
    val gasGallons: Double,
    val chargingCost: Double?,
    val chargingKwh: Double,
    val hasChargingData: Boolean,
    val ratedBaselineMpg: Float = effectiveBaselineMpg,
    val comparisonPowertrain: ComparisonPowertrain = ComparisonPowertrain.GAS,
    val winterMpgLossPct: Float = 0f,
    val customWinterLossPct: Float? = null
) {
    val isWinterAdjusted: Boolean
        get() = winterMpgLossPct >= WinterMpgDegradationCalculator.ACTIVE_LOSS_DISPLAY_THRESHOLD_PCT
}

@Immutable
data class FleetShareSegment(
    val carId: String,
    val carName: String,
    val miles: Int,
    val shareFraction: Float,
    val accentSlot: Int
)

@Immutable
data class GasComparisonHeroAnchor(
    val title: String,
    val miles: Int,
    val chargingCost: Double?,
    val chargingKwh: Double,
    val costPerMileDollars: Double?,
    val milesPerKwh: Double?,
    val hasChargingData: Boolean,
    val isFleetScope: Boolean,
    val fleetSegments: List<FleetShareSegment> = emptyList(),
    val maxNetFuelSavings: Double? = null,
    val maxSavingsBenchmarkId: String? = null
)

@Immutable
data class PhevEvaluationBreakdown(
    val electricCost: Double,
    val gasCost: Double,
    val effectiveElectricMiPerKwh: Float,
    val evMileSharePct: Int,
    val fullElectricCost: Double = electricCost,
    val fullGasCost: Double = gasCost,
    val fullGasGallons: Double = 0.0
)

@Immutable
data class ComparisonBenchmarkEvaluation(
    val benchmark: ComparisonBenchmark,
    val displayLabel: String,
    val effectiveMpg: Float,
    val ratedMpg: Float,
    val winterMpgLossPct: Float,
    val isWinterAdjusted: Boolean,
    val gasEquivalentCost: Double,
    val gasGallons: Double,
    val costPerMileDollars: Double?,
    val netFuelSavings: Double?,
    val isDefaultGenerated: Boolean = false,
    val phevBreakdown: PhevEvaluationBreakdown? = null
)

@Immutable
data class GasComparisonData(
    val totalCost: Double,
    val totalGallons: Double,
    val co2Lbs: Int,
    val car1Cost: Double,
    val car1Gallons: Double,
    val car2Cost: Double,
    val car2Gallons: Double,
    val electricityTotalCost: Double = 0.0,
    val netFuelSavings: Double? = null,
    val vehicleItems: List<VehicleGasComparisonItem> = emptyList(),
    val winterAdjustmentEnabled: Boolean = false,
    val isWinterAdjustmentActive: Boolean = false,
    val winterClimateLabel: String? = null,
    val winterClimateTier: WinterClimateTier = WinterClimateTier.SEVERE,
    val averageWinterLossPct: Float = 0f,
    val heroAnchor: GasComparisonHeroAnchor? = null,
    val benchmarkEvaluations: List<ComparisonBenchmarkEvaluation> = emptyList(),
    val effectiveGasPrice: Double = 0.0
) {
    companion object {
        fun empty(
            winterAdjustmentEnabled: Boolean = false,
            gasPriceStateCode: String? = null
        ): GasComparisonData = GasComparisonData(
            totalCost = 0.0,
            totalGallons = 0.0,
            co2Lbs = 0,
            car1Cost = 0.0,
            car1Gallons = 0.0,
            car2Cost = 0.0,
            car2Gallons = 0.0,
            winterAdjustmentEnabled = winterAdjustmentEnabled,
            winterClimateLabel = WinterMpgDegradationCalculator.formatClimateSummary(gasPriceStateCode),
            winterClimateTier = WinterMpgDegradationCalculator.climateTierForState(gasPriceStateCode)
        )
    }
}

internal fun formatCompactMpgValue(value: Float): String = if (value == value.toInt().toFloat()) {
    value.toInt().toString()
} else {
    String.format(Locale.US, "%.1f", value)
}

internal fun formatBaselineMpgLabel(mpg: Float): String = "${formatCompactMpgValue(mpg)} MPG"

data class PeriodChargingLogItem(
    val session: ChargingSessionEntity,
    val attributedKwh: Double,
    val attributedCost: Double,
    val effectiveRate: Double,
    val isEstimatedRate: Boolean,
    val isSharedSplit: Boolean,
    val isProratedSummary: Boolean,
    val avoidedHomeCost: Double = 0.0
)

data class ElectricityCostData(
    val hasHomeData: Boolean = false,
    val hasWorkData: Boolean = false,
    val hasPublicData: Boolean = false,
    val hasAnyData: Boolean = false,
    // Home charging metrics for the current period & vehicle filter
    val homeTotalCost: Double = 0.0,
    val homeTotalKwh: Double = 0.0,
    val homeMilesPerKwh: Double? = null,
    val homeCostPerMile: Double? = null,
    val homeEffectiveRate: Double = 0.16,
    val homeRateSourceLabel: String = "Default rate",
    val homeSourceBillId: String? = null,
    val homeIsEstimatedRate: Boolean = true,
    val homeIsCustomRate: Boolean = false,
    val homeHasMatchedBill: Boolean = false,
    val homeCar1Cost: Double = 0.0,
    val homeCar1Kwh: Double = 0.0,
    val homeCar1SharePct: Int = 0,
    val homeCar2Cost: Double = 0.0,
    val homeCar2Kwh: Double = 0.0,
    val homeCar2SharePct: Int = 0,
    val homeSessionCount: Int = 0,
    val homePeriodLogs: List<PeriodChargingLogItem> = emptyList(),
    // Work charging (free) metrics for the current period & vehicle filter
    val workTotalKwh: Double = 0.0,
    val workAvoidedHomeCost: Double = 0.0,
    val workCar1Kwh: Double = 0.0,
    val workCar1SharePct: Int = 0,
    val workCar2Kwh: Double = 0.0,
    val workCar2SharePct: Int = 0,
    val workSessionCount: Int = 0,
    val workPeriodLogs: List<PeriodChargingLogItem> = emptyList(),
    // Public charging metrics for the current period & vehicle filter
    val publicTotalCost: Double = 0.0,
    val publicTotalKwh: Double = 0.0,
    val publicMilesPerKwh: Double? = null,
    val publicCostPerMile: Double? = null,
    val publicEffectiveRate: Double = 0.0,
    val publicRateSourceLabel: String = "Receipts",
    val publicCar1Cost: Double = 0.0,
    val publicCar1Kwh: Double = 0.0,
    val publicCar1SharePct: Int = 0,
    val publicCar2Cost: Double = 0.0,
    val publicCar2Kwh: Double = 0.0,
    val publicCar2SharePct: Int = 0,
    val publicSessionCount: Int = 0,
    val publicPeriodLogs: List<PeriodChargingLogItem> = emptyList(),
    // Combined (Home + Work + Public) metrics for the current period & vehicle filter
    val combinedTotalCost: Double = 0.0,
    val combinedTotalKwh: Double = 0.0,
    val combinedMilesPerKwh: Double? = null,
    val combinedCostPerMile: Double? = null,
    // Overall bill status
    val latestBillEffectiveRate: Double? = null,
    val latestBillLabel: String? = null,
    val perCarMetrics: Map<String, CarElectricityMetrics> = emptyMap()
)

data class InsightsUiState(
    val selectedCarId: String? = null, // null for both cars
    val granularity: InsightsTimeGranularity = InsightsTimeGranularity.WEEKLY,
    val totalMiles: Int = 0,
    val fleetTotalMiles: Int = 0,
    val car1Id: String? = null,
    val car1Name: String = "",
    val car1Miles: Int = 0,
    val car1SharePct: Int = 0,
    val car1DailyRate: Float = 0f,
    val car2Id: String? = null,
    val car2Name: String = "",
    val car2Miles: Int = 0,
    val car2SharePct: Int = 0,
    val car2DailyRate: Float = 0f,
    val observationWindowText: String = "",
    val activityBars: List<DrivingActivityBar> = emptyList(),
    val gasComparison: GasComparisonData = GasComparisonData.empty(
        winterAdjustmentEnabled = PreferencesManager.DEFAULT_WINTER_MPG_ADJUSTMENT_ENABLED
    ),
    val gasPrice: Float = 3.65f,
    val baselineMpg: Float = 28.0f,
    val hasOdometerData: Boolean = false,
    val canGoPrevious: Boolean = false,
    val canGoNext: Boolean = false,
    val periodOffset: Int = 0,
    val electricityCost: ElectricityCostData = ElectricityCostData(),
    val defaultElectricityRate: Float = 0.16f,
    val useCustomElectricityRate: Boolean = false,
    val utilityBills: List<UtilityBillEntity> = emptyList(),
    val chargingSessions: List<ChargingSessionEntity> = emptyList(),
    val effectiveGasPrice: Double = gasPrice.toDouble(),
    val useCustomGasPrice: Boolean = false,
    val gasPriceStateCode: String? = null,
    val gasPriceAreaLabel: String = "Default · Week",
    val gasPriceIsStale: Boolean = false,
    val gasPriceAsOfDateIso: String? = null,
    val recentGasPriceSnapshots: List<GasPriceSnapshotEntity> = emptyList(),
    val gasPriceSnapshots: List<GasPriceSnapshotEntity> = emptyList(),
    val gasPricePeriodHistory: GasPricePeriodHistory = GasPricePeriodHistory(),
    val lastGasPriceSyncTimeMs: Long? = null,
    val lastGasPriceSyncStatus: String? = null,
    val isSyncingGasPrice: Boolean = false,
    val oilPriceApiKeyConfigured: Boolean = false,
    val fuelInsights: FuelInsightsData = FuelInsightsData(),
    val fuelFillUps: List<FuelFillUp> = emptyList(),
    val winterMpgAdjustmentEnabled: Boolean = PreferencesManager.DEFAULT_WINTER_MPG_ADJUSTMENT_ENABLED
)

@Immutable
data class GasPriceHistoryPoint(
    val dateIso: String,
    val epochDay: Long,
    val pricePerGallon: Double,
    val stateCode: String,
    val label: String
)

@Immutable
data class GasPriceHistoryBucket(
    val label: String,
    val shortLabel: String,
    val avgPricePerGallon: Double?,
    val snapshotCount: Int
)

@Immutable
data class GasPricePeriodHistory(
    val windowLabel: String = "",
    val granularity: InsightsTimeGranularity = InsightsTimeGranularity.WEEKLY,
    val startEpochDay: Long = 0L,
    val endEpochDay: Long = 0L,
    val points: List<GasPriceHistoryPoint> = emptyList(),
    val buckets: List<GasPriceHistoryBucket> = emptyList(),
    val minPrice: Double? = null,
    val maxPrice: Double? = null,
    val avgPrice: Double? = null
)
