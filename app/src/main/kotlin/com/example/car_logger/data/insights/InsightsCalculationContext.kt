package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import java.time.LocalDate
import java.time.ZoneId

internal data class ElectricityRateConfig(
    val utilityBills: List<UtilityBillEntity>,
    val defaultElectricityRate: Float,
    val useCustomElectricityRate: Boolean,
    val zoneId: ZoneId
) {
    fun resolveRate(targetMs: Long): ResolvedBillRate =
        UtilityRateResolver.resolveRateForTimestamp(
            targetMs = targetMs,
            utilityBills = utilityBills,
            defaultElectricityRate = defaultElectricityRate,
            useCustomElectricityRate = useCustomElectricityRate,
            zoneId = zoneId
        )
}

internal data class InsightsCalculationInput(
    val activeCars: List<Car>,
    val granularity: InsightsTimeGranularity,
    val selectedCarId: String?,
    val gasPrice: Float,
    val baselineMpg: Float,
    val periodOffset: Int,
    val nowMs: Long,
    val intervals: List<DateInterval>,
    val chargingSessions: List<ChargingSessionEntity>,
    val sortedBills: List<UtilityBillEntity>,
    val sortedSessions: List<ChargingSessionEntity>,
    val rateConfig: ElectricityRateConfig,
    val gasPriceSnapshots: List<GasPriceSnapshotEntity> = emptyList(),
    val useCustomGasPrice: Boolean = false,
    val gasPriceStateCode: String? = null,
    val fuelFillUps: List<FuelFillUp> = emptyList(),
    val winterMpgAdjustmentEnabled: Boolean = false
) {
    fun toElectricityContext(
        car1: Car?,
        car2: Car?,
        car1Miles: Int = 0,
        car2Miles: Int = 0,
        evMilesByCarId: Map<String, Int> = emptyMap(),
        sortedCars: List<Car> = activeCars,
        milesByCarId: Map<String, Int> = emptyMap()
    ): ElectricityCalculationContext = ElectricityCalculationContext(
        activeCars = activeCars,
        car1 = car1,
        car2 = car2,
        car1Miles = car1Miles,
        car2Miles = car2Miles,
        selectedCarId = selectedCarId,
        intervals = intervals,
        chargingSessions = chargingSessions,
        rateConfig = rateConfig,
        evMilesByCarId = evMilesByCarId,
        sortedCars = sortedCars,
        milesByCarId = milesByCarId
    )
}

internal data class ElectricityCalculationContext(
    val activeCars: List<Car>,
    val car1: Car?,
    val car2: Car?,
    val car1Miles: Int,
    val car2Miles: Int,
    val selectedCarId: String?,
    val intervals: List<DateInterval>,
    val chargingSessions: List<ChargingSessionEntity>,
    val rateConfig: ElectricityRateConfig,
    val evMilesByCarId: Map<String, Int> = emptyMap(),
    val sortedCars: List<Car> = activeCars,
    val milesByCarId: Map<String, Int> = emptyMap()
)

internal data class SessionSlicingContext(
    val car1Id: String?,
    val car2Id: String?,
    val sharedEvIds: Set<String>,
    val windowStartMs: Long,
    val windowEndMs: Long,
    val windowStartDay: LocalDate,
    val windowEndDay: LocalDate,
    val rateConfig: ElectricityRateConfig,
    val attributionForSelectedCar: (String?) -> Pair<Double, Boolean>?
)
