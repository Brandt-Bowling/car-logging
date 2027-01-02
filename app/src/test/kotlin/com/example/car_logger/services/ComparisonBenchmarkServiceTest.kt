package com.example.car_logger.services

import com.example.car_logger.FakeComparisonBenchmarkDao
import com.example.car_logger.StubCarDao
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.MultiBenchmarkComparisonCalculator
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.data.vehicle.ComparisonVehicleSelection
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.telemetry.TelemetryTestFixtures
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun addBenchmark_appendsContiguouslyMaterializesDefaultsAndRejectsDuplicates() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        val civic = com.example.car_logger.data.vehicle.ComparisonVehicleSelection(
            name = "Honda Civic 1.5L Turbo Sedan",
            mpg = 36f,
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.GAS
        )

        val firstAdd = service.addBenchmark("ev1", civic)
        assertEquals(BenchmarkMutationResult.UPDATED, firstAdd)

        val afterAdd = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(4, afterAdd.size)
        assertEquals(listOf(0, 1, 2, 3), afterAdd.map { it.sortOrder })
        assertEquals("Honda Civic 1.5L Turbo Sedan", afterAdd[3].name)
        assertEquals("Ford Explorer 2.3L EcoBoost AWD", carDao.car.comparisonVehicleName)

        // Duplicate with prefixed year and extra whitespace is rejected
        val duplicateAdd = service.addBenchmark(
            "ev1",
            civic.copy(name = "  2025 honda civic   1.5L turbo sedan ")
        )
        assertEquals(BenchmarkMutationResult.DUPLICATE, duplicateAdd)
        assertEquals(4, benchmarkDao.getBenchmarksListForCar("ev1").size)
    }

    @Test
    fun swapBenchmark_replacesInPlaceAndMirrorsSlotZero() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        service.applyPresetPack("ev1", ComparisonPresetPack.THREE_TIER_MIX)
        val initial = benchmarkDao.getBenchmarksListForCar("ev1")
        val slotZeroId = initial[0].id
        val slotOneId = initial[1].id

        val result = service.swapBenchmark(
            carId = "ev1",
            targetBenchmarkId = slotZeroId,
            selection = com.example.car_logger.data.vehicle.ComparisonVehicleSelection(
                name = "Chevrolet Tahoe 5.3L V8 4WD",
                mpg = 16f,
                year = 2025,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.GAS
            )
        )
        assertEquals(BenchmarkMutationResult.UPDATED, result)

        val updated = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(3, updated.size)
        assertEquals(listOf(0, 1, 2), updated.map { it.sortOrder })
        assertEquals(slotZeroId, updated[0].id)
        assertEquals("Chevrolet Tahoe 5.3L V8 4WD", updated[0].name)
        assertEquals(16f, updated[0].ratedMpg)
        assertEquals(slotOneId, updated[1].id)
        assertEquals("Chevrolet Tahoe 5.3L V8 4WD", carDao.car.comparisonVehicleName)
        assertEquals(16f, carDao.car.comparisonVehicleMpg)
    }

    @Test
    fun swapBenchmark_deduplicatesWhenChoosingVehicleAlreadyInAnotherSlot() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        service.applyPresetPack("ev1", ComparisonPresetPack.THREE_TIER_MIX)
        val initial = benchmarkDao.getBenchmarksListForCar("ev1")
        val slotZero = initial[0]
        val slotOne = initial[1]

        // Swap slot 0 to match slot 1 -> keeps slot 0 id/position, removes old slot 1, mirrors slot 0
        val result = service.swapBenchmark(
            carId = "ev1",
            targetBenchmarkId = slotZero.id,
            selection = com.example.car_logger.data.vehicle.ComparisonVehicleSelection(
                name = slotOne.name,
                mpg = slotOne.ratedMpg,
                year = slotOne.year,
                source = ComparisonVehicleSource.EPA_CATALOG,
                powertrain = ComparisonPowertrain.HYBRID
            )
        )
        assertEquals(BenchmarkMutationResult.UPDATED, result)

        val updated = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(2, updated.size)
        assertEquals(listOf(0, 1), updated.map { it.sortOrder })
        assertEquals(slotZero.id, updated[0].id)
        assertEquals(slotOne.name, updated[0].name)
        assertEquals(slotOne.name, carDao.car.comparisonVehicleName)
        assertEquals("HYBRID", carDao.car.comparisonVehiclePowertrain)
    }

    @Test
    fun removeBenchmark_reindexesPromotesSlotZeroAndGuardsMinimumOne() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        service.applyPresetPack("ev1", ComparisonPresetPack.COMMUTER)
        val initial = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(3, initial.size)

        // Remove slot 0 -> slot 1 promoted to slot 0 and mirrored to car
        assertEquals(BenchmarkMutationResult.UPDATED, service.removeBenchmark("ev1", initial[0].id))
        val afterFirst = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(2, afterFirst.size)
        assertEquals(listOf(0, 1), afterFirst.map { it.sortOrder })
        assertEquals("Toyota Prius FWD", afterFirst[0].name)
        assertEquals("Toyota Prius FWD", carDao.car.comparisonVehicleName)

        // Remove down to 1 -> allowed
        assertEquals(BenchmarkMutationResult.UPDATED, service.removeBenchmark("ev1", afterFirst[1].id))
        val single = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(1, single.size)

        // Remove last remaining -> blocked
        assertEquals(BenchmarkMutationResult.MINIMUM_ONE_REQUIRED, service.removeBenchmark("ev1", single[0].id))
        assertEquals(1, benchmarkDao.getBenchmarksListForCar("ev1").size)
    }

    @Test
    fun applyPresetPack_andResetToDefault_replaceLineupAndMirrorSlotZero() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        service.applyPresetPack("ev1", ComparisonPresetPack.SUV_AND_TRUCK)
        val suvTruck = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(4, suvTruck.size)
        assertEquals(listOf(0, 1, 2, 3), suvTruck.map { it.sortOrder })
        assertEquals("Chevrolet Tahoe 5.3L V8 4WD", suvTruck[0].name)
        assertEquals("Chevrolet Tahoe 5.3L V8 4WD", carDao.car.comparisonVehicleName)
        assertEquals("PHEV", suvTruck[3].powertrain)
        assertEquals(1.5f, suvTruck[3].electricMiPerKwh)

        service.applyPresetPack("ev1", ComparisonPresetPack.COMMUTER)
        val commuter = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(3, commuter.size)
        assertEquals("Honda Civic 1.5L Turbo Sedan", commuter[0].name)
        assertEquals("Toyota Prius Plug-in Hybrid PHEV FWD", commuter[2].name)
        assertEquals(3.8f, commuter[2].electricMiPerKwh)

        service.resetToDefault("ev1")
        val reset = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(3, reset.size)
        assertEquals(listOf("GAS", "HYBRID", "PHEV"), reset.map { it.powertrain })
        assertEquals("Ford Explorer 2.3L EcoBoost AWD", reset[0].name)
        assertEquals("Ford Explorer 2.3L EcoBoost AWD", carDao.car.comparisonVehicleName)
    }

    @Test
    fun addArchetype_picksNextUnaddedRepresentativeAndStopsWhenExhausted() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        val service = ComparisonBenchmarkService(carDao, benchmarkDao)

        service.resetToDefault("ev1")
        // Default already includes Explorer (GAS), RAV4 Hybrid (HYBRID), RAV4 Plug-in Hybrid PHEV AWD (PHEV)
        val addGas = service.addArchetype("ev1", ComparisonPowertrain.GAS)
        assertEquals(BenchmarkMutationResult.UPDATED, addGas)
        assertEquals("Honda Odyssey 3.5L V6 FWD", benchmarkDao.getBenchmarksListForCar("ev1").last().name)

        val addHev = service.addArchetype("ev1", ComparisonPowertrain.HYBRID)
        assertEquals(BenchmarkMutationResult.UPDATED, addHev)
        assertEquals("Toyota Prius FWD", benchmarkDao.getBenchmarksListForCar("ev1").last().name)

        val addPhev = service.addArchetype("ev1", ComparisonPowertrain.PHEV)
        assertEquals(BenchmarkMutationResult.UPDATED, addPhev)
        val lastPhev = benchmarkDao.getBenchmarksListForCar("ev1").last()
        assertEquals("Toyota Prius Plug-in Hybrid PHEV FWD", lastPhev.name)
        assertEquals(3.8f, lastPhev.electricMiPerKwh)

        // Exhaust remaining PHEV candidates
        var lastResult = BenchmarkMutationResult.UPDATED
        repeat(10) {
            lastResult = service.addArchetype("ev1", ComparisonPowertrain.PHEV)
        }
        assertEquals(BenchmarkMutationResult.NO_CANDIDATE_AVAILABLE, lastResult)
    }

    @Test
    fun allPresetPacksArchetypesAndDefaultLineup_matchBundledEpaCatalogAsset() {
        val assetFile = listOf(
            File("src/main/assets/epa_comparison_vehicles.json"),
            File("app/src/main/assets/epa_comparison_vehicles.json")
        ).firstOrNull { it.exists() }
        assertNotNull("Bundled EPA catalog asset should exist", assetFile)

        val mockClient = TelemetryTestFixtures.createMockClient { _, _ -> 500 to "{}" }
        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { assetFile!!.inputStream() },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = mockClient)
        )
        val catalogByKey = catalog.searchBundled("", limit = 2_000).associateBy { it.year to it.displayName }

        val benchmarkEntries = ComparisonPresetPack.entries.flatMap { pack ->
            ComparisonBenchmarkPresets.benchmarksForPack("test", pack)
        } + MultiBenchmarkComparisonCalculator.defaultLineupForCar("test")

        benchmarkEntries.forEach { benchmark ->
            val match = catalogByKey[benchmark.year to benchmark.name]
            assertNotNull("Expected catalog match for ${benchmark.year} ${benchmark.name}", match)
            assertEquals("MPG mismatch for ${benchmark.name}", match!!.combinedMpg, benchmark.ratedMpg, 0.001f)
            assertEquals(
                "electricMiPerKwh mismatch for ${benchmark.name}",
                match.electricMiPerKwh,
                benchmark.electricMiPerKwh
            )
        }

        ComparisonBenchmarkPresets.allArchetypeSelections().forEach { selection ->
            val match = catalogByKey[selection.year to selection.name]
            assertNotNull("Expected catalog match for archetype ${selection.year} ${selection.name}", match)
            assertEquals("MPG mismatch for archetype ${selection.name}", match!!.combinedMpg, selection.mpg, 0.001f)
            assertEquals(
                "electricMiPerKwh mismatch for archetype ${selection.name}",
                match.electricMiPerKwh,
                selection.electricMiPerKwh
            )
        }
    }

    @Test
    fun comparisonBenchmarkNormalization_sanitizesNonFiniteAndZeroMpgAndNullsNonPhevElectricEfficiency() {
        val badValues = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -5f, 0f)
        badValues.forEach { badMpg ->
            val raw = ComparisonBenchmark(
                id = "b_bad",
                carId = "ev1",
                sortOrder = 0,
                name = "  Test Car  ",
                year = 0,
                source = ComparisonVehicleSource.CUSTOM,
                powertrain = ComparisonPowertrain.GAS,
                ratedMpg = badMpg,
                electricMiPerKwh = 3.0f
            )
            val normalized = raw.normalized()
            assertEquals("Test Car", normalized.name)
            assertNull(normalized.year)
            assertEquals(WinterMpgDegradationCalculator.MIN_EFFECTIVE_MPG, normalized.ratedMpg, 0.001f)
            assertNull(normalized.electricMiPerKwh)

            val roundTripped = ComparisonBenchmarkEntity.fromModel(raw).toModel()
            assertEquals(WinterMpgDegradationCalculator.MIN_EFFECTIVE_MPG, roundTripped.ratedMpg, 0.001f)
            assertNull(roundTripped.electricMiPerKwh)
        }

        val phev = ComparisonBenchmark(
            id = "b_phev",
            carId = "ev1",
            sortOrder = 0,
            name = "RAV4 PHEV",
            year = 2025,
            source = ComparisonVehicleSource.EPA_CATALOG,
            powertrain = ComparisonPowertrain.PHEV,
            ratedMpg = 38f,
            electricMiPerKwh = 2.7f
        )
        assertEquals(2.7f, phev.normalized().electricMiPerKwh!!, 0.001f)
        assertEquals(2.7f, ComparisonBenchmarkEntity.fromModel(phev).toModel().electricMiPerKwh!!, 0.001f)
    }

    @Test
    fun updatePrimaryWinterSettings_runsInTransactionMaterializesSlotZeroAndNullsNonPhevElectricEfficiency() = runTest {
        val carDao = RecordingCarDao(sampleEv())
        val benchmarkDao = FakeComparisonBenchmarkDao()
        var txCount = 0
        val service = ComparisonBenchmarkService(
            carDao = carDao,
            comparisonBenchmarkDao = benchmarkDao,
            runInTransaction = { block ->
                txCount++
                block()
            }
        )

        // Unconfigured EV with empty comparison_benchmarks materializes default lineup in one transaction.
        service.updatePrimaryWinterSettings(
            carId = "ev1",
            powertrain = ComparisonPowertrain.PHEV,
            winterLossPct = 18f
        )
        assertEquals(1, txCount)
        val materialized = benchmarkDao.getBenchmarksListForCar("ev1")
        assertEquals(3, materialized.size)
        assertEquals("PHEV", materialized[0].powertrain)
        assertEquals(
            WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH,
            materialized[0].electricMiPerKwh!!,
            0.001f
        )
        assertEquals(18f, materialized[0].customWinterLossPct!!, 0.001f)
        assertEquals("PHEV", carDao.car.comparisonVehiclePowertrain)

        // Switching slot 0 away from PHEV nulls electricMiPerKwh.
        service.updatePrimaryWinterSettings(
            carId = "ev1",
            powertrain = ComparisonPowertrain.HYBRID,
            winterLossPct = 20f
        )
        assertEquals(2, txCount)
        val updated = benchmarkDao.getBenchmarksListForCar("ev1")[0]
        assertEquals("HYBRID", updated.powertrain)
        assertNull(updated.electricMiPerKwh)
        assertEquals("HYBRID", carDao.car.comparisonVehiclePowertrain)

        // Legacy car with comparisonVehicleMpg and empty benchmarks also materializes slot 0.
        val legacyCar = sampleEv("ev_legacy").copy(
            comparisonVehicleName = "2022 Honda Civic",
            comparisonVehicleMpg = 36f,
            comparisonVehicleYear = 2022,
            comparisonVehicleSource = "EPA",
            comparisonVehiclePowertrain = "GAS"
        )
        val legacyCarDao = RecordingCarDao(legacyCar)
        val legacyBenchmarkDao = FakeComparisonBenchmarkDao()
        val legacyService = ComparisonBenchmarkService(legacyCarDao, legacyBenchmarkDao)
        legacyService.updatePrimaryWinterSettings(
            carId = "ev_legacy",
            powertrain = ComparisonPowertrain.HYBRID,
            winterLossPct = 22f
        )
        val legacyLineup = legacyBenchmarkDao.getBenchmarksListForCar("ev_legacy")
        assertEquals(2, legacyLineup.size)
        val legacySlotZero = legacyLineup[0]
        assertTrue(legacySlotZero.name.contains("Honda Civic"))
        assertEquals(36f, legacySlotZero.ratedMpg, 0.001f)
        assertEquals("HYBRID", legacySlotZero.powertrain)
        assertNull(legacySlotZero.electricMiPerKwh)
        assertEquals(22f, legacySlotZero.customWinterLossPct!!, 0.001f)
    }
}
