package com.example.car_logger.services

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import com.example.car_logger.BuildConfig
import com.example.car_logger.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

@Immutable
data class GeocodedWorkLocation(
    val formattedAddress: String,
    val latitude: Double,
    val longitude: Double
)

sealed interface WorkLocationGeocodeResult {
    data class Matches(val locations: List<GeocodedWorkLocation>) : WorkLocationGeocodeResult
    data object NotFound : WorkLocationGeocodeResult
    data class Error(val message: String) : WorkLocationGeocodeResult
}

interface WorkLocationGeocoder {
    suspend fun geocodeAddress(
        query: String,
        maxResults: Int = DEFAULT_MAX_RESULTS
    ): WorkLocationGeocodeResult

    companion object {
        const val DEFAULT_MAX_RESULTS = 5
    }
}

internal sealed interface PlatformGeocodeOutcome {
    data class Success(val locations: List<GeocodedWorkLocation>) : PlatformGeocodeOutcome
    data object Unavailable : PlatformGeocodeOutcome
    data object Failed : PlatformGeocodeOutcome
}

class AndroidWorkLocationGeocoder internal constructor(
    internal val httpClient: OkHttpClient = AppContainer.newSharedHttpClient(
        connectTimeoutSeconds = GEOCODER_TIMEOUT_SECONDS,
        readTimeoutSeconds = GEOCODER_TIMEOUT_SECONDS
    ),
    private val platformGeocoderLookup: (suspend (String, Int) -> PlatformGeocodeOutcome)? = null,
    private val nominatimBaseUrl: String = DEFAULT_NOMINATIM_URL,
    private val userAgent: String = DEFAULT_USER_AGENT
) : WorkLocationGeocoder {

    private var appContext: Context? = null

    constructor(
        context: Context,
        httpClient: OkHttpClient = AppContainer.newSharedHttpClient(
            connectTimeoutSeconds = GEOCODER_TIMEOUT_SECONDS,
            readTimeoutSeconds = GEOCODER_TIMEOUT_SECONDS
        )
    ) : this(httpClient = httpClient) {
        appContext = context.applicationContext ?: context
    }

    private sealed interface NominatimOutcome {
        data class Success(val locations: List<GeocodedWorkLocation>) : NominatimOutcome
        data object Failed : NominatimOutcome
    }

    override suspend fun geocodeAddress(
        query: String,
        maxResults: Int
    ): WorkLocationGeocodeResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return WorkLocationGeocodeResult.Error("Enter a workplace address")
        }

        parseDirectCoordinates(trimmed)?.let { coords ->
            return WorkLocationGeocodeResult.Matches(listOf(coords))
        }

        val clampedMax = maxResults.coerceIn(1, 10)
        val platformOutcome = try {
            when {
                platformGeocoderLookup != null -> platformGeocoderLookup.invoke(trimmed, clampedMax)
                appContext != null -> lookupWithAndroidGeocoder(appContext!!, trimmed, clampedMax)
                else -> PlatformGeocodeOutcome.Unavailable
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PlatformGeocodeOutcome.Failed
        }

        if (platformOutcome is PlatformGeocodeOutcome.Success) {
            val deduped = deduplicateLocations(platformOutcome.locations).take(clampedMax)
            if (deduped.isNotEmpty()) {
                return WorkLocationGeocodeResult.Matches(deduped)
            }
        }

        return when (val nominatimOutcome = lookupWithNominatim(trimmed, clampedMax)) {
            is NominatimOutcome.Success -> {
                if (nominatimOutcome.locations.isNotEmpty()) {
                    WorkLocationGeocodeResult.Matches(nominatimOutcome.locations)
                } else {
                    WorkLocationGeocodeResult.NotFound
                }
            }
            NominatimOutcome.Failed -> {
                if (platformOutcome is PlatformGeocodeOutcome.Success) {
                    WorkLocationGeocodeResult.NotFound
                } else {
                    WorkLocationGeocodeResult.Error(
                        "Couldn't reach address lookup service. Check your connection or enter coordinates (lat, lng)."
                    )
                }
            }
        }
    }

    private suspend fun lookupWithAndroidGeocoder(
        context: Context,
        query: String,
        maxResults: Int
    ): PlatformGeocodeOutcome {
        if (!Geocoder.isPresent()) {
            return PlatformGeocodeOutcome.Unavailable
        }
        val geocoder = Geocoder(context, Locale.getDefault())
        return try {
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocodeAsyncApi33(geocoder, query, maxResults)
            } else {
                geocodeBlockingLegacy(geocoder, query, maxResults)
            } ?: return PlatformGeocodeOutcome.Failed
            PlatformGeocodeOutcome.Success(addresses.mapNotNull(::addressToWorkLocation))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PlatformGeocodeOutcome.Failed
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun geocodeAsyncApi33(
        geocoder: Geocoder,
        query: String,
        maxResults: Int
    ): List<Address>? = withTimeoutOrNull(PLATFORM_GEOCODE_TIMEOUT_MS) {
        suspendCancellableCoroutine { cont ->
            val completed = AtomicBoolean(false)
            val listener = object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) {
                    if (completed.compareAndSet(false, true) && cont.isActive) {
                        cont.resume(addresses)
                    }
                }

                override fun onError(errorMessage: String?) {
                    if (completed.compareAndSet(false, true) && cont.isActive) {
                        cont.resume(null)
                    }
                }
            }
            try {
                geocoder.getFromLocationName(query, maxResults, listener)
            } catch (_: Exception) {
                if (completed.compareAndSet(false, true) && cont.isActive) {
                    cont.resume(null)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun geocodeBlockingLegacy(
        geocoder: Geocoder,
        query: String,
        maxResults: Int
    ): List<Address>? = withTimeoutOrNull(PLATFORM_GEOCODE_TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
            geocoder.getFromLocationName(query, maxResults)
        }
    }

    private suspend fun lookupWithNominatim(
        query: String,
        maxResults: Int
    ): NominatimOutcome = withContext(Dispatchers.IO) {
        try {
            val url = nominatimBaseUrl.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("format", "jsonv2")
                .addQueryParameter("limit", maxResults.toString())
                .addQueryParameter("addressdetails", "1")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .header("Accept-Language", Locale.getDefault().toLanguageTag())
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NominatimOutcome.Failed
                }
                val body = response.body?.string().orEmpty()
                NominatimOutcome.Success(parseNominatimResponse(body, maxResults))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            NominatimOutcome.Failed
        }
    }

    private fun addressToWorkLocation(address: Address): GeocodedWorkLocation? {
        if (!address.hasLatitude() || !address.hasLongitude()) return null
        val lat = address.latitude
        val lng = address.longitude
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            return null
        }
        val lines = buildList {
            for (i in 0..address.maxAddressLineIndex) {
                address.getAddressLine(i)?.let(::add)
            }
        }
        val formatted = formatAddressLines(
            addressLines = lines,
            featureName = address.featureName,
            subThoroughfare = address.subThoroughfare,
            thoroughfare = address.thoroughfare,
            locality = address.locality,
            adminArea = address.adminArea,
            postalCode = address.postalCode,
            countryName = address.countryName,
            lat = lat,
            lng = lng
        )
        return GeocodedWorkLocation(
            formattedAddress = formatted,
            latitude = lat,
            longitude = lng
        )
    }

    companion object {
        internal const val GEOCODER_TIMEOUT_SECONDS = 10L
        private const val PLATFORM_GEOCODE_TIMEOUT_MS = 8_000L
        internal const val DEFAULT_NOMINATIM_URL = "https://nominatim.openstreetmap.org/search"
        internal val DEFAULT_USER_AGENT =
            "GarageJournalAndroid/${BuildConfig.VERSION_NAME} (work-location-geofence)"

        private val COORDINATES_REGEX = Regex(
            """^\s*([+-]?\d+(?:\.\d+)?)\s*,\s*([+-]?\d+(?:\.\d+)?)\s*$"""
        )
        private val nominatimJson = Json { ignoreUnknownKeys = true }

        internal fun parseDirectCoordinates(query: String): GeocodedWorkLocation? {
            val match = COORDINATES_REGEX.matchEntire(query) ?: return null
            val lat = match.groupValues[1].toDoubleOrNull() ?: return null
            val lng = match.groupValues[2].toDoubleOrNull() ?: return null
            if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
                return null
            }
            return GeocodedWorkLocation(
                formattedAddress = String.format(Locale.US, "%.4f, %.4f", lat, lng),
                latitude = lat,
                longitude = lng
            )
        }

        internal fun formatAddressLines(
            addressLines: List<String>,
            featureName: String?,
            subThoroughfare: String?,
            thoroughfare: String?,
            locality: String?,
            adminArea: String?,
            postalCode: String?,
            countryName: String?,
            lat: Double,
            lng: Double
        ): String {
            val joinedLines = addressLines
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(", ")
            if (joinedLines.isNotEmpty()) {
                return joinedLines
            }

            val streetLine = listOfNotNull(
                subThoroughfare?.trim()?.takeIf { it.isNotEmpty() },
                thoroughfare?.trim()?.takeIf { it.isNotEmpty() }
            ).joinToString(" ").takeIf { it.isNotEmpty() }

            val stateZip = listOfNotNull(
                adminArea?.trim()?.takeIf { it.isNotEmpty() },
                postalCode?.trim()?.takeIf { it.isNotEmpty() }
            ).joinToString(" ").takeIf { it.isNotEmpty() }

            val parts = mutableListOf<String>()
            fun addUnique(part: String?) {
                val trimmed = part?.trim()?.takeIf { it.isNotEmpty() } ?: return
                if (parts.none { it.equals(trimmed, ignoreCase = true) }) {
                    parts.add(trimmed)
                }
            }

            val trimmedFeature = featureName?.trim()?.takeIf { it.isNotEmpty() }
            if (trimmedFeature != null &&
                !trimmedFeature.equals(subThoroughfare?.trim(), ignoreCase = true) &&
                !trimmedFeature.equals(thoroughfare?.trim(), ignoreCase = true) &&
                (streetLine == null || !streetLine.contains(trimmedFeature, ignoreCase = true))
            ) {
                addUnique(trimmedFeature)
            }
            addUnique(streetLine)
            addUnique(locality)
            addUnique(stateZip)
            if (parts.isEmpty()) {
                addUnique(countryName)
            }

            return if (parts.isNotEmpty()) {
                parts.joinToString(", ")
            } else {
                String.format(Locale.US, "%.4f, %.4f", lat, lng)
            }
        }

        internal fun parseNominatimResponse(
            jsonBody: String,
            maxResults: Int = WorkLocationGeocoder.DEFAULT_MAX_RESULTS
        ): List<GeocodedWorkLocation> {
            if (maxResults <= 0 || jsonBody.isBlank()) return emptyList()
            val array = runCatching {
                nominatimJson.parseToJsonElement(jsonBody) as? JsonArray
            }.getOrNull() ?: return emptyList()

            val parsed = ArrayList<GeocodedWorkLocation>(array.size)
            for (element in array) {
                val obj = element as? JsonObject ?: continue
                val lat = obj.stringField("lat")?.toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: continue
                val lng = obj.stringField("lon")?.toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it in -180.0..180.0 } ?: continue

                val name = obj.stringField("name")
                val displayName = obj.stringField("display_name")
                val addrObj = obj["address"] as? JsonObject
                val formatted = formatNominatimAddress(
                    name = name,
                    displayName = displayName,
                    addrObj = addrObj,
                    lat = lat,
                    lng = lng
                )
                parsed.add(
                    GeocodedWorkLocation(
                        formattedAddress = formatted,
                        latitude = lat,
                        longitude = lng
                    )
                )
            }
            return deduplicateLocations(parsed).take(maxResults)
        }

        private fun formatNominatimAddress(
            name: String?,
            displayName: String?,
            addrObj: JsonObject?,
            lat: Double,
            lng: Double
        ): String {
            if (addrObj != null) {
                val houseNumber = addrObj.stringField("house_number")
                val road = addrObj.stringField("road")
                val street = listOfNotNull(houseNumber, road)
                    .joinToString(" ")
                    .takeIf { it.isNotEmpty() }
                if (street != null) {
                    val city = addrObj.stringField("city")
                        ?: addrObj.stringField("town")
                        ?: addrObj.stringField("village")
                        ?: addrObj.stringField("hamlet")
                        ?: addrObj.stringField("municipality")
                    val state = addrObj.stringField("state")
                    val postcode = addrObj.stringField("postcode")
                    val stateZip = listOfNotNull(state, postcode)
                        .joinToString(" ")
                        .takeIf { it.isNotEmpty() }

                    val parts = mutableListOf<String>()
                    fun addUnique(part: String?) {
                        val trimmed = part?.trim()?.takeIf { it.isNotEmpty() } ?: return
                        if (parts.none { it.equals(trimmed, ignoreCase = true) }) {
                            parts.add(trimmed)
                        }
                    }

                    if (name != null &&
                        !name.equals(road, ignoreCase = true) &&
                        !name.equals(houseNumber, ignoreCase = true) &&
                        !street.contains(name, ignoreCase = true) &&
                        !name.equals(city, ignoreCase = true)
                    ) {
                        addUnique(name)
                    }
                    addUnique(street)
                    addUnique(city)
                    addUnique(stateZip)
                    if (parts.isNotEmpty()) {
                        return parts.joinToString(", ")
                    }
                }
            }
            return displayName ?: String.format(Locale.US, "%.4f, %.4f", lat, lng)
        }

        private fun JsonObject.stringField(key: String): String? =
            (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

        internal fun deduplicateLocations(locations: List<GeocodedWorkLocation>): List<GeocodedWorkLocation> {
            val seenAddresses = HashSet<String>()
            val seenCoords = HashSet<String>()
            val result = ArrayList<GeocodedWorkLocation>(locations.size)
            for (loc in locations) {
                val addrKey = loc.formattedAddress.trim().lowercase(Locale.US)
                val coordKey = String.format(Locale.US, "%.5f,%.5f", loc.latitude, loc.longitude)
                if (addrKey in seenAddresses || coordKey in seenCoords) {
                    continue
                }
                seenAddresses.add(addrKey)
                seenCoords.add(coordKey)
                result.add(loc)
            }
            return result
        }
    }
}
