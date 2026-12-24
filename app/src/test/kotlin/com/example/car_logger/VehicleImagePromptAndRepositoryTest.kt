package com.example.car_logger

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.vehicle.VehicleData
import com.example.car_logger.services.GeminiAiService
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VehicleImagePromptAndRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createServiceWithMockHttp(code: Int, body: String): Pair<GeminiAiService, CoroutineScope> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefsFile = File(tempFolder.newFolder(), "image_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { prefsFile }
        val prefs = PreferencesManager(dataStore)
        runBlocking { prefs.setGeminiApiKey("img-test-key") }
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("HTTP $code")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            )
            .build()
        return GeminiAiService(preferencesManager = prefs, client = client) to scope
    }

    @Test
    fun testBuildVehiclePromptWithAllParameters() {
        val service = GeminiAiService()

        val prompt = service.buildVehiclePrompt(
            year = 2024,
            make = "Chevrolet",
            model = "Blazer EV",
            color = "Summit White",
            trim = "RS AWD",
            environment = "clean paved driveway"
        )

        assertTrue(prompt.contains("2024 Chevrolet Blazer EV RS AWD"))
        assertTrue(prompt.contains("Summit White paint"))
        assertTrue(prompt.contains("clean paved driveway"))
        assertTrue(prompt.contains("bright natural daylight"))
    }

    @Test
    fun testBuildVehiclePromptWithDefaults() {
        val service = GeminiAiService()

        val prompt = service.buildVehiclePrompt(
            year = 2023,
            make = "Tesla",
            model = "Model 3",
            color = "Pearl White"
        )

        assertTrue(prompt.contains("2023 Tesla Model 3 in Pearl White paint"))
        assertTrue(prompt.contains("clean paved driveway"))
    }

    @Test
    fun testDefaultChevyBlazerEvImageUrl() {
        val url = VehicleData.getDefaultImageUrl("Chevrolet", "Blazer EV")
        assertNotNull(url)
        assertTrue(url!!.contains("3GNKDCRJ1RS284858-1.jpg"))
    }

    @Test
    fun testParseImageGenerationErrorWithFreeTierLimitZero() {
        val rawBody = """
            {
              "error": {
                "code": 429,
                "message": "You exceeded your current quota, please check your plan and billing details. Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 0, model: gemini-2.5-flash-preview-image",
                "status": "RESOURCE_EXHAUSTED"
              }
            }
        """.trimIndent()

        val parsed = GeminiAiService.parseImageGenerationError(429, rawBody)
        assertTrue(parsed.contains("billing enabled"))
        assertTrue(parsed.contains("Free Tier has a limit of 0"))
    }

    @Test
    fun testParseImageGenerationErrorWithAuthFailure() {
        val rawBody = """{"error": {"code": 401, "message": "API key not valid"}}"""
        val parsed = GeminiAiService.parseImageGenerationError(401, rawBody)
        assertTrue(parsed.contains("Invalid or unauthorized Gemini API key"))
    }

    @Test
    fun testGenerateVehicleImageHttpErrorsReportImageGenerationContext() {
        val cases = listOf(
            Triple(
                429,
                """{"error":{"message":"Quota exceeded for metric: free_tier_requests, limit: 0"}}""",
                "billing enabled"
            ),
            Triple(
                401,
                """{"error":{"message":"API key not valid"}}""",
                "Invalid or unauthorized Gemini API key"
            ),
            Triple(
                500,
                """{"error":{"message":"Upstream render failure"}}""",
                "Image generation failed: Upstream render failure"
            )
        )
        cases.forEach { (code, body, expectedFragment) ->
            val (service, scope) = createServiceWithMockHttp(code, body)
            try {
                val result = runBlocking { service.generateVehicleImage("a car") }
                assertTrue(result.isFailure)
                val msg = result.exceptionOrNull()?.message.orEmpty()
                assertTrue("Expected '$expectedFragment' in '$msg'", msg.contains(expectedFragment))
            } finally {
                scope.cancel()
            }
        }
    }
}
