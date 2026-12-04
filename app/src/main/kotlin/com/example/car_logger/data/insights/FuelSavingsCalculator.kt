package com.example.car_logger.data.insights

internal object FuelSavingsCalculator {

    fun computeNetFuelSavings(
        vehicleItems: List<VehicleGasComparisonItem>,
        electricityCost: ElectricityCostData
    ): Double? {
        if (electricityCost.combinedTotalKwh <= 0.0) return null
        val chargedEvItems = vehicleItems.filter { (it.isEv || it.hasChargingData) && it.hasChargingData }
        if (chargedEvItems.isEmpty()) return null
        val evGasEquivalentCost = chargedEvItems.sumOf { it.gasEquivalentCost }
        if (evGasEquivalentCost <= 0.0) return null
        return evGasEquivalentCost - electricityCost.combinedTotalCost
    }
}
