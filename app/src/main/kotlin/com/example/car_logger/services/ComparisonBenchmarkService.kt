package com.example.car_logger.services

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.MultiBenchmarkComparisonCalculator
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ComparisonBenchmarkDao
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.model.ComparisonBenchmark
import java.util.UUID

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
        mirrorSlotZeroToCar(
            carId = carId,
            slotZero = normalized.firstOrNull(),
            sourceOverride = slotZeroSourceOverride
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
        val updatedLineup = listOf(updatedSlotZero) + existing.drop(1)
        saveOrderedBenchmarks(
            carId = request.carId,
            benchmarks = updatedLineup,
            slotZeroSourceOverride = request.rawSource?.trim()?.takeIf { it.isNotEmpty() }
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
            val updatedSlotZero = slotZero.copy(
                powertrain = powertrain,
                customWinterLossPct = sanitizedLoss
            )
            comparisonBenchmarkDao.insertBenchmark(ComparisonBenchmarkEntity.fromModel(updatedSlotZero))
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
        val existing = comparisonBenchmarkDao.getBenchmarksListForCar(carId).map { it.toModel() }
        val baseLineup = if (existing.isNotEmpty()) {
            existing
        } else {
            val car = carDao.getCarById(carId)?.toModel()
            if (car != null) {
                MultiBenchmarkComparisonCalculator.resolveLineupForAnchor(car, emptyList()).first
            } else {
                MultiBenchmarkComparisonCalculator.defaultLineupForCar(carId)
            }
        }
        if (baseLineup.none { it.id == benchmarkId }) return
        val updatedLineup = baseLineup.map { benchmark ->
            if (benchmark.id == benchmarkId) {
                benchmark.copy(evMileSharePct = clampedShare)
            } else {
                benchmark
            }
        }
        saveOrderedBenchmarks(carId = carId, benchmarks = updatedLineup)
    }

    suspend fun clearBenchmarks(carId: String) {
        comparisonBenchmarkDao.deleteBenchmarksForCar(carId)
        mirrorSlotZeroToCar(carId = carId, slotZero = null, sourceOverride = null)
    }

    private suspend fun mirrorSlotZeroToCar(
        carId: String,
        slotZero: ComparisonBenchmark?,
        sourceOverride: String?
    ) {
        if (slotZero == null) {
            carDao.updateComparisonVehicle(
                carId = carId,
                name = null,
                mpg = null,
                year = null,
                source = null,
                powertrain = null,
                winterLossPct = null
            )
        } else {
            carDao.updateComparisonVehicle(
                carId = carId,
                name = slotZero.name,
                mpg = slotZero.ratedMpg,
                year = slotZero.year,
                source = sourceOverride ?: slotZero.source.storageValue,
                powertrain = slotZero.powertrain.storageValue,
                winterLossPct = slotZero.sanitizedCustomWinterLossPct
            )
        }
    }
}
