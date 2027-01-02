package com.example.car_logger.data.insights

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.data.model.ComparisonBenchmark
import java.time.LocalDate
import java.time.Month
import java.util.Locale
import kotlin.math.roundToInt

enum class ComparisonPowertrain(
    val storageValue: String,
    val displayLabel: String,
    val defaultPeakWinterLossPct: Float
) {
    GAS("GAS", "Gas", 12f),
    HYBRID("HYBRID", "Hybrid", 20f),
    PHEV("PHEV", "PHEV", 20f);

    companion object {
        private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9]+")
        private val LEXUS_HYBRID_SUFFIX_REGEX = Regex("^[0-9]{3}h$")
        val PHEV_PHRASES = listOf("plug-in", "plug in")
        val PHEV_TOKENS = setOf("phev", "4xe", "prime")
        val HYBRID_TOKENS = setOf(
            "hybrid",
            "hev",
            "prius",
            "powerboost",
            "insight",
            "niro",
            "ioniq",
            "venza",
            "clarity"
        )

        fun fromStorageValue(value: String?): ComparisonPowertrain? {
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return entries.firstOrNull { it.storageValue.equals(normalized, ignoreCase = true) }
        }

        fun matchesPhevText(normalizedText: String, tokens: Set<String>): Boolean = PHEV_PHRASES.any { normalizedText.contains(it) } || tokens.any { it in PHEV_TOKENS }

        fun matchesPhevLabel(text: String): Boolean {
            val lower = text.lowercase(Locale.US)
            val tokens = TOKEN_SPLIT_REGEX.split(lower).filter { it.isNotEmpty() }.toSet()
            return matchesPhevText(lower, tokens)
        }

        fun matchesHybridLabel(text: String): Boolean {
            val lower = text.lowercase(Locale.US)
            val tokens = TOKEN_SPLIT_REGEX.split(lower).filter { it.isNotEmpty() }.toSet()
            return lower.contains("hybrid") || "hev" in tokens || "phev" in tokens
        }

        fun inferFromText(vararg fields: String?): ComparisonPowertrain {
            val combined = fields
                .asSequence()
                .mapNotNull { it?.trim()?.lowercase(Locale.US)?.takeIf { s -> s.isNotEmpty() } }
                .joinToString(" ")
            if (combined.isEmpty()) return GAS

            val tokens = TOKEN_SPLIT_REGEX.split(combined).filter { it.isNotEmpty() }.toSet()
            if (combined.contains("mild hybrid") || "mhev" in tokens) {
                return GAS
            }
            if (matchesPhevText(combined, tokens)) {
                return PHEV
            }
            if (tokens.any { it in HYBRID_TOKENS || LEXUS_HYBRID_SUFFIX_REGEX.matches(it) }) {
                return HYBRID
            }
            return GAS
        }

        fun inferFromFuelEconomy(
            atvType: String?,
            make: String?,
            model: String?,
            transmission: String?
        ): ComparisonPowertrain {
            val normalizedAtv = atvType?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
            if (normalizedAtv != null) {
                if (normalizedAtv.contains("mild")) return GAS
                if (matchesPhevLabel(normalizedAtv)) {
                    return PHEV
                }
                if (normalizedAtv.contains("hybrid")) return HYBRID
            }
            return inferFromText(make, model, transmission)
        }
    }
}

enum class WinterClimateTier(
    val weight: Float,
    val label: String
) {
    SEVERE(1.00f, "Cold winter"),
    MODERATE(0.65f, "Moderate winter"),
    MILD(0.30f, "Mild winter"),
    TROPICAL(0.00f, "No winter")
}

@Immutable
data class WinterDegradationConfig(
    val powertrain: ComparisonPowertrain,
    val stateCode: String?,
    val customPeakLossPct: Float? = null,
    val enabled: Boolean = true
)

