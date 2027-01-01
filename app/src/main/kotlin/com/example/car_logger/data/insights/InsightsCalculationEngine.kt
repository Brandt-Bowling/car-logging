package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.ComparisonBenchmark
import java.time.Instant
import java.time.LocalDate
import java.time.Year
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

object InsightsCalculationEngine {

    private val zoneId = ZoneId.systemDefault()

    fun resolveActiveCars(cars: List<Car>): List<Car> = cars.filter { !it.isArchived }.ifEmpty { cars }

    fun computeUiState(
        cars: List<Car>,
        allLogs: List<OdometerLogEntity>,
        granularity: InsightsTimeGranularity,
        selectedCarId: String?,
        gasPrice: Float,
        baselineMpg: Float,
        periodOffset: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        utilityBills: List<UtilityBillEntity> = emptyList(),
        chargingSessions: List<ChargingSessionEntity> = emptyList(),
        defaultElectricityRate: Float = 0.16f,
        useCustomElectricityRate: Boolean = false,
        gasPriceSnapshots: List<GasPriceSnapshotEntity> = emptyList(),
        useCustomGasPrice: Boolean = false,
        gasPriceStateCode: String? = null,
        fuelFillUps: List<FuelFillUpEntity> = emptyList(),
        winterMpgAdjustmentEnabled: Boolean = false,
        comparisonBenchmarks: List<ComparisonBenchmark> = emptyList()
    ): InsightsUiState {
        val activeCars = resolveActiveCars(cars)
        val fuelFillUpModels = fuelFillUps.map { it.toModel() }.sortedByDescending { it.timestampMs }
        val input = InsightsCalculationInput(
            activeCars = activeCars,
            granularity = granularity,
            selectedCarId = selectedCarId,
            gasPrice = gasPrice,
            baselineMpg = baselineMpg,
            periodOffset = periodOffset,
            nowMs = nowMs,
            intervals = InsightsDateIntervals.generateIntervals(granularity, periodOffset, nowMs, zoneId),
            chargingSessions = chargingSessions,
            sortedBills = utilityBills.sortedByDescending { it.endDateMs },
            sortedSessions = chargingSessions.sortedByDescending { it.startDateMs },
            rateConfig = ElectricityRateConfig(
                utilityBills = utilityBills,
                defaultElectricityRate = defaultElectricityRate,
                useCustomElectricityRate = useCustomElectricityRate,
                zoneId = zoneId
            ),
            gasPriceSnapshots = gasPriceSnapshots,
            useCustomGasPrice = useCustomGasPrice,
            gasPriceStateCode = gasPriceStateCode,
            fuelFillUps = fuelFillUpModels,
            winterMpgAdjustmentEnabled = winterMpgAdjustmentEnabled
        )

        if (activeCars.isEmpty() || allLogs.isEmpty()) {
            val car1 = activeCars.firstOrNull()
            val car2 = activeCars.getOrNull(1)
            return InsightsStateFallbacks.buildEmptyOrInsufficientState(
                input = input,
                car1 = car1,
                car2 = car2,
                car1Name = car1?.model ?: car1?.displayName ?: "",
                car2Name = car2?.model ?: car2?.displayName ?: "",
                observationWindowText = "No odometer readings logged yet"
            )
        }

        val telemetryLogs = filterTelemetryLogs(allLogs)
        val sortedCars = InsightsStateFallbacks.prioritizeActiveCars(activeCars, telemetryLogs, selectedCarId)
        val car1 = sortedCars.firstOrNull()
        val car2 = if (selectedCarId != null) null else sortedCars.getOrNull(1)
        val logsByCarId = sortedCars.associate { car -> car.id to carLogsFor(car, telemetryLogs) }
        val car1Logs = car1?.id?.let { logsByCarId[it] }.orEmpty()
        val car2Logs = car2?.id?.let { logsByCarId[it] }.orEmpty()

        val hasSufficientLogs = if (selectedCarId != null) {
            (logsByCarId[selectedCarId]?.size ?: 0) >= 2
        } else {
            sortedCars.any { (logsByCarId[it.id]?.size ?: 0) >= 2 }
        }

        if (!hasSufficientLogs) {
            return InsightsStateFallbacks.buildInsufficientLogsState(
                input = input,
                car1 = car1,
                car2 = car2,
                car1Logs = car1Logs,
                car2Logs = car2Logs,
                telemetryLogs = telemetryLogs
            )
        }

        if (input.intervals.isEmpty()) {
            return buildEmptyIntervalsState(input, car1, car2)
        }

        val eligibleLogs = resolveEligibleLogs(selectedCarId, sortedCars, logsByCarId)
        val minTimestamp = eligibleLogs.minOf { it.timestamp }
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val earliestShownStartMs = input.intervals.first().startMs
        val earliestSessionMs = chargingSessions.minOfOrNull { it.startDateMs }
        val earliestFillUpMs = fuelFillUpModels.minOfOrNull { it.timestampMs }
        val canGoPrevious = minTimestamp < earliestShownStartMs ||
            (earliestSessionMs != null && earliestSessionMs < earliestShownStartMs) ||
            (earliestFillUpMs != null && earliestFillUpMs < earliestShownStartMs)

        val activityBars = computeActivityBars(car1, car2, car1Logs, car2Logs, input.intervals)
        val totalC1Miles = activityBars.sumOf { it.car1Miles }
        val totalC2Miles = activityBars.sumOf { it.car2Miles }
        val milesByCarId = sortedCars.associate { car ->
            val logs = logsByCarId[car.id].orEmpty()
            val miles = when (car.id) {
                car1?.id -> totalC1Miles
                car2?.id -> totalC2Miles
                else -> input.intervals.sumOf { interval ->
                    InsightsDateIntervals.calculateMilesInWindow(logs, interval.startMs, interval.endMs, zoneId)
                }
            }
            car.id to miles
        }
        val allSortedMiles = milesByCarId.values.sum()
        val filteredTotalMiles = if (selectedCarId == null) {
            allSortedMiles
        } else {
            milesByCarId[selectedCarId] ?: 0
        }

        val totalFleetMiles = allSortedMiles.coerceAtLeast(1)
        val car1Pct = when {
            car2 == null -> 100
            (totalC1Miles + totalC2Miles) == 0 -> 50
            else -> ((totalC1Miles.toFloat() / (totalC1Miles + totalC2Miles).coerceAtLeast(1)) * 100f)
                .roundToInt()
                .coerceIn(0, 100)
        }
        val car2Pct = if (car2 == null) 0 else (100 - car1Pct).coerceIn(0, 100)
        val daysCount = resolveObservationDaysCount(granularity, periodOffset, now)
        val evMilesByCarId = sortedCars.filter { it.isEv }.associate { ev ->
            ev.id to (milesByCarId[ev.id] ?: 0)
        }

        val electricityContext = input.toElectricityContext(
            car1 = car1,
            car2 = car2,
            car1Miles = totalC1Miles,
            car2Miles = totalC2Miles,
            evMilesByCarId = evMilesByCarId,
            sortedCars = sortedCars,
            milesByCarId = milesByCarId
        )
        val electricityCost = ElectricityCostCalculator.computeElectricityCost(electricityContext)
        val effectiveMpg = baselineMpg.coerceAtLeast(1.0f)
        val (gasComparison, gasMetadata) = computeGasComparison(
            context = electricityContext,
            input = input,
            logsByCarId = logsByCarId,
            fallbackBaselineMpg = effectiveMpg,
            today = now,
            electricityCost = electricityCost,
            comparisonBenchmarks = comparisonBenchmarks
        )
        val fuelInsights = FuelMetricsCalculator.computeFuelInsights(
            cars = activeCars,
            selectedCarId = selectedCarId,
            fillUps = fuelFillUpModels,
            windowStartMs = input.intervals.first().startMs,
            windowEndMs = input.intervals.last().endMs,
            milesByCarId = milesByCarId
        )

        return InsightsUiState(
            selectedCarId = selectedCarId,
            granularity = granularity,
            totalMiles = filteredTotalMiles,
            fleetTotalMiles = totalFleetMiles,
            car1Id = car1?.id,
            car1Name = car1?.model?.ifBlank { car1.displayName } ?: "Vehicle 1",
            car1Miles = totalC1Miles,
            car1SharePct = car1Pct,
            car1DailyRate = (totalC1Miles / daysCount).toFloat(),
            car2Id = car2?.id,
            car2Name = car2?.model?.ifBlank { car2.displayName } ?: "Vehicle 2",
            car2Miles = totalC2Miles,
            car2SharePct = car2Pct,
            car2DailyRate = (totalC2Miles / daysCount).toFloat(),
            observationWindowText = formatObservationWindowText(granularity, periodOffset, now),
            activityBars = activityBars,
            gasComparison = gasComparison,
            gasPrice = gasPrice,
            baselineMpg = baselineMpg,
            hasOdometerData = true,
            canGoPrevious = canGoPrevious,
            canGoNext = periodOffset < 0,
            periodOffset = periodOffset,
            electricityCost = electricityCost,
            defaultElectricityRate = defaultElectricityRate,
            useCustomElectricityRate = useCustomElectricityRate,
            utilityBills = input.sortedBills,
            chargingSessions = input.sortedSessions,
            effectiveGasPrice = gasMetadata.effectiveGasPrice,
            useCustomGasPrice = useCustomGasPrice,
            gasPriceStateCode = gasPriceStateCode,
            gasPriceAreaLabel = gasMetadata.areaLabel,
            gasPriceIsStale = gasMetadata.isStale,
            gasPriceAsOfDateIso = gasMetadata.asOfDateIso,
            recentGasPriceSnapshots = gasMetadata.recentSnapshots,
            gasPriceSnapshots = gasMetadata.allSnapshots,
            gasPricePeriodHistory = gasMetadata.periodHistory,
            fuelInsights = fuelInsights,
            fuelFillUps = fuelFillUpModels,
            winterMpgAdjustmentEnabled = winterMpgAdjustmentEnabled
        )
    }

