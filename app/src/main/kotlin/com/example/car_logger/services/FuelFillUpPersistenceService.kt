package com.example.car_logger.services

import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.FuelFillUpDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.FuelFillUp

/**
 * Shared persistence coordinator for Fuel Fill-Up save/delete, odometer log synchronization,
 * and local receipt attachment cleanup across ViewModels.
 */
internal class FuelFillUpPersistenceService(
    private val carDao: CarDao,
    private val fuelFillUpDao: FuelFillUpDao,
    private val odometerLogDao: OdometerLogDao,
    private val localReceiptAttachmentRepository: LocalReceiptAttachmentRepository
) {

    suspend fun saveFillUp(fillUp: FuelFillUp) {
        val previous = fuelFillUpDao.getFillUpById(fillUp.id)
        if (previous != null &&
            !previous.localReceiptPath.isNullOrBlank() &&
            previous.localReceiptPath != fillUp.localReceiptPath
        ) {
            localReceiptAttachmentRepository.deleteReceipt(previous.localReceiptPath)
        }
        fuelFillUpDao.insertFillUp(FuelFillUpEntity.fromModel(fillUp))

        val odo = fillUp.odometer
        val logId = fuelOdometerLogId(fillUp.id)
        if (odo != null && odo > 0) {
            val car = carDao.getCarById(fillUp.carId)
            if (car != null && (car.odometer == null || odo > car.odometer)) {
                carDao.updateOdometer(fillUp.carId, odo)
            }
            odometerLogDao.insertLog(
                OdometerLogEntity(
                    id = logId,
                    carId = fillUp.carId,
                    odometer = odo,
                    timestamp = fillUp.timestampMs,
                    source = "FUEL"
                )
            )
        } else {
            odometerLogDao.deleteLogById(logId)
        }
    }

    suspend fun deleteFillUp(fillUpId: String) {
        val existing = fuelFillUpDao.getFillUpById(fillUpId)
        fuelFillUpDao.deleteFillUpById(fillUpId)
        odometerLogDao.deleteLogById(fuelOdometerLogId(fillUpId))
        localReceiptAttachmentRepository.deleteReceipt(existing?.localReceiptPath)
    }

    companion object {
        fun fuelOdometerLogId(fillUpId: String): String = "fuel_$fillUpId"
    }
}
