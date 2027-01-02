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
    private val comparisonBenchmarkDao: ComparisonBenchmarkDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() }
) {
    suspend fun saveOrderedBenchmarks(
        carId: String,
        benchmarks: List<ComparisonBenchmark>,
        slotZeroSourceOverride: String? = null
    ) {
        val normalized = benchmarks.mapIndexed { index, benchmark ->
            benchmark.normalized(carId = carId, sortOrder = index)
        }
        val slotZero = normalized.firstOrNull()
        runInTransaction {
            comparisonBenchmarkDao.replaceBenchmarksForCar(
                carId = carId,
                benchmarks = normalized.map(ComparisonBenchmarkEntity::fromModel)
            )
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
    }

    suspend fun setPrimaryBenchmark(request: PrimaryBenchmarkRequest) {
        val trimmedName = request.name.trim().takeIf { it.isNotEmpty() } ?: return
        val validMpg = request.mpg.takeIf { it.isFinite() && it > 0f } ?: return
        val normalizedSource = ComparisonBenchmarkEntity.normalizeSource(request.rawSource)
        val existing = comparisonBenchmarkDao.getBenchmarksListForCar(request.carId).map { it.toModel() }
        val existingSlotZero = existing.firstOrNull()
        val resolvedElecEff = if (request.powertrain == ComparisonPowertrain.PHEV) {
            request.electricMiPerKwh?.takeIf { it.isFinite() && it > 0f }
                ?: existingSlotZero?.takeIf { it.powertrain == ComparisonPowertrain.PHEV }?.electricMiPerKwh
                ?: WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH
        } else {
            null
        }
        val updatedSlotZero = ComparisonBenchmark(
            id = existingSlotZero?.id ?: "bench_${request.carId}_${UUID.randomUUID()}",
            carId = request.carId,
            sortOrder = 0,
            name = trimmedName,
            year = request.year,
            source = normalizedSource,
            powertrain = request.powertrain,
            ratedMpg = validMpg,
            electricMiPerKwh = resolvedElecEff,
            evMileSharePct = request.evMileSharePct
                ?: existingSlotZero?.evMileSharePct
                ?: ComparisonBenchmark.DEFAULT_EV_MILE_SHARE_PCT,
            customWinterLossPct = request.winterLossPct
        ).normalized(carId = request.carId, sortOrder = 0)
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
        val normalizedSelection = normalizeSelection(selection)
            ?: return BenchmarkMutationResult.INVALID_INPUT
        val baseLineup = loadMaterializedLineup(carDao, comparisonBenchmarkDao, carId)
        return if (baseLineup.any { ComparisonBenchmarkPresets.matchesIdentity(it, normalizedSelection) }) {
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

    suspend fun swapBenchmark(
        carId: String,
        targetBenchmarkId: String,
        selection: ComparisonVehicleSelection
    ): BenchmarkMutationResult {
        val normalizedSelection = normalizeSelection(selection)
            ?: return BenchmarkMutationResult.INVALID_INPUT
        val baseLineup = loadMaterializedLineup(carDao, comparisonBenchmarkDao, carId)
        val targetIndex = baseLineup.indexOfFirst { it.id == targetBenchmarkId }
        return if (targetIndex < 0) {
            BenchmarkMutationResult.NOT_FOUND
        } else {
            val existingTarget = baseLineup[targetIndex]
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

    suspend fun removeBenchmark(
        carId: String,
        targetBenchmarkId: String
    ): BenchmarkMutationResult {
        val baseLineup = loadMaterializedLineup(carDao, comparisonBenchmarkDao, carId)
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
        val baseLineup = loadMaterializedLineup(carDao, comparisonBenchmarkDao, carId)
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
            val updatedSlotZero = buildUpdatedSlotZero(slotZero, carId, slotZero.sortOrder, powertrain, sanitizedLoss)
            runInTransaction {
                comparisonBenchmarkDao.insertBenchmark(ComparisonBenchmarkEntity.fromModel(updatedSlotZero))
                carDao.updateComparisonWinterSettings(
                    carId = carId,
                    powertrain = powertrain.storageValue,
                    winterLossPct = sanitizedLoss
                )
            }
        } else {
            val materialized = loadMaterializedLineup(carDao, comparisonBenchmarkDao, carId)
            val baseSlotZero = materialized.firstOrNull() ?: return
            val updatedSlotZero = buildUpdatedSlotZero(baseSlotZero, carId, 0, powertrain, sanitizedLoss)
            saveOrderedBenchmarks(
                carId = carId,
                benchmarks = listOf(updatedSlotZero) + materialized.drop(1)
            )
        }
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
        val baseLineup = loadMaterializedLineup(carDao, comparisonBenchmarkDao, carId)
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

private fun normalizeSelection(selection: ComparisonVehicleSelection): ComparisonVehicleSelection? {
    val trimmedName = selection.name.trim().takeIf { it.isNotEmpty() }
    val validMpg = selection.mpg.takeIf { it.isFinite() && it > 0f }
    return if (trimmedName != null && validMpg != null) {
        selection.copy(name = trimmedName, mpg = validMpg)
    } else {
        null
    }
}

private fun buildUpdatedSlotZero(
    base: ComparisonBenchmark,
    carId: String,
    sortOrder: Int,
    powertrain: ComparisonPowertrain,
    sanitizedLoss: Float?
): ComparisonBenchmark {
    val resolvedElecEff = if (powertrain == ComparisonPowertrain.PHEV) {
        base.electricMiPerKwh ?: WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH
    } else {
        null
    }
    return base.copy(
        powertrain = powertrain,
        electricMiPerKwh = resolvedElecEff,
        customWinterLossPct = sanitizedLoss
    ).normalized(carId = carId, sortOrder = sortOrder)
}

private suspend fun loadMaterializedLineup(
    carDao: CarDao,
    comparisonBenchmarkDao: ComparisonBenchmarkDao,
    carId: String
): List<ComparisonBenchmark> {
    val existing = comparisonBenchmarkDao.getBenchmarksListForCar(carId).map { it.toModel() }
    if (existing.isNotEmpty()) {
        return existing.sortedBy { it.sortOrder }
    }
    val car = carDao.getCarById(carId)?.toModel()
    return if (car != null) {
        MultiBenchmarkComparisonCalculator.resolveLineupForAnchor(car, emptyList()).first
    } else {
        MultiBenchmarkComparisonCalculator.defaultLineupForCar(carId)
    }
}
