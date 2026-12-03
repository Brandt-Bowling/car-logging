package com.example.car_logger.data.insights

internal object FuelSavingsCalculator {

    fun computeNetFuelSavings(
        context: ElectricityCalculationContext,
        effectiveMpg: Float,
        gasPrice: Float,
        electricityCost: ElectricityCostData
    ): Double? {
        val totalSessionsInWindow =
            electricityCost.homeSessionCount + electricityCost.workSessionCount + electricityCost.publicSessionCount
        if (totalSessionsInWindow <= 0 || electricityCost.combinedTotalKwh <= 0.0) return null

        val car1 = context.car1
        val car2 = context.car2
        val evMilesForGasBaseline = when (context.selectedCarId) {
            null -> {
                val c1IsEv = car1?.isEv == true ||
                    (electricityCost.homeCar1Kwh + electricityCost.workCar1Kwh + electricityCost.publicCar1Kwh) > 0.0
                val c2IsEv = car2?.isEv == true ||
                    (electricityCost.homeCar2Kwh + electricityCost.workCar2Kwh + electricityCost.publicCar2Kwh) > 0.0
                val evMiles = (if (c1IsEv) context.car1Miles else 0) + (if (c2IsEv) context.car2Miles else 0)
                if (context.activeCars.none { it.isEv } && evMiles == 0) {
                    context.car1Miles + context.car2Miles
                } else {
                    evMiles
                }
            }
            car1?.id -> context.car1Miles
            car2?.id -> context.car2Miles
            else -> 0
        }
        if (evMilesForGasBaseline <= 0) return null

        val gasBaselineCostForEvs = (evMilesForGasBaseline / effectiveMpg.toDouble()) * gasPrice.toDouble()
        return gasBaselineCostForEvs - electricityCost.combinedTotalCost
    }
}
