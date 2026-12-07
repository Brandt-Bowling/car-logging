package com.example.car_logger.data.insights

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp

@Immutable
data class TankToTankMpgResult(
    val totalMiles: Int = 0,
    val totalGallons: Double = 0.0,
    val mpg: Double? = null
)

@Immutable
data class VehicleFuelMetrics(
    val carId: String,
    val carName: String,
    val periodTotalCost: Double = 0.0,
    val periodTotalGallons: Double = 0.0,
    val periodFillUpCount: Int = 0,
    val periodMpg: Double? = null,
    val lifetimeTotalCost: Double = 0.0,
    val lifetimeTotalGallons: Double = 0.0,
    val lifetimeFillUpCount: Int = 0,
    val lifetimeMpg: Double? = null,
    val averagePricePerGallon: Double? = null,
    val costPerMile: Double? = null
)

@Immutable
data class FuelInsightsData(
    val hasGasVehicles: Boolean = false,
    val hasAnyData: Boolean = false,
    val periodTotalCost: Double = 0.0,
    val periodTotalGallons: Double = 0.0,
    val periodFillUpCount: Int = 0,
    val realWorldMpg: Double? = null,
    val lifetimeRealWorldMpg: Double? = null,
    val averagePricePerGallon: Double? = null,
    val costPerMile: Double? = null,
    val vehicleMetrics: List<VehicleFuelMetrics> = emptyList()
)

object FuelMetricsCalculator {

    private val chronologicalComparator = compareBy<FuelFillUp>(
        { it.timestampMs },
        { it.odometer ?: Int.MIN_VALUE },
        { it.id }
    )

    fun calculateTankToTankMpg(
        fillUps: List<FuelFillUp>,
        windowStartMs: Long? = null,
        windowEndMs: Long? = null
    ): TankToTankMpgResult {
        if (fillUps.isEmpty()) return TankToTankMpgResult()
        val sorted = fillUps.sortedWith(chronologicalComparator)

        var anchorOdometer: Int? = null
        var accumulatedGallons = 0.0
        var totalMiles = 0
        var totalGallons = 0.0

        for (fillUp in sorted) {
            val odo = fillUp.odometer?.takeIf { it > 0 }
            val gallons = fillUp.gallons.takeIf { it.isFinite() && it > 0.0 } ?: 0.0

            if (anchorOdometer == null) {
                if (fillUp.isFullTank && odo != null) {
                    anchorOdometer = odo
                    accumulatedGallons = 0.0
                }
                continue
            }

            if (!fillUp.isFullTank) {
                accumulatedGallons += gallons
                continue
            }

            if (odo == null) {
                anchorOdometer = null
                accumulatedGallons = 0.0
                continue
            }

            if (odo <= anchorOdometer) {
                // Non-increasing odometer anomaly: ignore without breaking the anchor or emitting negative MPG
                accumulatedGallons = 0.0
                continue
            }

            val segmentMiles = odo - anchorOdometer
            val segmentGallons = accumulatedGallons + gallons
            val inWindow = windowStartMs == null ||
                windowEndMs == null ||
                fillUp.timestampMs in windowStartMs..windowEndMs

            if (segmentGallons > 0.0 && inWindow) {
                totalMiles += segmentMiles
                totalGallons += segmentGallons
            }
            anchorOdometer = odo
            accumulatedGallons = 0.0
        }

        val mpg = if (totalMiles > 0 && totalGallons > 0.0) totalMiles / totalGallons else null
        return TankToTankMpgResult(
            totalMiles = totalMiles,
            totalGallons = totalGallons,
            mpg = mpg
        )
    }

