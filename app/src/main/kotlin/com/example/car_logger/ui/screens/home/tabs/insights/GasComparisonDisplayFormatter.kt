package com.example.car_logger.ui.screens.home.tabs.insights

import com.example.car_logger.data.insights.GasComparisonData
import com.example.car_logger.data.insights.GasPriceResolver
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.insights.WinterClimateTier
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.data.local.PreferencesManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Stateless display and shape-math helpers for the Insights Gas Comparison card.
 */
internal object GasComparisonDisplayFormatter {

    private const val RATE_EPSILON = 0.001f

    fun formatGasPriceChipValue(gasPrice: Float): String =
        "$${String.format(Locale.US, "%.2f", gasPrice)}/gal"

    fun formatGasPriceSubtitle(gasPrice: Float, overrideSubtitle: String? = null): String {
        val trimmed = overrideSubtitle?.trim()
        if (!trimmed.isNullOrEmpty()) return trimmed
        return if (abs(gasPrice - PreferencesManager.DEFAULT_GAS_PRICE) < RATE_EPSILON) {
            "Default rate"
        } else {
            "Custom rate"
        }
    }

    fun formatLocalGasPriceChipSubtitle(
        areaLabel: String,
        isStale: Boolean,
        asOfDateIso: String?
    ): String {
        val base = areaLabel.ifBlank { "Default · Week" }
        return if (isStale && !asOfDateIso.isNullOrBlank() && base != "Custom fixed") {
            "$base · ${GasPriceResolver.formatAsOfDate(asOfDateIso)}"
        } else {
            base
        }
    }

    fun formatCurrency(amount: Double): String =
        "$${String.format(Locale.US, "%.2f", amount)}"

    fun formatActualChargingCost(item: VehicleGasComparisonItem): String {
        val cost = item.chargingCost
        return if (item.hasChargingData && cost != null) {
            formatCurrency(cost)
        } else {
            "—"
        }
    }

    fun formatWinterLossPercent(lossPct: Float): String =
        "${lossPct.roundToInt()}%"

    fun formatWinterChipTitle(gasComparison: GasComparisonData): String =
        if (gasComparison.isWinterAdjustmentActive) "Winter MPG active" else "Winter MPG"

    fun formatWinterChipSubtitle(
        gasComparison: GasComparisonData,
        selectedItem: VehicleGasComparisonItem?
    ): String {
        if (!gasComparison.winterAdjustmentEnabled) {
            return "Off · Using rated EPA MPG"
        }
        val climate = gasComparison.winterClimateLabel ?: "Standard winter"
        if (gasComparison.isWinterAdjustmentActive) {
            if (selectedItem != null && selectedItem.isWinterAdjusted) {
                return "${selectedItem.comparisonPowertrain.displayLabel} · -${formatWinterLossPercent(selectedItem.winterMpgLossPct)} · $climate"
            }
            val avgLabel = if (gasComparison.averageWinterLossPct >= WinterMpgDegradationCalculator.ACTIVE_LOSS_DISPLAY_THRESHOLD_PCT) {
                "-${formatWinterLossPercent(gasComparison.averageWinterLossPct)} avg"
            } else {
                "<1% avg"
            }
            return "$climate · $avgLabel"
        }
        val isCustomZeroOverride = if (selectedItem != null) {
            selectedItem.customWinterLossPct != null &&
                selectedItem.customWinterLossPct < WinterMpgDegradationCalculator.ACTIVE_LOSS_DISPLAY_THRESHOLD_PCT
        } else {
            val scoped = gasComparison.vehicleItems.filter { it.miles > 0 }.ifEmpty { gasComparison.vehicleItems }
            scoped.isNotEmpty() && scoped.all {
                it.customWinterLossPct != null &&
                    it.customWinterLossPct < WinterMpgDegradationCalculator.ACTIVE_LOSS_DISPLAY_THRESHOLD_PCT
            }
        }
        return when {
            isCustomZeroOverride -> "Custom 0% override · Using rated MPG"
            gasComparison.winterClimateTier == WinterClimateTier.TROPICAL -> "$climate · 0% adjustment"
            else -> "Auto (Nov–Mar) · 0% this period"
        }
    }

    fun formatAllVehiclesComparisonLabel(item: VehicleGasComparisonItem): String {
        val base = if (item.hasAssignedComparisonVehicle || !item.comparisonVehicleLabel.contains("MPG")) {
            "vs. ${item.comparisonVehicleLabel} · ${formatBaselineMpgLabel(item.effectiveBaselineMpg)}"
        } else {
            "vs. ${item.comparisonVehicleLabel}"
        }
        return if (item.isWinterAdjusted) {
            "$base (-${formatWinterLossPercent(item.winterMpgLossPct)})"
        } else {
            base
        }
    }

    fun formatSingleVehicleChargingSubtitle(item: VehicleGasComparisonItem): String = when {
        item.hasChargingData -> "${String.format(Locale.US, "%.1f", item.chargingKwh)} kWh"
        item.isEv -> "No charging logged"
        else -> "ICE · fuel not tracked"
    }

    fun formatSingleVehicleComparisonSubtitle(item: VehicleGasComparisonItem): String {
        val base = "${String.format(Locale.US, "%.1f", item.gasGallons)} gal · ${formatBaselineMpgLabel(item.effectiveBaselineMpg)}"
        return if (item.isWinterAdjusted) {
            "$base (-${formatWinterLossPercent(item.winterMpgLossPct)})"
        } else {
            base
        }
    }

    fun segmentedCornerRadiiDp(index: Int, totalCount: Int, isPressed: Boolean): Pair<Float, Float> {
        if (totalCount <= 1) return 20f to 20f
        val top = if (index == 0 || isPressed) 20f else 6f
        val bottom = if (index == totalCount - 1 || isPressed) 20f else 6f
        return top to bottom
    }

    fun splitPillInnerRadiusDp(isPressed: Boolean): Float =
        if (isPressed) 16f else 4f

    fun resolveVehicleAccentSlot(
        carId: String,
        index: Int,
        car1Id: String?,
        car2Id: String?
    ): Int = when {
        car1Id != null && carId == car1Id -> 0
        car2Id != null && carId == car2Id -> 1
        else -> when (index % 3) {
            0 -> 0
            1 -> 1
            else -> 2
        }
    }
}
