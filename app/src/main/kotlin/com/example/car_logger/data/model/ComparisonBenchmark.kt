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
