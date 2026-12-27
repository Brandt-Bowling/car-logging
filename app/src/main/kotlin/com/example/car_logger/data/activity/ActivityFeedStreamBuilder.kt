package com.example.car_logger.data.activity

import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

internal data class ActivityFeedStreams(
    val cars: Flow<List<Car>>,
    val records: Flow<List<MaintenanceRecord>>,
    val fuelFillUps: Flow<List<FuelFillUp>>,
    val chargingSessions: Flow<List<ChargingSessionEntity>>,
    val tires: Flow<List<Tire>>,
    val odometerLogs: Flow<List<OdometerLogEntity>>,
    val utilityBills: Flow<List<UtilityBillEntity>>,
    val defaultElectricityRate: Flow<Float>,
    val useCustomElectricityRate: Flow<Boolean>
)

internal fun combineActivityFeed(
    streams: ActivityFeedStreams,
    filterFlow: Flow<ActivityFeedFilter>
): Flow<ActivityFeedResult> = combine(
    combine(streams.cars, streams.records, streams.fuelFillUps, ::Triple),
    combine(streams.chargingSessions, streams.tires, streams.odometerLogs, ::Triple),
    combine(streams.utilityBills, streams.defaultElectricityRate, streams.useCustomElectricityRate, ::Triple),
    filterFlow
) { (carList, recs, fillUps), (sessions, tires, odoLogs), (bills, rate, useCustom), filter ->
    ActivityFeedBuilder.build(
        input = ActivityFeedInput(
            cars = carList,
            records = recs,
            fuelFillUps = fillUps,
            chargingSessions = sessions,
            tires = tires,
            odometerLogs = odoLogs,
            utilityBills = bills,
            defaultElectricityRate = rate,
            useCustomElectricityRate = useCustom
        ),
        filter = filter
    )
}
