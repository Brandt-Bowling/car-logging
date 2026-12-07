package com.example.car_logger.data.insights

import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleCostHistory
import com.example.car_logger.ui.screens.vehicledetails.components.YearlyCostSummary

object VehicleCostHistoryCalculator {

    fun calculate(
        records: List<MaintenanceRecord>,
        car: Car?,
        fuelFillUps: List<FuelFillUp> = emptyList()
    ): VehicleCostHistory {
        val validRecords = records.filter { it.cost != null && it.cost > 0.0 }
        val validFuelFillUps = if (car?.isEv == true) {
            emptyList()
        } else {
            fuelFillUps.filter { it.totalCost > 0.0 }
        }
        val lifetimeTotal = validRecords.sumOf { it.cost ?: 0.0 } +
            validFuelFillUps.sumOf { it.totalCost }

        val recordsByYear = validRecords.groupBy { rec ->
            rec.date.take(4).toIntOrNull() ?: 0
        }.filterKeys { it > 0 }
        val fuelByYear = validFuelFillUps.groupBy { fill ->
            fill.date.take(4).toIntOrNull() ?: 0
        }.filterKeys { it > 0 }

        val allYears = (recordsByYear.keys + fuelByYear.keys).distinct()
        val yearlySummaries = allYears.map { year ->
            val recs = recordsByYear[year].orEmpty()
            val fills = fuelByYear[year].orEmpty()
            val yearTotal = recs.sumOf { it.cost ?: 0.0 } + fills.sumOf { it.totalCost }
            val odometers = recs.map { it.odometer } + fills.mapNotNull { it.odometer?.takeIf { odo -> odo > 0 } }
            val minOdo = odometers.minOrNull()
            val maxOdo = odometers.maxOrNull()
            val miles = if (maxOdo != null && minOdo != null && maxOdo > minOdo) maxOdo - minOdo else null
            val cpm = if (miles != null && miles > 0 && yearTotal > 0) yearTotal / miles.toDouble() else null
            YearlyCostSummary(
                year = year,
                totalCost = yearTotal,
                recordCount = recs.size + fills.size,
                milesDriven = miles,
                costPerMile = cpm
            )
        }.sortedByDescending { it.year }

        val allOdometers = validRecords.map { it.odometer } +
            validFuelFillUps.mapNotNull { it.odometer?.takeIf { odo -> odo > 0 } }
        val currentOdo = car?.odometer ?: allOdometers.maxOrNull() ?: 0
        val minOverallOdo = allOdometers.minOrNull()
        val lifetimeMiles = if (minOverallOdo != null && currentOdo > minOverallOdo) currentOdo - minOverallOdo else currentOdo
        val lifetimeCpm = if (lifetimeMiles > 0 && lifetimeTotal > 0) lifetimeTotal / lifetimeMiles.toDouble() else null
        val avgAnnual = if (yearlySummaries.isNotEmpty()) lifetimeTotal / yearlySummaries.size else 0.0

        return VehicleCostHistory(
            lifetimeTotalCost = lifetimeTotal,
            lifetimeCostPerMile = lifetimeCpm,
            yearlyBreakdowns = yearlySummaries,
            averageAnnualSpend = avgAnnual
        )
    }
}
