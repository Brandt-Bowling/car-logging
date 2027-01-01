package com.example.car_logger.data.model

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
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

    companion object {
        const val DEFAULT_EV_MILE_SHARE_PCT = 65
        const val MIN_EV_MILE_SHARE_PCT = 0
        const val MAX_EV_MILE_SHARE_PCT = 100
    }
}
