package com.example.car_logger

import com.example.car_logger.di.AppContainer
import com.example.car_logger.services.AndroidWorkLocationGeocoder
import com.example.car_logger.services.GeocodedWorkLocation
import com.example.car_logger.services.PlatformGeocodeOutcome
import com.example.car_logger.services.WorkLocationGeocodeResult
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkLocationGeocoderTest {

    @Test
    fun `parseDirectCoordinates accepts valid lat lng strings with whitespace and bounds`() {
        val detroit = AndroidWorkLocationGeocoder.parseDirectCoordinates("  42.3314 ,  -83.0458  ")
        assertEquals(
            GeocodedWorkLocation("42.3314, -83.0458", 42.3314, -83.0458),
            detroit
        )

        val sydney = AndroidWorkLocationGeocoder.parseDirectCoordinates("-33.8688,151.2093")
        assertEquals(-33.8688, sydney!!.latitude, 0.0001)
        assertEquals(151.2093, sydney.longitude, 0.0001)

        val explicitPlus = AndroidWorkLocationGeocoder.parseDirectCoordinates("+37.7749, -122.4194")
        assertEquals(37.7749, explicitPlus!!.latitude, 0.0001)
        assertEquals(-122.4194, explicitPlus.longitude, 0.0001)

        val maxBounds = AndroidWorkLocationGeocoder.parseDirectCoordinates("90.0, 180.0")
        assertEquals(90.0, maxBounds!!.latitude, 0.0)
        assertEquals(180.0, maxBounds.longitude, 0.0)

        val minBounds = AndroidWorkLocationGeocoder.parseDirectCoordinates("-90.0, -180.0")
        assertEquals(-90.0, minBounds!!.latitude, 0.0)
        assertEquals(-180.0, minBounds.longitude, 0.0)
    }

    @Test
    fun `parseDirectCoordinates rejects out of range coordinates and street addresses`() {
        assertNull(AndroidWorkLocationGeocoder.parseDirectCoordinates("90.0001, 0.0"))
        assertNull(AndroidWorkLocationGeocoder.parseDirectCoordinates("-90.5, 10.0"))
        assertNull(AndroidWorkLocationGeocoder.parseDirectCoordinates("42.0, 180.0001"))
        assertNull(AndroidWorkLocationGeocoder.parseDirectCoordinates("42.0, -180.5"))
        assertNull(AndroidWorkLocationGeocoder.parseDirectCoordinates("123 Main St, Detroit, MI"))
        assertNull(AndroidWorkLocationGeocoder.parseDirectCoordinates("42.33, -83.04, 500"))
        assertNull(AndroidWorkLocationGeocoder.parseDirectCoordinates("abc, def"))
        assertNull(AndroidWorkLocationGeocoder.parseDirectCoordinates(""))
    }

    @Test
    fun `formatAddressLines prefers address lines and falls back cleanly without duplicates`() {
        val fromLines = AndroidWorkLocationGeocoder.formatAddressLines(
            addressLines = listOf("1600 Amphitheatre Pkwy", "Mountain View, CA 94043", "   "),
            featureName = "Googleplex",
            subThoroughfare = "1600",
            thoroughfare = "Amphitheatre Pkwy",
            locality = "Mountain View",
            adminArea = "CA",
            postalCode = "94043",
            countryName = "United States",
            lat = 37.4220,
            lng = -122.0841
        )
        assertEquals("1600 Amphitheatre Pkwy, Mountain View, CA 94043", fromLines)

        val fromStructuredWithPoi = AndroidWorkLocationGeocoder.formatAddressLines(
            addressLines = emptyList(),
            featureName = "Ford Field",
            subThoroughfare = "2000",
            thoroughfare = "Brush St",
            locality = "Detroit",
            adminArea = "MI",
            postalCode = "48226",
            countryName = "United States",
            lat = 42.3400,
            lng = -83.0456
        )
        assertEquals("Ford Field, 2000 Brush St, Detroit, MI 48226", fromStructuredWithPoi)

        val avoidDuplicateFeatureNumber = AndroidWorkLocationGeocoder.formatAddressLines(
            addressLines = emptyList(),
            featureName = "2000",
            subThoroughfare = "2000",
            thoroughfare = "Brush St",
            locality = "Detroit",
            adminArea = "MI",
            postalCode = "48226",
            countryName = "United States",
            lat = 42.3400,
            lng = -83.0456
        )
        assertEquals("2000 Brush St, Detroit, MI 48226", avoidDuplicateFeatureNumber)

        val countryFallback = AndroidWorkLocationGeocoder.formatAddressLines(
            addressLines = emptyList(),
            featureName = null,
            subThoroughfare = null,
            thoroughfare = null,
            locality = null,
            adminArea = null,
            postalCode = null,
            countryName = "United States",
            lat = 39.8283,
            lng = -98.5795
        )
        assertEquals("United States", countryFallback)

        val coordFallback = AndroidWorkLocationGeocoder.formatAddressLines(
            addressLines = emptyList(),
            featureName = null,
            subThoroughfare = null,
            thoroughfare = null,
            locality = null,
            adminArea = null,
            postalCode = null,
            countryName = null,
            lat = 42.3314,
            lng = -83.0458
        )
        assertEquals("42.3314, -83.0458", coordFallback)
    }

    @Test
    fun `parseNominatimResponse formats structured addresses, handles fallbacks, and deduplicates`() {
        val json = """
            [
              {
                "lat": "42.34001",
                "lon": "-83.04561",
                "name": "Ford Field",
                "display_name": "Ford Field, 2000, Brush Street, Detroit, MI, 48226, USA",
                "address": {
                  "house_number": "2000",
                  "road": "Brush Street",
                  "city": "Detroit",
                  "state": "Michigan",
                  "postcode": "48226"
                }
              },
              {
                "lat": "42.340014",
                "lon": "-83.045614",
                "name": "Duplicate Rounded Coords",
                "display_name": "Duplicate Place",
                "address": {
                  "house_number": "2000",
                  "road": "Brush St",
                  "city": "Detroit",
                  "state": "Michigan",
                  "postcode": "48226"
                }
              },
              {
                "lat": "42.4806",
                "lon": "-83.1499",
                "name": "Brush Street",
                "display_name": "Should use structured address without duplicate road name",
                "address": {
                  "house_number": "100",
                  "road": "Brush Street",
                  "town": "Royal Oak",
                  "state": "Michigan",
                  "postcode": "48067"
                }
              },
              {
                "lat": "42.2808",
                "lon": "-83.7430",
                "display_name": "Ann Arbor Downtown, Washtenaw County, Michigan",
                "address": {
                  "city": "Ann Arbor",
                  "state": "Michigan"
                }
              },
              {
                "lat": "99.0",
                "lon": "-83.0",
                "display_name": "Out of range latitude skipped"
              },
              {
                "lat": "not-a-number",
                "lon": "-83.0",
                "display_name": "Invalid number skipped"
              },
              {
                "lat": "42.5555",
                "lon": "-83.2222",
                "display_name": "Should be cut off by maxResults"
              }
            ]
        """.trimIndent()

        val parsed = AndroidWorkLocationGeocoder.parseNominatimResponse(json, maxResults = 3)
        assertEquals(3, parsed.size)
        assertEquals(
            GeocodedWorkLocation("Ford Field, 2000 Brush Street, Detroit, Michigan 48226", 42.34001, -83.04561),
            parsed[0]
        )
        assertEquals(
            GeocodedWorkLocation("100 Brush Street, Royal Oak, Michigan 48067", 42.4806, -83.1499),
            parsed[1]
        )
        assertEquals(
            GeocodedWorkLocation("Ann Arbor Downtown, Washtenaw County, Michigan", 42.2808, -83.7430),
            parsed[2]
        )

        assertTrue(AndroidWorkLocationGeocoder.parseNominatimResponse("{not json array", 5).isEmpty())
    }

    @Test
    fun `geocodeAddress resolves blank queries, direct coordinates, and platform hits without HTTP`() = runBlocking {
        var platformCalled = false
        var httpCalled = false
        val client = mockHttpClient {
            httpCalled = true
            200 to "[]"
        }
        val geocoder = AndroidWorkLocationGeocoder(
            httpClient = client,
            platformGeocoderLookup = { query, max ->
                platformCalled = true
                assertEquals("1600 Amphitheatre Pkwy", query)
                assertEquals(2, max)
                PlatformGeocodeOutcome.Success(
                    listOf(
                        GeocodedWorkLocation("1600 Amphitheatre Pkwy, Mountain View, CA", 37.422, -122.084),
                        GeocodedWorkLocation("1600 amphitheatre pkwy, mountain view, ca", 37.422001, -122.084001),
                        GeocodedWorkLocation("Building 43, Mountain View, CA", 37.423, -122.085),
                        GeocodedWorkLocation("Third Place", 37.424, -122.086)
                    )
                )
            }
        )

        val blankResult = geocoder.geocodeAddress("   ")
        assertTrue(blankResult is WorkLocationGeocodeResult.Error)
        assertEquals(false, platformCalled)
        assertEquals(false, httpCalled)

        val coordResult = geocoder.geocodeAddress("42.3314, -83.0458")
        assertEquals(
            WorkLocationGeocodeResult.Matches(
                listOf(GeocodedWorkLocation("42.3314, -83.0458", 42.3314, -83.0458))
            ),
            coordResult
        )
        assertEquals(false, platformCalled)
        assertEquals(false, httpCalled)

        val platformResult = geocoder.geocodeAddress("1600 Amphitheatre Pkwy", maxResults = 2)
        assertTrue(platformCalled)
        assertEquals(false, httpCalled)
        val matches = (platformResult as WorkLocationGeocodeResult.Matches).locations
        assertEquals(2, matches.size)
        assertEquals("1600 Amphitheatre Pkwy, Mountain View, CA", matches[0].formattedAddress)
        assertEquals("Building 43, Mountain View, CA", matches[1].formattedAddress)
    }

    @Test
    fun `geocodeAddress falls back to Nominatim HTTP with proper headers when platform unavailable, failed, or empty`() = runBlocking {
        val capturedRequests = mutableListOf<Request>()
        val client = mockHttpClient { req ->
            capturedRequests.add(req)
            200 to """
                [
                  {
                    "lat": "42.3314",
                    "lon": "-83.0458",
                    "display_name": "Campus Martius, Detroit, MI",
                    "address": {
                      "house_number": "800",
                      "road": "Woodward Ave",
                      "city": "Detroit",
                      "state": "Michigan",
                      "postcode": "48226"
                    }
                  }
                ]
            """.trimIndent()
        }

        val outcomes = listOf(
            PlatformGeocodeOutcome.Unavailable,
            PlatformGeocodeOutcome.Failed,
            PlatformGeocodeOutcome.Success(emptyList())
        )

        for (outcome in outcomes) {
            val geocoder = AndroidWorkLocationGeocoder(
                httpClient = client,
                platformGeocoderLookup = { _, _ -> outcome },
                nominatimBaseUrl = "https://nominatim.example.test/search",
                userAgent = "GarageJournalTest/1.0"
            )
            val result = geocoder.geocodeAddress("800 Woodward Ave, Detroit")
            assertTrue("Expected Matches for fallback from $outcome", result is WorkLocationGeocodeResult.Matches)
            assertEquals(
                "800 Woodward Ave, Detroit, Michigan 48226",
                (result as WorkLocationGeocodeResult.Matches).locations.single().formattedAddress
            )
        }

        assertEquals(3, capturedRequests.size)
        val req = capturedRequests.first()
        assertEquals("GarageJournalTest/1.0", req.header("User-Agent"))
        assertEquals("application/json", req.header("Accept"))
        assertEquals("800 Woodward Ave, Detroit", req.url.queryParameter("q"))
        assertEquals("jsonv2", req.url.queryParameter("format"))
        assertEquals("1", req.url.queryParameter("addressdetails"))
        assertEquals("5", req.url.queryParameter("limit"))
    }

    @Test
    fun `geocodeAddress distinguishes NotFound vs Error across platform and HTTP outcomes`() = runBlocking {
        // Both return empty -> NotFound
        val emptyBoth = AndroidWorkLocationGeocoder(
            httpClient = mockHttpClient { 200 to "[]" },
            platformGeocoderLookup = { _, _ -> PlatformGeocodeOutcome.Success(emptyList()) },
            nominatimBaseUrl = "https://nominatim.example.test/search"
        )
        assertEquals(WorkLocationGeocodeResult.NotFound, emptyBoth.geocodeAddress("Nowhere Place"))

        // Platform failed + Nominatim 500 -> Error
        val http500Client = mockHttpClient { 500 to """{"error":"server"}""" }
        val platformFailedAndHttp500 = AndroidWorkLocationGeocoder(
            httpClient = http500Client,
            platformGeocoderLookup = { _, _ -> PlatformGeocodeOutcome.Failed },
            nominatimBaseUrl = "https://nominatim.example.test/search"
        )
        assertTrue(platformFailedAndHttp500.geocodeAddress("123 Main St") is WorkLocationGeocodeResult.Error)

        // Platform unavailable + Nominatim IOException -> Error
        val ioExceptionClient = AppContainer.defaultHttpClient.newBuilder()
            .addInterceptor(Interceptor { throw IOException("No network") })
            .build()
        val offlineGeocoder = AndroidWorkLocationGeocoder(
            httpClient = ioExceptionClient,
            platformGeocoderLookup = { _, _ -> PlatformGeocodeOutcome.Unavailable },
            nominatimBaseUrl = "https://nominatim.example.test/search"
        )
        assertTrue(offlineGeocoder.geocodeAddress("123 Main St") is WorkLocationGeocodeResult.Error)

        // Platform succeeded cleanly with empty list + Nominatim 429 -> NotFound
        val http429Client = mockHttpClient { 429 to "rate limited" }
        val platformEmptyAndHttp429 = AndroidWorkLocationGeocoder(
            httpClient = http429Client,
            platformGeocoderLookup = { _, _ -> PlatformGeocodeOutcome.Success(emptyList()) },
            nominatimBaseUrl = "https://nominatim.example.test/search"
        )
        assertEquals(WorkLocationGeocodeResult.NotFound, platformEmptyAndHttp429.geocodeAddress("Unknown Address"))
    }

    private fun mockHttpClient(handler: (Request) -> Pair<Int, String>): OkHttpClient = AppContainer.defaultHttpClient.newBuilder()
        .addInterceptor(
            Interceptor { chain ->
                val req = chain.request()
                val (code, body) = handler(req)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("HTTP $code")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
        )
        .build()
}