    private fun filterTelemetryLogs(allLogs: List<OdometerLogEntity>): List<OdometerLogEntity> = allLogs.filter { it.isTelemetryOrMileageBaseline() }

    private fun carLogsFor(car: Car?, telemetryLogs: List<OdometerLogEntity>): List<OdometerLogEntity> = if (car != null) telemetryLogs.filter { it.carId == car.id }.sortedBy { it.timestamp } else emptyList()

    private fun resolveEligibleLogs(
        selectedCarId: String?,
        sortedCars: List<Car>,
        logsByCarId: Map<String, List<OdometerLogEntity>>
    ): List<OdometerLogEntity> = if (selectedCarId != null) {
        logsByCarId[selectedCarId].orEmpty()
    } else {
        sortedCars.flatMap { car ->
            val logs = logsByCarId[car.id].orEmpty()
            if (logs.size >= 2) logs else emptyList()
        }
    }

    private fun buildEmptyIntervalsState(
        input: InsightsCalculationInput,
        car1: Car?,
        car2: Car?
    ): InsightsUiState {
        val today = Instant.ofEpochMilli(input.nowMs).atZone(zoneId).toLocalDate()
        val windowLabel = formatObservationWindowText(input.granularity, input.periodOffset, today)
        val gasMeta = GasPriceResolver.buildPeriodMetadata(
            snapshots = input.gasPriceSnapshots,
            fallbackGasPrice = input.gasPrice,
            useCustomGasPrice = input.useCustomGasPrice,
            gasPriceStateCode = input.gasPriceStateCode,
            today = today,
            granularity = input.granularity,
            intervals = input.intervals,
            windowLabel = windowLabel,
            zoneId = zoneId
        )
        return InsightsUiState(
            selectedCarId = input.selectedCarId,
            granularity = input.granularity,
            car1Id = car1?.id,
            car1Name = car1?.model?.ifBlank { car1.displayName } ?: "",
            car2Id = car2?.id,
            car2Name = car2?.model?.ifBlank { car2.displayName } ?: "",
            gasPrice = input.gasPrice,
            baselineMpg = input.baselineMpg,
            hasOdometerData = true,
            observationWindowText = "No intervals in this period",
            gasComparison = GasComparisonData.empty(
                winterAdjustmentEnabled = input.winterMpgAdjustmentEnabled,
                gasPriceStateCode = input.gasPriceStateCode
            ),
            canGoPrevious = false,
            canGoNext = input.periodOffset < 0,
            periodOffset = input.periodOffset,
            defaultElectricityRate = input.rateConfig.defaultElectricityRate,
            useCustomElectricityRate = input.rateConfig.useCustomElectricityRate,
            utilityBills = input.sortedBills,
            chargingSessions = input.sortedSessions,
            effectiveGasPrice = gasMeta.effectiveGasPrice,
            useCustomGasPrice = input.useCustomGasPrice,
            gasPriceStateCode = input.gasPriceStateCode,
            gasPriceAreaLabel = gasMeta.areaLabel,
            gasPriceIsStale = gasMeta.isStale,
            gasPriceAsOfDateIso = gasMeta.asOfDateIso,
            recentGasPriceSnapshots = gasMeta.recentSnapshots,
            gasPriceSnapshots = gasMeta.allSnapshots,
            gasPricePeriodHistory = gasMeta.periodHistory,
            fuelInsights = FuelMetricsCalculator.computeFuelInsights(
                cars = input.activeCars,
                selectedCarId = input.selectedCarId,
                fillUps = input.fuelFillUps,
                windowStartMs = null,
                windowEndMs = null
            ),
            fuelFillUps = input.fuelFillUps,
            winterMpgAdjustmentEnabled = input.winterMpgAdjustmentEnabled
        )
    }

