package com.example.car_logger.ui.screens.home.tabs.insights.review

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.UtilityBillBreakdownCodec
import com.example.car_logger.services.UtilityBillSource
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

@Immutable
data class UtilityBillRateSummary(
    val overline: String,
    val subtitle: String,
    val formattedRate: String
)

object UtilityBillRateFormatter {

    const val OVERRIDE_MISMATCH_EPSILON = 0.0005

    fun formatRateSummary(
        totalAmount: Double,
        fixedCharges: Double,
        totalKwh: Double,
        calculatedRate: Double,
        overrideRate: Double?,
        offPeakSupplyRate: Double?,
        distributionRatePerKwh: Double?,
        emptySubtitle: String
    ): UtilityBillRateSummary {
        val positiveSupply = offPeakSupplyRate?.takeIf { it > 0.0 }
        val combinedTouRate = ElectricityImportParser.calculateTouOffPeakRate(
            offPeakSupplyRate = positiveSupply,
            distributionRatePerKwh = distributionRatePerKwh
        )
        val overline = when {
            overrideRate != null && positiveSupply != null -> "OFF-PEAK EV RATE"
            overrideRate != null -> "CUSTOM RATE"
            else -> "EFFECTIVE RATE"
        }
        val subtitle = when {
            overrideRate != null && positiveSupply != null && combinedTouRate != null -> {
                val dist = (distributionRatePerKwh ?: 0.0).coerceAtLeast(0.0)
                if (abs(overrideRate - combinedTouRate) < OVERRIDE_MISMATCH_EPSILON) {
                    "Supply $${formatRateForInput(positiveSupply)} + Delivery $${formatRateForInput(dist)}"
                } else {
                    "Custom off-peak override"
                }
            }
            overrideRate != null -> "Custom rate override"
            totalKwh > 0.0 -> {
                val volumetric = (totalAmount - fixedCharges).coerceAtLeast(0.0)
                "$${String.format(Locale.US, "%.2f", volumetric)} ÷ ${String.format(Locale.US, "%,.0f", totalKwh)} kWh"
            }
            else -> emptySubtitle
        }
        val displayRate = overrideRate ?: calculatedRate
        return UtilityBillRateSummary(
            overline = overline,
            subtitle = subtitle,
            formattedRate = "$${String.format(Locale.US, "%.3f", displayRate)}/kWh"
        )
    }
}

@Immutable
data class UtilityBillDetailUiModel(
    val providerTitle: String,
    val periodLabel: String,
    val sourceMetadataLabel: String?,
    val isAiScanned: Boolean,
    val rateSummary: UtilityBillRateSummary,
    val formattedTotalAmount: String,
    val formattedFixedCharges: String,
    val formattedTotalKwh: String,
    val breakdownState: UtilityBillBreakdownState,
    val showNoLineItemsHint: Boolean
)

object UtilityBillDetailMapper {

    fun toBreakdownState(bill: UtilityBillEntity): UtilityBillBreakdownState =
        UtilityBillBreakdownState(
            breakdownItems = UtilityBillBreakdownCodec.decodeLineItems(bill.breakdownItemsJson),
            offPeakKwh = bill.offPeakKwh,
            onPeakKwh = bill.onPeakKwh,
            offPeakSupplyRate = bill.offPeakSupplyRate,
            onPeakSupplyRate = bill.onPeakSupplyRate,
            distributionRatePerKwh = bill.distributionRatePerKwh,
            totalAmount = bill.totalAmount,
            fixedCharges = bill.fixedCharges,
            totalKwh = bill.totalKwh,
            calculatedEffectiveRate = bill.calculatedRate,
            useOverrideRate = bill.overrideRate != null,
            overrideRate = bill.overrideRate
        )

    fun toDetailUiModel(
        bill: UtilityBillEntity,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): UtilityBillDetailUiModel {
        val breakdownState = toBreakdownState(bill)
        val isAiScanned = UtilityBillSource.isAiScanned(bill.source)
        val sourceMetadataLabel = buildList {
            bill.fileName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
                add(if (isAiScanned) "Scanned from $name" else name)
            }
            if (bill.isTouPlan) {
                add("TOU plan")
            }
        }.joinToString(" · ").ifEmpty { null }

        val formattedTotalKwh = if (bill.totalKwh >= 100.0 || bill.totalKwh % 1.0 == 0.0) {
            "${String.format(Locale.US, "%,.0f", bill.totalKwh)} kWh"
        } else {
            "${String.format(Locale.US, "%,.1f", bill.totalKwh)} kWh"
        }

        return UtilityBillDetailUiModel(
            providerTitle = bill.providerName.ifBlank { "Electric bill" },
            periodLabel = ElectricityImportParser.formatPeriodWithYear(
                startMs = bill.startDateMs,
                endMs = bill.endDateMs,
                zoneId = zoneId
            ),
            sourceMetadataLabel = sourceMetadataLabel,
            isAiScanned = isAiScanned,
            rateSummary = UtilityBillRateFormatter.formatRateSummary(
                totalAmount = bill.totalAmount,
                fixedCharges = bill.fixedCharges,
                totalKwh = bill.totalKwh,
                calculatedRate = bill.calculatedRate,
                overrideRate = bill.overrideRate,
                offPeakSupplyRate = bill.offPeakSupplyRate,
                distributionRatePerKwh = bill.distributionRatePerKwh,
                emptySubtitle = "Saved electric bill"
            ),
            formattedTotalAmount = "$${String.format(Locale.US, "%.2f", bill.totalAmount)}",
            formattedFixedCharges = "$${String.format(Locale.US, "%.2f", bill.fixedCharges)}",
            formattedTotalKwh = formattedTotalKwh,
            breakdownState = breakdownState,
            showNoLineItemsHint = breakdownState.breakdownItems.isEmpty()
        )
    }
}
