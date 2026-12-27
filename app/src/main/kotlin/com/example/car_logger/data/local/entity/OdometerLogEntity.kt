package com.example.car_logger.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "odometer_logs",
    indices = [Index(value = ["carId", "timestamp"])]
)
data class OdometerLogEntity(
    @PrimaryKey val id: String,
    val carId: String,
    val odometer: Int,
    val timestamp: Long,
    val source: String
) {
    fun isTelemetryOrMileageBaseline(): Boolean {
        val sourceUpper = source.uppercase(java.util.Locale.US)
        val excludedSource = sourceUpper == SOURCE_MAINTENANCE || sourceUpper == SOURCE_INITIAL
        val excludedPrefix = id.startsWith(PREFIX_RECORD) || id.startsWith(PREFIX_CAR_ODO)
        return !excludedSource && !excludedPrefix
    }

    fun isFuelFillUpLog(): Boolean = source.equals(SOURCE_FUEL, ignoreCase = true) || id.startsWith(PREFIX_FUEL)

    companion object {
        const val SOURCE_MAINTENANCE = "MAINTENANCE"
        const val SOURCE_INITIAL = "INITIAL"
        const val SOURCE_FUEL = "FUEL"
        const val SOURCE_MANUAL = "MANUAL"
        const val SOURCE_TESLA = "TESLA"
        const val SOURCE_SMARTCAR = "SMARTCAR"
        const val PREFIX_RECORD = "rec_"
        const val PREFIX_CAR_ODO = "car_odo_"
        const val PREFIX_FUEL = "fuel_"
    }
}
