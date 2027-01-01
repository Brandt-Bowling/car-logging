package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Daily EV telemetry slice used to evaluate every comparison benchmark with exact daily
 * matched gas prices and harmonic-mean **Winter MPG Degradation**.
 */
internal data class DailyComparisonSlice(
    val date: LocalDate,
    val miles: Double,
    val gasPricePerGallon: Double
)

internal data class MultiBenchmarkInput(
    val carsInScope: List<Car>,
    val selectedCarId: String?,
    val car1Id: String?,
    val car2Id: String?,
    val milesByCarId: Map<String, Int>,
    val exactMilesByCarId: Map<String, Double>,
    val dailySlicesForAnchor: List<DailyComparisonSlice>,
    val electricityCost: ElectricityCostData,
    val windowStartDay: LocalDate,
    val effectiveRangeEndDay: LocalDate,
    val overallEffectiveGasPrice: Double,
    val winterMpgAdjustmentEnabled: Boolean,
    val gasPriceStateCode: String?,
    val savedBenchmarks: List<ComparisonBenchmark>,
    val defaultElectricityRate: Float = 0.16f
)

internal data class MultiBenchmarkOutput(
    val heroAnchor: GasComparisonHeroAnchor,
    val benchmarkEvaluations: List<ComparisonBenchmarkEvaluation>
)

private data class HeroAnchorMetrics(
    val miles: Int,
    val exactMiles: Double,
    val chargingKwh: Double,
    val hasChargingData: Boolean,
    val chargingCost: Double?,
    val costPerMileDollars: Double?,
    val milesPerKwh: Double?
)

private data class BenchmarkEvalContext(
    val isDefaultGenerated: Boolean,
    val anchorMiles: Int,
    val anchorExactMiles: Double,
    val chargingCost: Double?,
    val effectiveElectricityRate: Double,
    val input: MultiBenchmarkInput
)

private data class BenchmarkRawTotals(
    val effectiveMpg: Float,
    val gallons: Double,
    val gasCost: Double,
    val electricCost: Double = 0.0,
    val effectiveElectricMiPerKwh: Float? = null,
    val evMileSharePct: Int? = null,
    val fullElectricCost: Double = 0.0,
    val fullGasCost: Double = gasCost,
    val fullGasGallons: Double = gallons
)

/**
 * Result of solving for the break-even gasoline price ($/gal) where a comparison benchmark's
 * cost equals the active EV's charging spend across the **Observation Window**.
 */
sealed interface BreakEvenResult {
    data object NoCharging : BreakEvenResult
    data object EvOnly : BreakEvenResult
    data object AlwaysEv : BreakEvenResult
    data class Price(val dollarsPerGallon: Double) : BreakEvenResult
}

/**
 * Stateless calculator producing the EV Hero Anchor Pill summary and ordered opponent
 * evaluations for the Insights Gas Comparison card.
 */
internal object MultiBenchmarkComparisonCalculator {

    const val MIN_BREAK_EVEN_GALLONS = 0.01

    private const val DEFAULT_ICE_NAME = "Ford Explorer 2.3L EcoBoost AWD"
    private const val DEFAULT_ICE_YEAR = 2025
    private const val DEFAULT_ICE_MPG = 23f

    private const val DEFAULT_HYBRID_NAME = "Toyota RAV4 Hybrid AWD"
    private const val DEFAULT_HYBRID_YEAR = 2025
    private const val DEFAULT_HYBRID_MPG = 40f

    private const val DEFAULT_PHEV_NAME = "Toyota RAV4 Plug-in Hybrid"
    private const val DEFAULT_PHEV_YEAR = 2025
    private const val DEFAULT_PHEV_MPG = 38f

