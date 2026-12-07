package com.example.car_logger.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.car_logger.data.model.FuelFillUp

@Entity(
    tableName = "fuel_fill_ups",
    foreignKeys = [
        ForeignKey(
            entity = CarEntity::class,
            parentColumns = ["id"],
            childColumns = ["carId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["carId", "timestampMs"])]
)
data class FuelFillUpEntity(
    @PrimaryKey val id: String,
    val carId: String,
    val date: String,
    val timestampMs: Long,
    val gallons: Double,
    val totalCost: Double,
    val pricePerGallon: Double,
    val odometer: Int? = null,
    val isFullTank: Boolean = true,
    val stationName: String? = null,
    val notes: String? = null,
    val localReceiptPath: String? = null
) {
    fun toModel(): FuelFillUp = FuelFillUp(
        id = id,
        carId = carId,
        date = date,
        timestampMs = timestampMs,
        gallons = gallons,
        totalCost = totalCost,
        pricePerGallon = pricePerGallon,
        odometer = odometer,
        isFullTank = isFullTank,
        stationName = stationName?.takeIf { !it.equals("null", ignoreCase = true) && it.isNotBlank() },
        notes = notes?.takeIf { !it.equals("null", ignoreCase = true) && it.isNotBlank() },
        localReceiptPath = localReceiptPath?.takeIf { !it.equals("null", ignoreCase = true) && it.isNotBlank() }
    )

    fun cleanNullStrings(): FuelFillUpEntity = copy(
        stationName = stationName?.takeIf { !it.equals("null", ignoreCase = true) && it.isNotBlank() },
        notes = notes?.takeIf { !it.equals("null", ignoreCase = true) && it.isNotBlank() },
        localReceiptPath = localReceiptPath?.takeIf { !it.equals("null", ignoreCase = true) && it.isNotBlank() }
    )

    companion object {
        fun fromModel(fillUp: FuelFillUp): FuelFillUpEntity = FuelFillUpEntity(
            id = fillUp.id,
            carId = fillUp.carId,
            date = fillUp.date,
            timestampMs = fillUp.timestampMs,
            gallons = fillUp.gallons,
            totalCost = fillUp.totalCost,
            pricePerGallon = fillUp.pricePerGallon,
            odometer = fillUp.odometer,
            isFullTank = fillUp.isFullTank,
            stationName = fillUp.stationName?.trim()?.takeIf { it.isNotEmpty() },
            notes = fillUp.notes?.trim()?.takeIf { it.isNotEmpty() },
            localReceiptPath = fillUp.localReceiptPath?.trim()?.takeIf { it.isNotEmpty() }
        )
    }
}
