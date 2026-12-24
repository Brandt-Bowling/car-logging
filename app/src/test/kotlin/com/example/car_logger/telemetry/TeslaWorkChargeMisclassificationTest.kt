package com.example.car_logger.telemetry

import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.TeslaChargeSnapshot
import com.example.car_logger.services.WorkChargeDecision
import com.example.car_logger.services.WorkLocationConfig
import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression coverage for home charges being misclassified as Work charging. */
class TeslaWorkChargeMisclassificationTest {

    private val zone = ZoneId.of("America/New_York")
    private val nowMs = OffsetDateTime.parse("2026-12-02T13:00:00-05:00").toInstant().toEpochMilli()
    private val vin = "5YJ3E1EA1PF000001"
    private val workGps = WorkLocationConfig(latitude = 42.3314, longitude = -83.0458, radiusMeters = 500)

    @Test
    fun `home charge skipped earlier today is not re-logged as Work on a later unplugged poll`() {
        // Morning poll saw the car plugged in at home -> skipped with a non-Work watermark for today.
        val decision = OdometerSyncService.evaluateWorkChargeCandidate(
            snapshot = TeslaChargeSnapshot(
                vin = vin,
                chargeEnergyAddedKwh = 22.4,
                chargingState = "Disconnected",
                latitude = 42.3315,
                longitude = -83.0457 // now parked at work, but not plugged in
            ),
            targetCarId = "m3",
            existingSessions = emptyList(),
            workLocation = workGps,
            lastWatermarkEnergy = 22.4,
            lastWatermarkDateIso = "2026-12-02",
            lastWatermarkVenue = "SKIPPED",
            nowMs = nowMs,
            zoneId = zone
        )
        assertTrue(decision is WorkChargeDecision.Skip)
    }

    @Test
    fun `same-day Work watermark still allows recapture when today's session is missing`() {
        val decision = OdometerSyncService.evaluateWorkChargeCandidate(
            snapshot = TeslaChargeSnapshot(vin = vin, chargeEnergyAddedKwh = 15.0, chargingState = "Complete"),
            targetCarId = "m3",
            existingSessions = emptyList(),
            lastWatermarkEnergy = 15.0,
            lastWatermarkDateIso = "2026-12-02",
            lastWatermarkVenue = ElectricityImportParser.VENUE_WORK,
            nowMs = nowMs,
            zoneId = zone
        )
        assertTrue(decision is WorkChargeDecision.CaptureNew)
    }

    @Test
    fun `winter home charge with high wall losses still matches the Wall Connector echo`() {
        // 30 kWh drawn at the wall, only 20 kWh added to the battery (cold-weather heating + L2 losses).
        val wallSession = ChargingSessionEntity(
            id = "twc_home_cold",
            carId = "m3",
            startDateMs = nowMs - 12L * 3_600_000L,
            endDateMs = nowMs - 7L * 3_600_000L,
            kwh = 30.0,
            venue = ElectricityImportParser.VENUE_HOME,
            fingerprint = "fp_twc_home_cold"
        )
        val decision = OdometerSyncService.evaluateWorkChargeCandidate(
            snapshot = TeslaChargeSnapshot(vin = vin, chargeEnergyAddedKwh = 20.0, chargingState = "Disconnected"),
            targetCarId = "m3",
            existingSessions = listOf(wallSession),
            nowMs = nowMs,
            zoneId = zone
        )
        assertTrue(decision is WorkChargeDecision.Skip)
        assertEquals(ElectricityImportParser.VENUE_HOME, (decision as WorkChargeDecision.Skip).watermarkVenue)
    }

    @Test
    fun `today's auto session reassigned to Home is never pulled back into Work`() {
        val reassigned = ChargingSessionEntity(
            id = "tesla_work_${vin}_2026-12-02",
            carId = "m3",
            startDateMs = nowMs - 3_600_000L,
            endDateMs = nowMs - 3_600_000L,
            kwh = 10.0,
            venue = ElectricityImportParser.VENUE_HOME,
            fingerprint = "fp_reassigned"
        )
        // Energy grew well beyond the echo tolerance, which previously triggered UpdateExisting.
        val decision = OdometerSyncService.evaluateWorkChargeCandidate(
            snapshot = TeslaChargeSnapshot(vin = vin, chargeEnergyAddedKwh = 25.0, chargingState = "Complete"),
            targetCarId = "m3",
            existingSessions = listOf(reassigned),
            nowMs = nowMs,
            zoneId = zone
        )
        assertTrue(decision is WorkChargeDecision.Skip)
        assertEquals(ElectricityImportParser.VENUE_HOME, (decision as WorkChargeDecision.Skip).watermarkVenue)
    }
}
