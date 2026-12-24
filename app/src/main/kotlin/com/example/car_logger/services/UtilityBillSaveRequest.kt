package com.example.car_logger.services

import androidx.compose.runtime.Immutable

object UtilityBillSource {
    const val GEMINI = "gemini"
    const val MANUAL = "manual"

    fun isAiScanned(source: String?): Boolean = source == GEMINI
}

@Immutable
data class UtilityBillSaveRequest(
    val providerName: String,
    val startDateMs: Long,
    val endDateMs: Long,
    val totalKwh: Double,
    val totalAmount: Double,
    val fixedCharges: Double,
    val overrideRate: Double?,
    val editingBillId: String? = null,
    val replaceExistingId: String? = null,
    val preservedUploadedAtMs: Long? = null,
    val metadata: UtilityBillBreakdownMetadata = UtilityBillBreakdownMetadata()
)