sealed interface CustomWinterLossParseResult {
    data object Empty : CustomWinterLossParseResult
    data class Valid(val value: Float) : CustomWinterLossParseResult
    data class Invalid(val message: String) : CustomWinterLossParseResult
}

sealed interface ElectricEfficiencyParseResult {
    data object Empty : ElectricEfficiencyParseResult
    data class Valid(val value: Float) : ElectricEfficiencyParseResult
    data class Invalid(val message: String) : ElectricEfficiencyParseResult
}

sealed interface EvMileShareParseResult {
    data object Empty : EvMileShareParseResult
    data class Valid(val value: Int) : EvMileShareParseResult
    data class Invalid(val message: String) : EvMileShareParseResult
}

object WinterMpgDegradationCalculator {

    const val MIN_CUSTOM_LOSS_PCT = 0f
    const val MAX_CUSTOM_LOSS_PCT = 60f
    const val MIN_EFFECTIVE_MPG = 1f
    const val MIN_EFFECTIVE_MI_PER_KWH = 0.5f
    const val ACTIVE_LOSS_DISPLAY_THRESHOLD_PCT = 0.5f
    const val DEFAULT_PHEV_ELECTRIC_PEAK_WINTER_LOSS_PCT = 15f
    const val DEFAULT_PHEV_ELECTRIC_MI_PER_KWH = 2.7f

    private val SEVERE_STATES = setOf(
        "AK", "CO", "CT", "IA", "ID", "IL", "IN", "MA", "ME", "MI", "MN", "MT",
        "ND", "NE", "NH", "NY", "OH", "PA", "RI", "SD", "UT", "VT", "WI", "WY"
    )
    private val MODERATE_STATES = setOf(
        "AR", "DC", "DE", "KS", "KY", "MD", "MO", "NJ", "NM", "NV", "OK", "OR",
        "TN", "VA", "WA", "WV"
    )
    private val MILD_STATES = setOf(
        "AL", "AZ", "CA", "GA", "LA", "MS", "NC", "SC", "TX"
    )
    private val TROPICAL_STATES = setOf("FL", "HI")

