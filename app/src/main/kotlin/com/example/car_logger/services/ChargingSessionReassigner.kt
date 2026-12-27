package com.example.car_logger.services

import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.model.Car
import java.time.ZoneId
import kotlin.math.abs

/**
 * Valid vehicle reassignment targets for a **Charging Session** under ADR-0002.
 */
data class ChargingCarReassignOptions(
    val allowShared: Boolean,
    val activeEvTargets: List<Car>,
    val archivedEvTargets: List<Car>
) {
    val hasAnyTarget: Boolean
        get() = allowShared || activeEvTargets.isNotEmpty() || archivedEvTargets.isNotEmpty()
}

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
     * Resolves valid vehicle targets for [session]: **Shared Charger Usage** is only offered for
     * residential **Home Charging**, and archived EVs are separated so UI can badge them clearly.
     */
    fun resolveCarReassignOptions(
        session: ChargingSessionEntity,
        cars: List<Car>
    ): ChargingCarReassignOptions {
        val currentCarId = session.carId?.trim()?.takeIf { it.isNotEmpty() }
        val isHome = ElectricityImportParser.normalizeVenue(session.venue) == ElectricityImportParser.VENUE_HOME
        val eligibleEvs = cars.filter { it.isEv && it.id != currentCarId }
        return ChargingCarReassignOptions(
            allowShared = isHome && currentCarId != null,
            activeEvTargets = eligibleEvs.filter { !it.isArchived },
            archivedEvTargets = eligibleEvs.filter { it.isArchived }
        )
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
        val fingerprint = buildUniqueFingerprint(
            session = session,
            venue = toVenue,
            carId = session.carId,
            others = others,
            zoneId = zoneId
        )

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

    /**
     * Assigns a **Charging Session** to [targetCarId] (or `null` for **Shared Charger Usage**
     * on **Home Charging** only), returning `null` when unchanged or disallowed.
     */
    fun reassignCar(
        session: ChargingSessionEntity,
        targetCarId: String?,
        otherSessions: List<ChargingSessionEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Result? {
        val currentCarId = session.carId?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedTarget = targetCarId?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedVenue = ElectricityImportParser.normalizeVenue(session.venue)
        // Per ADR-0002, Shared Charger Usage is restricted to residential Home Charging.
        val isDisallowedShared = normalizedTarget == null && normalizedVenue != ElectricityImportParser.VENUE_HOME
        if (currentCarId == normalizedTarget || isDisallowedShared) return null

        val others = otherSessions.filter { it.id != session.id }
        val fingerprint = buildUniqueFingerprint(
            session = session,
            venue = normalizedVenue,
            carId = normalizedTarget,
            others = others,
            zoneId = zoneId
        )
        val updated = session.copy(
            carId = normalizedTarget,
            venue = normalizedVenue,
            fingerprint = fingerprint
        )
        return Result(updated = updated, likelyDuplicate = findLikelyDuplicate(updated, others))
    }

    private fun buildUniqueFingerprint(
        session: ChargingSessionEntity,
        venue: String,
        carId: String?,
        others: List<ChargingSessionEntity>,
        zoneId: ZoneId
    ): String {
        val baseFingerprint = ElectricityImportParser.buildFingerprint(
            startDateMs = session.startDateMs,
            endDateMs = session.endDateMs,
            kwh = session.kwh,
            venue = venue,
            carId = carId,
            zoneId = zoneId
        )
        // fingerprint has a unique index and inserts use REPLACE, so a collision would silently delete
        // the other row. Disambiguate with the session id instead.
        return if (others.any { it.fingerprint == baseFingerprint }) {
            "$baseFingerprint|${session.id}"
        } else {
            baseFingerprint
        }
    }

    private fun findLikelyDuplicate(
        session: ChargingSessionEntity,
        others: List<ChargingSessionEntity>
    ): ChargingSessionEntity? {
        if (session.isSummary || session.kwh <= 0.0) return null
        val normalizedSessionVenue = ElectricityImportParser.normalizeVenue(session.venue)
        val sessionMs = maxOf(session.startDateMs, session.endDateMs)
        return others.firstOrNull { other ->
            !other.isSummary &&
                ElectricityImportParser.normalizeVenue(other.venue) == normalizedSessionVenue &&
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
