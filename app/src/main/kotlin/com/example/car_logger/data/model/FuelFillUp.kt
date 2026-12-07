package com.example.car_logger.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
@Immutable
data class FuelFillUp(
    val id: String,
    val carId: String,
    val date: String, // YYYY-MM-DD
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
    val hasReceiptAttachment: Boolean
        get() = !localReceiptPath.isNullOrBlank()
}
