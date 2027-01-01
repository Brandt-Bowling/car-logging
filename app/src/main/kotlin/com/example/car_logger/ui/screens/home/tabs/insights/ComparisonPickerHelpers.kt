package com.example.car_logger.ui.screens.home.tabs.insights

import com.example.car_logger.data.model.Car
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.data.vehicle.EpaCatalogVehicle
import kotlin.math.abs

sealed interface ElectricEfficiencyParseResult {
    data object Empty : ElectricEfficiencyParseResult
    data class Valid(val value: Float) : ElectricEfficiencyParseResult
    data class Invalid(val message: String) : ElectricEfficiencyParseResult
}

internal fun parseElectricMiPerKwhInput(raw: String): ElectricEfficiencyParseResult {
    val trimmed = raw.trim()
    val parsed = trimmed.toFloatOrNull()
    return when {
        trimmed.isEmpty() -> ElectricEfficiencyParseResult.Empty
        parsed == null || !parsed.isFinite() || parsed <= 0f ->
            ElectricEfficiencyParseResult.Invalid("Enter mi/kWh above 0")
        else -> ElectricEfficiencyParseResult.Valid(parsed)
    }
}

internal fun isCatalogVehicleSelectedForTarget(
    car: Car,
    pickerTarget: ComparisonPickerTarget?,
    vehicle: EpaCatalogVehicle
): Boolean = when (pickerTarget) {
    null -> isCatalogVehicleSelected(car, vehicle)
    is ComparisonPickerTarget.Add -> false
    is ComparisonPickerTarget.Replace -> {
        val current = pickerTarget.currentBenchmark
        current.source == ComparisonVehicleSource.EPA_CATALOG &&
            current.year == vehicle.year &&
            current.name.trim().equals(vehicle.displayName, ignoreCase = true) &&
            abs(current.ratedMpg - vehicle.combinedMpg) < 0.05f
    }
}
