package com.example.car_logger.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSource

@Entity(
    tableName = "comparison_benchmarks",
    foreignKeys = [
        ForeignKey(
            entity = CarEntity::class,
            parentColumns = ["id"],
            childColumns = ["carId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["carId", "sortOrder"])]
)
data class ComparisonBenchmarkEntity(
    @PrimaryKey val id: String,
    val carId: String,
    val sortOrder: Int,
    val name: String,
    val year: Int? = null,
    val source: String,
    val powertrain: String,
    val ratedMpg: Float,
    val electricMiPerKwh: Float? = null,
    @ColumnInfo(defaultValue = "65")
    val evMileSharePct: Int = ComparisonBenchmark.DEFAULT_EV_MILE_SHARE_PCT,
    val customWinterLossPct: Float? = null
) {
    fun toModel(): ComparisonBenchmark {
        val cleanedName = name.trim()
        val resolvedPowertrain = ComparisonPowertrain.fromStorageValue(powertrain)
            ?: ComparisonPowertrain.inferFromText(cleanedName)
        return ComparisonBenchmark(
            id = id,
            carId = carId,
            sortOrder = sortOrder,
            name = cleanedName,
            year = year?.takeIf { it > 0 },
            source = normalizeSource(source),
            powertrain = resolvedPowertrain,
            ratedMpg = ratedMpg.coerceAtLeast(WinterMpgDegradationCalculator.MIN_EFFECTIVE_MPG),
            electricMiPerKwh = electricMiPerKwh?.takeIf { it.isFinite() && it > 0f },
            evMileSharePct = evMileSharePct.coerceIn(
                ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
                ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
            ),
            customWinterLossPct = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(customWinterLossPct)
        )
    }

    companion object {
        fun normalizeSource(raw: String?): ComparisonVehicleSource {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            return when {
                trimmed == null -> ComparisonVehicleSource.CUSTOM
                trimmed.equals("EPA", ignoreCase = true) -> ComparisonVehicleSource.EPA_CATALOG
                else -> ComparisonVehicleSource.fromStorageValue(trimmed) ?: ComparisonVehicleSource.CUSTOM
            }
        }

        fun fromModel(benchmark: ComparisonBenchmark): ComparisonBenchmarkEntity = ComparisonBenchmarkEntity(
            id = benchmark.id,
            carId = benchmark.carId,
            sortOrder = benchmark.sortOrder,
            name = benchmark.name.trim(),
            year = benchmark.year?.takeIf { it > 0 },
            source = benchmark.source.storageValue,
            powertrain = benchmark.powertrain.storageValue,
            ratedMpg = benchmark.ratedMpg.coerceAtLeast(WinterMpgDegradationCalculator.MIN_EFFECTIVE_MPG),
            electricMiPerKwh = benchmark.electricMiPerKwh?.takeIf { it.isFinite() && it > 0f },
            evMileSharePct = benchmark.evMileSharePct.coerceIn(
                ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT,
                ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT
            ),
            customWinterLossPct = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(benchmark.customWinterLossPct)
        )
    }
}
