package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import java.time.Instant
import java.time.LocalDate
import java.time.Year
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

object InsightsCalculationEngine {

    private val zoneId = ZoneId.systemDefault()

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
        useCustomElectricityRate: Boolean = false
    ): InsightsUiState {
        val activeCars = cars.filter { !it.isArchived }.ifEmpty { cars }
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
            )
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
        val car1Logs = carLogsFor(car1, telemetryLogs)
        val car2Logs = carLogsFor(car2, telemetryLogs)
        val car1HasData = car1Logs.size >= 2
        val car2HasData = car2Logs.size >= 2

        val hasSufficientLogs = when (selectedCarId) {
            null -> car1HasData || car2HasData
            car1?.id -> car1HasData
            car2?.id -> car2HasData
            else -> car1HasData || car2HasData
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

        val eligibleLogs = resolveEligibleLogs(selectedCarId, car1, car2, car1Logs, car2Logs, car1HasData, car2HasData)
        val minTimestamp = eligibleLogs.minOf { it.timestamp }
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val earliestShownStartMs = input.intervals.first().startMs
        val earliestSessionMs = chargingSessions.minOfOrNull { it.startDateMs }
        val canGoPrevious = minTimestamp < earliestShownStartMs ||
            (earliestSessionMs != null && earliestSessionMs < earliestShownStartMs)

        val activityBars = computeActivityBars(car1, car2, car1Logs, car2Logs, input.intervals)
        val totalC1Miles = activityBars.sumOf { it.car1Miles }
        val totalC2Miles = activityBars.sumOf { it.car2Miles }
        val filteredTotalMiles = when (selectedCarId) {
            null -> totalC1Miles + totalC2Miles
            car1?.id -> totalC1Miles
            car2?.id -> totalC2Miles
            else -> totalC1Miles + totalC2Miles
        }

        val totalFleetMiles = (totalC1Miles + totalC2Miles).coerceAtLeast(1)
        val car1Pct = when {
            car2 == null -> 100
            (totalC1Miles + totalC2Miles) == 0 -> 50
            else -> ((totalC1Miles.toFloat() / totalFleetMiles) * 100f).roundToInt().coerceIn(0, 100)
        }
        val car2Pct = if (car2 == null) 0 else (100 - car1Pct).coerceIn(0, 100)
        val daysCount = resolveObservationDaysCount(granularity, periodOffset, now)
        val evMilesByCarId = computeEvMilesByCarId(
            input = input,
            telemetryLogs = telemetryLogs,
            car1 = car1,
            car2 = car2,
            totalC1Miles = totalC1Miles,
            totalC2Miles = totalC2Miles
        )

        val electricityContext = input.toElectricityContext(
            car1 = car1,
            car2 = car2,
            car1Miles = totalC1Miles,
            car2Miles = totalC2Miles,
            evMilesByCarId = evMilesByCarId
        )
        val electricityCost = ElectricityCostCalculator.computeElectricityCost(electricityContext)
        val effectiveMpg = baselineMpg.coerceAtLeast(1.0f)
        val netFuelSavings = FuelSavingsCalculator.computeNetFuelSavings(
            context = electricityContext,
            effectiveMpg = effectiveMpg,
            gasPrice = gasPrice,
            electricityCost = electricityCost
        )
        val gasComparison = computeGasComparison(
            context = electricityContext,
            effectiveMpg = effectiveMpg,
            gasPrice = gasPrice,
            electricityCost = electricityCost,
            netFuelSavings = netFuelSavings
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
            chargingSessions = input.sortedSessions
        )
    }

    private fun filterTelemetryLogs(allLogs: List<OdometerLogEntity>): List<OdometerLogEntity> =
        allLogs.filter {
            it.source != "MAINTENANCE" &&
                it.source != "INITIAL" &&
                !it.id.startsWith("rec_") &&
                !it.id.startsWith("car_odo_")
        }

    private fun carLogsFor(car: Car?, telemetryLogs: List<OdometerLogEntity>): List<OdometerLogEntity> =
        if (car != null) telemetryLogs.filter { it.carId == car.id }.sortedBy { it.timestamp } else emptyList()

    private fun resolveEligibleLogs(
        selectedCarId: String?,
        car1: Car?,
        car2: Car?,
        car1Logs: List<OdometerLogEntity>,
        car2Logs: List<OdometerLogEntity>,
        car1HasData: Boolean,
        car2HasData: Boolean
    ): List<OdometerLogEntity> = when (selectedCarId) {
        null -> buildList {
            if (car1HasData) addAll(car1Logs)
            if (car2HasData) addAll(car2Logs)
        }
        car1?.id -> car1Logs
        car2?.id -> car2Logs
        else -> buildList {
            if (car1HasData) addAll(car1Logs)
            if (car2HasData) addAll(car2Logs)
        }
    }

    private fun buildEmptyIntervalsState(
        input: InsightsCalculationInput,
        car1: Car?,
        car2: Car?
    ): InsightsUiState = InsightsUiState(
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
        canGoPrevious = false,
        canGoNext = input.periodOffset < 0,
        periodOffset = input.periodOffset,
        defaultElectricityRate = input.rateConfig.defaultElectricityRate,
        useCustomElectricityRate = input.rateConfig.useCustomElectricityRate,
        utilityBills = input.sortedBills,
        chargingSessions = input.sortedSessions
    )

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
        InsightsTimeGranularity.YTD -> {
            val targetYear = now.year + periodOffset
            if (periodOffset == 0) now.dayOfYear.toDouble().coerceAtLeast(1.0) else Year.of(targetYear).length().toDouble()
        }
    }

    private fun computeEvMilesByCarId(
        input: InsightsCalculationInput,
        telemetryLogs: List<OdometerLogEntity>,
        car1: Car?,
        car2: Car?,
        totalC1Miles: Int,
        totalC2Miles: Int
    ): Map<String, Int> = if (input.selectedCarId == null) {
        buildMap {
            if (car1 != null) put(car1.id, totalC1Miles)
            if (car2 != null) put(car2.id, totalC2Miles)
        }
    } else {
        input.activeCars.filter { it.isEv }.associate { ev ->
            val evLogs = carLogsFor(ev, telemetryLogs)
            val miles = input.intervals.sumOf {
                InsightsDateIntervals.calculateMilesInWindow(evLogs, it.startMs, it.endMs, zoneId)
            }
            ev.id to miles
        }
    }

    private fun computeGasComparison(
        context: ElectricityCalculationContext,
        effectiveMpg: Float,
        gasPrice: Float,
        electricityCost: ElectricityCostData,
        netFuelSavings: Double?
    ): GasComparisonData {
        val car1Gallons = context.car1Miles / effectiveMpg.toDouble()
        val car2Gallons = context.car2Miles / effectiveMpg.toDouble()
        val car1GasCost = (car1Gallons * gasPrice.toDouble() * 100.0).roundToInt() / 100.0
        val car2GasCost = (car2Gallons * gasPrice.toDouble() * 100.0).roundToInt() / 100.0
        val totalGallons = when (context.selectedCarId) {
            null -> car1Gallons + car2Gallons
            context.car1?.id -> car1Gallons
            context.car2?.id -> car2Gallons
            else -> car1Gallons + car2Gallons
        }
        val totalGasCost = when (context.selectedCarId) {
            null -> car1GasCost + car2GasCost
            context.car1?.id -> car1GasCost
            context.car2?.id -> car2GasCost
            else -> car1GasCost + car2GasCost
        }
        return GasComparisonData(
            totalCost = totalGasCost,
            totalGallons = totalGallons,
            co2Lbs = (totalGallons * 19.64).roundToInt(),
            car1Cost = car1GasCost,
            car1Gallons = car1Gallons,
            car2Cost = car2GasCost,
            car2Gallons = car2Gallons,
            electricityTotalCost = electricityCost.combinedTotalCost,
            netFuelSavings = netFuelSavings
        )
    }

    fun formatObservationWindowText(
        granularity: InsightsTimeGranularity,
        periodOffset: Int,
        now: LocalDate = LocalDate.now(zoneId)
    ): String = InsightsDateIntervals.formatObservationWindowText(granularity, periodOffset, now)

    fun resolvePeriodBounds(
        granularity: InsightsTimeGranularity,
        periodOffset: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = this.zoneId
    ): Pair<Long, Long> = InsightsDateIntervals.resolvePeriodBounds(granularity, periodOffset, nowMs, zoneId)
}
