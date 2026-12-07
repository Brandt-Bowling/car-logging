package com.example.car_logger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GasPriceSnapshotDao {

    @Query("SELECT * FROM gas_price_snapshots ORDER BY epochDay DESC")
    fun getAllSnapshots(): Flow<List<GasPriceSnapshotEntity>>

    @Query("SELECT * FROM gas_price_snapshots ORDER BY epochDay DESC")
    suspend fun getAllSnapshotsList(): List<GasPriceSnapshotEntity>

    @Query("SELECT * FROM gas_price_snapshots ORDER BY epochDay DESC LIMIT :limit")
    fun getRecentSnapshots(limit: Int = 7): Flow<List<GasPriceSnapshotEntity>>

    @Query("SELECT * FROM gas_price_snapshots ORDER BY epochDay DESC LIMIT 1")
    suspend fun getLatestSnapshot(): GasPriceSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(snapshot: GasPriceSnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshots(snapshots: List<GasPriceSnapshotEntity>)

    @Query("DELETE FROM gas_price_snapshots")
    suspend fun deleteAllSnapshots()
}
