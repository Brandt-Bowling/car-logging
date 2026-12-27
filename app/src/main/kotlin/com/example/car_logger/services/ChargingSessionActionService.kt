package com.example.car_logger.services

import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.model.Car
import java.util.Locale

/**
 * Shared coordinator for **Charging Session** deletion, cost edits, venue reassignment,
 * and vehicle assignment across ViewModels.
 */
internal class ChargingSessionActionService(
    private val chargingSessionDao: ChargingSessionDao
) {
    suspend fun deleteSession(sessionId: String): String {
        chargingSessionDao.deleteSessionById(sessionId)
        return "Deleted charging session"
    }

    suspend fun updateDirectCost(sessionId: String, newCost: Double): String? {
        if (!newCost.isFinite()) return null
        val sanitizedCost = newCost.coerceAtLeast(0.0)
        val existing = chargingSessionDao.getAllSessionsList().firstOrNull { it.id == sessionId }
        return existing?.let {
            chargingSessionDao.insertSession(it.copy(directCost = sanitizedCost))
            "Updated session cost to $${String.format(Locale.US, "%.2f", sanitizedCost)}"
        }
    }

    suspend fun reassignVenue(sessionId: String, targetVenue: ChargingVenue): String? = persistReassignment(
        sessionId = sessionId,
        successMessage = "Moved session to ${targetVenue.shortLabel}",
        duplicatePrefix = "Moved to ${targetVenue.shortLabel}",
        transform = { existing, all -> ChargingSessionReassigner.reassign(existing, targetVenue, all) }
    )

    suspend fun reassignCar(
        sessionId: String,
        targetCarId: String?,
        cars: List<Car>
    ): String? {
        val targetLabel = resolveTargetCarLabel(targetCarId, cars)
        return persistReassignment(
            sessionId = sessionId,
            successMessage = "Assigned session to $targetLabel",
            duplicatePrefix = "Assigned to $targetLabel",
            transform = { existing, all -> ChargingSessionReassigner.reassignCar(existing, targetCarId, all) }
        )
    }

    private suspend fun persistReassignment(
        sessionId: String,
        successMessage: String,
        duplicatePrefix: String,
        transform: (
            com.example.car_logger.data.local.entity.ChargingSessionEntity,
            List<com.example.car_logger.data.local.entity.ChargingSessionEntity>
        ) -> ChargingSessionReassigner.Result?
    ): String? {
        val all = chargingSessionDao.getAllSessionsList()
        val existing = all.firstOrNull { it.id == sessionId }
        val result = existing?.let { transform(it, all) } ?: return null
        chargingSessionDao.insertSession(result.updated)
        val duplicate = result.likelyDuplicate
        return if (duplicate == null) {
            successMessage
        } else {
            "$duplicatePrefix · may duplicate a " +
                "${String.format(Locale.US, "%.1f", duplicate.kwh)} kWh session — delete one if so"
        }
    }

    companion object {
        const val SHARED_CHARGER_LABEL = "Shared Charger Usage"

        fun resolveTargetCarLabel(targetCarId: String?, cars: List<Car>): String = targetCarId?.let { id ->
            cars.firstOrNull { it.id == id }?.let { it.model.ifBlank { it.displayName } } ?: "Vehicle"
        } ?: SHARED_CHARGER_LABEL
    }
}
