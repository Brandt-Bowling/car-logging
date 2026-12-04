package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.services.ElectricityImportParser
import java.time.Instant
import java.time.temporal.ChronoUnit

internal data class EnergySlice(
    val kwh: Double,
    val cost: Double,
    val carId: String?,
    val venue: String,
    val resolvedRate: ResolvedBillRate?
)

internal class VenueSliceState {
    val slices = mutableListOf<EnergySlice>()
    val periodLogs = mutableListOf<PeriodChargingLogItem>()
    var sessionCountAllCars = 0
    var sessionCountCar1 = 0
    var sessionCountCar2 = 0
    val sessionCountByCarId = mutableMapOf<String, Int>()

    fun recordSessionCounts(sessionCarId: String?, context: SessionSlicingContext) {
        sessionCountAllCars++
        if (sessionCarId == null) {
            for (evId in context.sharedEvIds) {
                sessionCountByCarId[evId] = (sessionCountByCarId[evId] ?: 0) + 1
            }
        } else {
            sessionCountByCarId[sessionCarId] = (sessionCountByCarId[sessionCarId] ?: 0) + 1
        }
        if (sessionCarId == null || sessionCarId == context.car1Id) sessionCountCar1++
        if (sessionCarId == null || sessionCarId == context.car2Id) sessionCountCar2++
    }
}

internal data class SliceAccumulationResult(
    val home: VenueSliceState,
    val work: VenueSliceState,
    val publicVenue: VenueSliceState
)

internal object ElectricitySessionSlicer {

    fun sliceSessions(
        orderedSessions: List<ChargingSessionEntity>,
        context: SessionSlicingContext
    ): SliceAccumulationResult {
        val home = VenueSliceState()
        val work = VenueSliceState()
        val publicVenue = VenueSliceState()

        fun stateForVenue(venue: String): VenueSliceState = when (venue) {
            ElectricityImportParser.VENUE_PUBLIC -> publicVenue
            ElectricityImportParser.VENUE_WORK -> work
            else -> home
        }

        for (session in orderedSessions) {
            val venue = ElectricityImportParser.normalizeVenue(session.venue)
            val targetState = stateForVenue(venue)
            if (session.isSummary) {
                sliceSummarySession(session, venue, targetState, context)
            } else {
                val midMs = (session.startDateMs + session.endDateMs) / 2
                if (midMs !in context.windowStartMs..context.windowEndMs) continue
                sliceSingleSession(session, venue, targetState, midMs, context)
            }
        }

        return SliceAccumulationResult(home = home, work = work, publicVenue = publicVenue)
    }

    private fun sliceSummarySession(
        session: ChargingSessionEntity,
        venue: String,
        targetState: VenueSliceState,
        context: SessionSlicingContext
    ) {
        val zoneId = context.rateConfig.zoneId
        val sStartDay = Instant.ofEpochMilli(session.startDateMs).atZone(zoneId).toLocalDate()
        val sEndDay = Instant.ofEpochMilli(session.endDateMs).atZone(zoneId).toLocalDate()
        val effectiveEndDay = if (sEndDay.isBefore(sStartDay)) sStartDay else sEndDay
        val totalDays = (ChronoUnit.DAYS.between(sStartDay, effectiveEndDay) + 1).coerceAtLeast(1)
        val overlapStart = maxOf(sStartDay, context.windowStartDay)
        val overlapEnd = minOf(effectiveEndDay, context.windowEndDay)
        if (overlapEnd.isBefore(overlapStart)) return

        val dailyKwh = session.kwh / totalDays.toDouble()
        var overlapDays = 0L
        var rawPeriodCost = 0.0
        var rawPeriodAvoidedCost = 0.0
        var anyDayEstimated = false
        var cursor = overlapStart

        while (!cursor.isAfter(overlapEnd)) {
            overlapDays++
            val dayMidMs = cursor.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
            val slice = buildVenueSlice(
                session = session,
                venue = venue,
                kwh = dailyKwh,
                directCost = (session.directCost ?: 0.0) / totalDays.toDouble(),
                rateTimestampMs = dayMidMs,
                rateConfig = context.rateConfig
            )
            targetState.slices.add(slice)
            when (venue) {
                ElectricityImportParser.VENUE_WORK -> {
                    rawPeriodAvoidedCost += slice.cost
                    if (slice.resolvedRate?.isEstimated == true) anyDayEstimated = true
                }
                else -> {
                    rawPeriodCost += slice.cost
                    if (slice.resolvedRate?.isEstimated == true) anyDayEstimated = true
                }
            }
            cursor = cursor.plusDays(1)
        }
        if (overlapDays == 0L) return

        targetState.recordSessionCounts(session.carId, context)
        val rawPeriodKwh = dailyKwh * overlapDays.toDouble()
        val effectiveRate = when (venue) {
            ElectricityImportParser.VENUE_WORK -> 0.0
            else -> if (rawPeriodKwh > 0.0) rawPeriodCost / rawPeriodKwh else 0.0
        }
        appendPeriodLog(
            session = session,
            venue = venue,
            targetState = targetState,
            context = context,
            rawKwh = rawPeriodKwh,
            rawCost = rawPeriodCost,
            rawAvoidedCost = rawPeriodAvoidedCost,
            effectiveRate = effectiveRate,
            isEstimatedRate = if (venue == ElectricityImportParser.VENUE_HOME) anyDayEstimated else false,
            isProratedSummary = overlapDays < totalDays
        )
    }

