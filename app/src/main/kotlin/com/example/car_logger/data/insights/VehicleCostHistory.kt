package com.example.car_logger.data.insights

import androidx.compose.runtime.Immutable

@Immutable
data class YearlyCostSummary(
    val year: Int,
    val totalCost: Double,
    val recordCount: Int,
    val milesDriven: Int?,
    val costPerMile: Double?
)

@Immutable
data class VehicleCostHistory(
    val lifetimeTotalCost: Double,
    val lifetimeCostPerMile: Double?,
    val yearlyBreakdowns: List<YearlyCostSummary>,
    val averageAnnualSpend: Double
)
