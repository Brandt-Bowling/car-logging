package com.example.car_logger.services

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

@Immutable
@Serializable
data class FuelEconomyMenuOption(
    val text: String,
    val value: String
)

@Immutable
@Serializable
data class FuelEconomyVehicleDetail(
    val id: String,
    val year: Int,
    val make: String,
    val model: String,
    val combinedMpg: Float,
    val transmission: String? = null,
    val drive: String? = null,
    val vehicleClass: String? = null
) {
    val displayName: String
        get() = listOfNotNull(
            year.takeIf { it > 0 }?.toString(),
            make.trim().takeIf { it.isNotEmpty() },
            model.trim().takeIf { it.isNotEmpty() }
        ).joinToString(" ")

    /** Concise name without leading year so Car.effectiveComparisonVehicleDisplay formats "$year $name". */
    fun comparisonDisplayName(): String {
        val base = listOf(make.trim(), model.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        val shortDrive = shortDriveLabel(drive)
        return if (shortDrive != null && !base.contains(shortDrive, ignoreCase = true)) {
            "$base $shortDrive"
        } else {
            base
        }
    }

    private fun shortDriveLabel(rawDrive: String?): String? {
        val normalized = rawDrive?.trim()?.lowercase().orEmpty()
        return when {
            normalized.contains("front-wheel") || normalized == "fwd" -> "FWD"
            normalized.contains("all-wheel") || normalized == "awd" -> "AWD"
            normalized.contains("4-wheel") || normalized.contains("four-wheel") || normalized == "4wd" -> "4WD"
            normalized.contains("rear-wheel") || normalized == "rwd" -> "RWD"
            else -> null
        }
    }
}

class FuelEconomyApiException(
    message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null
) : Exception(message, cause)

class FuelEconomyApiClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    private val json = Json {
        ignoreUnknownKeys = true
    }

    suspend fun fetchYears(): List<Int> {
        val url = buildUrl("vehicle/menu/year")
        return fetchMenuOptions(url)
            .mapNotNull { it.value.toIntOrNull() ?: it.text.toIntOrNull() }
            .distinct()
            .sortedDescending()
    }

    suspend fun fetchMakes(year: Int): List<String> {
        val url = buildUrl("vehicle/menu/make", "year" to year.toString())
        return fetchMenuOptions(url)
            .mapNotNull { option -> option.text.ifBlank { option.value }.trim().takeIf { it.isNotEmpty() } }
            .distinct()
    }

    suspend fun fetchModels(year: Int, make: String): List<String> {
        val url = buildUrl(
            "vehicle/menu/model",
            "year" to year.toString(),
            "make" to make
        )
        return fetchMenuOptions(url)
            .mapNotNull { option -> option.text.ifBlank { option.value }.trim().takeIf { it.isNotEmpty() } }
            .distinct()
    }

    suspend fun fetchOptions(year: Int, make: String, model: String): List<FuelEconomyMenuOption> {
        val url = buildUrl(
            "vehicle/menu/options",
            "year" to year.toString(),
            "make" to make,
            "model" to model
        )
        return fetchMenuOptions(url).filter { it.value.isNotBlank() }
    }

    suspend fun fetchVehicleDetail(vehicleId: String): FuelEconomyVehicleDetail? = withContext(Dispatchers.IO) {
        val trimmedId = vehicleId.trim()
        if (trimmedId.isEmpty()) return@withContext null

        val url = buildUrl("vehicle/$trimmedId")
        val request = Request.Builder()
            .url(url)
            .header("Accept", ACCEPT_JSON)
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) return@withContext null
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw FuelEconomyApiException(
                        message = "FuelEconomy.gov returned HTTP ${response.code}",
                        httpCode = response.code
                    )
                }
                if (bodyString.isBlank()) {
                    throw FuelEconomyApiException("Empty response from FuelEconomy.gov")
                }
                val obj = json.parseToJsonElement(bodyString) as? JsonObject
                    ?: throw FuelEconomyApiException("Invalid vehicle payload from FuelEconomy.gov")
                val combinedMpg = obj.stringOrNull("comb08")?.toFloatOrNull()?.takeIf { it > 0f }
                    ?: return@withContext null
                val year = obj.stringOrNull("year")?.toIntOrNull() ?: 0
                val make = obj.stringOrNull("make").orEmpty().trim()
                val model = obj.stringOrNull("model").orEmpty().trim()
                if (make.isEmpty() || model.isEmpty()) return@withContext null

                FuelEconomyVehicleDetail(
                    id = obj.stringOrNull("id")?.takeIf { it.isNotEmpty() } ?: trimmedId,
                    year = year,
                    make = make,
                    model = model,
                    combinedMpg = combinedMpg,
                    transmission = obj.stringOrNull("trany")?.takeIf { it.isNotEmpty() },
                    drive = obj.stringOrNull("drive")?.takeIf { it.isNotEmpty() },
                    vehicleClass = obj.stringOrNull("VClass")?.takeIf { it.isNotEmpty() }
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: FuelEconomyApiException) {
            throw e
        } catch (e: IOException) {
            throw FuelEconomyApiException("Unable to reach FuelEconomy.gov: ${e.message}", cause = e)
        } catch (e: SerializationException) {
            throw FuelEconomyApiException("Invalid response from FuelEconomy.gov", cause = e)
        } catch (e: IllegalArgumentException) {
            throw FuelEconomyApiException("Invalid response from FuelEconomy.gov", cause = e)
        }
    }

    private suspend fun fetchMenuOptions(url: String): List<FuelEconomyMenuOption> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", ACCEPT_JSON)
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw FuelEconomyApiException(
                        message = "FuelEconomy.gov returned HTTP ${response.code}",
                        httpCode = response.code
                    )
                }
                if (bodyString.isBlank()) {
                    throw FuelEconomyApiException("Empty response from FuelEconomy.gov")
                }
                val root = json.parseToJsonElement(bodyString) as? JsonObject
                    ?: throw FuelEconomyApiException("Invalid menu payload from FuelEconomy.gov")
                parseMenuItems(root["menuItem"])
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: FuelEconomyApiException) {
            throw e
        } catch (e: IOException) {
            throw FuelEconomyApiException("Unable to reach FuelEconomy.gov: ${e.message}", cause = e)
        } catch (e: SerializationException) {
            throw FuelEconomyApiException("Invalid response from FuelEconomy.gov", cause = e)
        } catch (e: IllegalArgumentException) {
            throw FuelEconomyApiException("Invalid response from FuelEconomy.gov", cause = e)
        }
    }

    private fun parseMenuItems(element: JsonElement?): List<FuelEconomyMenuOption> {
        return when (element) {
            null, is JsonNull -> emptyList()
            is JsonArray -> element.mapNotNull(::parseSingleMenuItem)
            is JsonObject -> listOfNotNull(parseSingleMenuItem(element))
            else -> emptyList()
        }
    }

    private fun parseSingleMenuItem(element: JsonElement): FuelEconomyMenuOption? {
        val obj = element as? JsonObject ?: return null
        val text = obj.stringOrNull("text").orEmpty().trim()
        val value = obj.stringOrNull("value").orEmpty().trim()
        if (text.isEmpty() && value.isEmpty()) return null
        return FuelEconomyMenuOption(text = text.ifEmpty { value }, value = value.ifEmpty { text })
    }

    private fun buildUrl(path: String, vararg queryParams: Pair<String, String>): String {
        val builder = baseUrl.trimEnd('/').toHttpUrl().newBuilder()
        builder.addPathSegments(path.trimStart('/'))
        for ((key, value) in queryParams) {
            builder.addQueryParameter(key, value)
        }
        return builder.build().toString()
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.trim()
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.fueleconomy.gov/ws/rest"
        private const val ACCEPT_JSON = "application/json"
    }
}