    private fun computeActivityBars(
        car1: Car?,
        car2: Car?,
        car1Logs: List<OdometerLogEntity>,
        car2Logs: List<OdometerLogEntity>,
        intervals: List<DateInterval>
    ): List<DrivingActivityBar> = intervals.map { interval ->
        val c1Miles = if (car1 != null) InsightsDateIntervals.calculateMilesInWindow(car1Logs, interval.startMs, interval.endMs, zoneId) else 0
        val c2Miles = if (car2 != null) InsightsDateIntervals.calculateMilesInWindow(car2Logs, interval.startMs, interval.endMs, zoneId) else 0
        DrivingActivityBar(
            label = interval.label,
            shortLabel = interval.shortLabel,
            car1Miles = c1Miles,
            car2Miles = c2Miles,
            totalMiles = c1Miles + c2Miles,
            startDateMs = interval.startMs,
            endDateMs = interval.endMs
        )
    }

    private fun resolveObservationDaysCount(
        granularity: InsightsTimeGranularity,
        periodOffset: Int,
        now: LocalDate
    ): Double = when (granularity) {
        InsightsTimeGranularity.WEEKLY -> if (periodOffset == 0) now.dayOfWeek.value.toDouble().coerceAtLeast(1.0) else 7.0
        InsightsTimeGranularity.MONTHLY -> {
            val targetYm = YearMonth.from(now).plusMonths(periodOffset.toLong())
            if (periodOffset == 0) now.dayOfMonth.toDouble().coerceAtLeast(1.0) else targetYm.lengthOfMonth().toDouble()
        }
        InsightsTimeGranularity.THREE_MONTHS -> {
            val (startYm, endYm) = InsightsDateIntervals.resolveThreeMonthBounds(periodOffset, now)
            val startDate = startYm.atDay(1)
            val endDate = endYm.atEndOfMonth()
            if (periodOffset == 0) {
                (ChronoUnit.DAYS.between(startDate, now) + 1L).coerceAtLeast(1L).toDouble()
            } else {
                (ChronoUnit.DAYS.between(startDate, endDate) + 1L).toDouble()
            }
        }
        InsightsTimeGranularity.YTD -> {
            val targetYear = now.year + periodOffset
            if (periodOffset == 0) now.dayOfYear.toDouble().coerceAtLeast(1.0) else Year.of(targetYear).length().toDouble()
        }
    }