    fun computeBreakEven(
        evChargingCost: Double?,
        gasGallons: Double,
        phevElecCost: Double = 0.0,
        isPhev: Boolean = false
    ): BreakEvenResult {
        val safeEvCost = evChargingCost?.takeIf { it.isFinite() && it >= 0.0 }
        val safePhevElec = phevElecCost.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        return when {
            safeEvCost == null -> BreakEvenResult.NoCharging
            !gasGallons.isFinite() || gasGallons <= MIN_BREAK_EVEN_GALLONS ->
                if (isPhev) BreakEvenResult.EvOnly else BreakEvenResult.NoCharging
            safePhevElec > 0.0 && safeEvCost - safePhevElec <= 0.0 -> BreakEvenResult.AlwaysEv
            else -> {
                val price = (safeEvCost - safePhevElec) / gasGallons
                if (price.isFinite() && price >= 0.0) {
                    BreakEvenResult.Price(price)
                } else {
                    BreakEvenResult.NoCharging
                }
            }
        }
    }

    /**
     * Recomputes a PHEV evaluation for a dragged EV-share percentage without duplicating
     * daily-slice math in the UI layer. Uses full-electric and full-gas window totals so
     * dragging to or from 0% and 100% stays exact across variable daily gas prices.
     */
    fun recomputePhevForEvShare(
        evaluation: ComparisonBenchmarkEvaluation,
        evMileSharePct: Int,
        evChargingCost: Double?,
        anchorMiles: Int
    ): ComparisonBenchmarkEvaluation {
        if (evaluation.benchmark.powertrain != ComparisonPowertrain.PHEV) return evaluation
        val clampedShare = evMileSharePct.coerceIn(
            ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
            ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
        )
        val evFraction = clampedShare / 100.0
        val gasFraction = 1.0 - evFraction
        val elecCost = (evaluation.phevFullElectricCost * evFraction * 100.0).roundToInt() / 100.0
        val gasCost = (evaluation.phevFullGasCost * gasFraction * 100.0).roundToInt() / 100.0
        val totalCost = ((elecCost + gasCost) * 100.0).roundToInt() / 100.0
        val gallons = evaluation.phevFullGasGallons * gasFraction
        val costPerMile = if (anchorMiles > 0) totalCost / anchorMiles.toDouble() else null
        val netSavings = if (evChargingCost != null && totalCost > 0.0) {
            totalCost - evChargingCost
        } else {
            null
        }
        return evaluation.copy(
            gasEquivalentCost = totalCost,
            gasGallons = gallons,
            costPerMileDollars = costPerMile,
            netFuelSavings = netSavings,
            phevElectricCost = elecCost,
            phevGasCost = gasCost,
            evMileSharePct = clampedShare,
            benchmark = evaluation.benchmark.copy(evMileSharePct = clampedShare)
        )
    }

    fun defaultLineupForCar(carId: String): List<ComparisonBenchmark> = listOf(
        ComparisonBenchmark(
            id = "default_${carId}_ice",
            carId = carId,
            sortOrder = 0,
            name = DEFAULT_ICE_NAME,
            year = DEFAULT_ICE_YEAR,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.GAS,
            ratedMpg = DEFAULT_ICE_MPG
        ),
        ComparisonBenchmark(
            id = "default_${carId}_hev",
            carId = carId,
            sortOrder = 1,
            name = DEFAULT_HYBRID_NAME,
            year = DEFAULT_HYBRID_YEAR,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.HYBRID,
            ratedMpg = DEFAULT_HYBRID_MPG
        ),
        ComparisonBenchmark(
            id = "default_${carId}_phev",
            carId = carId,
            sortOrder = 2,
            name = DEFAULT_PHEV_NAME,
            year = DEFAULT_PHEV_YEAR,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.PHEV,
            ratedMpg = DEFAULT_PHEV_MPG,
            electricMiPerKwh = WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH,
            evMileSharePct = WinterMpgDegradationCalculator.DEFAULT_PHEV_EV_MILE_SHARE_PCT
        )
    )

