package com.example.car_logger.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ComparisonBenchmarkDao {
    @Query("SELECT * FROM comparison_benchmarks ORDER BY carId ASC, sortOrder ASC")
    fun getAllBenchmarks(): Flow<List<ComparisonBenchmarkEntity>>

    @Query("SELECT * FROM comparison_benchmarks ORDER BY carId ASC, sortOrder ASC")
    suspend fun getAllBenchmarksList(): List<ComparisonBenchmarkEntity>

    @Query("SELECT * FROM comparison_benchmarks WHERE carId = :carId ORDER BY sortOrder ASC")
    fun getBenchmarksForCar(carId: String): Flow<List<ComparisonBenchmarkEntity>>

    @Query("SELECT * FROM comparison_benchmarks WHERE carId = :carId ORDER BY sortOrder ASC")
    suspend fun getBenchmarksListForCar(carId: String): List<ComparisonBenchmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBenchmark(benchmark: ComparisonBenchmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBenchmarks(benchmarks: List<ComparisonBenchmarkEntity>)

    @Query("DELETE FROM comparison_benchmarks WHERE id = :id")
    suspend fun deleteBenchmarkById(id: String)

    @Query("DELETE FROM comparison_benchmarks WHERE carId = :carId")
    suspend fun deleteBenchmarksForCar(carId: String)

    @Query("DELETE FROM comparison_benchmarks")
    suspend fun deleteAllBenchmarks()

    @Transaction
    suspend fun replaceBenchmarksForCar(
        carId: String,
        benchmarks: List<ComparisonBenchmarkEntity>
    ) {
        deleteBenchmarksForCar(carId)
        if (benchmarks.isNotEmpty()) {
            insertBenchmarks(benchmarks)
        }
    }
}
