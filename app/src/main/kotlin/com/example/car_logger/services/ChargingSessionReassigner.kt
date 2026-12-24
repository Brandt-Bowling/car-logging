package com.example.car_logger.services

import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import java.time.ZoneId
import kotlin.math.abs

/**
 * Moves a **Charging Session** to a different charging venue (Home / Work / Public) after the user
 * corrects a misclassification, e.g. a Tesla auto-captured "work" charge that actually happened at home.
 */
object ChargingSessionReassigner {

    data class Result(
        val updated: ChargingSessionEntity,
        /** An existing session in the target venue that likely records the same energy (double counting). */
        val likelyDuplicate: ChargingSessionEntity?
    )

    fun venueKey(venue: ChargingVenue): String = when (venue) {
        ChargingVenue.HOME -> ElectricityImportParser.VENUE_HOME
        ChargingVenue.WORK -> ElectricityImportParser.VENUE_WORK
        ChargingVenue.PUBLIC -> ElectricityImportParser.VENUE_PUBLIC
    }

    /**
     * Returns the reassigned session, or `null` when [session] is already in [targetVenue].
     *
     * [otherSessions] is every other stored session; it is used to keep the unique fingerprint
     * collision-free and to flag a likely duplicate already recorded in the target venue.
     */
    fun reassign(
        session: ChargingSessionEntity,
        targetVenue: ChargingVenue,
        otherSessions: List<ChargingSessionEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Result? {
        val fromVenue = ElectricityImportParser.normalizeVenue(session.venue)
        val toVenue = venueKey(targetVenue)
        if (fromVenue == toVenue) return null

        val others = otherSessions.filter { it.id != session.id }
        val baseFingerprint = ElectricityImportParser.buildFingerprint(
            startDateMs = session.startDateMs,
            endDateMs = session.endDateMs,
            kwh = session.kwh,
            venue = toVenue,
            carId = session.carId,
            zoneId = zoneId
        )
        // fingerprint has a unique index and inserts use REPLACE, so a collision would silently delete
        // the other row. Disambiguate with the session id instead.
        val fingerprint = if (others.any { it.fingerprint == baseFingerprint }) {
            "$baseFingerprint|${session.id}"
        } else {
            baseFingerprint
        }

        val directCost = when (toVenue) {
            // Home cost is derived from the Utility Bill Effective Rate; Work is free.
            ElectricityImportParser.VENUE_HOME -> null
            ElectricityImportParser.VENUE_WORK -> 0.0
            // Keep a real paid amount; otherwise leave it pending so the user can set it.
            else -> session.directCost?.takeIf { it > 0.0 }
        }

        // Tesla Work Auto labels ("Workplace charger …") are wrong once the session leaves Work.
        val chargerName = if (
            session.uploadBatchId == ElectricityImportParser.AUTO_WORK_CHARGING_BATCH_ID &&
            toVenue != ElectricityImportParser.VENUE_WORK
        ) {
            null
        } else {
            session.chargerName
        }

        val updated = session.copy(
            venue = toVenue,
            directCost = directCost,
            chargerName = chargerName,
            fingerprint = fingerprint
        )
        return Result(updated = updated, likelyDuplicate = findLikelyDuplicate(updated, others))
    }

    private fun findLikelyDuplicate(
        session: ChargingSessionEntity,
        others: List<ChargingSessionEntity>
    ): ChargingSessionEntity? {
        if (session.isSummary || session.kwh <= 0.0) return null
        val sessionMs = maxOf(session.startDateMs, session.endDateMs)
        return others.firstOrNull { other ->
            !other.isSummary &&
                ElectricityImportParser.normalizeVenue(other.venue) == session.venue &&
                (other.carId == null || session.carId == null || other.carId == session.carId) &&
                abs(maxOf(other.startDateMs, other.endDateMs) - sessionMs) <= DUPLICATE_WINDOW_MS &&
                other.kwh > 0.0 &&
                minOf(session.kwh, other.kwh) / maxOf(session.kwh, other.kwh) >= DUPLICATE_MIN_KWH_SIMILARITY
        }
    }

    private const val DUPLICATE_WINDOW_MS = 36L * 3_600_000L

    // Car-reported vs wall-reported energy for the same charge can differ by 30%+ (conversion losses).
    private const val DUPLICATE_MIN_KWH_SIMILARITY = 0.6
}
