package com.example.car_logger

import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.services.ChargingSessionReassigner
import com.example.car_logger.services.ElectricityImportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneId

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
}
