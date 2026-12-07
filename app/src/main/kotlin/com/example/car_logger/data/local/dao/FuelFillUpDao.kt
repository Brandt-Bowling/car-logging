package com.example.car_logger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FuelFillUpDao {
    @Query("SELECT * FROM fuel_fill_ups ORDER BY timestampMs DESC, odometer DESC")
    fun getAllFillUps(): Flow<List<FuelFillUpEntity>>

    @Query("SELECT * FROM fuel_fill_ups ORDER BY timestampMs DESC, odometer DESC")
    suspend fun getAllFillUpsList(): List<FuelFillUpEntity>

    @Query("SELECT * FROM fuel_fill_ups WHERE carId = :carId ORDER BY timestampMs DESC, odometer DESC")
    fun getFillUpsForCar(carId: String): Flow<List<FuelFillUpEntity>>

    @Query("SELECT * FROM fuel_fill_ups WHERE id = :id LIMIT 1")
    suspend fun getFillUpById(id: String): FuelFillUpEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFillUp(fillUp: FuelFillUpEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFillUps(fillUps: List<FuelFillUpEntity>)

    @Query("DELETE FROM fuel_fill_ups WHERE id = :id")
    suspend fun deleteFillUpById(id: String)

    @Query("DELETE FROM fuel_fill_ups")
    suspend fun deleteAllFillUps()
}
