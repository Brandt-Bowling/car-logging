package com.example.car_logger.services

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.local.entity.UtilityBillEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object BillLineItemCategory {
    const val OFF_PEAK_SUPPLY = "OFF_PEAK_SUPPLY"
    const val ON_PEAK_SUPPLY = "ON_PEAK_SUPPLY"
    const val DISTRIBUTION = "DISTRIBUTION"
    const val FIXED = "FIXED"
    const val TAX_OR_OTHER = "TAX_OR_OTHER"
}

@Immutable
data class UtilityBillBreakdownMetadata(
    val source: String? = null,
    val fileName: String? = null,
    val isTouPlan: Boolean = false,
    val offPeakSupplyRate: Double? = null,
    val onPeakSupplyRate: Double? = null,
    val distributionRatePerKwh: Double? = null,
    val offPeakKwh: Double? = null,
    val onPeakKwh: Double? = null,
    val breakdownItems: List<ParsedBillLineItem> = emptyList()
)

object UtilityBillBreakdownCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encodeLineItems(items: List<ParsedBillLineItem>): String? {
        val sanitized = items
            .map { it.copy(label = it.label.trim()) }
            .filter { it.label.isNotEmpty() }
        if (sanitized.isEmpty()) return null
        return json.encodeToString(sanitized)
    }

    fun decodeLineItems(rawJson: String?): List<ParsedBillLineItem> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<ParsedBillLineItem>>(rawJson)
        }
            .getOrDefault(emptyList())
            .filter { it.label.isNotBlank() }
    }

    fun extractMetadata(bill: UtilityBillEntity): UtilityBillBreakdownMetadata =
        UtilityBillBreakdownMetadata(
            source = bill.source,
            fileName = bill.fileName,
            isTouPlan = bill.isTouPlan,
            offPeakSupplyRate = bill.offPeakSupplyRate,
            onPeakSupplyRate = bill.onPeakSupplyRate,
            distributionRatePerKwh = bill.distributionRatePerKwh,
            offPeakKwh = bill.offPeakKwh,
            onPeakKwh = bill.onPeakKwh,
            breakdownItems = decodeLineItems(bill.breakdownItemsJson)
        )

    fun extractMetadata(draft: ParsedUtilityBillDraft): UtilityBillBreakdownMetadata =
        UtilityBillBreakdownMetadata(
            source = draft.source,
            fileName = draft.fileName,
            isTouPlan = draft.isTouPlan,
            offPeakSupplyRate = draft.offPeakSupplyRate,
            onPeakSupplyRate = draft.onPeakSupplyRate,
            distributionRatePerKwh = draft.distributionRatePerKwh,
            offPeakKwh = draft.offPeakKwh,
            onPeakKwh = draft.onPeakKwh,
            breakdownItems = draft.breakdownItems
        )
}
