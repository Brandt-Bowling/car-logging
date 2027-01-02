package com.example.car_logger.data.model

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.data.vehicle.ComparisonVehicleSource

@Immutable
data class ComparisonBenchmark(
    val id: String,
    val carId: String,
    val sortOrder: Int,
    val name: String,
    val year: Int? = null,
    val source: ComparisonVehicleSource,
    val powertrain: ComparisonPowertrain,
    val ratedMpg: Float,
    val electricMiPerKwh: Float? = null,
    val evMileSharePct: Int = DEFAULT_EV_MILE_SHARE_PCT,
    val customWinterLossPct: Float? = null
) {
    val displayName: String
        get() {
            val trimmedName = name.trim()
            val compYear = year ?: return trimmedName
            val alreadyPrefixed = trimmedName.startsWith("$compYear ") || trimmedName == compYear.toString()
            return if (compYear > 0 && !alreadyPrefixed) "$compYear $trimmedName" else trimmedName
        }

    val shortDisplayName: String
        get() = formatShortDisplayName(displayName)

    val sanitizedCustomWinterLossPct: Float?
        get() = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(customWinterLossPct)

    fun normalized(
        carId: String = this.carId,
        sortOrder: Int = this.sortOrder
    ): ComparisonBenchmark = copy(
        carId = carId,
        sortOrder = sortOrder,
        name = name.trim(),
        year = year?.takeIf { it > 0 },
        ratedMpg = sanitizeRatedMpg(ratedMpg),
        electricMiPerKwh = if (powertrain == ComparisonPowertrain.PHEV) {
            electricMiPerKwh?.takeIf { it.isFinite() && it > 0f }
        } else {
            null
        },
        evMileSharePct = evMileSharePct.coerceIn(MIN_EV_MILE_SHARE_PCT, MAX_EV_MILE_SHARE_PCT),
        customWinterLossPct = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(customWinterLossPct)
    )

    companion object {
        const val DEFAULT_EV_MILE_SHARE_PCT = 65
        const val MIN_EV_MILE_SHARE_PCT = 0
        const val MAX_EV_MILE_SHARE_PCT = 100

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val YEAR_ONLY_REGEX = Regex("^\\d{4}$")
        private val ENGINE_DISPLACEMENT_REGEX = Regex("""\s+\d+(?:\.\d+)?L\b.*$""", RegexOption.IGNORE_CASE)
        private val INLINE_DRIVETRAIN_REGEX = Regex("""\s+(?:AWD|FWD|RWD|4WD|2WD|4x4|4x2)\b""", RegexOption.IGNORE_CASE)
        private val TRAILING_SPEC_REGEX = Regex(
            """(?:\s+(?:PHEV|HEV|Sedan|Hatchback|Coupe|Wagon|Convertible|2Dr|4Dr|5Dr|xDrive\w*|sDrive\w*|4MATIC|Quattro|LE))+$""",
            RegexOption.IGNORE_CASE
        )
        private val REDUNDANT_HYBRID_AFTER_H_REGEX = Regex("""(\b\d{3}h)\s+Hybrid$""", RegexOption.IGNORE_CASE)

        /**
         * Formats a stored comparison vehicle label as a concise Year Make Model title matching the
         * Add Comparison sheet by stripping engine displacement specs (e.g., `2.3L EcoBoost`),
         * drivetrain tokens (`AWD`, `FWD`, `4WD`, `xDrive30i`), and redundant trim/body suffixes
         * while preserving the leading model year and custom names.
         */
        fun formatShortDisplayName(rawLabel: String): String {
            val normalized = rawLabel.trim().replace(WHITESPACE_REGEX, " ")
            if (normalized.isEmpty()) return ""
            var result = normalized
            val withoutEngine = result.replace(ENGINE_DISPLACEMENT_REGEX, "").trim()
            if (withoutEngine.isNotEmpty() && !YEAR_ONLY_REGEX.matches(withoutEngine)) {
                result = withoutEngine
            }
            val withoutDrivetrain = result
                .replace(INLINE_DRIVETRAIN_REGEX, "")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
            if (withoutDrivetrain.isNotEmpty() && !YEAR_ONLY_REGEX.matches(withoutDrivetrain)) {
                result = withoutDrivetrain
            }
            val withoutTrailingSpec = result.replace(TRAILING_SPEC_REGEX, "").trim()
            if (withoutTrailingSpec.isNotEmpty() && !YEAR_ONLY_REGEX.matches(withoutTrailingSpec)) {
                result = withoutTrailingSpec
            }
            return result.replace(REDUNDANT_HYBRID_AFTER_H_REGEX, "$1")
        }

        fun sanitizeRatedMpg(value: Float): Float = if (!value.isFinite() || value <= 0f) {
            WinterMpgDegradationCalculator.MIN_EFFECTIVE_MPG
        } else {
            value.coerceAtLeast(WinterMpgDegradationCalculator.MIN_EFFECTIVE_MPG)
        }

        fun resolveNameOrFallback(rawName: String?, ratedMpg: Float): String = rawName
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: formatBaselineMpgLabel(ratedMpg)
    }
}
