package com.example.car_logger

import androidx.work.ListenableWorker.Result
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.services.DailyGasPriceSyncWorker
import com.example.car_logger.services.GasPriceSyncResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class DailyGasPriceSyncWorkerTest {

    @Test
    fun `executeSyncLogic returns success for Synced, Skipped, AuthError, and RateLimited`() = runBlocking {
        val snapshot = GasPriceSnapshotEntity(
            dateIso = "2026-11-20",
            epochDay = 20777L,
            stateCode = "OH",
            pricePerGallon = 3.15,
            fetchedAtMs = 1_795_176_000_000L
        )
        assertEquals(Result.success(), DailyGasPriceSyncWorker.executeSyncLogic { GasPriceSyncResult.Synced(snapshot) })
        assertEquals(Result.success(), DailyGasPriceSyncWorker.executeSyncLogic { GasPriceSyncResult.SkippedMissingApiKey })
        assertEquals(Result.success(), DailyGasPriceSyncWorker.executeSyncLogic { GasPriceSyncResult.SkippedMissingState })
        assertEquals(
            Result.success(),
            DailyGasPriceSyncWorker.executeSyncLogic { GasPriceSyncResult.AuthError(401, "Invalid key") }
        )
        assertEquals(
            Result.success(),
            DailyGasPriceSyncWorker.executeSyncLogic { GasPriceSyncResult.RateLimited("Quota exceeded") }
        )
    }

    @Test
    fun `executeSyncLogic returns retry for TransientError and unexpected non-cancellation exceptions`() = runBlocking {
        assertEquals(
            Result.retry(),
            DailyGasPriceSyncWorker.executeSyncLogic { GasPriceSyncResult.TransientError("503 Unavailable") }
        )
        assertEquals(
            Result.retry(),
            DailyGasPriceSyncWorker.executeSyncLogic { throw java.io.IOException("Socket closed") }
        )
    }

    @Test
    fun `executeSyncLogic rethrows CancellationException`() = runBlocking {
        try {
            DailyGasPriceSyncWorker.executeSyncLogic {
                throw CancellationException("Cancelled by WorkManager")
            }
            fail("Expected CancellationException to be rethrown")
        } catch (e: CancellationException) {
            assertEquals("Cancelled by WorkManager", e.message)
        }
    }
}
