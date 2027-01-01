package com.example.car_logger

import com.example.car_logger.data.local.dao.ComparisonBenchmarkDao
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Shared no-op base implementation of [ComparisonBenchmarkDao] for unit test fakes.
 */
internal open class StubComparisonBenchmarkDao : ComparisonBenchmarkDao {
    override fun getAllBenchmarks(): Flow<List<ComparisonBenchmarkEntity>> = MutableStateFlow(emptyList())
    override suspend fun getAllBenchmarksList(): List<ComparisonBenchmarkEntity> = emptyList()
    override fun getBenchmarksForCar(carId: String): Flow<List<ComparisonBenchmarkEntity>> = MutableStateFlow(emptyList())
    override suspend fun getBenchmarksListForCar(carId: String): List<ComparisonBenchmarkEntity> = emptyList()
    override suspend fun insertBenchmark(benchmark: ComparisonBenchmarkEntity) = Unit
    override suspend fun insertBenchmarks(benchmarks: List<ComparisonBenchmarkEntity>) = Unit
    override suspend fun deleteBenchmarkById(id: String) = Unit
    override suspend fun deleteBenchmarksForCar(carId: String) = Unit
    override suspend fun deleteAllBenchmarks() = Unit
}

/**
 * In-memory [ComparisonBenchmarkDao] fake backed by a [MutableStateFlow] for ViewModel and service tests.
 */
internal class FakeComparisonBenchmarkDao : ComparisonBenchmarkDao {
    val benchmarksFlow = MutableStateFlow<List<ComparisonBenchmarkEntity>>(emptyList())

    override fun getAllBenchmarks(): Flow<List<ComparisonBenchmarkEntity>> = benchmarksFlow.map { list ->
        list.sortedWith(compareBy<ComparisonBenchmarkEntity> { it.carId }.thenBy { it.sortOrder })
    }

    override suspend fun getAllBenchmarksList(): List<ComparisonBenchmarkEntity> = benchmarksFlow.value.sortedWith(compareBy<ComparisonBenchmarkEntity> { it.carId }.thenBy { it.sortOrder })

    override fun getBenchmarksForCar(carId: String): Flow<List<ComparisonBenchmarkEntity>> = benchmarksFlow.map { list -> list.filter { it.carId == carId }.sortedBy { it.sortOrder } }

    override suspend fun getBenchmarksListForCar(carId: String): List<ComparisonBenchmarkEntity> = benchmarksFlow.value.filter { it.carId == carId }.sortedBy { it.sortOrder }

    override suspend fun insertBenchmark(benchmark: ComparisonBenchmarkEntity) {
        benchmarksFlow.value = benchmarksFlow.value.filterNot { it.id == benchmark.id } + benchmark
    }

    override suspend fun insertBenchmarks(benchmarks: List<ComparisonBenchmarkEntity>) {
        val ids = benchmarks.map { it.id }.toSet()
        benchmarksFlow.value = benchmarksFlow.value.filterNot { it.id in ids } + benchmarks
    }

    override suspend fun deleteBenchmarkById(id: String) {
        benchmarksFlow.value = benchmarksFlow.value.filterNot { it.id == id }
    }

    override suspend fun deleteBenchmarksForCar(carId: String) {
        benchmarksFlow.value = benchmarksFlow.value.filterNot { it.carId == carId }
    }

    override suspend fun deleteAllBenchmarks() {
        benchmarksFlow.value = emptyList()
    }
}
