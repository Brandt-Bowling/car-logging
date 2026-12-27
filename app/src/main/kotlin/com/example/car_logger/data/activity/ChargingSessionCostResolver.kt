package com.example.car_logger.data.activity

import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.ResolvedBillRate
import com.example.car_logger.data.insights.UtilityRateResolver
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.services.ElectricityImportParser
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Resolves **Charging Session** and **Charger Usage Summary** costs and rate attributions
 * in alignment with ADR-0001 and `ElectricitySessionSlicer`.
 */
object ChargingSessionCostResolver {

    private data class RateContext(
        val utilityBills: List<UtilityBillEntity>,
        val defaultElectricityRate: Float,
        val useCustomElectricityRate: Boolean,
        val zoneId: ZoneId
    )

    private data class HomeResolutionAggregate(
        val totalHomeValue: Double,
        val effectiveRate: Double,
        val anyEstimated: Boolean,
        val matchedBills: List<UtilityBillEntity>,
        val fallback: ResolvedBillRate
    )

    fun resolve(
        session: ChargingSessionEntity,
        utilityBills: List<UtilityBillEntity>,
        defaultElectricityRate: Float,
        useCustomElectricityRate: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ChargingCostResolution {
        val venueKey = ElectricityImportParser.normalizeVenue(session.venue)
        if (venueKey == ElectricityImportParser.VENUE_PUBLIC) {
            val paid = session.directCost
            return ChargingCostResolution(
                venue = ChargingVenue.PUBLIC,
                cost = paid,
                effectiveRate = if (paid != null && session.kwh > 0.0) paid / session.kwh else 0.0,
                isEstimatedRate = false,
                rateSourceLabel = if (paid != null) "Direct session cost" else "Cost pending"
            )
        }
        val context = RateContext(
            utilityBills = utilityBills,
            defaultElectricityRate = defaultElectricityRate,
            useCustomElectricityRate = useCustomElectricityRate,
            zoneId = zoneId
        )
        return if (session.isSummary) {
            resolveSummarySession(session, venueKey, context)
        } else {
            resolveSingleSession(session, venueKey, context)
        }
    }

    private fun resolveSingleSession(
        session: ChargingSessionEntity,
        venueKey: String,
        context: RateContext
    ): ChargingCostResolution {
        val midMs = (session.startDateMs + session.endDateMs) / 2
        val resolved = resolveRate(midMs, context)
        val matchedBills = listOfNotNull(resolved.bill?.takeIf { resolved.matchedInRange })
        return buildNonPublicResolution(
            venueKey = venueKey,
            aggregate = HomeResolutionAggregate(
                totalHomeValue = session.kwh * resolved.rate,
                effectiveRate = resolved.rate,
                anyEstimated = resolved.isEstimated,
                matchedBills = matchedBills,
                fallback = resolved
            ),
            context = context
        )
    }

    private fun resolveSummarySession(
        session: ChargingSessionEntity,
        venueKey: String,
        context: RateContext
    ): ChargingCostResolution {
        val startDay = Instant.ofEpochMilli(session.startDateMs).atZone(context.zoneId).toLocalDate()
        val endDay = Instant.ofEpochMilli(session.endDateMs).atZone(context.zoneId).toLocalDate()
        val effectiveEndDay = if (endDay.isBefore(startDay)) startDay else endDay
        val totalDays = (ChronoUnit.DAYS.between(startDay, effectiveEndDay) + 1).coerceAtLeast(1)
        val dailyKwh = session.kwh / totalDays.toDouble()

        var totalHomeValue = 0.0
        var anyEstimated = false
        val matchedBillsById = LinkedHashMap<String, UtilityBillEntity>()
        var lastResolved: ResolvedBillRate? = null
        var cursor = startDay
        while (!cursor.isAfter(effectiveEndDay)) {
            val dayMidMs = cursor.atTime(12, 0).atZone(context.zoneId).toInstant().toEpochMilli()
            val resolved = resolveRate(dayMidMs, context)
            totalHomeValue += dailyKwh * resolved.rate
            if (resolved.isEstimated) anyEstimated = true
            if (resolved.matchedInRange && resolved.bill != null) {
                matchedBillsById[resolved.bill.id] = resolved.bill
            }
            lastResolved = resolved
            cursor = cursor.plusDays(1)
        }

        val fallback = lastResolved ?: resolveRate((session.startDateMs + session.endDateMs) / 2, context)
        val effectiveRate = if (session.kwh > 0.0) totalHomeValue / session.kwh else fallback.rate
        return buildNonPublicResolution(
            venueKey = venueKey,
            aggregate = HomeResolutionAggregate(
                totalHomeValue = totalHomeValue,
                effectiveRate = effectiveRate,
                anyEstimated = anyEstimated,
                matchedBills = matchedBillsById.values.toList(),
                fallback = fallback
            ),
            context = context
        )
    }

    private fun resolveRate(timestampMs: Long, context: RateContext): ResolvedBillRate = UtilityRateResolver.resolveRateForTimestamp(
        targetMs = timestampMs,
        utilityBills = context.utilityBills,
        defaultElectricityRate = context.defaultElectricityRate,
        useCustomElectricityRate = context.useCustomElectricityRate,
        zoneId = context.zoneId
    )

    private fun buildNonPublicResolution(
        venueKey: String,
        aggregate: HomeResolutionAggregate,
        context: RateContext
    ): ChargingCostResolution = if (venueKey == ElectricityImportParser.VENUE_WORK) {
        ChargingCostResolution(
            venue = ChargingVenue.WORK,
            cost = 0.0,
            effectiveRate = 0.0,
            isEstimatedRate = false,
            rateSourceLabel = "Free workplace",
            avoidedHomeCost = aggregate.totalHomeValue
        )
    } else {
        val label = UtilityRateResolver.buildHomeRateSourceLabel(
            matchedBills = aggregate.matchedBills,
            anyEstimated = aggregate.anyEstimated,
            periodFallbackRate = aggregate.fallback,
            useCustomElectricityRate = context.useCustomElectricityRate,
            zoneId = context.zoneId
        )
        ChargingCostResolution(
            venue = ChargingVenue.HOME,
            cost = aggregate.totalHomeValue,
            effectiveRate = aggregate.effectiveRate,
            isEstimatedRate = aggregate.anyEstimated,
            rateSourceLabel = label
        )
    }
}
