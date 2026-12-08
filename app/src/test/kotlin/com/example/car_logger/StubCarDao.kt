package com.example.car_logger

import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.entity.CarEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Shared no-op base implementation of [CarDao] for unit test fakes so adding or changing
 * queries on [CarDao] does not force boilerplate updates across unrelated test classes.
 */
internal open class StubCarDao : CarDao {
    override fun getAllCars(): Flow<List<CarEntity>> = emptyFlow()
    override suspend fun getAllCarsList(): List<CarEntity> = emptyList()
    override suspend fun getCarById(carId: String): CarEntity? = null
    override fun observeCarById(carId: String): Flow<CarEntity?> = emptyFlow()
    override suspend fun insertCar(car: CarEntity) = Unit
    override suspend fun insertCars(cars: List<CarEntity>) = Unit
    override suspend fun updateCar(car: CarEntity) = Unit
    override suspend fun toggleArchive(carId: String) = Unit
    override suspend fun updateOdometer(carId: String, odometer: Int) = Unit
    override suspend fun updateOdometerFromTelemetry(
        carId: String,
        odometer: Int,
        provider: String,
        status: String,
        syncTime: Long
    ) = Unit
    override suspend fun updateTelemetryStatus(carId: String, provider: String, status: String) = Unit
    override suspend fun updateDriveFolder(carId: String, folderId: String?, folderName: String?) = Unit
    override suspend fun updateComparisonVehicle(
        carId: String,
        name: String?,
        mpg: Float?,
        year: Int?,
        source: String?,
        powertrain: String?,
        winterLossPct: Float?
    ) = Unit
    override suspend fun updateComparisonWinterSettings(
        carId: String,
        powertrain: String?,
        winterLossPct: Float?
    ) = Unit
    override suspend fun deleteCar(car: CarEntity) = Unit
    override suspend fun deleteCarById(carId: String) = Unit
    override suspend fun deleteAllCars() = Unit
    override suspend fun getCarCount(): Int = 0
}
