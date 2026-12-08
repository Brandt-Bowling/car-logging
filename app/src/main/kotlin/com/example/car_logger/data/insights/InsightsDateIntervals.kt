package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.OdometerLogEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

internal data class DateInterval(
    val label: String,
    val shortLabel: String,
    val startMs: Long,
    val endMs: Long
)

internal object InsightsDateIntervals {

    private val shortMonthFormatter = DateTimeFormatter.ofPattern("MMM", Locale.US)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val fullMonthFormatter = DateTimeFormatter.ofPattern("MMMM", Locale.US)
    private val fullMonthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private const val NIGHTLY_SNAPSHOT_HOUR_CUTOFF = 22 // 10:00 PM
    private const val MORNING_RECOVERY_HOUR_CUTOFF = 12 // 12:00 PM (Noon)

    private fun resolveThreeMonthBounds(periodOffset: Int, now: LocalDate): Pair<YearMonth, YearMonth> {
        val endYm = YearMonth.from(now).plusMonths(periodOffset.toLong() * 3L)
        val startYm = endYm.minusMonths(2)
        return startYm to endYm
    }

    fun formatObservationWindowText(
        granularity: InsightsTimeGranularity,
        periodOffset: Int,
        now: LocalDate
    ): String = when (granularity) {
        InsightsTimeGranularity.WEEKLY -> {
            val targetWeekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusWeeks(periodOffset.toLong())
            val targetWeekEnd = targetWeekStart.plusDays(6)
            when {
                targetWeekStart.year == now.year && targetWeekEnd.year == now.year -> {
                    "${targetWeekStart.format(shortDateFormatter)} – ${targetWeekEnd.format(shortDateFormatter)}"
                }
                targetWeekStart.year == targetWeekEnd.year -> {
                    "${targetWeekStart.format(shortDateFormatter)} – ${targetWeekEnd.format(shortDateFormatter)}, ${targetWeekStart.year}"
                }
                else -> {
                    "${targetWeekStart.format(shortDateFormatter)}, ${targetWeekStart.year} – ${targetWeekEnd.format(shortDateFormatter)}, ${targetWeekEnd.year}"
                }
            }
        }
        InsightsTimeGranularity.MONTHLY -> {
            val targetYm = YearMonth.from(now).plusMonths(periodOffset.toLong())
            if (targetYm.year == now.year) {
                targetYm.format(fullMonthFormatter)
            } else {
                targetYm.format(fullMonthYearFormatter)
            }
        }
        InsightsTimeGranularity.THREE_MONTHS -> {
            val (startYm, endYm) = resolveThreeMonthBounds(periodOffset, now)
            when {
                startYm.year == now.year && endYm.year == now.year -> {
                    "${startYm.format(shortMonthFormatter)} – ${endYm.format(shortMonthFormatter)}"
                }
                startYm.year == endYm.year -> {
                    "${startYm.format(shortMonthFormatter)} – ${endYm.format(shortMonthFormatter)} ${endYm.year}"
                }
                else -> {
                    "${startYm.format(shortMonthFormatter)} ${startYm.year} – ${endYm.format(shortMonthFormatter)} ${endYm.year}"
                }
            }
        }
        InsightsTimeGranularity.YTD -> {
            val targetYear = now.year + periodOffset
            "$targetYear"
        }
    }

    fun formatCompactObservationWindowLabel(
        granularity: InsightsTimeGranularity,
        periodOffset: Int,
        now: LocalDate
    ): ObservationWindowDisplayLabel = when (granularity) {
        InsightsTimeGranularity.WEEKLY -> {
            val targetWeekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusWeeks(periodOffset.toLong())
            val targetWeekEnd = targetWeekStart.plusDays(6)
            val primaryRange = if (
                targetWeekStart.month == targetWeekEnd.month &&
                targetWeekStart.year == targetWeekEnd.year
            ) {
                "${targetWeekStart.format(shortDateFormatter)} – ${targetWeekEnd.dayOfMonth}"
            } else {
                "${targetWeekStart.format(shortDateFormatter)} – ${targetWeekEnd.format(shortDateFormatter)}"
            }
            val yearSublabel = when {
                targetWeekStart.year == now.year && targetWeekEnd.year == now.year -> null
                targetWeekStart.year == targetWeekEnd.year -> "${targetWeekStart.year}"
                else -> "${targetWeekStart.year} – ${targetWeekEnd.year}"
            }
            ObservationWindowDisplayLabel(
                primaryRange = primaryRange,
                yearSublabel = yearSublabel
            )
        }
        InsightsTimeGranularity.MONTHLY -> {
            val targetYm = YearMonth.from(now).plusMonths(periodOffset.toLong())
            ObservationWindowDisplayLabel(
                primaryRange = targetYm.format(fullMonthFormatter),
                yearSublabel = if (targetYm.year == now.year) null else "${targetYm.year}"
            )
        }
        InsightsTimeGranularity.THREE_MONTHS -> {
            val (startYm, endYm) = resolveThreeMonthBounds(periodOffset, now)
            val primaryRange = "${startYm.format(shortMonthFormatter)} – ${endYm.format(shortMonthFormatter)}"
            val yearSublabel = when {
                startYm.year == now.year && endYm.year == now.year -> null
                startYm.year == endYm.year -> "${startYm.year}"
                else -> "${startYm.year} – ${endYm.year}"
            }
            ObservationWindowDisplayLabel(
                primaryRange = primaryRange,
                yearSublabel = yearSublabel
            )
        }
        InsightsTimeGranularity.YTD -> {
            val targetYear = now.year + periodOffset
            ObservationWindowDisplayLabel(
                primaryRange = "$targetYear",
                yearSublabel = null
            )
        }
    }