    private fun computeGasComparison(
        context: ElectricityCalculationContext,
        input: InsightsCalculationInput,
        logsByCarId: Map<String, List<OdometerLogEntity>>,
        fallbackBaselineMpg: Float,
        today: LocalDate,
        electricityCost: ElectricityCostData,
        comparisonBenchmarks: List<ComparisonBenchmark>
    ): Pair<GasComparisonData, GasPricePeriodMetadata> {
        val rawCarsInScope = if (context.selectedCarId != null) {
            context.sortedCars.filter { it.id == context.selectedCarId }
        } else {
            context.sortedCars
        }
        val carsInScope = MultiBenchmarkComparisonCalculator.overlaySlotZeroBenchmarks(
            carsInScope = rawCarsInScope,
            comparisonBenchmarks = comparisonBenchmarks
        )
        val anchorCars = MultiBenchmarkComparisonCalculator.resolveAnchorCars(
            carsInScope = carsInScope,
            selectedCarId = context.selectedCarId,
            electricityCost = electricityCost
        )
        val anchorCarIds = anchorCars.map { it.id }.toSet()

        val validSnapshots = GasPriceResolver.validSnapshots(input.gasPriceSnapshots)
        val defaultPeriodPrice = GasPriceResolver.resolvePriceForDate(
            date = today,
            snapshots = validSnapshots,
            fallbackGasPrice = input.gasPrice,
            useCustomGasPrice = input.useCustomGasPrice
        ).pricePerGallon

        val accum = accumulateDailyGasUsage(
            intervals = context.intervals,
            queryCtx = DailyGasQueryContext(
                input = input,
                carsInScope = carsInScope,
                anchorCarIds = anchorCarIds,
                logsByCarId = logsByCarId,
                fallbackBaselineMpg = fallbackBaselineMpg,
                validSnapshots = validSnapshots,
                defaultPeriodPrice = defaultPeriodPrice,
                useDailySnapshots = !input.useCustomGasPrice && validSnapshots.isNotEmpty(),
                zoneId = zoneId
            )
        )
        val carExactMiles = accum.carExactMiles
        val carExactGallons = accum.carExactGallons
        val carExactGasCost = accum.carExactGasCost
        val carWeightedPriceSum = accum.carWeightedPriceSum
        val dailySlicesForAnchor = accum.dailySlicesForAnchor
        val totalExactMiles = accum.totalExactMiles
        val totalWeightedPriceSum = accum.totalWeightedPriceSum
        val matchedStateCodes = accum.matchedStateCodes

        val overallEffectivePrice = if (totalExactMiles > 0.0) {
            totalWeightedPriceSum / totalExactMiles
        } else {
            defaultPeriodPrice
        }
        val windowLabel = formatObservationWindowText(input.granularity, input.periodOffset, today)
        val gasMetadata = GasPriceResolver.buildPeriodMetadata(
            snapshots = validSnapshots,
            fallbackGasPrice = input.gasPrice,
            useCustomGasPrice = input.useCustomGasPrice,
            gasPriceStateCode = input.gasPriceStateCode,
            today = today,
            granularity = input.granularity,
            effectivePriceOverride = overallEffectivePrice,
            matchedStateCodes = matchedStateCodes,
            intervals = context.intervals,
            windowLabel = windowLabel,
            zoneId = zoneId
        )

        val windowStartDay = context.intervals.firstOrNull()?.let {
            Instant.ofEpochMilli(it.startMs).atZone(zoneId).toLocalDate()
        } ?: today
        val rawWindowEndDay = context.intervals.lastOrNull()?.let {
            Instant.ofEpochMilli(it.endMs).atZone(zoneId).toLocalDate()
        } ?: today
        val effectiveRangeEndDay = if (
            input.periodOffset == 0 &&
            (
                input.granularity == InsightsTimeGranularity.YTD ||
                    input.granularity == InsightsTimeGranularity.THREE_MONTHS
                ) &&
            rawWindowEndDay.isAfter(today) &&
            !today.isBefore(windowStartDay)
        ) {
            today
        } else {
            rawWindowEndDay
        }

        val items = carsInScope.map { car ->
            val carMiles = context.milesByCarId[car.id] ?: when (car.id) {
                context.car1?.id -> context.car1Miles
                context.car2?.id -> context.car2Miles
                else -> 0
            }
            val ratedMpg = car.effectiveBaselineMpg(fallbackBaselineMpg)
            val powertrain = car.effectiveComparisonPowertrain
            val customLossPct = car.effectiveCustomWinterLossPct
            val carTotalMilesExact = carExactMiles[car.id] ?: 0.0
            val carTotalGallonsExact = carExactGallons[car.id] ?: 0.0
            val carEffectiveGasPrice = if (carTotalMilesExact > 0.0) {
                (carWeightedPriceSum[car.id] ?: 0.0) / carTotalMilesExact
            } else {
                overallEffectivePrice
            }

            val effectiveMpg: Float
            val gallons: Double
            val gasCost: Double
            if (!input.winterMpgAdjustmentEnabled) {
                effectiveMpg = ratedMpg
                gallons = carMiles / ratedMpg.toDouble()
                gasCost = (gallons * carEffectiveGasPrice * 100.0).roundToInt() / 100.0
            } else if (carTotalMilesExact > 0.0 && carTotalGallonsExact > 0.0) {
                effectiveMpg = (carTotalMilesExact / carTotalGallonsExact).toFloat().coerceAtLeast(1f)
                val scale = if (carMiles > 0) carMiles.toDouble() / carTotalMilesExact else 0.0
                gallons = carTotalGallonsExact * scale
                gasCost = ((carExactGasCost[car.id] ?: 0.0) * scale * 100.0).roundToInt() / 100.0
            } else {
                effectiveMpg = WinterMpgDegradationCalculator.effectiveMpgForDateRange(
                    ratedMpg = ratedMpg,
                    startDate = windowStartDay,
                    endDate = effectiveRangeEndDay,
                    config = WinterDegradationConfig(
                        powertrain = powertrain,
                        stateCode = input.gasPriceStateCode,
                        customPeakLossPct = customLossPct,
                        enabled = true
                    )
                ).toFloat()
                gallons = carMiles / effectiveMpg.toDouble()
                gasCost = (gallons * carEffectiveGasPrice * 100.0).roundToInt() / 100.0
            }

            val rawLossPct = if (!input.winterMpgAdjustmentEnabled || ratedMpg <= 0f) {
                0f
            } else {
                (((ratedMpg - effectiveMpg) / ratedMpg) * 100f).coerceIn(0f, 99f)
            }
            val winterLossPct = if (rawLossPct < 0.05f) 0f else rawLossPct

            val assignedDisplay = car.effectiveComparisonVehicleDisplay
            val carElec = electricityCost.perCarMetrics[car.id]
            val carKwh = carElec?.kwh ?: 0.0
            val hasChargingData = (carElec?.sessionCount ?: 0) > 0 || carKwh > 0.0
            val chargingCost = if (hasChargingData) carElec?.cost ?: 0.0 else null
            VehicleGasComparisonItem(
                carId = car.id,
                carName = car.model.ifBlank { car.displayName },
                isEv = car.isEv,
                miles = carMiles,
                comparisonVehicleLabel = assignedDisplay ?: "${formatBaselineMpgLabel(effectiveMpg)} fallback",
                hasAssignedComparisonVehicle = assignedDisplay != null,
                effectiveBaselineMpg = effectiveMpg,
                gasEquivalentCost = gasCost,
                gasGallons = gallons,
                chargingCost = chargingCost,
                chargingKwh = carKwh,
                hasChargingData = hasChargingData,
                ratedBaselineMpg = ratedMpg,
                comparisonPowertrain = powertrain,
                winterMpgLossPct = winterLossPct,
                customWinterLossPct = customLossPct
            )
        }

        val multiBenchmark = MultiBenchmarkComparisonCalculator.compute(
            MultiBenchmarkInput(
                carsInScope = carsInScope,
                selectedCarId = context.selectedCarId,
                car1Id = context.car1?.id,
                car2Id = context.car2?.id,
                milesByCarId = context.milesByCarId,
                exactMilesByCarId = carExactMiles,
                dailySlicesForAnchor = dailySlicesForAnchor,
                electricityCost = electricityCost,
                windowStartDay = windowStartDay,
                effectiveRangeEndDay = effectiveRangeEndDay,
                overallEffectiveGasPrice = overallEffectivePrice,
                winterMpgAdjustmentEnabled = input.winterMpgAdjustmentEnabled,
                gasPriceStateCode = input.gasPriceStateCode,
                savedBenchmarks = comparisonBenchmarks,
                defaultElectricityRate = input.rateConfig.defaultElectricityRate
            )
        )

        val alignedItems = alignItemsWithPrimarySlotZero(
            items = items,
            carsInScope = carsInScope,
            anchorCars = anchorCars,
            primarySlotZeroEval = multiBenchmark.benchmarkEvaluations.firstOrNull()
        )

        val itemById = alignedItems.associateBy { it.carId }
        val car1Item = context.car1?.id?.let { itemById[it] }
        val car2Item = context.car2?.id?.let { itemById[it] }
        val car1Gallons = car1Item?.gasGallons ?: 0.0
        val car2Gallons = car2Item?.gasGallons ?: 0.0
        val car1GasCost = car1Item?.gasEquivalentCost ?: 0.0
        val car2GasCost = car2Item?.gasEquivalentCost ?: 0.0
        val totalGallons = alignedItems.sumOf { it.gasGallons }
        val totalGasCost = (alignedItems.sumOf { it.gasEquivalentCost } * 100.0).roundToInt() / 100.0
        val netFuelSavings = FuelSavingsCalculator.computeNetFuelSavings(
            vehicleItems = alignedItems,
            electricityCost = electricityCost
        )
        val totalMilesForAvg = alignedItems.sumOf { it.miles }
        val activeItemsForAggregate = if (totalMilesForAvg > 0) {
            alignedItems.filter { it.miles > 0 }
        } else {
            alignedItems
        }
        val averageWinterLossPct = when {
            !input.winterMpgAdjustmentEnabled || alignedItems.isEmpty() -> 0f
            totalMilesForAvg > 0 -> {
                (alignedItems.sumOf { it.winterMpgLossPct.toDouble() * it.miles } / totalMilesForAvg.toDouble()).toFloat()
            }
            else -> alignedItems.map { it.winterMpgLossPct }.average().toFloat()
        }
        val isWinterAdjustmentActive = input.winterMpgAdjustmentEnabled &&
            activeItemsForAggregate.any { it.isWinterAdjusted }
        val winterClimateLabel = WinterMpgDegradationCalculator.formatClimateSummary(input.gasPriceStateCode)
        val winterClimateTier = WinterMpgDegradationCalculator.climateTierForState(input.gasPriceStateCode)

        return GasComparisonData(
            totalCost = totalGasCost,
            totalGallons = totalGallons,
            co2Lbs = (totalGallons * 19.64).roundToInt(),
            car1Cost = car1GasCost,
            car1Gallons = car1Gallons,
            car2Cost = car2GasCost,
            car2Gallons = car2Gallons,
            electricityTotalCost = electricityCost.combinedTotalCost,
            netFuelSavings = netFuelSavings,
            vehicleItems = alignedItems,
            winterAdjustmentEnabled = input.winterMpgAdjustmentEnabled,
            isWinterAdjustmentActive = isWinterAdjustmentActive,
            winterClimateLabel = winterClimateLabel,
            winterClimateTier = winterClimateTier,
            averageWinterLossPct = averageWinterLossPct,
            heroAnchor = multiBenchmark.heroAnchor,
            benchmarkEvaluations = multiBenchmark.benchmarkEvaluations,
            effectiveGasPrice = overallEffectivePrice
        ) to gasMetadata
    }

