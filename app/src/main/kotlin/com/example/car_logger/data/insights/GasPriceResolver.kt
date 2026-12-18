package com.example.car_logger.data.insights

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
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
    val recentSnapshots: List<GasPriceSnapshotEntity>,
    val allSnapshots: List<GasPriceSnapshotEntity> = emptyList(),
    val periodHistory: GasPricePeriodHistory = GasPricePeriodHistory()
)

@Immutable
internal data class GasPriceHistoryOffsetBounds(
    val minOffset: Int,
    val maxOffset: Int
) {
    val pageCount: Int
        get() = (maxOffset - minOffset + 1).coerceAtLeast(1)

    fun offsetForPage(page: Int): Int = (minOffset + page).coerceIn(minOffset, maxOffset)

    fun pageForOffset(offset: Int): Int = (offset - minOffset).coerceIn(0, pageCount - 1)

    fun canGoPrevious(offset: Int): Boolean = offset > minOffset

    fun canGoNext(offset: Int): Boolean = offset < maxOffset
}

internal object GasPriceResolver {

    private val asOfFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val slashDateFormatter = DateTimeFormatter.ofPattern("M/d", Locale.US)
    private val pointWeekFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val pointMonthFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val pointYearFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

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
        granularity: InsightsTimeGranularity = InsightsTimeGranularity.WEEKLY,
        effectivePriceOverride: Double? = null,
        matchedStateCodes: Set<String> = emptySet(),
        intervals: List<DateInterval> = emptyList(),
        windowLabel: String = "",
        zoneId: ZoneId = ZoneId.systemDefault()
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
            granularity = granularity,
            matchedStateCodes = matchedStateCodes
        )
        val stale = resolveStaleStatus(valid, today, useCustomGasPrice)
        val chronological = chronologicalValidSnapshots(valid)
        val recent = recentChronologicalSnapshots(valid)
        val periodHistory = buildPeriodHistory(
            snapshots = chronological,
            intervals = intervals,
            granularity = granularity,
            windowLabel = windowLabel,
            zoneId = zoneId
        )
        return GasPricePeriodMetadata(
            effectiveGasPrice = effectivePrice,
            areaLabel = areaLabel,
            isStale = stale.isStale,
            asOfDateIso = stale.asOfDateIso,
            recentSnapshots = recent,
            allSnapshots = chronological,
            periodHistory = periodHistory
        )
    }

    fun resolveHistoryOffsetBounds(
        snapshots: List<GasPriceSnapshotEntity>,
        granularity: InsightsTimeGranularity,
        initialPeriodOffset: Int,
        now: LocalDate
    ): GasPriceHistoryOffsetBounds {
        val earliestEpochDay = validSnapshots(snapshots).minOfOrNull { it.epochDay }
        val earliestSnapshotOffset = if (earliestEpochDay == null) {
            0
        } else {
            val earliestDate = LocalDate.ofEpochDay(earliestEpochDay)
            when (granularity) {
                InsightsTimeGranularity.WEEKLY -> {
                    val nowWeekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    val earliestWeekStart = earliestDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    ChronoUnit.WEEKS.between(nowWeekStart, earliestWeekStart).toInt().coerceAtMost(0)
                }
                InsightsTimeGranularity.MONTHLY -> {
                    ChronoUnit.MONTHS.between(YearMonth.from(now), YearMonth.from(earliestDate))
                        .toInt()
                        .coerceAtMost(0)
                }
                InsightsTimeGranularity.THREE_MONTHS -> {
                    val monthsBack = ChronoUnit.MONTHS.between(YearMonth.from(earliestDate), YearMonth.from(now))
                    if (monthsBack <= 0L) 0 else -(monthsBack / 3L).toInt()
                }
                InsightsTimeGranularity.YTD -> {
                    (earliestDate.year - now.year).coerceAtMost(0)
                }
            }
        }
        return GasPriceHistoryOffsetBounds(
            minOffset = minOf(initialPeriodOffset, earliestSnapshotOffset, 0),
            maxOffset = maxOf(initialPeriodOffset, 0)
        )
    }

    fun buildPeriodHistoryForOffset(
        snapshots: List<GasPriceSnapshotEntity>,
        granularity: InsightsTimeGranularity,
        periodOffset: Int,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): GasPricePeriodHistory {
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val intervals = InsightsDateIntervals.generateIntervals(
            granularity = granularity,
            periodOffset = periodOffset,
            nowMs = nowMs,
            zoneId = zoneId
        )
        val windowLabel = InsightsDateIntervals.formatObservationWindowText(
            granularity = granularity,
            periodOffset = periodOffset,
            now = today
        )
        return buildPeriodHistory(
            snapshots = snapshots,
            intervals = intervals,
            granularity = granularity,
            windowLabel = windowLabel,
            zoneId = zoneId
        )
    }

    fun buildPeriodHistory(
        snapshots: List<GasPriceSnapshotEntity>,
        intervals: List<DateInterval>,
        granularity: InsightsTimeGranularity,
        windowLabel: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): GasPricePeriodHistory {
        val chronological = chronologicalValidSnapshots(snapshots)

        if (intervals.isEmpty()) {
            return GasPricePeriodHistory(
                windowLabel = windowLabel,
                granularity = granularity
            )
        }

        val startDay = Instant.ofEpochMilli(intervals.first().startMs).atZone(zoneId).toLocalDate()
        val endDay = Instant.ofEpochMilli(intervals.last().endMs).atZone(zoneId).toLocalDate()
        val startEpochDay = startDay.toEpochDay()
        val endEpochDay = endDay.toEpochDay()

        val periodSnapshots = chronological.filter { it.epochDay in startEpochDay..endEpochDay }
        val points = periodSnapshots.map { snap ->
            val snapDate = runCatching { LocalDate.parse(snap.dateIso) }
                .getOrElse { LocalDate.ofEpochDay(snap.epochDay) }
            val pointFormatter = when (granularity) {
                InsightsTimeGranularity.WEEKLY -> pointWeekFormatter
                InsightsTimeGranularity.MONTHLY -> pointMonthFormatter
                InsightsTimeGranularity.THREE_MONTHS -> pointMonthFormatter
                InsightsTimeGranularity.YTD -> pointYearFormatter
            }
            GasPriceHistoryPoint(
                dateIso = snap.dateIso,
                epochDay = snap.epochDay,
                pricePerGallon = snap.pricePerGallon,
                stateCode = snap.stateCode,
                label = snapDate.format(pointFormatter)
            )
        }

        val buckets = intervals.map { interval ->
            val bStartDay = Instant.ofEpochMilli(interval.startMs).atZone(zoneId).toLocalDate()
            val bEndDay = Instant.ofEpochMilli(interval.endMs).atZone(zoneId).toLocalDate()
            val bStartEpoch = bStartDay.toEpochDay()
            val bEndEpoch = bEndDay.toEpochDay()
            val inBucket = periodSnapshots.filter { it.epochDay in bStartEpoch..bEndEpoch }
            val avg = inBucket.takeIf { it.isNotEmpty() }?.map { it.pricePerGallon }?.average()
            val shortLabel = when (granularity) {
                InsightsTimeGranularity.WEEKLY -> bStartDay.format(slashDateFormatter)
                InsightsTimeGranularity.MONTHLY -> bStartDay.format(slashDateFormatter)
                InsightsTimeGranularity.THREE_MONTHS -> interval.shortLabel
                InsightsTimeGranularity.YTD -> interval.shortLabel.take(1)
            }
            GasPriceHistoryBucket(
                label = interval.label,
                shortLabel = shortLabel,
                avgPricePerGallon = avg,
                snapshotCount = inBucket.size
            )
        }

        return GasPricePeriodHistory(
            windowLabel = windowLabel,
            granularity = granularity,
            startEpochDay = startEpochDay,
            endEpochDay = endEpochDay,
            points = points,
            buckets = buckets,
            minPrice = periodSnapshots.minOfOrNull { it.pricePerGallon },
            maxPrice = periodSnapshots.maxOfOrNull { it.pricePerGallon },
            avgPrice = periodSnapshots.takeIf { it.isNotEmpty() }?.map { it.pricePerGallon }?.average()
        )
    }

    fun buildAreaLabel(
        validSnapshots: List<GasPriceSnapshotEntity>,
        useCustomGasPrice: Boolean,
        gasPriceStateCode: String?,
        granularity: InsightsTimeGranularity = InsightsTimeGranularity.WEEKLY,
        matchedStateCodes: Set<String> = emptySet()
    ): String {
        if (useCustomGasPrice) return "Custom fixed"
        val period = periodLabel(granularity)
        val distinctMatchedStates = matchedStateCodes
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.isNotEmpty() }
            .distinct()
        if (distinctMatchedStates.size > 1) {
            return "Multi-state · $period"
        }
        val latest = latestSnapshot(validSnapshots)
        val areaCode = if (latest != null) {
            distinctMatchedStates.singleOrNull()
                ?: latest.stateCode.trim().uppercase(Locale.US)
                    .ifBlank { gasPriceStateCode?.trim()?.uppercase(Locale.US).orEmpty() }
                    .ifBlank { "Default" }
        } else {
            gasPriceStateCode?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: "Default"
        }
        return "$areaCode · $period"
    }

    fun periodLabel(granularity: InsightsTimeGranularity): String = when (granularity) {
        InsightsTimeGranularity.WEEKLY -> "Week"
        InsightsTimeGranularity.MONTHLY -> "Month"
        InsightsTimeGranularity.THREE_MONTHS -> "3M"
        InsightsTimeGranularity.YTD -> "YTD"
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

    internal fun chronologicalValidSnapshots(
        snapshots: List<GasPriceSnapshotEntity>
    ): List<GasPriceSnapshotEntity> = validSnapshots(snapshots)
        .sortedWith(compareBy<GasPriceSnapshotEntity> { it.epochDay }.thenBy { it.fetchedAtMs })
        .associateBy { it.epochDay }
        .values
        .sortedBy { it.epochDay }

    internal fun validSnapshots(snapshots: List<GasPriceSnapshotEntity>): List<GasPriceSnapshotEntity> =
        snapshots.filter { it.pricePerGallon.isFinite() && it.pricePerGallon > 0.0 }

    internal fun latestSnapshot(snapshots: List<GasPriceSnapshotEntity>): GasPriceSnapshotEntity? =
        validSnapshots(snapshots)
            .maxWithOrNull(compareBy<GasPriceSnapshotEntity> { it.epochDay }.thenBy { it.fetchedAtMs })
}