    private fun sliceSingleSession(
        session: ChargingSessionEntity,
        venue: String,
        targetState: VenueSliceState,
        midMs: Long,
        context: SessionSlicingContext
    ) {
        targetState.recordSessionCounts(session.carId, context)
        val slice = buildVenueSlice(
            session = session,
            venue = venue,
            kwh = session.kwh,
            directCost = session.directCost ?: 0.0,
            rateTimestampMs = midMs,
            rateConfig = context.rateConfig
        )
        targetState.slices.add(slice)

        val rawCost = if (venue == ElectricityImportParser.VENUE_WORK) 0.0 else slice.cost
        val rawAvoidedCost = if (venue == ElectricityImportParser.VENUE_WORK) slice.cost else 0.0
        val effectiveRate = when (venue) {
            ElectricityImportParser.VENUE_PUBLIC -> if (session.kwh > 0.0) rawCost / session.kwh else 0.0
            ElectricityImportParser.VENUE_WORK -> 0.0
            else -> slice.resolvedRate?.rate ?: 0.0
        }
        appendPeriodLog(
            session = session,
            venue = venue,
            targetState = targetState,
            context = context,
            rawKwh = session.kwh,
            rawCost = rawCost,
            rawAvoidedCost = rawAvoidedCost,
            effectiveRate = effectiveRate,
            isEstimatedRate = if (venue == ElectricityImportParser.VENUE_HOME) slice.resolvedRate?.isEstimated == true else false,
            isProratedSummary = false
        )
    }

    private fun buildVenueSlice(
        session: ChargingSessionEntity,
        venue: String,
        kwh: Double,
        directCost: Double,
        rateTimestampMs: Long,
        rateConfig: ElectricityRateConfig
    ): EnergySlice = when (venue) {
        ElectricityImportParser.VENUE_PUBLIC -> EnergySlice(
            kwh = kwh,
            cost = directCost,
            carId = session.carId,
            venue = venue,
            resolvedRate = null
        )
        else -> {
            // For WORK, slice.cost carries avoided home cost for attribution; actual work spend is $0.00.
            val resolved = rateConfig.resolveRate(rateTimestampMs)
            EnergySlice(
                kwh = kwh,
                cost = kwh * resolved.rate,
                carId = session.carId,
                venue = venue,
                resolvedRate = resolved
            )
        }
    }

    private fun appendPeriodLog(
        session: ChargingSessionEntity,
        venue: String,
        targetState: VenueSliceState,
        context: SessionSlicingContext,
        rawKwh: Double,
        rawCost: Double,
        rawAvoidedCost: Double,
        effectiveRate: Double,
        isEstimatedRate: Boolean,
        isProratedSummary: Boolean
    ) {
        val (multiplier, isSharedSplit) = context.attributionForSelectedCar(session.carId) ?: return
        targetState.periodLogs.add(
            PeriodChargingLogItem(
                session = session,
                attributedKwh = rawKwh * multiplier,
                attributedCost = if (venue == ElectricityImportParser.VENUE_WORK) 0.0 else rawCost * multiplier,
                effectiveRate = effectiveRate,
                isEstimatedRate = isEstimatedRate,
                isSharedSplit = isSharedSplit,
                isProratedSummary = isProratedSummary,
                avoidedHomeCost = if (venue == ElectricityImportParser.VENUE_WORK) rawAvoidedCost * multiplier else 0.0
            )
        )
    }
}
