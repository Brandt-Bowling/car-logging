package com.example.car_logger.ui.screens.home.tabs.insights

import com.example.car_logger.data.insights.BreakEvenResult
import com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.GasComparisonHeroAnchor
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

internal enum class SavingsDirection {
    SAVINGS,
    OVERPAY,
    TIE,
    UNAVAILABLE
}

internal data class RelativeSavingsDisplay(
    val label: String,
    val direction: SavingsDirection
)

internal enum class SoftBurstTone {
    SAVINGS,
    OVERPAY,
    NEUTRAL
}

internal data class SoftBurstBadgeDisplay(
    val targetKey: String,
    val valueText: String,
    val subtitleText: String,
    val tone: SoftBurstTone,
    val contentDescription: String
)

internal data class DualTrackFractions(
    val evMarkerFraction: Float?,
    val electricFraction: Float,
    val gasFraction: Float
)

/**
 * Stateless display and shape-math helpers for the Insights Gas Comparison card.
 */
internal object GasComparisonDisplayFormatter {

    private const val RATE_EPSILON = 0.001f
    private const val COMPACT_WHOLE_DOLLAR_THRESHOLD = 10.0
    private const val EV_SHARE_STEP_PCT = 5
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

    fun formatPhevSplitSummary(electricCost: Double, gasCost: Double): String = "${formatCurrency(electricCost)} elec + ${formatCurrency(gasCost)} gas"

    fun formatPhevSubtitle(
        effectiveMpg: Float,
        evMileSharePct: Int,
        isWinterAdjusted: Boolean,
        winterLossPct: Float
    ): String = buildString {
        append(formatBaselineMpgLabel(effectiveMpg))
        if (isWinterAdjusted) {
            append(" (-")
            append(formatWinterLossPercent(winterLossPct))
            append(')')
        }
        append(" · ")
        append(evMileSharePct.coerceIn(0, 100))
        append("% EV")
    }