    fun computeFuelInsights(
        cars: List<Car>,
        selectedCarId: String?,
        fillUps: List<FuelFillUp>,
        windowStartMs: Long?,
        windowEndMs: Long?,
        milesByCarId: Map<String, Int> = emptyMap()
    ): FuelInsightsData {
        val activeNonEvCars = cars.filter { !it.isEv }
        val scopedCars = if (selectedCarId != null) {
            activeNonEvCars.filter { it.id == selectedCarId }
        } else {
            activeNonEvCars
        }
        val hasGasVehicles = scopedCars.isNotEmpty()
        if (!hasGasVehicles) {
            return FuelInsightsData(hasGasVehicles = false, hasAnyData = false)
        }

        val scopedCarIds = scopedCars.map { it.id }.toSet()
        val scopedFillUps = fillUps.filter { it.carId in scopedCarIds }
        val fillUpsByCar = scopedFillUps.groupBy { it.carId }

        var periodMilesTotal = 0
        var periodMpgGallonsTotal = 0.0
        var lifetimeMilesTotal = 0
        var lifetimeMpgGallonsTotal = 0.0

        val vehicleMetrics = scopedCars.map { car ->
            val carFillUps = fillUpsByCar[car.id].orEmpty()
            val periodFills = if (windowStartMs != null && windowEndMs != null) {
                carFillUps.filter { it.timestampMs in windowStartMs..windowEndMs }
            } else {
                carFillUps
            }
            val periodCost = periodFills.sumOf { it.totalCost.coerceAtLeast(0.0) }
            val periodGallons = periodFills.sumOf { it.gallons.coerceAtLeast(0.0) }
            val lifetimeCost = carFillUps.sumOf { it.totalCost.coerceAtLeast(0.0) }
            val lifetimeGallons = carFillUps.sumOf { it.gallons.coerceAtLeast(0.0) }

            val periodMpgResult = calculateTankToTankMpg(carFillUps, windowStartMs, windowEndMs)
            val lifetimeMpgResult = calculateTankToTankMpg(carFillUps)

            periodMilesTotal += periodMpgResult.totalMiles
            periodMpgGallonsTotal += periodMpgResult.totalGallons
            lifetimeMilesTotal += lifetimeMpgResult.totalMiles
            lifetimeMpgGallonsTotal += lifetimeMpgResult.totalGallons

            val avgPrice = if (periodGallons > 0.0) {
                periodCost / periodGallons
            } else if (lifetimeGallons > 0.0) {
                lifetimeCost / lifetimeGallons
            } else {
                null
            }
            val carPeriodMiles = milesByCarId[car.id]?.takeIf { it > 0 } ?: periodMpgResult.totalMiles
            val cpm = if (carPeriodMiles > 0 && periodCost > 0.0) periodCost / carPeriodMiles.toDouble() else null

            VehicleFuelMetrics(
                carId = car.id,
                carName = car.model.ifBlank { car.displayName },
                periodTotalCost = periodCost,
                periodTotalGallons = periodGallons,
                periodFillUpCount = periodFills.size,
                periodMpg = periodMpgResult.mpg,
                lifetimeTotalCost = lifetimeCost,
                lifetimeTotalGallons = lifetimeGallons,
                lifetimeFillUpCount = carFillUps.size,
                lifetimeMpg = lifetimeMpgResult.mpg,
                averagePricePerGallon = avgPrice,
                costPerMile = cpm
            )
        }

        val totalPeriodCost = vehicleMetrics.sumOf { it.periodTotalCost }
        val totalPeriodGallons = vehicleMetrics.sumOf { it.periodTotalGallons }
        val totalPeriodCount = vehicleMetrics.sumOf { it.periodFillUpCount }
        val totalLifetimeCost = vehicleMetrics.sumOf { it.lifetimeTotalCost }
        val totalLifetimeGallons = vehicleMetrics.sumOf { it.lifetimeTotalGallons }

        val combinedPeriodMpg = if (periodMilesTotal > 0 && periodMpgGallonsTotal > 0.0) {
            periodMilesTotal / periodMpgGallonsTotal
        } else {
            null
        }
        val combinedLifetimeMpg = if (lifetimeMilesTotal > 0 && lifetimeMpgGallonsTotal > 0.0) {
            lifetimeMilesTotal / lifetimeMpgGallonsTotal
        } else {
            null
        }
        val avgPrice = if (totalPeriodGallons > 0.0) {
            totalPeriodCost / totalPeriodGallons
        } else if (totalLifetimeGallons > 0.0) {
            totalLifetimeCost / totalLifetimeGallons
        } else {
            null
        }
        val scopedTelemetryMiles = scopedCars.sumOf { milesByCarId[it.id] ?: 0 }
        val denominatorMiles = if (scopedTelemetryMiles > 0) scopedTelemetryMiles else periodMilesTotal
        val costPerMile = if (denominatorMiles > 0 && totalPeriodCost > 0.0) {
            totalPeriodCost / denominatorMiles.toDouble()
        } else {
            null
        }

        return FuelInsightsData(
            hasGasVehicles = true,
            hasAnyData = scopedFillUps.isNotEmpty(),
            periodTotalCost = totalPeriodCost,
            periodTotalGallons = totalPeriodGallons,
            periodFillUpCount = totalPeriodCount,
            realWorldMpg = combinedPeriodMpg,
            lifetimeRealWorldMpg = combinedLifetimeMpg,
            averagePricePerGallon = avgPrice,
            costPerMile = costPerMile,
            vehicleMetrics = vehicleMetrics
        )
    }
}
