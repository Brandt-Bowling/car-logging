package com.example.car_logger.ui.screens.home.tabs.insights

import com.example.car_logger.data.insights.BreakEvenResult
import com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.GasComparisonHeroAnchor
import com.example.car_logger.data.insights.GasPriceResolver
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.data.insights.formatCompactMpgValue
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.model.ComparisonBenchmark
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
    private const val SOFT_BURST_MAX_KEY = "max"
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
        append(
            evMileSharePct.coerceIn(
                ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
                ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
            )
        )
        append("% EV")
    }

    fun formatBenchmarkMpgSubtitle(evaluation: ComparisonBenchmarkEvaluation): String {
        val phev = evaluation.phevBreakdown
        return if (evaluation.benchmark.powertrain == ComparisonPowertrain.PHEV) {
            formatPhevSubtitle(
                effectiveMpg = evaluation.effectiveMpg,
                evMileSharePct = phev?.evMileSharePct ?: evaluation.benchmark.evMileSharePct,
                isWinterAdjusted = evaluation.isWinterAdjusted,
                winterLossPct = evaluation.winterMpgLossPct
            )
        } else {
            buildString {
                append(formatBaselineMpgLabel(evaluation.effectiveMpg))
                if (evaluation.isWinterAdjusted) {
                    append(" (-")
                    append(formatWinterLossPercent(evaluation.winterMpgLossPct))
                    append(')')
                }
            }
        }
    }

    fun snapEvSharePct(rawFloat: Float): Int {
        if (!rawFloat.isFinite()) return ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT
        return ((rawFloat / EV_SHARE_STEP_PCT.toFloat()).roundToInt() * EV_SHARE_STEP_PCT).coerceIn(
            ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
            ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
        )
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

    fun formatNegativeSavingsDelta(
        netSavings: Double?,
        evChargingCost: Double?,
        benchmarkCost: Double
    ): String? {
        if (netSavings == null || !netSavings.isFinite() || netSavings >= 0.0) return null
        val dollarDelta = "-${formatCompactDollar(abs(netSavings))}"
        val relative = formatRelativeSavings(evChargingCost = evChargingCost, benchmarkCost = benchmarkCost)
        return if (relative.direction == SavingsDirection.OVERPAY) {
            "$dollarDelta · ${relative.label}"
        } else {
            dollarDelta
        }
    }

    private data class SoftBurstBadgeLabels(
        val positiveSubtitle: String,
        val negativeSubtitle: String,
        val neutralSubtitle: String,
        val positiveDescription: (String) -> String,
        val negativeDescription: (String) -> String,
        val neutralDescription: String
    )

    fun resolveSoftBurstBadge(
        anchor: GasComparisonHeroAnchor,
        evaluations: List<ComparisonBenchmarkEvaluation>,
        expandedBenchmarkId: String?
    ): SoftBurstBadgeDisplay {
        val expanded = expandedBenchmarkId?.let { id ->
            evaluations.firstOrNull { it.benchmark.id == id }
        }
        return if (expanded != null) {
            val badge = formatPowertrainBadge(expanded.benchmark.powertrain)
            buildSoftBurstBadge(
                targetKey = expanded.benchmark.id,
                savings = expanded.netFuelSavings,
                labels = SoftBurstBadgeLabels(
                    positiveSubtitle = "vs $badge",
                    negativeSubtitle = "vs $badge",
                    neutralSubtitle = "vs $badge",
                    positiveDescription = { value -> "Net fuel savings $value vs ${expanded.displayLabel}" },
                    negativeDescription = { value -> "Over gas cost by $value vs ${expanded.displayLabel}" },
                    neutralDescription = "No charging spend logged vs ${expanded.displayLabel}"
                )
            )
        } else {
            val maxSavings = if (evaluations.isNotEmpty()) {
                evaluations.mapNotNull { it.netFuelSavings?.takeIf(Double::isFinite) }.maxOrNull()
            } else {
                anchor.maxNetFuelSavings
            }
            buildSoftBurstBadge(
                targetKey = SOFT_BURST_MAX_KEY,
                savings = maxSavings,
                labels = SoftBurstBadgeLabels(
                    positiveSubtitle = SOFT_BURST_MAX_KEY,
                    negativeSubtitle = "over",
                    neutralSubtitle = "No charge",
                    positiveDescription = { value -> "Maximum net fuel savings $value" },
                    negativeDescription = { value -> "Over gas cost by $value" },
                    neutralDescription = "No charging spend logged for savings"
                )
            )
        }
    }

    private fun buildSoftBurstBadge(
        targetKey: String,
        savings: Double?,
        labels: SoftBurstBadgeLabels
    ): SoftBurstBadgeDisplay = when {
        savings == null || !savings.isFinite() -> SoftBurstBadgeDisplay(
            targetKey = targetKey,
            valueText = "—",
            subtitleText = labels.neutralSubtitle,
            tone = SoftBurstTone.NEUTRAL,
            contentDescription = labels.neutralDescription
        )
        savings >= 0.0 -> {
            val value = "+${formatCompactDollar(abs(savings))}"
            SoftBurstBadgeDisplay(
                targetKey = targetKey,
                valueText = value,
                subtitleText = labels.positiveSubtitle,
                tone = SoftBurstTone.SAVINGS,
                contentDescription = labels.positiveDescription(value)
            )
        }
        else -> {
            val value = "-${formatCompactDollar(abs(savings))}"
            SoftBurstBadgeDisplay(
                targetKey = targetKey,
                valueText = value,
                subtitleText = labels.negativeSubtitle,
                tone = SoftBurstTone.OVERPAY,
                contentDescription = labels.negativeDescription(value)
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
        benchmarkCost: Double
    ): RelativeSavingsDisplay {
        val validEvCost = evChargingCost?.takeIf { it.isFinite() && it >= 0.0 }
        val validBenchmarkCost = benchmarkCost.takeIf { it.isFinite() && it > 0.0 }
        if (validEvCost == null || validBenchmarkCost == null) {
            return RelativeSavingsDisplay(label = "—", direction = SavingsDirection.UNAVAILABLE)
        }
        val pct = (((validBenchmarkCost - validEvCost) / validBenchmarkCost) * 100.0).roundToInt()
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
        val elecPart = evaluation.phevBreakdown?.effectiveElectricMiPerKwh?.let {
            "${String.format(Locale.US, "%.1f", it)} mi/kWh"
        }
        val climate = winterClimateLabel?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(
            "Winter: $rated → $effective MPG (-$loss)",
            elecPart,
            climate
        ).joinToString(" · ")
    }

    fun resolveTrackCost(
        evaluation: ComparisonBenchmarkEvaluation,
        displayMode: GasComparisonDisplayMode
    ): Double = if (displayMode == GasComparisonDisplayMode.TOTAL_COST) {
        evaluation.gasEquivalentCost
    } else {
        evaluation.costPerMileDollars ?: 0.0
    }

    fun resolvePhevTrackCosts(
        evaluation: ComparisonBenchmarkEvaluation,
        displayMode: GasComparisonDisplayMode,
        anchorMiles: Int
    ): Pair<Double, Double>? {
        val phev = evaluation.phevBreakdown?.takeIf { evaluation.benchmark.powertrain == ComparisonPowertrain.PHEV }
        return when {
            phev == null -> null
            displayMode == GasComparisonDisplayMode.TOTAL_COST -> phev.electricCost to phev.gasCost
            anchorMiles > 0 -> (phev.electricCost / anchorMiles.toDouble()) to (phev.gasCost / anchorMiles.toDouble())
            else -> 0.0 to 0.0
        }
    }

    private fun formatCompactDollar(magnitude: Double): String = if (magnitude >= COMPACT_WHOLE_DOLLAR_THRESHOLD) {
        "$${magnitude.roundToInt()}"
    } else {
        formatCurrency(magnitude)
    }

    private fun resolveTrackScale(
        evCost: Double?,
        benchmarkCosts: List<Double>,
        rowCost: Double
    ): Pair<Double, Double?>? {
        val safeEv = evCost?.takeIf { it.isFinite() && it >= 0.0 }
        val maxBenchmark = benchmarkCosts
            .asSequence()
            .filter { it.isFinite() && it >= 0.0 }
            .maxOrNull() ?: 0.0
        val maxCost = maxOf(safeEv ?: 0.0, maxBenchmark, rowCost)
        return if (maxCost <= 0.0) null else maxCost to safeEv
    }

    fun computeProportionalTrackFractions(
        evCost: Double?,
        benchmarkCosts: List<Double>,
        benchmarkCost: Double
    ): Pair<Float?, Float> {
        val safeBenchmark = benchmarkCost.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val (maxCost, safeEv) = resolveTrackScale(evCost, benchmarkCosts, safeBenchmark)
            ?: return null to 0f
        val evMarker = safeEv?.let { (it / maxCost).toFloat().coerceIn(0f, 1f) }
        val benchmarkFraction = (safeBenchmark / maxCost).toFloat().coerceIn(0f, 1f)
        return evMarker to benchmarkFraction
    }

    fun computeDualTrackFractions(
        evCost: Double?,
        benchmarkCosts: List<Double>,
        phevElectricCost: Double,
        phevGasCost: Double
    ): DualTrackFractions {
        val safeElec = phevElectricCost.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val safeGas = phevGasCost.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val (maxCost, safeEv) = resolveTrackScale(evCost, benchmarkCosts, safeElec + safeGas)
            ?: return DualTrackFractions(evMarkerFraction = null, electricFraction = 0f, gasFraction = 0f)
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