    fun formatObservationWindowText(
        granularity: InsightsTimeGranularity,
        periodOffset: Int,
        now: LocalDate = LocalDate.now(zoneId)
    ): String = InsightsDateIntervals.formatObservationWindowText(granularity, periodOffset, now)

    fun formatCompactObservationWindowLabel(
        granularity: InsightsTimeGranularity,
        periodOffset: Int,
        now: LocalDate = LocalDate.now(zoneId)
    ): ObservationWindowDisplayLabel = InsightsDateIntervals.formatCompactObservationWindowLabel(granularity, periodOffset, now)

    fun resolveObservationWindowLabel(
        state: InsightsUiState,
        now: LocalDate = LocalDate.now(zoneId)
    ): String = when {
        state.hasOdometerData && state.observationWindowText.isNotBlank() -> state.observationWindowText
        state.gasPricePeriodHistory.windowLabel.isNotBlank() -> state.gasPricePeriodHistory.windowLabel
        else -> formatObservationWindowText(state.granularity, state.periodOffset, now)
    }

    fun resolvePeriodBounds(
        granularity: InsightsTimeGranularity,
        periodOffset: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = this.zoneId
    ): Pair<Long, Long> = InsightsDateIntervals.resolvePeriodBounds(granularity, periodOffset, nowMs, zoneId)
}

