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

class DailyOdometerSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "DailyOdometerWorker"

        suspend fun executeSyncLogic(
            isDailyPollEnabled: Boolean,
            syncAction: suspend () -> Unit
        ): Result {
            if (!isDailyPollEnabled) {
                return Result.success()
            }
            return try {
                syncAction()
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Nightly sync failed: ${e.message}", e)
                Result.retry()
            }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val container = AppContainer.from(applicationContext)
        val prefs = container.preferencesManager
        val carDao = container.carDao
        val syncService = container.odometerSyncService

        executeSyncLogic(
            isDailyPollEnabled = prefs.getDailyPollEnabled()
        ) {
            val entities = carDao.getAllCarsList()
            val models = entities.map { it.toModel() }
            syncService.syncDailyEndOfDay(models)
        }
    }
}
