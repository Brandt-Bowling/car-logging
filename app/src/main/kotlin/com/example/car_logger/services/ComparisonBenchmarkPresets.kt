package com.example.car_logger.services

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.MultiBenchmarkComparisonCalculator
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ComparisonBenchmarkDao
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSelection
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import java.util.Locale

enum class ComparisonPresetPack(
    val label: String,
    val subtitle: String
) {
    THREE_TIER_MIX(
        label = "3-Tier Mix",
        subtitle = "Explorer · RAV4 Hybrid · RAV4 PHEV"
    ),
    SUV_AND_TRUCK(
        label = "SUV & Truck Pack",
        subtitle = "Tahoe · Silverado · F-150 · 4xe"
    ),
    COMMUTER(
        label = "Commuter Pack",
        subtitle = "Civic · Prius · Prius PHEV"
    )
}

/**
 * Bundled preset packs, quick archetype candidates, and normalized identity matching for
 * multi-vehicle **Comparison Benchmark** lineups. All vehicle specs match
 * `app/src/main/assets/epa_comparison_vehicles.json`.
 */
object ComparisonBenchmarkPresets {

    private val WHITESPACE_REGEX = Regex("\\s+")

    private val gasArchetypes = listOf(
        epaSelection("Ford Explorer 2.3L EcoBoost AWD", 23f, ComparisonPowertrain.GAS),
        epaSelection("Honda Odyssey 3.5L V6 FWD", 22f, ComparisonPowertrain.GAS),
        epaSelection("Chevrolet Equinox 1.5L Turbo FWD", 28f, ComparisonPowertrain.GAS),
        epaSelection("Honda Civic 1.5L Turbo Sedan", 36f, ComparisonPowertrain.GAS),
        epaSelection("Chevrolet Tahoe 5.3L V8 4WD", 16f, ComparisonPowertrain.GAS),
        epaSelection("Ford F-150 5.0L V8 4WD", 19f, ComparisonPowertrain.GAS)
    )

    private val hybridArchetypes = listOf(
        epaSelection("Toyota RAV4 Hybrid AWD", 40f, ComparisonPowertrain.HYBRID),
        epaSelection("Toyota Prius FWD", 57f, ComparisonPowertrain.HYBRID),
        epaSelection("Ford Escape HEV FWD", 39f, ComparisonPowertrain.HYBRID),
        epaSelection("Toyota Camry Hybrid LE FWD", 51f, ComparisonPowertrain.HYBRID),
        epaSelection("Honda CR-V Hybrid AWD", 37f, ComparisonPowertrain.HYBRID),
        epaSelection("Ford F-150 3.5L PowerBoost Hybrid 4WD", 23f, ComparisonPowertrain.HYBRID)
    )

    private val phevArchetypes = listOf(
        epaSelection("Toyota RAV4 Plug-in Hybrid", 38f, ComparisonPowertrain.PHEV, electricMiPerKwh = 2.7f),
        epaSelection("Toyota Prius Plug-in Hybrid PHEV FWD", 52f, ComparisonPowertrain.PHEV, electricMiPerKwh = 3.8f),
        epaSelection("Ford Escape Plug-in Hybrid PHEV FWD", 40f, ComparisonPowertrain.PHEV, electricMiPerKwh = 3.0f),
        epaSelection("Jeep Wrangler 4xe PHEV 4WD", 20f, ComparisonPowertrain.PHEV, electricMiPerKwh = 1.5f),
        epaSelection("Kia Sportage Plug-in Hybrid PHEV AWD", 35f, ComparisonPowertrain.PHEV, electricMiPerKwh = 2.5f),
        epaSelection("Hyundai Tucson Plug-in Hybrid PHEV AWD", 35f, ComparisonPowertrain.PHEV, electricMiPerKwh = 2.4f)
    )

    fun benchmarksForPack(carId: String, pack: ComparisonPresetPack): List<ComparisonBenchmark> = when (pack) {
        ComparisonPresetPack.THREE_TIER_MIX -> MultiBenchmarkComparisonCalculator.defaultLineupForCar(carId)
        ComparisonPresetPack.SUV_AND_TRUCK -> listOf(
            benchmarkFromSelection(carId, "preset_${carId}_suv_tahoe", 0, epaSelection("Chevrolet Tahoe 5.3L V8 4WD", 16f, ComparisonPowertrain.GAS)),
            benchmarkFromSelection(
                carId,
                "preset_${carId}_suv_silverado",
                1,
                epaSelection("Chevrolet Silverado 1500 5.3L V8 4WD", 17f, ComparisonPowertrain.GAS)
            ),
            benchmarkFromSelection(
                carId,
                "preset_${carId}_suv_f150_hev",
                2,
                epaSelection("Ford F-150 3.5L PowerBoost Hybrid 4WD", 23f, ComparisonPowertrain.HYBRID)
            ),
            benchmarkFromSelection(
                carId,
                "preset_${carId}_suv_wrangler_phev",
                3,
                epaSelection("Jeep Wrangler 4xe PHEV 4WD", 20f, ComparisonPowertrain.PHEV, electricMiPerKwh = 1.5f)
            )
        )
        ComparisonPresetPack.COMMUTER -> listOf(
            benchmarkFromSelection(carId, "preset_${carId}_com_civic", 0, epaSelection("Honda Civic 1.5L Turbo Sedan", 36f, ComparisonPowertrain.GAS)),
            benchmarkFromSelection(carId, "preset_${carId}_com_prius", 1, epaSelection("Toyota Prius FWD", 57f, ComparisonPowertrain.HYBRID)),
            benchmarkFromSelection(
                carId,
                "preset_${carId}_com_prius_phev",
                2,
                epaSelection("Toyota Prius Plug-in Hybrid PHEV FWD", 52f, ComparisonPowertrain.PHEV, electricMiPerKwh = 3.8f)
            )
        )
    }

