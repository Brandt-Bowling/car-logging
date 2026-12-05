package com.example.car_logger.services

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import com.example.car_logger.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DailyGasPriceSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "DailyGasPriceSyncWorker"

        suspend fun executeSyncLogic(
            syncAction: suspend () -> GasPriceSyncResult
        ): Result {
            return try {
                when (val result = syncAction()) {
                    is GasPriceSyncResult.Synced,
                    GasPriceSyncResult.SkippedMissingApiKey,
                    GasPriceSyncResult.SkippedMissingState,
                    is GasPriceSyncResult.AuthError,
                    is GasPriceSyncResult.RateLimited -> Result.success()
                    is GasPriceSyncResult.TransientError -> {
                        Log.w(TAG, "Transient gas price sync failure, scheduling retry: ${result.message}")
                        Result.retry()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected gas price sync failure: ${e.message}", e)
                Result.retry()
            }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val container = AppContainer.from(applicationContext)
        executeSyncLogic {
            container.gasPriceSyncService.syncTodayWithTrialBackfill()
        }
    }
}
