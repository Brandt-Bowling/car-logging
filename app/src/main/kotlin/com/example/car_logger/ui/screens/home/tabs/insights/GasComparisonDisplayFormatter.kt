package com.example.car_logger.ui.screens.home.tabs.insights

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.GasPriceResolver
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.data.local.PreferencesManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class GasComparisonDisplayMode {
    TOTAL_COST,
    COST_PER_MILE
}

/**
 * Stateless display and shape-math helpers for the Insights Gas Comparison card.
 */
internal object GasComparisonDisplayFormatter {

    private const val RATE_EPSILON = 0.001f
    private const val COMPACT_WHOLE_DOLLAR_THRESHOLD = 10.0
    private val LEADING_YEAR_REGEX = Regex("^\\d{4}\\s+")
    private val STATE_CODE_REGEX = Regex("^[A-Z]{2}$")

    fun formatGasPriceChipValue(gasPrice: Float): String = "$${String.format(Locale.US, "%.2f", gasPrice)}/gal"

    fun formatCompactGasPriceChip(gasPrice: Float): String = "$${String.format(Locale.US, "%.2f", gasPrice)}"

    fun formatWinterChipLabel(gasPriceStateCode: String?): String {
        val code = gasPriceStateCode?.trim()?.uppercase(Locale.US)
        return if (code != null && STATE_CODE_REGEX.matches(code)) code else "STD"
    }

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

    fun formatCurrency(amount: Double): String = "$${String.format(Locale.US, "%.2f", amount)}"

    fun formatCentsPerMile(costPerMileDollars: Double?): String {
        if (costPerMileDollars == null || !costPerMileDollars.isFinite() || costPerMileDollars < 0.0) {
            return "—"
        }
        val cents = costPerMileDollars * 100.0
        return if (cents < 10.0) {
            "${String.format(Locale.US, "%.1f", cents)}¢/mi"
        } else {
            "${cents.roundToInt()}¢/mi"
        }
    }

    fun formatPowertrainBadge(powertrain: ComparisonPowertrain): String = when (powertrain) {
        ComparisonPowertrain.GAS -> "ICE"
        ComparisonPowertrain.HYBRID -> "HEV"
    }

    fun formatShortBenchmarkName(displayLabel: String): String = displayLabel.trim().replace(LEADING_YEAR_REGEX, "").ifBlank { displayLabel.trim() }

    fun formatSoftBurstSavings(netSavings: Double?): Pair<String, String> {
        if (netSavings == null || !netSavings.isFinite()) {
            return "—" to "No charge"
        }
        val magnitude = abs(netSavings)
        val formatted = if (magnitude >= COMPACT_WHOLE_DOLLAR_THRESHOLD) {
            "$${magnitude.roundToInt()}"
        } else {
            formatCurrency(magnitude)
        }
        return if (netSavings >= 0.0) {
            "+$formatted" to "max"
        } else {
            "-$formatted" to "over"
        }
    }

    fun computeProportionalTrackFractions(
        evCost: Double?,
        opponentCosts: List<Double>,
        opponentCost: Double
    ): Pair<Float?, Float> {
        val safeEv = evCost?.takeIf { it.isFinite() && it >= 0.0 }
        val safeOpponent = opponentCost.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val maxOpponent = opponentCosts
            .asSequence()
            .filter { it.isFinite() && it >= 0.0 }
            .maxOrNull() ?: 0.0
        val maxCost = maxOf(safeEv ?: 0.0, maxOpponent, safeOpponent)
        if (maxCost <= 0.0) return null to 0f
        val evMarker = safeEv?.let { (it / maxCost).toFloat().coerceIn(0f, 1f) }
        val oppFraction = (safeOpponent / maxCost).toFloat().coerceIn(0f, 1f)
        return evMarker to oppFraction
    }

    fun formatActualChargingCost(item: VehicleGasComparisonItem): String {
        val cost = item.chargingCost
        return if (item.hasChargingData && cost != null) {
            formatCurrency(cost)
        } else {
            "—"
        }
    }

    fun formatWinterLossPercent(lossPct: Float): String = "${lossPct.roundToInt()}%"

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
        if (totalCount <= 1) return 18f to 18f
        val top = if (index == 0 || isPressed) 18f else 4f
        val bottom = if (index == totalCount - 1 || isPressed) 18f else 4f
        return top to bottom
    }

    fun splitPillInnerRadiusDp(isPressed: Boolean): Float = if (isPressed) 16f else 4f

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
