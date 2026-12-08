package com.example.car_logger.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.car_logger.data.model.Car

@Entity(tableName = "cars")
data class CarEntity(
    @PrimaryKey val id: String,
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
    val comparisonVehicleSource: String? = null,
    val comparisonVehiclePowertrain: String? = null,
    val comparisonVehicleWinterLossPct: Float? = null
) {
    fun toModel(): Car = Car(
        id = id,
        make = make,
        model = model,
        year = year,
        imageUrl = cleanString(imageUrl),
        localImagePath = cleanString(localImagePath),
        licensePlate = cleanString(licensePlate),
        vin = cleanString(vin),
        odometer = odometer,
        isEv = isEv,
        isArchived = isArchived,
        trim = cleanString(trim),
        bodyStyle = cleanString(bodyStyle),
        tireRotationInterval = tireRotationInterval,
        telemetryProvider = cleanString(telemetryProvider),
        telemetryStatus = cleanString(telemetryStatus),
        lastOdometerSyncTime = lastOdometerSyncTime,
        driveFolderId = cleanString(driveFolderId),
        driveFolderName = cleanString(driveFolderName),
        comparisonVehicleName = cleanString(comparisonVehicleName),
        comparisonVehicleMpg = comparisonVehicleMpg,
        comparisonVehicleYear = comparisonVehicleYear,
        comparisonVehicleSource = cleanString(comparisonVehicleSource),
        comparisonVehiclePowertrain = cleanString(comparisonVehiclePowertrain),
        comparisonVehicleWinterLossPct = comparisonVehicleWinterLossPct
    )

    fun cleanNullStrings(): CarEntity = copy(
        imageUrl = cleanString(imageUrl),
        localImagePath = cleanString(localImagePath),
        licensePlate = cleanString(licensePlate),
        vin = cleanString(vin),
        trim = cleanString(trim),
        bodyStyle = cleanString(bodyStyle),
        telemetryProvider = cleanString(telemetryProvider),
        telemetryStatus = cleanString(telemetryStatus),
        driveFolderId = cleanString(driveFolderId),
        driveFolderName = cleanString(driveFolderName),
        comparisonVehicleName = cleanString(comparisonVehicleName),
        comparisonVehicleSource = cleanString(comparisonVehicleSource),
        comparisonVehiclePowertrain = cleanString(comparisonVehiclePowertrain)
    )

    companion object {
        private fun cleanString(value: String?): String? =
            value?.takeIf { !it.equals("null", ignoreCase = true) && it.isNotBlank() }

        fun fromModel(car: Car): CarEntity = CarEntity(
            id = car.id,
            make = car.make,
            model = car.model,
            year = car.year,
            imageUrl = car.imageUrl,
            localImagePath = car.localImagePath,
            licensePlate = car.licensePlate,
            vin = car.vin,
            odometer = car.odometer,
            isEv = car.isEv,
            isArchived = car.isArchived,
            trim = car.trim,
            bodyStyle = car.bodyStyle,
            tireRotationInterval = car.tireRotationInterval,
            telemetryProvider = car.telemetryProvider,
            telemetryStatus = car.telemetryStatus,
            lastOdometerSyncTime = car.lastOdometerSyncTime,
            driveFolderId = car.driveFolderId,
            driveFolderName = car.driveFolderName,
            comparisonVehicleName = car.comparisonVehicleName,
            comparisonVehicleMpg = car.comparisonVehicleMpg,
            comparisonVehicleYear = car.comparisonVehicleYear,
            comparisonVehicleSource = car.comparisonVehicleSource,
            comparisonVehiclePowertrain = car.comparisonVehiclePowertrain,
            comparisonVehicleWinterLossPct = car.comparisonVehicleWinterLossPct
        )
    }
}
