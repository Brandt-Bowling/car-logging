package com.example.car_logger.services

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.MultiBenchmarkComparisonCalculator
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ComparisonBenchmarkDao
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSelection
import java.util.UUID

enum class BenchmarkMutationResult {
    UPDATED,
    DUPLICATE,
    MINIMUM_ONE_REQUIRED,
    NOT_FOUND,
    NO_CANDIDATE_AVAILABLE,
    INVALID_INPUT
}

data class PrimaryBenchmarkRequest(
    val carId: String,
    val name: String,
    val mpg: Float,
    val year: Int?,
    val rawSource: String?,
    val powertrain: ComparisonPowertrain,
    val winterLossPct: Float?,
    val electricMiPerKwh: Float? = null,
    val evMileSharePct: Int? = null
)

/**
 * Persists ordered per-vehicle comparison benchmark lineups and mirrors slot 0 back onto
 * legacy `cars.comparisonVehicle*` columns so Vehicle Details `SavedVsGasBento` stays aligned.
 */
class ComparisonBenchmarkService(
    private val carDao: CarDao,
    private val comparisonBenchmarkDao: ComparisonBenchmarkDao
) {
    suspend fun saveOrderedBenchmarks(
        carId: String,
        benchmarks: List<ComparisonBenchmark>,
        slotZeroSourceOverride: String? = null
    ) {
        val normalized = benchmarks.mapIndexed { index, benchmark ->
            benchmark.copy(
                carId = carId,
                sortOrder = index,
                name = benchmark.name.trim(),
                year = benchmark.year?.takeIf { it > 0 },
                ratedMpg = benchmark.ratedMpg.coerceAtLeast(WinterMpgDegradationCalculator.MIN_EFFECTIVE_MPG),
                electricMiPerKwh = benchmark.electricMiPerKwh?.takeIf { it.isFinite() && it > 0f },
                evMileSharePct = benchmark.evMileSharePct.coerceIn(
                    ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
                    ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
                ),
                customWinterLossPct = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(benchmark.customWinterLossPct)
            )
        }
        comparisonBenchmarkDao.replaceBenchmarksForCar(
            carId = carId,
            benchmarks = normalized.map(ComparisonBenchmarkEntity::fromModel)
        )
        val slotZero = normalized.firstOrNull()
        carDao.updateComparisonVehicle(
            carId = carId,
            name = slotZero?.name,
            mpg = slotZero?.ratedMpg,
            year = slotZero?.year,
            source = slotZero?.let { slotZeroSourceOverride ?: it.source.storageValue },
            powertrain = slotZero?.powertrain?.storageValue,
            winterLossPct = slotZero?.sanitizedCustomWinterLossPct
        )
    }

    suspend fun setPrimaryBenchmark(request: PrimaryBenchmarkRequest) {
        val trimmedName = request.name.trim().takeIf { it.isNotEmpty() } ?: return
        val validMpg = request.mpg.takeIf { it.isFinite() && it > 0f } ?: return
        val normalizedSource = ComparisonBenchmarkEntity.normalizeSource(request.rawSource)
        val sanitizedLoss = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(request.winterLossPct)
        val existing = comparisonBenchmarkDao.getBenchmarksListForCar(request.carId).map { it.toModel() }
        val existingSlotZero = existing.firstOrNull()
        val resolvedElecEff = request.electricMiPerKwh?.takeIf { it.isFinite() && it > 0f }
            ?: if (request.powertrain == ComparisonPowertrain.PHEV) existingSlotZero?.electricMiPerKwh else null
        val resolvedEvShare = (request.evMileSharePct ?: existingSlotZero?.evMileSharePct ?: ComparisonBenchmark.DEFAULT_EV_MILE_SHARE_PCT)
            .coerceIn(ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT, ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT)
        val updatedSlotZero = ComparisonBenchmark(
            id = existingSlotZero?.id ?: "bench_${request.carId}_${UUID.randomUUID()}",
            carId = request.carId,
            sortOrder = 0,
            name = trimmedName,
            year = request.year?.takeIf { it > 0 },
            source = normalizedSource,
            powertrain = request.powertrain,
            ratedMpg = validMpg,
            electricMiPerKwh = resolvedElecEff,
            evMileSharePct = resolvedEvShare,
            customWinterLossPct = sanitizedLoss
        )
        saveOrderedBenchmarks(
            carId = request.carId,
            benchmarks = listOf(updatedSlotZero) + existing.drop(1),
            slotZeroSourceOverride = request.rawSource?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    suspend fun addBenchmark(
        carId: String,
        selection: ComparisonVehicleSelection
    ): BenchmarkMutationResult {
        val trimmedName = selection.name.trim()
        val validMpg = selection.mpg.takeIf { it.isFinite() && it > 0f }
        return if (trimmedName.isEmpty() || validMpg == null) {
            BenchmarkMutationResult.INVALID_INPUT
        } else {
            val baseLineup = ComparisonBenchmarkPresets.loadMaterializedLineup(carId, carDao, comparisonBenchmarkDao)
            val normalizedSelection = selection.copy(name = trimmedName, mpg = validMpg)
            if (baseLineup.any { ComparisonBenchmarkPresets.matchesIdentity(it, normalizedSelection) }) {
                BenchmarkMutationResult.DUPLICATE
            } else {
                val added = ComparisonBenchmarkPresets.benchmarkFromSelection(
                    carId = carId,
                    id = "bench_${carId}_${UUID.randomUUID()}",
                    sortOrder = baseLineup.size,
                    selection = normalizedSelection
                )
                saveOrderedBenchmarks(carId = carId, benchmarks = baseLineup + added)
                BenchmarkMutationResult.UPDATED
            }
        }
    }

    suspend fun swapBenchmark(
        carId: String,
        targetBenchmarkId: String,
        selection: ComparisonVehicleSelection
    ): BenchmarkMutationResult {
        val trimmedName = selection.name.trim()
        val validMpg = selection.mpg.takeIf { it.isFinite() && it > 0f }
        return if (trimmedName.isEmpty() || validMpg == null) {
            BenchmarkMutationResult.INVALID_INPUT
        } else {
            val baseLineup = ComparisonBenchmarkPresets.loadMaterializedLineup(carId, carDao, comparisonBenchmarkDao)
            val targetIndex = baseLineup.indexOfFirst { it.id == targetBenchmarkId }
            if (targetIndex < 0) {
                BenchmarkMutationResult.NOT_FOUND
            } else {
                val existingTarget = baseLineup[targetIndex]
                val normalizedSelection = selection.copy(name = trimmedName, mpg = validMpg)
                val replacement = ComparisonBenchmarkPresets.benchmarkFromSelection(
                    carId = carId,
                    id = existingTarget.id,
                    sortOrder = targetIndex,
                    selection = normalizedSelection,
                    existingMatch = existingTarget
                )
                // Replace target slot in place and drop any other slot matching the new identity so no duplicates remain.
                val updatedLineup = buildList {
                    baseLineup.forEachIndexed { index, benchmark ->
                        when {
                            index == targetIndex -> add(replacement)
                            !ComparisonBenchmarkPresets.matchesIdentity(benchmark, normalizedSelection) -> add(benchmark)
                        }
                    }
                }
                saveOrderedBenchmarks(carId = carId, benchmarks = updatedLineup)
                BenchmarkMutationResult.UPDATED
            }
        }
    }

    suspend fun removeBenchmark(
        carId: String,
        targetBenchmarkId: String
    ): BenchmarkMutationResult {
        val baseLineup = ComparisonBenchmarkPresets.loadMaterializedLineup(carId, carDao, comparisonBenchmarkDao)
        return when {
            baseLineup.none { it.id == targetBenchmarkId } -> BenchmarkMutationResult.NOT_FOUND
            baseLineup.size <= 1 -> BenchmarkMutationResult.MINIMUM_ONE_REQUIRED
            else -> {
                saveOrderedBenchmarks(carId = carId, benchmarks = baseLineup.filterNot { it.id == targetBenchmarkId })
                BenchmarkMutationResult.UPDATED
            }
        }
    }

    suspend fun applyPresetPack(
        carId: String,
        pack: ComparisonPresetPack
    ) {
        saveOrderedBenchmarks(
            carId = carId,
            benchmarks = ComparisonBenchmarkPresets.benchmarksForPack(carId, pack)
        )
    }

    suspend fun addArchetype(
        carId: String,
        powertrain: ComparisonPowertrain
    ): BenchmarkMutationResult {
        val baseLineup = ComparisonBenchmarkPresets.loadMaterializedLineup(carId, carDao, comparisonBenchmarkDao)
        val candidate = ComparisonBenchmarkPresets.nextArchetypeSelection(powertrain, baseLineup)
            ?: return BenchmarkMutationResult.NO_CANDIDATE_AVAILABLE
        val added = ComparisonBenchmarkPresets.benchmarkFromSelection(
            carId = carId,
            id = "bench_${carId}_${UUID.randomUUID()}",
            sortOrder = baseLineup.size,
            selection = candidate
        )
        saveOrderedBenchmarks(carId = carId, benchmarks = baseLineup + added)
        return BenchmarkMutationResult.UPDATED
    }

    suspend fun resetToDefault(carId: String) {
        saveOrderedBenchmarks(
            carId = carId,
            benchmarks = MultiBenchmarkComparisonCalculator.defaultLineupForCar(carId)
        )
    }

    suspend fun updatePrimaryWinterSettings(
        carId: String,
        powertrain: ComparisonPowertrain,
        winterLossPct: Float?
    ) {
        val sanitizedLoss = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(winterLossPct)
        val existing = comparisonBenchmarkDao.getBenchmarksListForCar(carId).map { it.toModel() }
        val slotZero = existing.firstOrNull()
        if (slotZero != null) {
            comparisonBenchmarkDao.insertBenchmark(
                ComparisonBenchmarkEntity.fromModel(
                    slotZero.copy(powertrain = powertrain, customWinterLossPct = sanitizedLoss)
                )
            )
        }
        carDao.updateComparisonWinterSettings(
            carId = carId,
            powertrain = powertrain.storageValue,
            winterLossPct = sanitizedLoss
        )
    }

    suspend fun updateBenchmarkEvSharePct(
        carId: String,
        benchmarkId: String,
        evMileSharePct: Int
    ) {
        val clampedShare = evMileSharePct.coerceIn(
            ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
            ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
        )
        val baseLineup = ComparisonBenchmarkPresets.loadMaterializedLineup(carId, carDao, comparisonBenchmarkDao)
        if (baseLineup.none { it.id == benchmarkId }) return
        saveOrderedBenchmarks(
            carId = carId,
            benchmarks = baseLineup.map { if (it.id == benchmarkId) it.copy(evMileSharePct = clampedShare) else it }
        )
    }

    suspend fun clearBenchmarks(carId: String) {
        saveOrderedBenchmarks(carId = carId, benchmarks = emptyList())
    }
}
