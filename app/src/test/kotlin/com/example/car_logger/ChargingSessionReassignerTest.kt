package com.example.car_logger

import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.ChargingSessionReassigner
import com.example.car_logger.services.ElectricityImportParser
import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargingSessionReassignerTest {

    private val zone = ZoneId.of("America/New_York")
    private val eventMs = OffsetDateTime.parse("2026-12-01T13:00:00-05:00").toInstant().toEpochMilli()

    private val autoWork = ChargingSessionEntity(
        id = "tesla_work_VIN_2026-12-01",
        carId = "m3",
        startDateMs = eventMs,
        endDateMs = eventMs,
        kwh = 18.0,
        venue = ElectricityImportParser.VENUE_WORK,
        directCost = 0.0,
        chargerName = "Work J1772 (Tesla Auto)",
        fingerprint = "fp_work",
        uploadBatchId = ElectricityImportParser.AUTO_WORK_CHARGING_BATCH_ID
    )

    @Test
    fun `moving an auto Work session to Home clears free cost and work label and refreshes fingerprint`() {
        val result = ChargingSessionReassigner.reassign(autoWork, ChargingVenue.HOME, listOf(autoWork), zone)!!
        val updated = result.updated
        assertEquals(ElectricityImportParser.VENUE_HOME, updated.venue)
        assertNull(updated.directCost)
        assertNull(updated.chargerName)
        assertEquals(autoWork.id, updated.id)
        assertEquals(autoWork.uploadBatchId, updated.uploadBatchId)
        assertEquals("2026-12-01|2026-12-01|180|HOME|m3", updated.fingerprint)
        assertNull(result.likelyDuplicate)
    }

    @Test
    fun `reassigning to the current venue is a no-op`() {
        assertNull(ChargingSessionReassigner.reassign(autoWork, ChargingVenue.WORK, emptyList(), zone))
    }

    @Test
    fun `moving to Public keeps a paid amount but leaves free work cost pending`() {
        val toPublic = ChargingSessionReassigner.reassign(autoWork, ChargingVenue.PUBLIC, emptyList(), zone)!!
        assertNull(toPublic.updated.directCost)

        val paidHome = autoWork.copy(venue = ElectricityImportParser.VENUE_HOME, directCost = 7.5, uploadBatchId = null)
        val paidToPublic = ChargingSessionReassigner.reassign(paidHome, ChargingVenue.PUBLIC, emptyList(), zone)!!
        assertEquals(7.5, paidToPublic.updated.directCost!!, 0.001)

        val toWork = ChargingSessionReassigner.reassign(paidHome, ChargingVenue.WORK, emptyList(), zone)!!
        assertEquals(0.0, toWork.updated.directCost!!, 0.001)
    }

    @Test
    fun `fingerprint collision is disambiguated and the overlapping Home session is flagged as a likely duplicate`() {
        val wallConnector = ChargingSessionEntity(
            id = "twc_1",
            carId = "m3",
            startDateMs = eventMs - 6L * 3_600_000L,
            endDateMs = eventMs - 2L * 3_600_000L,
            kwh = 18.0,
            venue = ElectricityImportParser.VENUE_HOME,
            fingerprint = "2026-12-01|2026-12-01|180|HOME|m3"
        )
        val result = ChargingSessionReassigner.reassign(autoWork, ChargingVenue.HOME, listOf(autoWork, wallConnector), zone)!!
        assertNotEquals(wallConnector.fingerprint, result.updated.fingerprint)
        assertNotNull(result.likelyDuplicate)
        assertEquals("twc_1", result.likelyDuplicate!!.id)
    }

    @Test
    fun `reassignCar handles shared EV-to-EV no-op collision and duplicate detection`() {
        val shared = autoWork.copy(
            id = "shared_1",
            carId = null,
            venue = ElectricityImportParser.VENUE_HOME,
            directCost = null,
            fingerprint = "fp_shared"
        )
        assertNull(ChargingSessionReassigner.reassignCar(shared, null, emptyList(), zone))
        assertNull(ChargingSessionReassigner.reassignCar(autoWork, "m3", emptyList(), zone))

        val assigned = ChargingSessionReassigner.reassignCar(shared, "m3", listOf(shared), zone)!!
        assertEquals("m3", assigned.updated.carId)
        assertEquals("2026-12-01|2026-12-01|180|HOME|m3", assigned.updated.fingerprint)
        assertNull(assigned.likelyDuplicate)

        val unassign = ChargingSessionReassigner.reassignCar(assigned.updated, null, listOf(assigned.updated), zone)!!
        assertNull(unassign.updated.carId)
        assertEquals("2026-12-01|2026-12-01|180|HOME|shared", unassign.updated.fingerprint)

        val existingOther = ChargingSessionEntity(
            id = "ev2_dup",
            carId = "ev2",
            startDateMs = eventMs - 3_600_000L,
            endDateMs = eventMs + 3_600_000L,
            kwh = 18.0,
            venue = ElectricityImportParser.VENUE_HOME,
            fingerprint = "2026-12-01|2026-12-01|180|HOME|ev2"
        )
        val collided = ChargingSessionReassigner.reassignCar(assigned.updated, "ev2", listOf(assigned.updated, existingOther), zone)!!
        assertEquals("ev2", collided.updated.carId)
        assertNotEquals(existingOther.fingerprint, collided.updated.fingerprint)
        assertEquals("ev2_dup", collided.likelyDuplicate?.id)
    }

    @Test
    fun `reassignCar rejects shared target on Work and Public sessions and normalizes legacy venue for duplicates`() {
        assertNull(ChargingSessionReassigner.reassignCar(autoWork, null, emptyList(), zone))
        val pub = autoWork.copy(id = "pub_1", venue = ElectricityImportParser.VENUE_PUBLIC, directCost = 10.0)
        assertNull(ChargingSessionReassigner.reassignCar(pub, null, emptyList(), zone))

        val legacyHome = autoWork.copy(
            id = "legacy_home",
            carId = "ev1",
            venue = "home",
            directCost = null,
            fingerprint = "fp_legacy"
        )
        val existingCanonical = ChargingSessionEntity(
            id = "canon_dup",
            carId = "ev2",
            startDateMs = eventMs - 1_800_000L,
            endDateMs = eventMs + 1_800_000L,
            kwh = 18.0,
            venue = ElectricityImportParser.VENUE_HOME,
            fingerprint = "fp_canon"
        )
        val result = ChargingSessionReassigner.reassignCar(legacyHome, "ev2", listOf(legacyHome, existingCanonical), zone)!!
        assertEquals(ElectricityImportParser.VENUE_HOME, result.updated.venue)
        assertEquals("canon_dup", result.likelyDuplicate?.id)
    }

    @Test
    fun `resolveCarReassignOptions enforces Home-only shared option handles zero EVs deleted cars and archived EVs`() {
        val ev1 = Car(id = "ev1", make = "Tesla", model = "Model 3", year = 2023, isEv = true)
        val ev2 = Car(id = "ev2", make = "Rivian", model = "R1S", year = 2025, isEv = true)
        val evArchived = Car(id = "ev_arch", make = "Nissan", model = "Leaf", year = 2018, isEv = true, isArchived = true)
        val gas = Car(id = "gas1", make = "Honda", model = "Civic", year = 2020, isEv = false)

        val homeAssigned = autoWork.copy(carId = "ev1", venue = ElectricityImportParser.VENUE_HOME)
        val homeOptions = ChargingSessionReassigner.resolveCarReassignOptions(homeAssigned, listOf(ev1, ev2, evArchived, gas))
        assertTrue(homeOptions.allowShared)
        assertEquals(listOf("ev2"), homeOptions.activeEvTargets.map { it.id })
        assertEquals(listOf("ev_arch"), homeOptions.archivedEvTargets.map { it.id })
        assertTrue(homeOptions.hasAnyTarget)

        val workOptions = ChargingSessionReassigner.resolveCarReassignOptions(autoWork, listOf(ev1, ev2, evArchived))
        assertFalse(workOptions.allowShared)

        val sharedNoEvs = ChargingSessionReassigner.resolveCarReassignOptions(
            homeAssigned.copy(carId = null),
            listOf(gas)
        )
        assertFalse(sharedNoEvs.hasAnyTarget)

        val deletedCarHome = ChargingSessionReassigner.resolveCarReassignOptions(
            homeAssigned.copy(carId = "deleted_ev"),
            listOf(ev1)
        )
        assertTrue(deletedCarHome.allowShared)
        assertEquals(listOf("ev1"), deletedCarHome.activeEvTargets.map { it.id })
    }
}