    fun snapEvSharePct(rawFloat: Float): Int {
        if (!rawFloat.isFinite()) return 0
        return ((rawFloat / EV_SHARE_STEP_PCT.toFloat()).roundToInt() * EV_SHARE_STEP_PCT).coerceIn(0, 100)
    }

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
        ComparisonPowertrain.PHEV -> "PHEV"
    }

    fun formatShortBenchmarkName(displayLabel: String): String = displayLabel.trim().replace(LEADING_YEAR_REGEX, "").ifBlank { displayLabel.trim() }

    private const val SOFT_BURST_MAX_KEY = "max"

    fun formatSoftBurstSavings(netSavings: Double?): Pair<String, String> {
        if (netSavings == null || !netSavings.isFinite()) {
            return "—" to "No charge"
        }
        val formatted = formatCompactDollar(abs(netSavings))
        return if (netSavings >= 0.0) {
            "+$formatted" to SOFT_BURST_MAX_KEY
        } else {
            "-$formatted" to "over"
        }
    }

    fun resolveSoftBurstBadge(
        anchor: GasComparisonHeroAnchor,
        evaluations: List<ComparisonBenchmarkEvaluation>,
        expandedBenchmarkId: String?
    ): SoftBurstBadgeDisplay {
        val expanded = expandedBenchmarkId?.let { id ->
            evaluations.firstOrNull { it.benchmark.id == id }
        }
        return if (expanded != null) {
            resolveExpandedSoftBurstBadge(expanded)
        } else {
            resolveMaxSoftBurstBadge(anchor.maxNetFuelSavings)
        }
    }

    private fun resolveExpandedSoftBurstBadge(
        expanded: ComparisonBenchmarkEvaluation
    ): SoftBurstBadgeDisplay {
        val badge = formatPowertrainBadge(expanded.benchmark.powertrain)
        val savings = expanded.netFuelSavings
        return when {
            savings == null || !savings.isFinite() -> SoftBurstBadgeDisplay(
                targetKey = expanded.benchmark.id,
                valueText = "—",
                subtitleText = "vs $badge",
                tone = SoftBurstTone.NEUTRAL,
                contentDescription = "No charging spend logged vs ${expanded.displayLabel}"
            )
            savings >= 0.0 -> {
                val value = "+${formatCompactDollar(abs(savings))}"
                SoftBurstBadgeDisplay(
                    targetKey = expanded.benchmark.id,
                    valueText = value,
                    subtitleText = "vs $badge",
                    tone = SoftBurstTone.SAVINGS,
                    contentDescription = "Net fuel savings $value vs ${expanded.displayLabel}"
                )
            }
            else -> {
                val value = "-${formatCompactDollar(abs(savings))}"
                SoftBurstBadgeDisplay(
                    targetKey = expanded.benchmark.id,
                    valueText = value,
                    subtitleText = "vs $badge",
                    tone = SoftBurstTone.OVERPAY,
                    contentDescription = "Over gas cost by $value vs ${expanded.displayLabel}"
                )
            }
        }
    }

    private fun resolveMaxSoftBurstBadge(maxSavings: Double?): SoftBurstBadgeDisplay {
        val (valueText, subtitleText) = formatSoftBurstSavings(maxSavings)
        return when {
            maxSavings == null || !maxSavings.isFinite() -> SoftBurstBadgeDisplay(
                targetKey = SOFT_BURST_MAX_KEY,
                valueText = valueText,
                subtitleText = subtitleText,
                tone = SoftBurstTone.NEUTRAL,
                contentDescription = "No charging spend logged for savings"
            )
            maxSavings >= 0.0 -> SoftBurstBadgeDisplay(
                targetKey = SOFT_BURST_MAX_KEY,
                valueText = valueText,
                subtitleText = subtitleText,
                tone = SoftBurstTone.SAVINGS,
                contentDescription = "Maximum net fuel savings $valueText"
            )
            else -> SoftBurstBadgeDisplay(
                targetKey = SOFT_BURST_MAX_KEY,
                valueText = valueText,
                subtitleText = subtitleText,
                tone = SoftBurstTone.OVERPAY,
                contentDescription = "Over gas cost by $valueText"
            )
        }
    }

    fun formatBreakEven(result: BreakEvenResult): String = when (result) {
        BreakEvenResult.NoCharging -> "—"
        BreakEvenResult.EvOnly -> "EV only"
        BreakEvenResult.AlwaysEv -> "Always EV"
        is BreakEvenResult.Price -> "$${String.format(Locale.US, "%.2f", result.dollarsPerGallon)}/gal"
    }

    fun formatGallonsSaved(gallons: Double): String {
        if (!gallons.isFinite() || gallons < 0.0) return "—"
        return "${String.format(Locale.US, "%.1f", gallons)} gal"
    }

    fun formatRelativeSavings(
        evChargingCost: Double?,
        opponentCost: Double
    ): RelativeSavingsDisplay {
        val validEvCost = evChargingCost?.takeIf { it.isFinite() && it >= 0.0 }
        val validOpponentCost = opponentCost.takeIf { it.isFinite() && it > 0.0 }
        if (validEvCost == null || validOpponentCost == null) {
            return RelativeSavingsDisplay(label = "—", direction = SavingsDirection.UNAVAILABLE)
        }
        val pct = (((validOpponentCost - validEvCost) / validOpponentCost) * 100.0).roundToInt()
        return when {
            pct > 0 -> RelativeSavingsDisplay(label = "$pct% less", direction = SavingsDirection.SAVINGS)
            pct < 0 -> RelativeSavingsDisplay(label = "${abs(pct)}% more", direction = SavingsDirection.OVERPAY)
            else -> RelativeSavingsDisplay(label = "Tie (0%)", direction = SavingsDirection.TIE)
        }
    }

    fun formatWinterSummaryCaption(
        evaluation: ComparisonBenchmarkEvaluation,
        winterClimateLabel: String?
    ): String {
        if (!evaluation.isWinterAdjusted) {
            return "Flat EPA rated MPG"
        }
        val rated = formatCompactMpgValue(evaluation.ratedMpg)
        val effective = formatCompactMpgValue(evaluation.effectiveMpg)
        val loss = formatWinterLossPercent(evaluation.winterMpgLossPct)
        val elecPart = evaluation.effectiveElectricMiPerKwh?.let {
            "${String.format(Locale.US, "%.1f", it)} mi/kWh"
        }
        val climate = winterClimateLabel?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(
            "Winter: $rated → $effective MPG (-$loss)",
            elecPart,
            climate
        ).joinToString(" · ")
    }

    private fun formatCompactDollar(magnitude: Double): String = if (magnitude >= COMPACT_WHOLE_DOLLAR_THRESHOLD) {
        "$${magnitude.roundToInt()}"
    } else {
        formatCurrency(magnitude)
    }

    private fun formatCompactMpgValue(mpg: Float): String = if (mpg == mpg.toInt().toFloat()) {
        mpg.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", mpg)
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

    fun computeDualTrackFractions(
        evCost: Double?,
        opponentCosts: List<Double>,
        phevElectricCost: Double,
        phevGasCost: Double
    ): DualTrackFractions {
        val safeEv = evCost?.takeIf { it.isFinite() && it >= 0.0 }
        val safeElec = phevElectricCost.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val safeGas = phevGasCost.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val maxOpponent = opponentCosts
            .asSequence()
            .filter { it.isFinite() && it >= 0.0 }
            .maxOrNull() ?: 0.0
        val maxCost = maxOf(safeEv ?: 0.0, maxOpponent, safeElec + safeGas)
        if (maxCost <= 0.0) {
            return DualTrackFractions(evMarkerFraction = null, electricFraction = 0f, gasFraction = 0f)
        }
        val evMarker = safeEv?.let { (it / maxCost).toFloat().coerceIn(0f, 1f) }
        val elecFraction = (safeElec / maxCost).toFloat().coerceIn(0f, 1f)
        val gasFraction = (safeGas / maxCost).toFloat().coerceIn(0f, (1f - elecFraction).coerceAtLeast(0f))
        return DualTrackFractions(
            evMarkerFraction = evMarker,
            electricFraction = elecFraction,
            gasFraction = gasFraction
        )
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

    fun segmentedCornerRadiiDp(
        index: Int,
        totalCount: Int,
        isPressed: Boolean,
        isExpanded: Boolean = false
    ): Pair<Float, Float> {
        if (totalCount <= 1 || isPressed || isExpanded) return 18f to 18f
        val top = if (index == 0) 18f else 4f
        val bottom = if (index == totalCount - 1) 18f else 4f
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
