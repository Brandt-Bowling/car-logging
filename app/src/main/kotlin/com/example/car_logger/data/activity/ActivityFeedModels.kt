package com.example.car_logger.data.activity

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.services.ElectricityImportParser

enum class ActivityCategory(val label: String) {
    ALL("All"),
    SERVICE("Service"),
    FUEL("Fuel"),
    CHARGING("Charging"),
    TIRES("Tires"),
    ODOMETER("Odometer")
}

enum class OdometerLogKind(val label: String) {
    MANUAL("Manual update"),
    TESLA("Tesla sync"),
    SMARTCAR("Smartcar sync"),
    OTHER("Odometer sync")
}

@Immutable
data class ChargingCostResolution(
    val venue: ChargingVenue,
    val cost: Double?,
    val effectiveRate: Double,
    val isEstimatedRate: Boolean,
    val rateSourceLabel: String,
    val avoidedHomeCost: Double = 0.0
)

@Immutable
sealed interface CarActivityItem {
    val key: String
    val carId: String?
    val timestampMs: Long
    val odometerSort: Int
    val year: Int?
    val category: ActivityCategory
    val hasAttachment: Boolean

    @Immutable
    data class Service(
        val record: MaintenanceRecord,
        override val timestampMs: Long,
        override val year: Int?
    ) : CarActivityItem {
        override val key: String = "service_${record.id}"
        override val carId: String = record.carId
        override val odometerSort: Int = record.odometer
        override val category: ActivityCategory = ActivityCategory.SERVICE
        override val hasAttachment: Boolean = record.hasReceiptAttachment
    }

    @Immutable
    data class Fuel(
        val fillUp: FuelFillUp,
        override val year: Int?
    ) : CarActivityItem {
        override val key: String = "fuel_${fillUp.id}"
        override val carId: String = fillUp.carId
        override val timestampMs: Long = fillUp.timestampMs
        override val odometerSort: Int = fillUp.odometer ?: 0
        override val category: ActivityCategory = ActivityCategory.FUEL
        override val hasAttachment: Boolean = fillUp.hasReceiptAttachment
    }

    @Immutable
    data class Charging(
        val session: ChargingSessionEntity,
        val costResolution: ChargingCostResolution,
        override val timestampMs: Long,
        override val year: Int?
    ) : CarActivityItem {
        override val key: String = "charging_${session.id}"
        override val carId: String? = session.carId
        override val odometerSort: Int = 0
        override val category: ActivityCategory = ActivityCategory.CHARGING
        override val hasAttachment: Boolean = false
    }

    @Immutable
    data class TireInstall(
        val tire: Tire,
        override val timestampMs: Long,
        override val year: Int?
    ) : CarActivityItem {
        override val key: String = "tire_${tire.id}"
        override val carId: String = tire.carId
        override val odometerSort: Int = tire.odometerInstalled
        override val category: ActivityCategory = ActivityCategory.TIRES
        override val hasAttachment: Boolean = !tire.receiptUrl.isNullOrBlank()
    }

    @Immutable
    data class OdometerUpdate(
        val log: OdometerLogEntity,
        val kind: OdometerLogKind,
        val deltaMiles: Int?,
        override val year: Int?
    ) : CarActivityItem {
        override val key: String = "odo_${log.id}"
        override val carId: String = log.carId
        override val timestampMs: Long = log.timestamp
        override val odometerSort: Int = log.odometer
        override val category: ActivityCategory = ActivityCategory.ODOMETER
        override val hasAttachment: Boolean = false
    }
}

@Immutable
data class ActivityFeedInput(
    val cars: List<Car> = emptyList(),
    val records: List<MaintenanceRecord> = emptyList(),
    val fuelFillUps: List<FuelFillUp> = emptyList(),
    val chargingSessions: List<ChargingSessionEntity> = emptyList(),
    val tires: List<Tire> = emptyList(),
    val odometerLogs: List<OdometerLogEntity> = emptyList(),
    val utilityBills: List<UtilityBillEntity> = emptyList(),
    val defaultElectricityRate: Float = 0f,
    val useCustomElectricityRate: Boolean = false
)

@Immutable
data class ActivityFeedFilter(
    val selectedCarId: String? = null,
    val category: ActivityCategory = ActivityCategory.ALL,
    val selectedYear: Int? = null,
    val onlyAttachments: Boolean = false,
    val searchQuery: String = "",
    val strictCarScope: Boolean = false
)

@Immutable
data class ActivityFeedResult(
    val allItems: List<CarActivityItem>,
    val filteredItems: List<CarActivityItem>,
    val selectableCars: List<Car>,
    val effectiveSelectedCarId: String?,
    val availableCategories: List<ActivityCategory>,
    val effectiveCategory: ActivityCategory,
    val availableYears: List<Int>,
    val effectiveSelectedYear: Int?,
    val hasAnyAttachments: Boolean
) {
    companion object {
        val EMPTY = ActivityFeedResult(
            allItems = emptyList(),
            filteredItems = emptyList(),
            selectableCars = emptyList(),
            effectiveSelectedCarId = null,
            availableCategories = listOf(ActivityCategory.ALL, ActivityCategory.SERVICE),
            effectiveCategory = ActivityCategory.ALL,
            availableYears = emptyList(),
            effectiveSelectedYear = null,
            hasAnyAttachments = false
        )
    }
}

fun resolveChargerSourceLabel(session: ChargingSessionEntity): String? = when {
    !session.chargerName.isNullOrBlank() -> session.chargerName
    session.uploadBatchId == ElectricityImportParser.AUTO_WALL_CONNECTOR_BATCH_ID -> "Wall Connector"
    session.uploadBatchId == ElectricityImportParser.AUTO_WORK_CHARGING_BATCH_ID -> "Tesla Work Auto"
    session.uploadBatchId == ElectricityImportParser.AUTO_SUPERCHARGER_BATCH_ID -> "Tesla Supercharger"
    session.uploadBatchId == ElectricityImportParser.AUTO_SMARTCAR_CHARGING_BATCH_ID -> "Smartcar DC"
    else -> null
}
