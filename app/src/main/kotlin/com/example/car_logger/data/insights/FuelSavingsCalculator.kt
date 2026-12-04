package com.example.car_logger.data.insights

internal object FuelSavingsCalculator {

    fun computeNetFuelSavings(
        vehicleItems: List<VehicleGasComparisonItem>,
        electricityCost: ElectricityCostData
    ): Double? {
        if (electricityCost.combinedTotalKwh <= 0.0) return null
        val evItems = vehicleItems.filter { it.isEv || it.hasChargingData }
        if (evItems.none { it.hasChargingData }) return null
        val evGasEquivalentCost = evItems.sumOf { it.gasEquivalentCost }
        if (evGasEquivalentCost <= 0.0) return null
        return evGasEquivalentCost - electricityCost.combinedTotalCost
    }
}
