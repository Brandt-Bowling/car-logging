package com.example.car_logger.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "utility_bills")
data class UtilityBillEntity(
    @PrimaryKey val id: String,
    val providerName: String,
    val startDateMs: Long,
    val endDateMs: Long,
    val totalKwh: Double,
    val totalAmount: Double,
    val fixedCharges: Double,
    val calculatedRate: Double,
    val overrideRate: Double? = null,
    val effectiveRate: Double,
    val uploadedAtMs: Long,
    val source: String? = null,
    val fileName: String? = null,
    @ColumnInfo(defaultValue = "0") val isTouPlan: Boolean = false,
    val offPeakSupplyRate: Double? = null,
    val onPeakSupplyRate: Double? = null,
    val distributionRatePerKwh: Double? = null,
    val offPeakKwh: Double? = null,
    val onPeakKwh: Double? = null,
    val breakdownItemsJson: String? = null
)