    fun nextArchetypeSelection(
        powertrain: ComparisonPowertrain,
        existingBenchmarks: List<ComparisonBenchmark>
    ): ComparisonVehicleSelection? {
        val existingKeys = existingBenchmarks.mapTo(hashSetOf()) { identityKey(it.year, it.name, it.powertrain) }
        val candidates = when (powertrain) {
            ComparisonPowertrain.GAS -> gasArchetypes
            ComparisonPowertrain.HYBRID -> hybridArchetypes
            ComparisonPowertrain.PHEV -> phevArchetypes
        }
        return candidates.firstOrNull { candidate ->
            identityKey(candidate.year, candidate.name, candidate.powertrain) !in existingKeys
        }
    }

    fun matchesIdentity(
        benchmark: ComparisonBenchmark,
        selection: ComparisonVehicleSelection
    ): Boolean = identityKey(benchmark.year, benchmark.name, benchmark.powertrain) ==
        identityKey(selection.year, selection.name, selection.powertrain)

    fun identityKey(
        year: Int?,
        name: String,
        powertrain: ComparisonPowertrain
    ): String {
        val validYear = year?.takeIf { it > 0 }
        var normalized = name.trim().lowercase(Locale.US).replace(WHITESPACE_REGEX, " ")
        if (validYear != null) {
            val yearPrefix = "$validYear "
            if (normalized.startsWith(yearPrefix)) {
                normalized = normalized.removePrefix(yearPrefix).trimStart()
            }
        }
        return "${validYear ?: 0}|${powertrain.storageValue}|$normalized"
    }

    internal suspend fun loadMaterializedLineup(
        carId: String,
        carDao: CarDao,
        comparisonBenchmarkDao: ComparisonBenchmarkDao
    ): List<ComparisonBenchmark> {
        val existing = comparisonBenchmarkDao.getBenchmarksListForCar(carId).map { it.toModel() }
        return if (existing.isNotEmpty()) {
            existing.sortedBy { it.sortOrder }
        } else {
            val car = carDao.getCarById(carId)?.toModel()
            if (car != null) {
                MultiBenchmarkComparisonCalculator.resolveLineupForAnchor(car, emptyList()).first
            } else {
                MultiBenchmarkComparisonCalculator.defaultLineupForCar(carId)
            }
        }
    }

    internal fun benchmarkFromSelection(
        carId: String,
        id: String,
        sortOrder: Int,
        selection: ComparisonVehicleSelection,
        existingMatch: ComparisonBenchmark? = null
    ): ComparisonBenchmark {
        val sanitizedLoss = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(selection.winterLossPct)
        val resolvedElecEff = if (selection.powertrain == ComparisonPowertrain.PHEV) {
            selection.electricMiPerKwh?.takeIf { it.isFinite() && it > 0f }
                ?: existingMatch?.takeIf { it.powertrain == ComparisonPowertrain.PHEV }?.electricMiPerKwh
                ?: WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH
        } else {
            null
        }
        val resolvedEvShare = selection.evMileSharePct.coerceIn(
            ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
            ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
        )
        return ComparisonBenchmark(
            id = id,
            carId = carId,
            sortOrder = sortOrder,
            name = selection.name.trim(),
            year = selection.year?.takeIf { it > 0 },
            source = selection.source,
            powertrain = selection.powertrain,
            ratedMpg = selection.mpg,
            electricMiPerKwh = resolvedElecEff,
            evMileSharePct = resolvedEvShare,
            customWinterLossPct = sanitizedLoss
        )
    }

    private fun epaSelection(
        name: String,
        mpg: Float,
        powertrain: ComparisonPowertrain,
        electricMiPerKwh: Float? = null
    ) = ComparisonVehicleSelection(
        name = name,
        mpg = mpg,
        year = 2025,
        source = ComparisonVehicleSource.EPA_CATALOG,
        powertrain = powertrain,
        electricMiPerKwh = electricMiPerKwh
    )
}