    fun overlaySlotZeroBenchmarks(
        carsInScope: List<Car>,
        comparisonBenchmarks: List<ComparisonBenchmark>
    ): List<Car> {
        val slotZeroByCarId = comparisonBenchmarks
            .groupBy { it.carId }
            .mapValues { (_, list) -> list.minByOrNull { it.sortOrder } }
        return carsInScope.map { car ->
            val slotZero = slotZeroByCarId[car.id]
            if (slotZero != null) {
                car.copy(
                    comparisonVehicleName = slotZero.name,
                    comparisonVehicleMpg = slotZero.ratedMpg,
                    comparisonVehicleYear = slotZero.year,
                    comparisonVehicleSource = slotZero.source.storageValue,
                    comparisonVehiclePowertrain = slotZero.powertrain.storageValue,
                    comparisonVehicleWinterLossPct = slotZero.sanitizedCustomWinterLossPct
                )
            } else {
                car
            }
        }
    }

    fun resolveAnchorCars(
        carsInScope: List<Car>,
        selectedCarId: String?,
        electricityCost: ElectricityCostData
    ): List<Car> {
        if (selectedCarId != null) {
            return carsInScope.filter { it.id == selectedCarId }
        }
        val evCars = carsInScope.filter { car -> isEvOrHasCharging(car, electricityCost) }
        return evCars.ifEmpty { carsInScope }
    }

    fun resolvePrimaryAnchorCar(
        anchorCars: List<Car>,
        car1Id: String?
    ): Car? = anchorCars.firstOrNull { it.id == car1Id } ?: anchorCars.firstOrNull()

    fun resolveLineupForAnchor(
        anchorCar: Car?,
        savedBenchmarks: List<ComparisonBenchmark>
    ): Pair<List<ComparisonBenchmark>, Boolean> {
        if (anchorCar == null) return emptyList<ComparisonBenchmark>() to true
        val savedForCar = savedBenchmarks
            .filter { it.carId == anchorCar.id }
            .sortedBy { it.sortOrder }
        val legacyMpg = anchorCar.comparisonVehicleMpg?.takeIf { it.isFinite() && it > 0f }
        return when {
            savedForCar.isNotEmpty() -> savedForCar to false
            legacyMpg != null -> buildLegacyLineup(anchorCar, legacyMpg) to true
            else -> defaultLineupForCar(anchorCar.id) to true
        }
    }

    fun compute(input: MultiBenchmarkInput): MultiBenchmarkOutput {
        val anchorCars = resolveAnchorCars(input.carsInScope, input.selectedCarId, input.electricityCost)
        val primaryAnchor = resolvePrimaryAnchorCar(anchorCars, input.car1Id)
        val isFleetScope = input.selectedCarId == null && anchorCars.size > 1
        val metrics = computeHeroAnchorMetrics(anchorCars, input)
        val (lineup, isDefaultGenerated) = resolveLineupForAnchor(primaryAnchor, input.savedBenchmarks)
        val effectiveElectricityRate = input.electricityCost.homeEffectiveRate
            .takeIf { it.isFinite() && it >= 0.0 }
            ?: input.defaultElectricityRate.toDouble().coerceAtLeast(0.0)
        val evalContext = BenchmarkEvalContext(
            isDefaultGenerated = isDefaultGenerated,
            anchorMiles = metrics.miles,
            anchorExactMiles = metrics.exactMiles,
            chargingCost = metrics.chargingCost,
            effectiveElectricityRate = effectiveElectricityRate,
            input = input
        )
        val evaluations = lineup.map { benchmark -> evaluateBenchmark(benchmark, evalContext) }
        val bestEval = evaluations
            .filter { it.netFuelSavings != null }
            .maxByOrNull { it.netFuelSavings ?: Double.NEGATIVE_INFINITY }
        val fleetSegments = if (isFleetScope) {
            buildFleetSegments(anchorCars, input.milesByCarId, metrics.miles, input.car1Id, input.car2Id)
        } else {
            emptyList()
        }
        return MultiBenchmarkOutput(
            heroAnchor = GasComparisonHeroAnchor(
                title = resolveAnchorTitle(isFleetScope, anchorCars.size, primaryAnchor),
                miles = metrics.miles,
                chargingCost = metrics.chargingCost,
                chargingKwh = metrics.chargingKwh,
                costPerMileDollars = metrics.costPerMileDollars,
                milesPerKwh = metrics.milesPerKwh,
                hasChargingData = metrics.hasChargingData,
                isFleetScope = isFleetScope,
                fleetSegments = fleetSegments,
                maxNetFuelSavings = bestEval?.netFuelSavings,
                maxSavingsBenchmarkId = bestEval?.benchmark?.id
            ),
            benchmarkEvaluations = evaluations
        )
    }

