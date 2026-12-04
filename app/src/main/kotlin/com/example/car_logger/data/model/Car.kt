package com.example.car_logger.data.model

import kotlinx.serialization.Serializable

@Serializable
data class Car(
    val id: String,
    val make: String,
    val model: String,
    val year: Int,
    val imageUrl: String? = null,
    val localImagePath: String? = null,
    val licensePlate: String? = null,
    val vin: String? = null,
    val odometer: Int? = null,
    val isEv: Boolean = false,
    val isArchived: Boolean = false,
    val trim: String? = null,
    val bodyStyle: String? = null,
    val tireRotationInterval: Int? = null,
    val telemetryProvider: String? = null,
    val telemetryStatus: String? = null,
    val lastOdometerSyncTime: Long? = null,
    val driveFolderId: String? = null,
    val driveFolderName: String? = null,
    val comparisonVehicleName: String? = null,
    val comparisonVehicleMpg: Float? = null,
    val comparisonVehicleYear: Int? = null,
    val comparisonVehicleSource: String? = null
) {
    val displayName: String
        get() = "$year $make $model"

    val effectiveTireRotationInterval: Int
        get() = tireRotationInterval ?: 7500

    val effectiveComparisonVehicleDisplay: String?
        get() {
            val name = comparisonVehicleName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val compYear = comparisonVehicleYear
            return if (compYear != null && compYear > 0 && !name.startsWith("$compYear ") && name != compYear.toString()) {
                "$compYear $name"
            } else {
                name
            }
        }

    fun effectiveBaselineMpg(fallbackMpg: Float): Float =
        (comparisonVehicleMpg?.takeIf { it > 0f } ?: fallbackMpg).coerceAtLeast(1f)
}