private class DailyGasAccumulator {
    val carExactMiles = mutableMapOf<String, Double>()
    val carExactGallons = mutableMapOf<String, Double>()
    val carExactGasCost = mutableMapOf<String, Double>()
    val carWeightedPriceSum = mutableMapOf<String, Double>()
    val dailySlicesForAnchor = mutableListOf<DailyComparisonSlice>()
    var totalExactMiles = 0.0
    var totalWeightedPriceSum = 0.0
    val matchedStateCodes = linkedSetOf<String>()
}

private data class DailyGasQueryContext(
    val input: InsightsCalculationInput,
    val carsInScope: List<Car>,
    val anchorCarIds: Set<String>,
    val logsByCarId: Map<String, List<OdometerLogEntity>>,
    val fallbackBaselineMpg: Float,
    val validSnapshots: List<GasPriceSnapshotEntity>,
    val defaultPeriodPrice: Double,
    val useDailySnapshots: Boolean,
    val zoneId: ZoneId
)

private fun accumulateDailyGasUsage(
    intervals: List<DateInterval>,
    queryCtx: DailyGasQueryContext
): DailyGasAccumulator {
    val accum = DailyGasAccumulator()
    val runDailyLoop = intervals.isNotEmpty() && (queryCtx.useDailySnapshots || queryCtx.input.winterMpgAdjustmentEnabled)
    if (!runDailyLoop) return accum

    val windowStartDay = Instant.ofEpochMilli(intervals.first().startMs).atZone(queryCtx.zoneId).toLocalDate()
    val windowEndDay = Instant.ofEpochMilli(intervals.last().endMs).atZone(queryCtx.zoneId).toLocalDate()
    var day = windowStartDay
    while (!day.isAfter(windowEndDay)) {
        processSingleDayGasUsage(day, queryCtx, accum)
        day = day.plusDays(1)
    }
    return accum
}