    fun climateTierForState(stateCode: String?): WinterClimateTier {
        val normalized = stateCode?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }
            ?: return WinterClimateTier.SEVERE
        return when (normalized) {
            in TROPICAL_STATES -> WinterClimateTier.TROPICAL
            in MILD_STATES -> WinterClimateTier.MILD
            in MODERATE_STATES -> WinterClimateTier.MODERATE
            in SEVERE_STATES -> WinterClimateTier.SEVERE
            else -> WinterClimateTier.SEVERE
        }
    }

    fun formatClimateSummary(stateCode: String?): String {
        val state = UsStateCatalog.findByCode(stateCode) ?: return "Standard winter"
        return "${state.code} · ${climateTierForState(state.code).label}"
    }

    fun seasonalFactor(date: LocalDate): Double = seasonalFactor(date.month)

    fun seasonalFactor(month: Month): Double = when (month) {
        Month.JANUARY -> 1.00
        Month.FEBRUARY -> 0.90
        Month.MARCH -> 0.40
        Month.NOVEMBER -> 0.40
        Month.DECEMBER -> 0.85
        else -> 0.00
    }

    fun resolvePeakLossPct(config: WinterDegradationConfig): Float {
        val customPeakLossPct = config.customPeakLossPct
        if (customPeakLossPct != null && customPeakLossPct.isFinite()) {
            return customPeakLossPct.coerceIn(MIN_CUSTOM_LOSS_PCT, MAX_CUSTOM_LOSS_PCT)
        }
        val tierWeight = climateTierForState(config.stateCode).weight
        return (config.powertrain.defaultPeakWinterLossPct * tierWeight)
            .coerceIn(MIN_CUSTOM_LOSS_PCT, MAX_CUSTOM_LOSS_PCT)
    }

    fun resolveElectricPeakLossPct(stateCode: String?): Float {
        val tierWeight = climateTierForState(stateCode).weight
        return (DEFAULT_PHEV_ELECTRIC_PEAK_WINTER_LOSS_PCT * tierWeight)
            .coerceIn(MIN_CUSTOM_LOSS_PCT, MAX_CUSTOM_LOSS_PCT)
    }

    fun lossFractionForDate(
        date: LocalDate,
        config: WinterDegradationConfig
    ): Double {
        if (!config.enabled) return 0.0
        val peakFraction = resolvePeakLossPct(config) / 100.0
        return (peakFraction * seasonalFactor(date)).coerceIn(0.0, 0.75)
    }

    fun electricLossFractionForDate(
        date: LocalDate,
        stateCode: String?,
        enabled: Boolean = true
    ): Double {
        if (!enabled) return 0.0
        val peakFraction = resolveElectricPeakLossPct(stateCode) / 100.0
        return (peakFraction * seasonalFactor(date)).coerceIn(0.0, 0.75)
    }

    fun effectiveMpgForDate(
        ratedMpg: Float,
        date: LocalDate,
        config: WinterDegradationConfig
    ): Double {
        val safeRated = ratedMpg.toDouble().coerceAtLeast(MIN_EFFECTIVE_MPG.toDouble())
        val loss = lossFractionForDate(date = date, config = config)
        return (safeRated * (1.0 - loss)).coerceAtLeast(MIN_EFFECTIVE_MPG.toDouble())
    }

    fun effectiveElectricMiPerKwhForDate(
        ratedMiPerKwh: Float,
        date: LocalDate,
        stateCode: String?,
        enabled: Boolean = true
    ): Double {
        val safeRated = ratedMiPerKwh.toDouble().coerceAtLeast(MIN_EFFECTIVE_MI_PER_KWH.toDouble())
        val loss = electricLossFractionForDate(date = date, stateCode = stateCode, enabled = enabled)
        return (safeRated * (1.0 - loss)).coerceAtLeast(MIN_EFFECTIVE_MI_PER_KWH.toDouble())
    }

    fun effectiveMpgForDateRange(
        ratedMpg: Float,
        startDate: LocalDate,
        endDate: LocalDate,
        config: WinterDegradationConfig
    ): Double = if (!config.enabled) {
        ratedMpg.toDouble().coerceAtLeast(MIN_EFFECTIVE_MPG.toDouble())
    } else {
        harmonicMeanOverDateRange(
            ratedValue = ratedMpg,
            minFloor = MIN_EFFECTIVE_MPG,
            startDate = startDate,
            endDate = endDate
        ) { day ->
            effectiveMpgForDate(ratedMpg = ratedMpg, date = day, config = config)
        }
    }

    fun effectiveElectricMiPerKwhForDateRange(
        ratedMiPerKwh: Float,
        startDate: LocalDate,
        endDate: LocalDate,
        stateCode: String?,
        enabled: Boolean = true
    ): Double = if (!enabled) {
        ratedMiPerKwh.toDouble().coerceAtLeast(MIN_EFFECTIVE_MI_PER_KWH.toDouble())
    } else {
        harmonicMeanOverDateRange(
            ratedValue = ratedMiPerKwh,
            minFloor = MIN_EFFECTIVE_MI_PER_KWH,
            startDate = startDate,
            endDate = endDate
        ) { day ->
            effectiveElectricMiPerKwhForDate(
                ratedMiPerKwh = ratedMiPerKwh,
                date = day,
                stateCode = stateCode,
                enabled = true
            )
        }
    }

    private fun harmonicMeanOverDateRange(
        ratedValue: Float,
        minFloor: Float,
        startDate: LocalDate,
        endDate: LocalDate,
        dailyValue: (LocalDate) -> Double
    ): Double {
        val safeRated = ratedValue.toDouble().coerceAtLeast(minFloor.toDouble())
        return if (endDate.isBefore(startDate)) {
            safeRated
        } else {
            var day = startDate
            var inverseSum = 0.0
            var dayCount = 0
            while (!day.isAfter(endDate)) {
                inverseSum += 1.0 / dailyValue(day)
                dayCount++
                day = day.plusDays(1)
            }
            if (dayCount <= 0 || inverseSum <= 0.0) {
                safeRated
            } else {
                (dayCount.toDouble() / inverseSum).coerceAtLeast(minFloor.toDouble())
            }
        }
    }

    fun resolveWinterLossPct(enabled: Boolean, ratedMpg: Float, effectiveMpg: Float): Float {
        if (!enabled || ratedMpg <= 0f) return 0f
        val rawLossPct = (((ratedMpg - effectiveMpg) / ratedMpg) * 100f).coerceIn(0f, 99f)
        return if (rawLossPct < 0.05f) 0f else rawLossPct
    }

    fun sanitizeCustomWinterLossPct(value: Float?): Float? = value?.takeIf { it.isFinite() }?.coerceIn(MIN_CUSTOM_LOSS_PCT, MAX_CUSTOM_LOSS_PCT)

    fun parseCustomWinterLossInput(raw: String): CustomWinterLossParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return CustomWinterLossParseResult.Empty
        val parsed = trimmed.toFloatOrNull()
        if (
            parsed == null ||
            !parsed.isFinite() ||
            parsed < MIN_CUSTOM_LOSS_PCT ||
            parsed > MAX_CUSTOM_LOSS_PCT
        ) {
            return CustomWinterLossParseResult.Invalid("Enter 0 to 60%")
        }
        return CustomWinterLossParseResult.Valid(parsed)
    }

    fun parseElectricMiPerKwhInput(raw: String): ElectricEfficiencyParseResult {
        val trimmed = raw.trim()
        val parsed = trimmed.toFloatOrNull()
        return when {
            trimmed.isEmpty() -> ElectricEfficiencyParseResult.Empty
            parsed == null || !parsed.isFinite() || parsed <= 0f ->
                ElectricEfficiencyParseResult.Invalid("Enter mi/kWh above 0")
            else -> ElectricEfficiencyParseResult.Valid(parsed)
        }
    }

    fun parseEvMileSharePctInput(raw: String): EvMileShareParseResult {
        val trimmed = raw.trim()
        val parsed = trimmed.toIntOrNull()
        return when {
            trimmed.isEmpty() -> EvMileShareParseResult.Empty
            parsed == null ||
                parsed !in ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT..ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT ->
                EvMileShareParseResult.Invalid(
                    "Enter ${ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT} to ${ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT}%"
                )
            else -> EvMileShareParseResult.Valid(parsed)
        }
    }

    fun formatEditableLossPct(value: Float): String {
        val roundedTenths = (value * 10f).roundToInt() / 10f
        return if (roundedTenths == roundedTenths.toInt().toFloat()) {
            roundedTenths.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", roundedTenths)
        }
    }

    fun formatSettingsSubtitle(enabled: Boolean, stateCode: String?): String {
        if (!enabled) {
            return "Off · Comparison cars use flat EPA rated MPG year-round"
        }
        val climateSummary = formatClimateSummary(stateCode)
        val tier = climateTierForState(stateCode)
        if (tier == WinterClimateTier.TROPICAL) {
            return "On (Nov–Mar) · $climateSummary · 0% auto (custom per car)"
        }
        val hybridPeak = resolvePeakLossPct(
            WinterDegradationConfig(ComparisonPowertrain.HYBRID, stateCode)
        )
        val gasPeak = resolvePeakLossPct(
            WinterDegradationConfig(ComparisonPowertrain.GAS, stateCode)
        )
        return "On (Nov–Mar) · $climateSummary · Hybrid -${formatEditableLossPct(hybridPeak)}% / Gas -${formatEditableLossPct(gasPeak)}% peak"
    }
}