    internal fun computeDayCarMiles(
        car: Car,
        logsByCarId: Map<String, List<OdometerLogEntity>>,
        dayStartMs: Long,
        dayEndMs: Long,
        zoneId: ZoneId
    ): Double {
        val logs = logsByCarId[car.id].orEmpty()
        if (logs.size < 2) return 0.0
        return InsightsDateIntervals.calculateExactMilesInWindow(
            logs = logs,
            windowStartMs = dayStartMs,
            windowEndMs = dayEndMs,
            zoneId = zoneId
        )
    }
}

private fun isEvOrHasCharging(car: Car, electricityCost: ElectricityCostData): Boolean {
    val metrics = electricityCost.perCarMetrics[car.id]
    return car.isEv || (metrics?.sessionCount ?: 0) > 0 || (metrics?.kwh ?: 0.0) > 0.0
}

private fun buildLegacyLineup(anchorCar: Car, legacyMpg: Float): List<ComparisonBenchmark> {
    val legacyName = anchorCar.comparisonVehicleName
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        ?: formatBaselineMpgLabel(legacyMpg)
    val legacySlotZero = ComparisonBenchmark(
        id = "legacy_${anchorCar.id}_0",
        carId = anchorCar.id,
        sortOrder = 0,
        name = legacyName,
        year = anchorCar.comparisonVehicleYear?.takeIf { it > 0 },
        source = ComparisonBenchmarkEntity.normalizeSource(anchorCar.comparisonVehicleSource),
        powertrain = anchorCar.effectiveComparisonPowertrain,
        ratedMpg = legacyMpg,
        customWinterLossPct = anchorCar.effectiveCustomWinterLossPct
    )
    val complement = MultiBenchmarkComparisonCalculator.defaultLineupForCar(anchorCar.id)
        .first { it.powertrain != legacySlotZero.powertrain }
        .copy(sortOrder = 1)
    return listOf(legacySlotZero, complement)
}

private fun computeHeroAnchorMetrics(
    anchorCars: List<Car>,
    input: MultiBenchmarkInput
): HeroAnchorMetrics {
    val evMetrics = anchorCars
        .filter { car -> isEvOrHasCharging(car, input.electricityCost) }
        .mapNotNull { car -> input.electricityCost.perCarMetrics[car.id] }
    val miles = anchorCars.sumOf { input.milesByCarId[it.id] ?: 0 }
    val exactMiles = anchorCars.sumOf { input.exactMilesByCarId[it.id] ?: 0.0 }
    val chargingKwh = evMetrics.sumOf { it.kwh }
    val sessionCount = evMetrics.sumOf { it.sessionCount }
    val hasChargingData = evMetrics.isNotEmpty() && (sessionCount > 0 || chargingKwh > 0.0)
    val chargingCost = if (hasChargingData) evMetrics.sumOf { it.cost } else null
    val costPerMile = chargingCost?.takeIf { miles > 0 }?.let { it / miles.toDouble() }
    val milesPerKwh = if (hasChargingData && chargingKwh > 0.0 && miles > 0) miles.toDouble() / chargingKwh else null
    return HeroAnchorMetrics(
        miles = miles,
        exactMiles = exactMiles,
        chargingKwh = chargingKwh,
        hasChargingData = hasChargingData,
        chargingCost = chargingCost,
        costPerMileDollars = costPerMile,
        milesPerKwh = milesPerKwh
    )
}

