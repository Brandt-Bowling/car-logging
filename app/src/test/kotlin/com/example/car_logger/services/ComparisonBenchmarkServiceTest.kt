package com.example.car_logger.services

import com.example.car_logger.FakeComparisonBenchmarkDao
import com.example.car_logger.StubCarDao
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComparisonBenchmarkServiceTest {

    private class RecordingCarDao(initialCar: CarEntity) : StubCarDao() {
        var car: CarEntity = initialCar

        override suspend fun getCarById(carId: String): CarEntity? = car.takeIf { it.id == carId }

        override suspend fun updateComparisonVehicle(
            carId: String,
            name: String?,
            mpg: Float?,
            year: Int?,
            source: String?,
            powertrain: String?,
            winterLossPct: Float?
        ) {
            if (car.id == carId) {
                car = car.copy(
                    comparisonVehicleName = name,
                    comparisonVehicleMpg = mpg,
                    comparisonVehicleYear = year,
                    comparisonVehicleSource = source,
                    comparisonVehiclePowertrain = powertrain,
                    comparisonVehicleWinterLossPct = winterLossPct
                )
            }
        }

        override suspend fun updateComparisonWinterSettings(
            carId: String,
            powertrain: String?,
            winterLossPct: Float?
        ) {
            if (car.id == carId) {
                car = car.copy(
                    comparisonVehiclePowertrain = powertrain,
                    comparisonVehicleWinterLossPct = winterLossPct
                )
            }
        }
    }

    private fun sampleEv(id: String = "ev1") = CarEntity(
        id = id,
        make = "Tesla",
        model = "Model 3",
        year = 2024,
        isEv = true
    )

    @Test
    fun saveOrderedBenchmarks_normalizesSortOrderAndMirrorsSlotZeroOntoCar() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        val lineup = listOf(
            ComparisonBenchmark(
                id = "b_ice",
                carId = "ev1",
                sortOrder = 9,
                name = "Explorer 2.3L EcoBoost AWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.GAS,
                ratedMpg = 23f,
                customWinterLossPct = 75f
            ),
            ComparisonBenchmark(
                id = "b_hev",
                carId = "ev1",
                sortOrder = 4,
                name = "Escape HEV FWD",
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.HYBRID,
                ratedMpg = 39f
            )
        )

        service.saveOrderedBenchmarks("ev1", lineup)

        val stored = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(listOf(0, 1), stored.map { it.sortOrder })
        assertEquals(listOf("b_ice", "b_hev"), stored.map { it.id })
        assertEquals(60f, stored[0].customWinterLossPct)

        assertEquals("Explorer 2.3L EcoBoost AWD", carDao.car.comparisonVehicleName)
        assertEquals(23f, carDao.car.comparisonVehicleMpg)
        assertEquals(2025, carDao.car.comparisonVehicleYear)
        assertEquals("EPA_CATALOG", carDao.car.comparisonVehicleSource)
        assertEquals("GAS", carDao.car.comparisonVehiclePowertrain)
        assertEquals(60f, carDao.car.comparisonVehicleWinterLossPct)
    }

    @Test
    fun setPrimaryBenchmark_preservesSecondaryBenchmarksAndUpdatesSlotZero() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        service.saveOrderedBenchmarks(
            carId = "ev1",
            benchmarks = listOf(
                ComparisonBenchmark(
                    id = "b0",
                    carId = "ev1",
                    sortOrder = 0,
                    name = "Explorer",
                    year = 2025,
                    source = ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = ComparisonPowertrain.GAS,
                    ratedMpg = 23f
                ),
                ComparisonBenchmark(
                    id = "b1",
                    carId = "ev1",
                    sortOrder = 1,
                    name = "RAV4 Hybrid",
                    year = 2025,
                    source = ComparisonVehicleSource.EPA_CATALOG,
                    powertrain = ComparisonPowertrain.HYBRID,
                    ratedMpg = 40f
                )
            )
        )

        service.setPrimaryBenchmark(
            PrimaryBenchmarkRequest(
                carId = "ev1",
                name = "2022 Toyota Camry",
                mpg = 32.5f,
                year = 2022,
                rawSource = "EPA",
                powertrain = ComparisonPowertrain.GAS,
                winterLossPct = 14f
            )
        )

        val stored = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(2, stored.size)
        assertEquals("b0", stored[0].id)
        assertEquals("2022 Toyota Camry", stored[0].name)
        assertEquals("EPA_CATALOG", stored[0].source)
        assertEquals(14f, stored[0].customWinterLossPct)
        assertEquals("b1", stored[1].id)
        assertEquals("RAV4 Hybrid", stored[1].name)

        // Legacy car column preserves raw source value for backward compatibility
        assertEquals("EPA", carDao.car.comparisonVehicleSource)
        assertEquals("2022 Toyota Camry", carDao.car.comparisonVehicleName)
    }

    @Test
    fun updatePrimaryWinterSettingsAndClear_syncSlotZeroAndClearBenchmarks() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        service.setPrimaryBenchmark(
            PrimaryBenchmarkRequest(
                carId = "ev1",
                name = "Escape HEV FWD",
                mpg = 39f,
                year = 2025,
                rawSource = "EPA_CATALOG",
                powertrain = ComparisonPowertrain.HYBRID,
                winterLossPct = 20f
            )
        )
        service.updatePrimaryWinterSettings(
            carId = "ev1",
            powertrain = ComparisonPowertrain.GAS,
            winterLossPct = 15f
        )

        val updated = benchmarkDao.getBenchmarksListForCar("ev1").single()
        assertEquals("GAS", updated.powertrain)
        assertEquals(15f, updated.customWinterLossPct)
        assertEquals("GAS", carDao.car.comparisonVehiclePowertrain)
        assertEquals(15f, carDao.car.comparisonVehicleWinterLossPct)

        service.clearBenchmarks("ev1")
        assertEquals(emptyList<Any>(), benchmarkDao.getBenchmarksListForCar("ev1"))
        assertNull(carDao.car.comparisonVehicleName)
        assertNull(carDao.car.comparisonVehicleMpg)
        assertNull(carDao.car.comparisonVehicleYear)
        assertNull(carDao.car.comparisonVehicleSource)
        assertNull(carDao.car.comparisonVehiclePowertrain)
        assertNull(carDao.car.comparisonVehicleWinterLossPct)
    }

    @Test
    fun updateBenchmarkEvSharePct_clampsPersistedRowAndMaterializesVirtualDefaultLineup() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        // Adjusting a virtual default PHEV row materializes the 3-tier default lineup into Room
        service.updateBenchmarkEvSharePct(
            carId = "ev1",
            benchmarkId = "default_ev1_phev",
            evMileSharePct = 80
        )
        val materialized = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(3, materialized.size)
        assertEquals(80, materialized[2].evMileSharePct)
        assertEquals("default_ev1_phev", materialized[2].id)
        // Slot 0 mirrored onto car
        assertEquals("GAS", carDao.car.comparisonVehiclePowertrain)

        // Clamp above 100 and below 0 on persisted benchmark
        service.updateBenchmarkEvSharePct("ev1", "default_ev1_phev", 130)
        assertEquals(100, benchmarkDao.getBenchmarksListForCar("ev1")[2].evMileSharePct)

        service.updateBenchmarkEvSharePct("ev1", "default_ev1_phev", -15)
        assertEquals(0, benchmarkDao.getBenchmarksListForCar("ev1")[2].evMileSharePct)
    }
}
