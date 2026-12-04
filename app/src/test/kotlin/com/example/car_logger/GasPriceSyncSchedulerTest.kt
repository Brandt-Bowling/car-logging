package com.example.car_logger

import com.example.car_logger.services.GasPriceSyncScheduler
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class GasPriceSyncSchedulerTest {

    private val zone = ZoneId.of("America/New_York")

    @Test
    fun `scheduler constants match 7_00 AM daily unique work contract`() {
        assertEquals("daily_local_gas_price_sync", GasPriceSyncScheduler.UNIQUE_WORK_NAME)
        assertEquals(7, GasPriceSyncScheduler.DEFAULT_HOUR)
        assertEquals(0, GasPriceSyncScheduler.DEFAULT_MINUTE)
    }

    @Test
    fun `calculateInitialDelay before 7 AM targets today 7 AM`() {
        val earlyMorning = LocalDateTime.of(2026, 11, 20, 5, 30, 0)
            .atZone(zone).toInstant().toEpochMilli()

        val delay = GasPriceSyncScheduler.calculateInitialDelay(
            nowMs = earlyMorning,
            zoneId = zone
        )
        assertEquals(90 * 60 * 1000L, delay)
    }

    @Test
    fun `calculateInitialDelay after 7 AM targets tomorrow 7 AM`() {
        val afternoon = LocalDateTime.of(2026, 11, 20, 15, 0, 0)
            .atZone(zone).toInstant().toEpochMilli()

        val delay = GasPriceSyncScheduler.calculateInitialDelay(
            nowMs = afternoon,
            zoneId = zone
        )
        assertEquals(16 * 3600 * 1000L, delay)
    }
}