    fun resolvePeriodBounds(
        granularity: InsightsTimeGranularity,
        periodOffset: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        return when (granularity) {
            InsightsTimeGranularity.WEEKLY -> {
                val targetWeekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .plusWeeks(periodOffset.toLong())
                val targetWeekEnd = targetWeekStart.plusDays(6)
                Pair(
                    targetWeekStart.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    targetWeekEnd.atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()
                )
            }
            InsightsTimeGranularity.MONTHLY -> {
                val targetYm = YearMonth.from(now).plusMonths(periodOffset.toLong())
                Pair(
                    targetYm.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    targetYm.atEndOfMonth().atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()
                )
            }
            InsightsTimeGranularity.THREE_MONTHS -> {
                val (startYm, endYm) = resolveThreeMonthBounds(periodOffset, now)
                Pair(
                    startYm.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endYm.atEndOfMonth().atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()
                )
            }
            InsightsTimeGranularity.YTD -> {
                val targetYear = now.year + periodOffset
                Pair(
                    LocalDate.of(targetYear, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    LocalDate.of(targetYear, 12, 31).atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()
                )
            }
        }
    }

    fun generateIntervals(
        granularity: InsightsTimeGranularity,
        periodOffset: Int,
        nowMs: Long,
        zoneId: ZoneId
    ): List<DateInterval> {
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()

        return when (granularity) {
            InsightsTimeGranularity.WEEKLY -> {
                val targetWeekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .plusWeeks(periodOffset.toLong())
                val intervals = mutableListOf<DateInterval>()

                for (i in 0 until 7) {
                    val day = targetWeekStart.plusDays(i.toLong())
                    val startMs = day.atStartOfDay(zoneId).toInstant().toEpochMilli()
                    val endMs = day.atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()

                    intervals.add(
                        DateInterval(
                            label = day.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)),
                            shortLabel = day.format(DateTimeFormatter.ofPattern("EEE", Locale.US)),
                            startMs = startMs,
                            endMs = endMs
                        )
                    )
                }
                intervals
            }
            InsightsTimeGranularity.MONTHLY -> {
                val targetYm = YearMonth.from(now).plusMonths(periodOffset.toLong())
                val intervals = mutableListOf<DateInterval>()
                val daysInMonth = targetYm.lengthOfMonth()
                val monthName = targetYm.format(shortMonthFormatter)

                var dayStart = 1
                while (dayStart <= daysInMonth) {
                    val dayEnd = minOf(dayStart + 6, daysInMonth)
                    val wStart = targetYm.atDay(dayStart)
                    val wEnd = targetYm.atDay(dayEnd)
                    val startMs = wStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
                    val endMs = wEnd.atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()

                    intervals.add(
                        DateInterval(
                            label = "${wStart.format(shortDateFormatter)} – ${wEnd.format(shortDateFormatter)}",
                            shortLabel = "$monthName $dayStart",
                            startMs = startMs,
                            endMs = endMs
                        )
                    )
                    dayStart = dayEnd + 1
                }
                intervals
            }
            InsightsTimeGranularity.THREE_MONTHS -> {
                val (startYm, endYm) = resolveThreeMonthBounds(periodOffset, now)
                val windowStart = startYm.atDay(1)
                val windowEnd = endYm.atEndOfMonth()
                val intervals = mutableListOf<DateInterval>()

                var weekStart = windowStart
                var lastLabeledMonth: Month? = null
                while (!weekStart.isAfter(windowEnd)) {
                    val defaultEnd = weekStart.plusDays(6)
                    val remainingAfterDefault = ChronoUnit.DAYS.between(defaultEnd, windowEnd)
                    val weekEnd = when {
                        !defaultEnd.isBefore(windowEnd) -> windowEnd
                        remainingAfterDefault <= 2L -> windowEnd
                        else -> defaultEnd
                    }
                    val shortLabel = if (weekStart.month != lastLabeledMonth) {
                        lastLabeledMonth = weekStart.month
                        weekStart.format(shortMonthFormatter)
                    } else {
                        ""
                    }
                    intervals.add(
                        DateInterval(
                            label = "${weekStart.format(shortDateFormatter)} – ${weekEnd.format(shortDateFormatter)}",
                            shortLabel = shortLabel,
                            startMs = weekStart.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                            endMs = weekEnd.atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()
                        )
                    )
                    weekStart = weekEnd.plusDays(1)
                }
                intervals
            }
            InsightsTimeGranularity.YTD -> {
                val targetYear = now.year + periodOffset
                val intervals = mutableListOf<DateInterval>()

                for (m in 1..12) {
                    val ym = YearMonth.of(targetYear, m)
                    val mStart = ym.atDay(1)
                    val mEnd = ym.atEndOfMonth()
                    val startMs = mStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
                    val endMs = mEnd.atTime(23, 59, 59, 999_000_000).atZone(zoneId).toInstant().toEpochMilli()

                    intervals.add(
                        DateInterval(
                            label = ym.format(fullMonthYearFormatter),
                            shortLabel = ym.format(shortMonthFormatter),
                            startMs = startMs,
                            endMs = endMs
                        )
                    )
                }
                intervals
            }
        }
    }

    fun normalizeSegmentBounds(rawT1: Long, rawT2: Long, zoneId: ZoneId): Pair<Long, Long> {
        val zdt1 = Instant.ofEpochMilli(rawT1).atZone(zoneId)
        val zdt2 = Instant.ofEpochMilli(rawT2).atZone(zoneId)
        val date1 = zdt1.toLocalDate()
        val date2 = zdt2.toLocalDate()

        if (!date1.isBefore(date2)) {
            return Pair(rawT1, rawT2)
        }

        var effectiveT1 = rawT1
        var effectiveT2 = rawT2

        // 1. If the starting reading was captured at or after the nightly snapshot window (10:00 PM+),
        // that day's driving is already closed—advance the start of the subsequent interval to midnight
        // of the next day so late-night hours (10 PM–midnight) don't bleed tomorrow's miles into today.
        if (zdt1.hour >= NIGHTLY_SNAPSHOT_HOUR_CUTOFF) {
            val nextDayStartMs = date1.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            if (nextDayStartMs < effectiveT2) {
                effectiveT1 = nextDayStartMs
            }
        }

        // 2. If the ending reading was captured in the morning (before 12:00 PM) AND the previous
        // night did not have a nightly snapshot (rawT1 was before yesterday at 10:00 PM),
        // treat this morning sync as a catch-up snapshot for driving that finished by the end of yesterday.
        val prevNightCutoffMs = date2.minusDays(1)
            .atTime(NIGHTLY_SNAPSHOT_HOUR_CUTOFF, 0)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
        if (zdt2.hour < MORNING_RECOVERY_HOUR_CUTOFF && rawT1 < prevNightCutoffMs) {
            val prevDayEndMs = date2.atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L
            if (prevDayEndMs > effectiveT1) {
                effectiveT2 = prevDayEndMs
            }
        }

        return Pair(effectiveT1, effectiveT2)
    }

    internal fun calculateExactMilesInWindow(
        logs: List<OdometerLogEntity>,
        windowStartMs: Long,
        windowEndMs: Long,
        zoneId: ZoneId
    ): Double {
        if (logs.size < 2) return 0.0
        var accumulatedMiles = 0.0

        for (i in 0 until logs.size - 1) {
            val l1 = logs[i]
            val l2 = logs[i + 1]

            val rawT1 = l1.timestamp
            val rawT2 = l2.timestamp
            val deltaOdo = (l2.odometer - l1.odometer).coerceAtLeast(0)

            if (deltaOdo <= 0 || rawT2 <= rawT1) continue

            val (t1, t2) = normalizeSegmentBounds(rawT1, rawT2, zoneId)
            if (t2 <= t1) continue

            val segmentDuration = (t2 - t1).toDouble()
            val overlapStart = maxOf(t1, windowStartMs)
            val overlapEnd = minOf(t2, windowEndMs)

            if (overlapEnd > overlapStart) {
                val overlapDuration = (overlapEnd - overlapStart).toDouble()
                accumulatedMiles += deltaOdo * (overlapDuration / segmentDuration)
            }
        }

        return accumulatedMiles
    }

    fun calculateMilesInWindow(
        logs: List<OdometerLogEntity>,
        windowStartMs: Long,
        windowEndMs: Long,
        zoneId: ZoneId
    ): Int = calculateExactMilesInWindow(logs, windowStartMs, windowEndMs, zoneId).roundToInt()
}