private fun resolveAnchorTitle(
    isFleetScope: Boolean,
    anchorCount: Int,
    primaryAnchor: Car?
): String = when {
    isFleetScope -> "EV fleet ($anchorCount)"
    primaryAnchor != null -> primaryAnchor.model.ifBlank { primaryAnchor.displayName }
    else -> "No vehicle"
}

private fun evaluateBenchmark(
    benchmark: ComparisonBenchmark,
    context: BenchmarkEvalContext
): ComparisonBenchmarkEvaluation {
    val ratedMpg = benchmark.ratedMpg.coerceAtLeast(WinterMpgDegradationCalculator.MIN_EFFECTIVE_MPG)
    val winterConfig = WinterDegradationConfig(
        powertrain = benchmark.powertrain,
        stateCode = context.input.gasPriceStateCode,
        customPeakLossPct = benchmark.sanitizedCustomWinterLossPct,
        enabled = context.input.winterMpgAdjustmentEnabled
    )
    val activeSlices = context.input.dailySlicesForAnchor.filter { it.miles > 0.0 }
    val totals = if (activeSlices.isNotEmpty()) {
        evaluateFromDailySlices(benchmark, ratedMpg, winterConfig, activeSlices, context)
    } else {
        evaluateFromDateRange(benchmark, ratedMpg, winterConfig, context)
    }

    val winterLossPct = resolveWinterLossPct(
        enabled = context.input.winterMpgAdjustmentEnabled,
        ratedMpg = ratedMpg,
        effectiveMpg = totals.effectiveMpg
    )
    val isWinterAdjusted = winterLossPct >= WinterMpgDegradationCalculator.ACTIVE_LOSS_DISPLAY_THRESHOLD_PCT
    val totalEquivCost = if (benchmark.powertrain == ComparisonPowertrain.PHEV) {
        ((totals.electricCost + totals.gasCost) * 100.0).roundToInt() / 100.0
    } else {
        totals.gasCost
    }
    val costPerMile = if (context.anchorMiles > 0) totalEquivCost / context.anchorMiles.toDouble() else null
    val netSavings = if (context.chargingCost != null && totalEquivCost > 0.0) {
        totalEquivCost - context.chargingCost
    } else {
        null
    }
    return ComparisonBenchmarkEvaluation(
        benchmark = benchmark,
        displayLabel = benchmark.displayName,
        effectiveMpg = totals.effectiveMpg,
        ratedMpg = ratedMpg,
        winterMpgLossPct = winterLossPct,
        isWinterAdjusted = isWinterAdjusted,
        gasEquivalentCost = totalEquivCost,
        gasGallons = totals.gallons,
        costPerMileDollars = costPerMile,
        netFuelSavings = netSavings,
        isDefaultGenerated = context.isDefaultGenerated,
        phevElectricCost = totals.electricCost,
        phevGasCost = totals.gasCost,
        effectiveElectricMiPerKwh = totals.effectiveElectricMiPerKwh,
        evMileSharePct = totals.evMileSharePct,
        phevFullElectricCost = totals.fullElectricCost,
        phevFullGasCost = totals.fullGasCost,
        phevFullGasGallons = totals.fullGasGallons
    )
}

private data class RawFullTotals(
    val effectiveMpg: Float,
    val fullGasGallons: Double,
    val fullGasCost: Double,
    val effectiveElectricMiPerKwh: Float,
    val fullElectricCost: Double
)

