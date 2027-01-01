package com.example.car_logger.data.vehicle

import androidx.compose.runtime.Immutable
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.services.FuelEconomyApiClient
import com.example.car_logger.services.FuelEconomyMenuOption
import com.example.car_logger.services.FuelEconomyVehicleDetail
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Immutable
@Serializable
data class EpaCatalogVehicle(
    val year: Int,
    val make: String,
    val model: String,
    val trim: String,
    val combinedMpg: Float,
    val electricMiPerKwh: Float? = null
) {
    val displayName: String
        get() = buildString {
            append(make.trim())
            append(' ')
            append(model.trim())
            val trimmedTrim = trim.trim()
            if (trimmedTrim.isNotEmpty()) {
                append(' ')
                append(trimmedTrim)
            }
        }

    val fullDisplayName: String
        get() = "$year $displayName"

    val inferredPowertrain: ComparisonPowertrain
        get() = ComparisonPowertrain.inferFromText(make, model, trim)
}

enum class ComparisonVehicleSource(val storageValue: String) {
    EPA_CATALOG("EPA_CATALOG"),
    FUELECONOMY_LIVE("FUELECONOMY_LIVE"),
    CUSTOM("CUSTOM");

    companion object {
        fun fromStorageValue(value: String?): ComparisonVehicleSource? = entries.firstOrNull { it.storageValue.equals(value?.trim(), ignoreCase = true) }
    }
}

@Immutable
data class ComparisonVehicleSelection(
    val name: String,
    val mpg: Float,
    val year: Int? = null,
    val source: ComparisonVehicleSource,
    val powertrain: ComparisonPowertrain = ComparisonPowertrain.inferFromText(name),
    val winterLossPct: Float? = null,
    val electricMiPerKwh: Float? = null,
    val evMileSharePct: Int = ComparisonBenchmark.DEFAULT_EV_MILE_SHARE_PCT
)

class ComparisonVehicleCatalog(
    private val bundledEntriesLoader: () -> InputStream,
    private val fuelEconomyClient: FuelEconomyApiClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class IndexedVehicle(
        val vehicle: EpaCatalogVehicle,
        val searchableText: String,
        val words: Set<String>
    )

    private val indexedVehicles: List<IndexedVehicle> by lazy {
        loadBundledVehicles()
            .sortedWith(
                compareByDescending<EpaCatalogVehicle> { it.year }
                    .thenBy { it.make }
                    .thenBy { it.model }
                    .thenBy { it.trim }
            )
            .map { vehicle ->
                val text = "${vehicle.year} ${vehicle.make} ${vehicle.model} ${vehicle.trim}".lowercase()
                val words = TOKEN_SPLIT_REGEX.split(text).filter { it.isNotEmpty() }.toSet()
                IndexedVehicle(vehicle = vehicle, searchableText = text, words = words)
            }
    }

    private fun loadBundledVehicles(): List<EpaCatalogVehicle> = try {
        bundledEntriesLoader().use { stream ->
            val content = stream.bufferedReader(Charsets.UTF_8).readText()
            if (content.isBlank()) {
                emptyList()
            } else {
                json.decodeFromString<List<EpaCatalogVehicle>>(content)
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun searchBundled(query: String, limit: Int = DEFAULT_SEARCH_LIMIT): List<EpaCatalogVehicle> {
        val safeLimit = limit.coerceAtLeast(0)
        if (safeLimit == 0) return emptyList()

        val tokens = query.trim().lowercase().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) {
            return indexedVehicles.take(safeLimit).map { it.vehicle }
        }

        val matches = ArrayList<EpaCatalogVehicle>(minOf(safeLimit, indexedVehicles.size))
        for (entry in indexedVehicles) {
            if (matchesAllTokens(entry, tokens)) {
                matches.add(entry.vehicle)
                if (matches.size >= safeLimit) break
            }
        }
        return matches
    }

    private fun matchesAllTokens(entry: IndexedVehicle, tokens: List<String>): Boolean {
        for (token in tokens) {
            val matched = when (token) {
                "hybrid", "hev" -> "hev" in entry.words || entry.searchableText.contains("hybrid")
                "phev" ->
                    "phev" in entry.words ||
                        entry.searchableText.contains("plug-in") ||
                        entry.searchableText.contains("plug in") ||
                        "4xe" in entry.words ||
                        "prime" in entry.words
                "plug-in", "plugin" -> entry.searchableText.contains("plug-in") ||
                    entry.searchableText.contains("plug in") ||
                    "phev" in entry.words
                else -> entry.searchableText.contains(token)
            }
            if (!matched) return false
        }
        return true
    }

    suspend fun fetchLiveYears(): Result<List<Int>> = safeApiCall { fuelEconomyClient.fetchYears() }

    suspend fun fetchLiveMakes(year: Int): Result<List<String>> = safeApiCall { fuelEconomyClient.fetchMakes(year) }

    suspend fun fetchLiveModels(year: Int, make: String): Result<List<String>> = safeApiCall { fuelEconomyClient.fetchModels(year, make) }

    suspend fun fetchLiveOptions(
        year: Int,
        make: String,
        model: String
    ): Result<List<FuelEconomyMenuOption>> = safeApiCall { fuelEconomyClient.fetchOptions(year, make, model) }

    suspend fun fetchLiveVehicleDetail(vehicleId: String): Result<FuelEconomyVehicleDetail?> = safeApiCall { fuelEconomyClient.fetchVehicleDetail(vehicleId) }

    private suspend inline fun <T> safeApiCall(crossinline block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Result.failure(e)
    }

    companion object {
        const val DEFAULT_SEARCH_LIMIT = 50
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9]+")
    }
}
