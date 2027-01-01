package com.example.car_logger.ui.screens.home.tabs.insights

import com.example.car_logger.data.model.Car
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.data.vehicle.EpaCatalogVehicle
import kotlin.math.abs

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