private fun evaluateFromDailySlices(
    benchmark: ComparisonBenchmark,
    ratedMpg: Float,
    winterConfig: WinterDegradationConfig,
    activeSlices: List<DailyComparisonSlice>,
    context: BenchmarkEvalContext
): BenchmarkRawTotals {
    val isPhev = benchmark.powertrain == ComparisonPowertrain.PHEV
    val ratedElecMiPerKwh = benchmark.electricMiPerKwh?.takeIf { it.isFinite() && it > 0f }
        ?: WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH
    var fullGasGallons = 0.0
    var fullGasCost = 0.0
    var fullElecKwh = 0.0
    var fullElecCost = 0.0
    var exactMilesSum = 0.0
    for (slice in activeSlices) {
        val dayMpg = WinterMpgDegradationCalculator.effectiveMpgForDate(ratedMpg, slice.date, winterConfig)
        val dayFullGallons = slice.miles / dayMpg
        exactMilesSum += slice.miles
        fullGasGallons += dayFullGallons
        fullGasCost += dayFullGallons * slice.gasPricePerGallon
        if (isPhev) {
            val dayElecEff = WinterMpgDegradationCalculator.effectiveElectricMiPerKwhForDate(
                ratedMiPerKwh = ratedElecMiPerKwh,
                date = slice.date,
                stateCode = context.input.gasPriceStateCode,
                enabled = context.input.winterMpgAdjustmentEnabled
            )
            val dayFullKwh = slice.miles / dayElecEff
            fullElecKwh += dayFullKwh
            fullElecCost += dayFullKwh * context.effectiveElectricityRate
        }
    }
    val effectiveMpg = if (context.input.winterMpgAdjustmentEnabled && fullGasGallons > 0.0) {
        (exactMilesSum / fullGasGallons).toFloat().coerceAtLeast(1f)
    } else {
        ratedMpg
    }
    val scale = resolveMileScale(context.anchorMiles, context.anchorExactMiles, exactMilesSum)
    val effectiveElecEff = if (context.input.winterMpgAdjustmentEnabled && fullElecKwh > 0.0) {
        (exactMilesSum / fullElecKwh).toFloat().coerceAtLeast(WinterMpgDegradationCalculator.MIN_EFFECTIVE_MI_PER_KWH)
    } else {
        ratedElecMiPerKwh
    }
    return buildBenchmarkRawTotals(
        benchmark = benchmark,
        totals = RawFullTotals(
            effectiveMpg = effectiveMpg,
            fullGasGallons = fullGasGallons * scale,
            fullGasCost = fullGasCost * scale,
            effectiveElectricMiPerKwh = effectiveElecEff,
            fullElectricCost = fullElecCost * scale
        )
    )
}

private fun evaluateFromDateRange(
    benchmark: ComparisonBenchmark,
    ratedMpg: Float,
    winterConfig: WinterDegradationConfig,
    context: BenchmarkEvalContext
): BenchmarkRawTotals {
    val isPhev = benchmark.powertrain == ComparisonPowertrain.PHEV
    val effectiveMpg = if (context.input.winterMpgAdjustmentEnabled) {
        WinterMpgDegradationCalculator.effectiveMpgForDateRange(
            ratedMpg = ratedMpg,
            startDate = context.input.windowStartDay,
            endDate = context.input.effectiveRangeEndDay,
            config = winterConfig
        ).toFloat()
    } else {
        ratedMpg
    }
    val fullGasGallons = context.anchorMiles / effectiveMpg.toDouble()
    val fullGasCost = fullGasGallons * context.input.overallEffectiveGasPrice
    val ratedElecMiPerKwh = benchmark.electricMiPerKwh?.takeIf { it.isFinite() && it > 0f }
        ?: WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH
    val effectiveElecEff = if (isPhev && context.input.winterMpgAdjustmentEnabled) {
        WinterMpgDegradationCalculator.effectiveElectricMiPerKwhForDateRange(
            ratedMiPerKwh = ratedElecMiPerKwh,
            startDate = context.input.windowStartDay,
            endDate = context.input.effectiveRangeEndDay,
            stateCode = context.input.gasPriceStateCode,
            enabled = true
        ).toFloat()
    } else {
        ratedElecMiPerKwh
    }
    val fullElecCost = if (isPhev) {
        (context.anchorMiles / effectiveElecEff.toDouble()) * context.effectiveElectricityRate
    } else {
        0.0
    }
    return buildBenchmarkRawTotals(
        benchmark = benchmark,
        totals = RawFullTotals(
            effectiveMpg = effectiveMpg,
            fullGasGallons = fullGasGallons,
            fullGasCost = fullGasCost,
            effectiveElectricMiPerKwh = effectiveElecEff,
            fullElectricCost = fullElecCost
        )
    )
}