private fun processSingleDayGasUsage(
    day: LocalDate,
    queryCtx: DailyGasQueryContext,
    accum: DailyGasAccumulator
) {
    val dayStartMs = day.atStartOfDay(queryCtx.zoneId).toInstant().toEpochMilli()
    val dayEndMs = day.atTime(23, 59, 59, 999_000_000).atZone(queryCtx.zoneId).toInstant().toEpochMilli()
    val dayResolved = if (queryCtx.useDailySnapshots) {
        GasPriceResolver.resolvePriceForDate(
            date = day,
            snapshots = queryCtx.validSnapshots,
            fallbackGasPrice = queryCtx.input.gasPrice,
            useCustomGasPrice = false
        )
    } else {
        null
    }
    val dayPrice = dayResolved?.pricePerGallon ?: queryCtx.defaultPeriodPrice
    val matchedState = dayResolved?.snapshot?.stateCode?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }
    var anchorMilesOnDay = 0.0

    for (car in queryCtx.carsInScope) {
        val milesOnDay = MultiBenchmarkComparisonCalculator.computeDayCarMiles(
            car = car,
            logsByCarId = queryCtx.logsByCarId,
            dayStartMs = dayStartMs,
            dayEndMs = dayEndMs,
            zoneId = queryCtx.zoneId
        )
        if (milesOnDay <= 0.0) continue
        if (car.id in queryCtx.anchorCarIds) {
            anchorMilesOnDay += milesOnDay
        }
        val ratedMpg = car.effectiveBaselineMpg(queryCtx.fallbackBaselineMpg)
        val dayMpg = WinterMpgDegradationCalculator.effectiveMpgForDate(
            ratedMpg = ratedMpg,
            date = day,
            config = WinterDegradationConfig(
                powertrain = car.effectiveComparisonPowertrain,
                stateCode = queryCtx.input.gasPriceStateCode,
                customPeakLossPct = car.effectiveCustomWinterLossPct,
                enabled = queryCtx.input.winterMpgAdjustmentEnabled
            )
        )
        val dayGallons = milesOnDay / dayMpg
        accum.carExactMiles[car.id] = (accum.carExactMiles[car.id] ?: 0.0) + milesOnDay
        accum.carExactGallons[car.id] = (accum.carExactGallons[car.id] ?: 0.0) + dayGallons
        accum.carExactGasCost[car.id] = (accum.carExactGasCost[car.id] ?: 0.0) + (dayGallons * dayPrice)
        accum.carWeightedPriceSum[car.id] = (accum.carWeightedPriceSum[car.id] ?: 0.0) + (milesOnDay * dayPrice)
        accum.totalExactMiles += milesOnDay
        accum.totalWeightedPriceSum += milesOnDay * dayPrice
        matchedState?.let(accum.matchedStateCodes::add)
    }

    if (anchorMilesOnDay > 0.0) {
        accum.dailySlicesForAnchor.add(
            DailyComparisonSlice(date = day, miles = anchorMilesOnDay, gasPricePerGallon = dayPrice)
        )
    }
}

