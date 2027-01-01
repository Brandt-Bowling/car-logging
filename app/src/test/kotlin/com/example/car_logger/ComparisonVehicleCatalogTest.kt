package com.example.car_logger

import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.services.FuelEconomyApiClient
import com.example.car_logger.services.FuelEconomyApiException
import com.example.car_logger.telemetry.TelemetryTestFixtures
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparisonVehicleCatalogTest {

    private val sampleCatalogJson = """
        [
          {"year": 2024, "make": "Ford", "model": "Escape", "trim": "HEV FWD", "combinedMpg": 39.0},
          {"year": 2024, "make": "Ford", "model": "Escape", "trim": "HEV AWD", "combinedMpg": 39.0},
          {"year": 2024, "make": "Ford", "model": "Escape", "trim": "1.5L EcoBoost FWD", "combinedMpg": 30.0},
          {"year": 2024, "make": "Honda", "model": "Odyssey", "trim": "3.5L V6", "combinedMpg": 22.0},
          {"year": 2024, "make": "Chevrolet", "model": "Equinox", "trim": "1.5L Turbo FWD", "combinedMpg": 28.0},
          {"year": 2023, "make": "Toyota", "model": "RAV4 Hybrid", "trim": "AWD", "combinedMpg": 39.0}
        ]
    """.trimIndent()

    @Test
    fun searchBundledMatchesMultiTokenQueriesAndHybridHevAlias() = runTest {
        val mockClient = TelemetryTestFixtures.createMockClient { _, _ -> 500 to "{}" }
        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { ByteArrayInputStream(sampleCatalogJson.toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = mockClient)
        )

        val escapeHybridResults = catalog.searchBundled("Escape Hybrid")
        assertEquals(2, escapeHybridResults.size)
        assertTrue(escapeHybridResults.all { it.make == "Ford" && it.model == "Escape" })
        assertTrue(escapeHybridResults.any { it.trim == "HEV FWD" && it.combinedMpg == 39.0f })
        assertTrue(escapeHybridResults.any { it.trim == "HEV AWD" && it.combinedMpg == 39.0f })

        val odysseyResults = catalog.searchBundled("odyssey")
        assertEquals(1, odysseyResults.size)
        assertEquals(2024, odysseyResults.first().year)
        assertEquals("Honda", odysseyResults.first().make)
        assertEquals(22.0f, odysseyResults.first().combinedMpg, 0.001f)

        // Word-boundary check: "hev" must match "HEV" / "Hybrid", not substring "Chevy"/"Chevrolet"
        val hevResults = catalog.searchBundled("hev")
        assertEquals(3, hevResults.size)
        assertTrue(hevResults.none { it.make == "Chevrolet" })

        // Year + model multi-token
        val yearScoped = catalog.searchBundled("2023 rav4")
        assertEquals(1, yearScoped.size)
        assertEquals("RAV4 Hybrid", yearScoped.first().model)

        // Limit respected on blank query
        val limited = catalog.searchBundled("", limit = 2)
        assertEquals(2, limited.size)
    }

    @Test
    fun liveCascadingLookupFetchesYearsMakesModelsOptionsAndVehicleDetailWithAcceptJson() = runTest {
        val requestedUrls = mutableListOf<String>()
        val acceptHeaders = mutableListOf<String?>()

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                requestedUrls.add(url)
                acceptHeaders.add(req.header("Accept"))

                val body = when {
                    url.endsWith("/vehicle/menu/year") -> """
                        {"menuItem":[{"text":"2026","value":"2026"},{"text":"2025","value":"2025"}]}
                    """.trimIndent()
                    url.contains("/vehicle/menu/make?year=2025") -> """
                        {"menuItem":[{"text":"Ford","value":"Ford"},{"text":"Honda","value":"Honda"}]}
                    """.trimIndent()
                    url.contains("/vehicle/menu/model?year=2025&make=Ford") -> """
                        {"menuItem":[{"text":"Escape Hybrid","value":"Escape Hybrid"},{"text":"F-150","value":"F-150"}]}
                    """.trimIndent()
                    url.contains("/vehicle/menu/options?year=2025&make=Ford&model=Escape%20Hybrid") -> """
                        {"menuItem":[{"text":"Auto (AV-S8), 4 cyl, 2.5 L, FWD","value":"47999"}]}
                    """.trimIndent()
                    url.endsWith("/vehicle/47999") -> """
                        {
                          "id": "47999",
                          "year": "2025",
                          "make": "Ford",
                          "model": "Escape Hybrid",
                          "comb08": "39",
                          "trany": "Automatic (variable gear ratios)",
                          "drive": "Front-Wheel Drive",
                          "VClass": "Small Sport Utility Vehicle 2WD",
                          "atvType": "Hybrid"
                        }
                    """.trimIndent()
                    url.endsWith("/vehicle/48000") -> """
                        {
                          "id": "48000",
                          "year": "2025",
                          "make": "Mazda",
                          "model": "CX-90",
                          "comb08": "25",
                          "atvType": "Mild Hybrid"
                        }
                    """.trimIndent()
                    else -> """{"error":"Unexpected URL: $url"}"""
                }
                val code = if (body.contains("Unexpected URL")) 404 else 200
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = mockClient)
        )

        val years = catalog.fetchLiveYears().getOrThrow()
        assertEquals(listOf(2026, 2025), years)

        val makes = catalog.fetchLiveMakes(2025).getOrThrow()
        assertEquals(listOf("Ford", "Honda"), makes)

        val models = catalog.fetchLiveModels(2025, "Ford").getOrThrow()
        assertEquals(listOf("Escape Hybrid", "F-150"), models)

        val options = catalog.fetchLiveOptions(2025, "Ford", "Escape Hybrid").getOrThrow()
        assertEquals(1, options.size)
        assertEquals("47999", options.first().value)
        assertEquals("Auto (AV-S8), 4 cyl, 2.5 L, FWD", options.first().text)

        val detail = catalog.fetchLiveVehicleDetail(options.first().value).getOrThrow()
        assertNotNull(detail)
        assertEquals(2025, detail!!.year)
        assertEquals("Ford", detail.make)
        assertEquals("Escape Hybrid", detail.model)
        assertEquals(39.0f, detail.combinedMpg, 0.001f)
        assertEquals("Automatic (variable gear ratios)", detail.transmission)
        assertEquals("Front-Wheel Drive", detail.drive)
        assertEquals("Small Sport Utility Vehicle 2WD", detail.vehicleClass)
        assertEquals("Hybrid", detail.atvType)
        assertEquals(ComparisonPowertrain.HYBRID, detail.inferredPowertrain)

        val mildHybridDetail = catalog.fetchLiveVehicleDetail("48000").getOrThrow()
        assertNotNull(mildHybridDetail)
        assertEquals("Mild Hybrid", mildHybridDetail!!.atvType)
        assertEquals(ComparisonPowertrain.GAS, mildHybridDetail.inferredPowertrain)

        assertEquals(6, acceptHeaders.size)
        assertTrue(acceptHeaders.all { it == "application/json" })
    }

    @Test
    fun singleItemJsonObjectAndNullOrMissingMenuItemAreParsedDefensively() = runTest {
        val mockClient = TelemetryTestFixtures.createMockClient { url, _ ->
            when {
                url.endsWith("/vehicle/menu/year") ->
                    200 to """{"menuItem":{"text":"2026","value":"2026"}}"""
                url.contains("/vehicle/menu/make?year=2026") ->
                    200 to """{"menuItem":{"text":"Honda","value":"Honda"}}"""
                url.contains("/vehicle/menu/model?year=2026&make=Honda") ->
                    200 to """{"menuItem":null}"""
                url.contains("/vehicle/menu/options?year=2026&make=Honda&model=Odyssey") ->
                    200 to """{}"""
                else -> 404 to """{}"""
            }
        }

        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = mockClient)
        )

        assertEquals(listOf(2026), catalog.fetchLiveYears().getOrThrow())
        assertEquals(listOf("Honda"), catalog.fetchLiveMakes(2026).getOrThrow())
        assertTrue(catalog.fetchLiveModels(2026, "Honda").getOrThrow().isEmpty())
        assertTrue(catalog.fetchLiveOptions(2026, "Honda", "Odyssey").getOrThrow().isEmpty())
    }

    @Test
    fun httpErrorsNetworkFailuresAndCancellationAreHandledGracefully() = runTest {
        val errorClient = TelemetryTestFixtures.createMockClient { url, _ ->
            when {
                url.endsWith("/vehicle/menu/year") -> 503 to """{"error":"Service Unavailable"}"""
                url.endsWith("/vehicle/404") -> 404 to """{}"""
                url.contains("/vehicle/menu/make") -> 200 to """not-valid-json"""
                else -> 500 to ""
            }
        }

        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = errorClient)
        )

        val yearsResult = catalog.fetchLiveYears()
        assertTrue(yearsResult.isFailure)
        val yearsEx = yearsResult.exceptionOrNull() as? FuelEconomyApiException
        assertNotNull(yearsEx)
        assertEquals(503, yearsEx?.httpCode)

        val notFoundVehicle = catalog.fetchLiveVehicleDetail("404")
        assertTrue(notFoundVehicle.isSuccess)
        assertNull(notFoundVehicle.getOrThrow())

        val invalidJsonMakes = catalog.fetchLiveMakes(2026)
        assertTrue(invalidJsonMakes.isFailure)
        assertTrue(invalidJsonMakes.exceptionOrNull() is FuelEconomyApiException)

        val offlineClient = OkHttpClient.Builder()
            .addInterceptor { throw IOException("Network unreachable") }
            .build()
        val offlineCatalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = offlineClient)
        )
        val offlineResult = offlineCatalog.fetchLiveYears()
        assertTrue(offlineResult.isFailure)
        assertTrue(offlineResult.exceptionOrNull() is FuelEconomyApiException)

        val cancellingClient = OkHttpClient.Builder()
            .addInterceptor { throw CancellationException("cancelled") }
            .build()
        val cancellingCatalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = cancellingClient)
        )
        var cancelledRethrown = false
        try {
            cancellingCatalog.fetchLiveYears()
        } catch (_: CancellationException) {
            cancelledRethrown = true
        }
        assertTrue(cancelledRethrown)
    }

    @Test
    fun bundledAssetParsesAndContainsRequiredBenchmarkVehicles() {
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

        val allPreview = catalog.searchBundled("", limit = 1000)
        assertTrue("Expected at least 250 vehicles, found ${allPreview.size}", allPreview.size >= 250)

        val escapeHybrid2024 = catalog.searchBundled("2024 Escape Hybrid")
        assertTrue(escapeHybrid2024.any { it.trim == "HEV FWD" && it.combinedMpg == 39.0f })
        assertTrue(escapeHybrid2024.any { it.trim == "HEV AWD" && it.combinedMpg == 39.0f })
        assertTrue(escapeHybrid2024.all { it.inferredPowertrain == ComparisonPowertrain.HYBRID })

        val escapeGas2024 = catalog.searchBundled("2024 Ford Escape EcoBoost")
        assertTrue(escapeGas2024.isNotEmpty())
        assertTrue(escapeGas2024.all { it.inferredPowertrain == ComparisonPowertrain.GAS })

        val odyssey2024 = catalog.searchBundled("2024 Honda Odyssey")
        assertTrue(odyssey2024.any { it.year == 2024 && it.combinedMpg == 22.0f })
        assertTrue(odyssey2024.all { it.inferredPowertrain == ComparisonPowertrain.GAS })

        val chevyGas = allPreview.filter {
            it.make.equals("Chevrolet", ignoreCase = true) &&
                !it.model.contains("hybrid", ignoreCase = true) &&
                !it.trim.contains("hybrid", ignoreCase = true) &&
                !it.trim.contains("eray", ignoreCase = true)
        }
        assertTrue(chevyGas.isNotEmpty())
        assertTrue(chevyGas.all { it.inferredPowertrain == ComparisonPowertrain.GAS })

        val mildHybrids = catalog.searchBundled("Mild Hybrid")
        assertTrue(mildHybrids.all { it.inferredPowertrain == ComparisonPowertrain.GAS })

        val phevs = catalog.searchBundled("phev")
        assertTrue("Expected at least 6 PHEV entries, found ${phevs.size}", phevs.size >= 6)
        assertTrue(phevs.all { it.inferredPowertrain == ComparisonPowertrain.PHEV })
        assertTrue(phevs.any { it.make == "Toyota" && it.model.contains("RAV4", ignoreCase = true) && it.combinedMpg == 38.0f && it.electricMiPerKwh != null })
        assertTrue(phevs.any { it.make == "Toyota" && it.model.contains("Prius", ignoreCase = true) && it.electricMiPerKwh != null })
        assertTrue(phevs.any { it.make == "Jeep" && it.model.contains("Wrangler 4xe", ignoreCase = true) && it.electricMiPerKwh != null })
        assertTrue(phevs.any { it.make == "Hyundai" && it.model.contains("Tucson", ignoreCase = true) && it.electricMiPerKwh != null })
        assertTrue(phevs.any { it.make == "Kia" && it.model.contains("Sportage", ignoreCase = true) && it.electricMiPerKwh != null })
        assertTrue(phevs.any { it.make == "Ford" && it.model.contains("Escape", ignoreCase = true) && it.electricMiPerKwh != null })

        val plugInResults = catalog.searchBundled("plug-in")
        assertTrue(plugInResults.size >= 5)
        assertTrue(plugInResults.all { it.inferredPowertrain == ComparisonPowertrain.PHEV })
        val pluginNoHyphen = catalog.searchBundled("plugin")
        assertTrue(pluginNoHyphen.size >= 5)
        assertTrue(catalog.searchBundled("4xe").any { it.make == "Jeep" })
        assertTrue(catalog.searchBundled("prime").any { it.make == "Toyota" })
    }

    @Test
    fun fetchVehicleDetailParsesCombEIntoElectricMiPerKwhDefensively() = runTest {
        val mockClient = TelemetryTestFixtures.createMockClient { url, _ ->
            when {
                url.endsWith("/vehicle/50001") -> 200 to """
                    {
                      "id": "50001",
                      "year": "2025",
                      "make": "Toyota",
                      "model": "RAV4 Plug-in Hybrid",
                      "comb08": "38",
                      "combE": "36",
                      "drive": "All-Wheel Drive",
                      "atvType": "Plug-in Hybrid"
                    }
                """.trimIndent()
                url.endsWith("/vehicle/50002") -> 200 to """
                    {
                      "id": "50002",
                      "year": "2025",
                      "make": "Jeep",
                      "model": "Wrangler 4xe",
                      "comb08": "20",
                      "atvType": "Plug-in Hybrid"
                    }
                """.trimIndent()
                url.endsWith("/vehicle/50003") -> 200 to """
                    {
                      "id": "50003",
                      "year": "2025",
                      "make": "Ford",
                      "model": "Escape Plug-in Hybrid",
                      "comb08": "40",
                      "combE": "0",
                      "atvType": "Plug-in Hybrid"
                    }
                """.trimIndent()
                url.endsWith("/vehicle/50004") -> 200 to """
                    {
                      "id": "50004",
                      "year": "2025",
                      "make": "Kia",
                      "model": "Sportage Plug-in Hybrid",
                      "comb08": "35",
                      "combE": "not-a-number",
                      "atvType": "Plug-in Hybrid"
                    }
                """.trimIndent()
                url.endsWith("/vehicle/50005") -> 200 to """
                    {
                      "id": "50005",
                      "year": "2025",
                      "make": "Hyundai",
                      "model": "Tucson Plug-in Hybrid",
                      "comb08": "35",
                      "combE": "-20",
                      "atvType": "Plug-in Hybrid"
                    }
                """.trimIndent()
                url.endsWith("/vehicle/50006") -> 200 to """
                    {
                      "id": "50006",
                      "year": "2025",
                      "make": "Hyundai",
                      "model": "Tucson Plug-in Hybrid",
                      "comb08": "35",
                      "combE": "NaN",
                      "atvType": "Plug-in Hybrid"
                    }
                """.trimIndent()
                else -> 404 to "{}"
            }
        }
        val catalog = ComparisonVehicleCatalog(
            bundledEntriesLoader = { ByteArrayInputStream("[]".toByteArray()) },
            fuelEconomyClient = FuelEconomyApiClient(httpClient = mockClient)
        )

        val valid = catalog.fetchLiveVehicleDetail("50001").getOrThrow()!!
        assertEquals(ComparisonPowertrain.PHEV, valid.inferredPowertrain)
        assertEquals(100f / 36f, valid.electricMiPerKwh!!, 0.001f)

        val missing = catalog.fetchLiveVehicleDetail("50002").getOrThrow()!!
        assertEquals(ComparisonPowertrain.PHEV, missing.inferredPowertrain)
        assertNull(missing.electricMiPerKwh)

        val zero = catalog.fetchLiveVehicleDetail("50003").getOrThrow()!!
        assertNull(zero.electricMiPerKwh)

        val invalid = catalog.fetchLiveVehicleDetail("50004").getOrThrow()!!
        assertNull(invalid.electricMiPerKwh)

        val negative = catalog.fetchLiveVehicleDetail("50005").getOrThrow()!!
        assertNull(negative.electricMiPerKwh)

        val nan = catalog.fetchLiveVehicleDetail("50006").getOrThrow()!!
        assertNull(nan.electricMiPerKwh)
    }
}