private fun buildBenchmarkRawTotals(
    benchmark: ComparisonBenchmark,
    totals: RawFullTotals
): BenchmarkRawTotals {
    if (benchmark.powertrain != ComparisonPowertrain.PHEV) {
        return BenchmarkRawTotals(
            effectiveMpg = totals.effectiveMpg,
            gallons = totals.fullGasGallons,
            gasCost = (totals.fullGasCost * 100.0).roundToInt() / 100.0,
            fullGasCost = totals.fullGasCost,
            fullGasGallons = totals.fullGasGallons
        )
    }
    val sharePct = benchmark.evMileSharePct.coerceIn(
        ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
        ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
    )
    val evShare = sharePct / 100.0
    val gasShare = 1.0 - evShare
    return BenchmarkRawTotals(
        effectiveMpg = totals.effectiveMpg,
        gallons = totals.fullGasGallons * gasShare,
        gasCost = (totals.fullGasCost * gasShare * 100.0).roundToInt() / 100.0,
        electricCost = (totals.fullElectricCost * evShare * 100.0).roundToInt() / 100.0,
        effectiveElectricMiPerKwh = totals.effectiveElectricMiPerKwh,
        evMileSharePct = sharePct,
        fullElectricCost = totals.fullElectricCost,
        fullGasCost = totals.fullGasCost,
        fullGasGallons = totals.fullGasGallons
    )
}

private fun resolveMileScale(anchorMiles: Int, anchorExactMiles: Double, sliceMiles: Double): Double = when {
    anchorMiles <= 0 -> 0.0
    anchorExactMiles > 0.0 -> anchorMiles.toDouble() / anchorExactMiles
    else -> anchorMiles.toDouble() / sliceMiles
}

private fun resolveWinterLossPct(enabled: Boolean, ratedMpg: Float, effectiveMpg: Float): Float {
    if (!enabled || ratedMpg <= 0f) return 0f
    val rawLossPct = (((ratedMpg - effectiveMpg) / ratedMpg) * 100f).coerceIn(0f, 99f)
    return if (rawLossPct < 0.05f) 0f else rawLossPct
}

private fun buildFleetSegments(
    anchorCars: List<Car>,
    milesByCarId: Map<String, Int>,
    totalMiles: Int,
    car1Id: String?,
    car2Id: String?
): List<FleetShareSegment> {
    val equalShare = if (anchorCars.isNotEmpty()) 1f / anchorCars.size else 0f
    return anchorCars.mapIndexed { index, car ->
        val miles = milesByCarId[car.id] ?: 0
        val shareFraction = if (totalMiles > 0) {
            (miles.toFloat() / totalMiles.toFloat()).coerceIn(0f, 1f)
        } else {
            equalShare
        }
        val accentSlot = when {
            car1Id != null && car.id == car1Id -> 0
            car2Id != null && car.id == car2Id -> 1
            else -> index % 3
        }
        FleetShareSegment(
            carId = car.id,
            carName = car.model.ifBlank { car.displayName },
            miles = miles,
            shareFraction = shareFraction,
            accentSlot = accentSlot
        )
    }
}