private fun alignItemsWithPrimarySlotZero(
    items: List<VehicleGasComparisonItem>,
    carsInScope: List<Car>,
    anchorCars: List<Car>,
    primarySlotZeroEval: ComparisonBenchmarkEvaluation?
): List<VehicleGasComparisonItem> {
    val targetEval = primarySlotZeroEval?.takeIf { eval ->
        anchorCars.size == 1 && eval.benchmark.powertrain == ComparisonPowertrain.PHEV
    }
    val targetCar = targetEval?.let { eval ->
        carsInScope.firstOrNull { it.id == eval.benchmark.carId }
    }
    val shouldOverride = targetEval != null && targetCar != null && (
        !targetEval.isDefaultGenerated ||
            targetCar.effectiveComparisonPowertrain == ComparisonPowertrain.PHEV
        )
    return if (!shouldOverride) {
        items
    } else {
        items.map { item ->
            if (item.carId == targetEval.benchmark.carId) {
                item.copy(
                    effectiveBaselineMpg = targetEval.effectiveMpg,
                    gasEquivalentCost = targetEval.gasEquivalentCost,
                    gasGallons = targetEval.gasGallons,
                    winterMpgLossPct = targetEval.winterMpgLossPct,
                    comparisonPowertrain = ComparisonPowertrain.PHEV
                )
            } else {
                item
            }
        }
    }
}
