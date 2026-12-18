package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object InsightsStateFallbacks {

    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    fun prioritizeActiveCars(
        activeCars: List<Car>,
        telemetryLogs: List<OdometerLogEntity>,
        selectedCarId: String?
    ): List<Car> = if (selectedCarId != null) {
        val selected = activeCars.find { it.id == selectedCarId }
        val remainder = activeCars.filter { it.id != selectedCarId }
        listOfNotNull(selected) + remainder
    } else if (activeCars.size <= 2) {
        activeCars
    } else {
        activeCars.sortedWith(
            compareByDescending<Car> { !it.telemetryProvider.isNullOrBlank() }
                .thenByDescending { car ->
                    telemetryLogs.filter { it.carId == car.id }.maxOfOrNull { it.timestamp }
                        ?: car.lastOdometerSyncTime
                        ?: 0L
                }
                .thenByDescending { car -> telemetryLogs.count { it.carId == car.id } }
        )
    }

    fun buildInsufficientLogsState(
        input: InsightsCalculationInput,
        car1: Car?,
        car2: Car?,
        car1Logs: List<OdometerLogEntity>,
        car2Logs: List<OdometerLogEntity>,
        telemetryLogs: List<OdometerLogEntity>
    ): InsightsUiState {
        val relevantLogs = when (input.selectedCarId) {
            null -> telemetryLogs
            car1?.id -> car1Logs
            car2?.id -> car2Logs
            else -> telemetryLogs
        }
        val singleTs = relevantLogs.firstOrNull()?.timestamp ?: input.nowMs
        val singleDateStr = Instant.ofEpochMilli(singleTs)
            .atZone(input.rateConfig.zoneId)
            .toLocalDate()
            .format(shortDateFormatter)
        val windowMsg = if (relevantLogs.isEmpty()) {
            "No telemetry readings logged yet (waiting for first vehicle sync)"
        } else {
            "Initial sync logged on $singleDateStr (more readings needed to compute driving activity)"
        }
        return buildEmptyOrInsufficientState(
            input = input,
            car1 = car1,
            car2 = car2,
            car1Name = car1?.model?.ifBlank { car1.displayName } ?: "",
            car2Name = car2?.model?.ifBlank { car2.displayName } ?: "",
            observationWindowText = windowMsg
        )
    }

    fun buildEmptyOrInsufficientState(
        input: InsightsCalculationInput,
        car1: Car?,
        car2: Car?,
        car1Name: String,
        car2Name: String,
        observationWindowText: String
    ): InsightsUiState {
        val elecResult = ElectricityCostCalculator.computeElectricityCost(
            input.toElectricityContext(car1 = car1, car2 = car2)
        )
        val earliestSessionMs = input.chargingSessions.minOfOrNull { it.startDateMs }
        val earliestFillUpMs = input.fuelFillUps.minOfOrNull { it.timestampMs }
        val earliestHistoryMs = listOfNotNull(earliestSessionMs, earliestFillUpMs).minOrNull()
        val hasPeriodHistory =
            input.chargingSessions.isNotEmpty() ||
                input.rateConfig.utilityBills.isNotEmpty() ||
                input.fuelFillUps.isNotEmpty()
        val windowStartMs = input.intervals.firstOrNull()?.startMs
        val windowEndMs = input.intervals.lastOrNull()?.endMs
        val fuelInsights = FuelMetricsCalculator.computeFuelInsights(
            cars = input.activeCars,
            selectedCarId = input.selectedCarId,
            fillUps = input.fuelFillUps,
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs
        )
        val today = Instant.ofEpochMilli(input.nowMs).atZone(input.rateConfig.zoneId).toLocalDate()
        val windowLabel = InsightsDateIntervals.formatObservationWindowText(
            granularity = input.granularity,
            periodOffset = input.periodOffset,
            now = today
        )
        val gasMeta = GasPriceResolver.buildPeriodMetadata(
            snapshots = input.gasPriceSnapshots,
            fallbackGasPrice = input.gasPrice,
            useCustomGasPrice = input.useCustomGasPrice,
            gasPriceStateCode = input.gasPriceStateCode,
            today = today,
            granularity = input.granularity,
            intervals = input.intervals,
            windowLabel = windowLabel,
            zoneId = input.rateConfig.zoneId
        )
        return InsightsUiState(
            selectedCarId = input.selectedCarId,
            granularity = input.granularity,
            car1Id = car1?.id,
            car1Name = car1Name,
            car2Id = car2?.id,
            car2Name = car2Name,
            gasPrice = input.gasPrice,
            baselineMpg = input.baselineMpg,
            hasOdometerData = false,
            observationWindowText = observationWindowText,
            gasComparison = GasComparisonData.empty(
                winterAdjustmentEnabled = input.winterMpgAdjustmentEnabled,
                gasPriceStateCode = input.gasPriceStateCode
            ),
            canGoPrevious = earliestHistoryMs != null &&
                input.intervals.isNotEmpty() &&
                earliestHistoryMs < input.intervals.first().startMs,
            canGoNext = hasPeriodHistory && input.periodOffset < 0,
            periodOffset = input.periodOffset,
            electricityCost = elecResult,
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
            fuelInsights = fuelInsights,
            fuelFillUps = input.fuelFillUps,
            winterMpgAdjustmentEnabled = input.winterMpgAdjustmentEnabled
        )
    }
}
