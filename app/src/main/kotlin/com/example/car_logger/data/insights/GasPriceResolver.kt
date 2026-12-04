package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class ResolvedGasPrice(
    val pricePerGallon: Double,
    val snapshot: GasPriceSnapshotEntity? = null,
    val isCustom: Boolean = false,
    val isFallback: Boolean = false,
    val isPreHistoryFallback: Boolean = false
)

internal data class GasPriceStaleStatus(
    val isStale: Boolean,
    val asOfDateIso: String? = null,
    val formattedAsOf: String? = null
)

internal data class GasPricePeriodMetadata(
    val effectiveGasPrice: Double,
    val areaLabel: String,
    val isStale: Boolean,
    val asOfDateIso: String?,
    val recentSnapshots: List<GasPriceSnapshotEntity>
)

internal object GasPriceResolver {

    private val asOfFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    fun resolvePriceForDate(
        date: LocalDate,
        snapshots: List<GasPriceSnapshotEntity>,
        fallbackGasPrice: Float,
        useCustomGasPrice: Boolean
    ): ResolvedGasPrice {
        val safeFallback = fallbackGasPrice.toDouble().coerceAtLeast(0.0)
        if (useCustomGasPrice) {
            return ResolvedGasPrice(
                pricePerGallon = safeFallback,
                isCustom = true
            )
        }

        val validSnapshots = validSnapshots(snapshots)
        if (validSnapshots.isEmpty()) {
            return ResolvedGasPrice(
                pricePerGallon = safeFallback,
                isFallback = true
            )
        }

        val targetEpochDay = date.toEpochDay()
        val coveringOrPrior = validSnapshots
            .filter { it.epochDay <= targetEpochDay }
            .maxWithOrNull(compareBy<GasPriceSnapshotEntity> { it.epochDay }.thenBy { it.fetchedAtMs })
        if (coveringOrPrior != null) {
            return ResolvedGasPrice(
                pricePerGallon = coveringOrPrior.pricePerGallon,
                snapshot = coveringOrPrior
            )
        }

        val earliest = validSnapshots
            .minWithOrNull(compareBy<GasPriceSnapshotEntity> { it.epochDay }.thenBy { it.fetchedAtMs })!!
        return ResolvedGasPrice(
            pricePerGallon = earliest.pricePerGallon,
            snapshot = earliest,
            isPreHistoryFallback = true
        )
    }

    fun resolveStaleStatus(
        snapshots: List<GasPriceSnapshotEntity>,
        today: LocalDate,
        useCustomGasPrice: Boolean
    ): GasPriceStaleStatus {
        if (useCustomGasPrice) {
            return GasPriceStaleStatus(isStale = false)
        }
        val latest = latestSnapshot(snapshots) ?: return GasPriceStaleStatus(isStale = false)
        val isStale = latest.epochDay < today.toEpochDay()
        return GasPriceStaleStatus(
            isStale = isStale,
            asOfDateIso = latest.dateIso,
            formattedAsOf = if (isStale) formatAsOfDate(latest.dateIso, latest.epochDay) else null
        )
    }

    fun buildPeriodMetadata(
        snapshots: List<GasPriceSnapshotEntity>,
        fallbackGasPrice: Float,
        useCustomGasPrice: Boolean,
        gasPriceStateCode: String?,
        today: LocalDate,
        effectivePriceOverride: Double? = null,
        isMultiDayAveraged: Boolean = false
    ): GasPricePeriodMetadata {
        val valid = validSnapshots(snapshots)
        val defaultResolved = resolvePriceForDate(
            date = today,
            snapshots = valid,
            fallbackGasPrice = fallbackGasPrice,
            useCustomGasPrice = useCustomGasPrice
        )
        val effectivePrice = effectivePriceOverride ?: defaultResolved.pricePerGallon
        val areaLabel = buildAreaLabel(
            validSnapshots = valid,
            useCustomGasPrice = useCustomGasPrice,
            gasPriceStateCode = gasPriceStateCode,
            isMultiDayAveraged = isMultiDayAveraged
        )
        val stale = resolveStaleStatus(valid, today, useCustomGasPrice)
        return GasPricePeriodMetadata(
            effectiveGasPrice = effectivePrice,
            areaLabel = areaLabel,
            isStale = stale.isStale,
            asOfDateIso = stale.asOfDateIso,
            recentSnapshots = recentChronologicalSnapshots(valid)
        )
    }

    fun buildAreaLabel(
        validSnapshots: List<GasPriceSnapshotEntity>,
        useCustomGasPrice: Boolean,
        gasPriceStateCode: String?,
        isMultiDayAveraged: Boolean
    ): String {
        if (useCustomGasPrice) return "Custom fixed"
        val latest = latestSnapshot(validSnapshots) ?: return "Default rate"
        val areaCode = gasPriceStateCode
            ?.trim()
            ?.uppercase(Locale.US)
            ?.takeIf { it.isNotEmpty() }
            ?: latest.stateCode.trim().uppercase(Locale.US).ifBlank { "Auto" }
        val suffix = if (isMultiDayAveraged) "Avg" else "Daily"
        return "$areaCode · $suffix"
    }

    fun recentChronologicalSnapshots(
        snapshots: List<GasPriceSnapshotEntity>,
        limit: Int = 7
    ): List<GasPriceSnapshotEntity> = validSnapshots(snapshots)
        .sortedWith(compareBy<GasPriceSnapshotEntity> { it.epochDay }.thenBy { it.fetchedAtMs })
        .takeLast(limit)

    fun formatAsOfDate(dateIso: String, epochDayFallback: Long? = null): String {
        val date = runCatching { LocalDate.parse(dateIso) }
            .getOrElse { epochDayFallback?.let(LocalDate::ofEpochDay) }
        return if (date != null) {
            "as of ${date.format(asOfFormatter)}"
        } else {
            "as of $dateIso"
        }
    }

    internal fun validSnapshots(snapshots: List<GasPriceSnapshotEntity>): List<GasPriceSnapshotEntity> =
        snapshots.filter { it.pricePerGallon.isFinite() && it.pricePerGallon > 0.0 }

    internal fun latestSnapshot(snapshots: List<GasPriceSnapshotEntity>): GasPriceSnapshotEntity? =
        validSnapshots(snapshots)
            .maxWithOrNull(compareBy<GasPriceSnapshotEntity> { it.epochDay }.thenBy { it.fetchedAtMs })
}
