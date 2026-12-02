package com.example.car_logger

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.ai.GeminiHttpClient
import com.example.car_logger.services.ai.ReceiptParserService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class ReceiptParserServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createPrefs(apiKey: String?): Pair<PreferencesManager, CoroutineScope> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefsFile = File(tempFolder.newFolder(), "receipt_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { prefsFile }
        val prefs = PreferencesManager(dataStore)
        if (apiKey != null) {
            runBlocking { prefs.setGeminiApiKey(apiKey) }
        }
        return prefs to scope
    }

    private fun geminiCandidateResponseJson(innerText: String): String {
        val escaped = Json.encodeToString(kotlinx.serialization.json.JsonPrimitive.serializer(), kotlinx.serialization.json.JsonPrimitive(innerText))
        return """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": $escaped }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
    }

    private fun mockClient(
        code: Int,
        responseBody: String,
        onRequest: ((url: String, requestBody: String) -> Unit)? = null
    ): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buffer = Buffer()
            req.body?.writeTo(buffer)
            val reqBody = buffer.readUtf8()
            onRequest?.invoke(req.url.toString(), reqBody)
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .body(responseBody.toResponseBody("application/json".toMediaType()))
                .build()
        }
        return OkHttpClient.Builder().addInterceptor(interceptor).build()
    }

    @Test
    fun `parseReceipt sends JPEG inlineData via REST and parses JSON response`() {
        val (prefs, scope) = createPrefs("test-gemini-key")
        try {
            val sampleBytes = "fake-jpeg-receipt-bytes".toByteArray()
            var capturedUrl = ""
            var capturedBody = ""
            val innerJson = """
                {
                  "title": "Brake Pad Replacement",
                  "date": "2026-04-12",
                  "odometer": 48250,
                  "cost": 349.95,
                  "description": "Replaced front pads and resurfaced rotors."
                }
            """.trimIndent()
            val client = mockClient(200, geminiCandidateResponseJson(innerJson)) { url, body ->
                capturedUrl = url
                capturedBody = body
            }
            val service = GeminiAiService(preferencesManager = prefs, client = client)

            val result = runBlocking {
                service.parseReceipt("receipt.jpg", "image/jpeg", sampleBytes)
            }

            assertTrue(capturedUrl.contains("gemini-2.5-flash:generateContent?key=test-gemini-key"))
            val requestRoot = Json.parseToJsonElement(capturedBody).jsonObject
            val parts = requestRoot["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
            val inlineData = parts[1].jsonObject["inlineData"]!!.jsonObject
            assertEquals("image/jpeg", inlineData["mimeType"]!!.jsonPrimitive.content)
            assertEquals(Base64.getEncoder().encodeToString(sampleBytes), inlineData["data"]!!.jsonPrimitive.content)

            assertEquals("gemini", result.source)
            assertEquals("Brake Pad Replacement", result.title)
            assertEquals("2026-04-12", result.date)
            assertEquals(48250, result.odometer)
            assertEquals(349.95, result.cost ?: 0.0, 0.001)
            assertEquals("Replaced front pads and resurfaced rotors.", result.description)
            assertNull(result.error)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `parseReceipt sends PDF inlineData directly over REST`() {
        val (prefs, scope) = createPrefs("pdf-key")
        try {
            val pdfBytes = "%PDF-1.4 sample receipt".toByteArray()
            var capturedMime = ""
            var capturedData = ""
            val innerJson = """
                {
                  "title": "Tire Rotation",
                  "date": "2026-05-01",
                  "odometer": 51000,
                  "cost": 40.00,
                  "description": "Four-wheel tire rotation."
                }
            """.trimIndent()
            val client = mockClient(200, geminiCandidateResponseJson(innerJson)) { _, body ->
                val requestRoot = Json.parseToJsonElement(body).jsonObject
                val parts = requestRoot["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
                val inlineData = parts[1].jsonObject["inlineData"]!!.jsonObject
                capturedMime = inlineData["mimeType"]!!.jsonPrimitive.content
                capturedData = inlineData["data"]!!.jsonPrimitive.content
            }
            val service = GeminiAiService(preferencesManager = prefs, client = client)

            val result = runBlocking {
                service.parseReceipt("invoice.pdf", "application/pdf", pdfBytes)
            }

            assertEquals("application/pdf", capturedMime)
            assertEquals(Base64.getEncoder().encodeToString(pdfBytes), capturedData)
            assertEquals("gemini", result.source)
            assertEquals("Tire Rotation", result.title)
            assertEquals(51000, result.odometer)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `parseReceiptJsonResponse strips markdown code fences`() {
        val fenced = """
            ```json
            {
              "title": "State Inspection",
              "date": "2026-03-10",
              "odometer": null,
              "cost": 25.50,
              "description": "Annual emissions and safety inspection."
            }
            ```
        """.trimIndent()

        val parsed = ReceiptParserService.parseReceiptJsonResponse(fenced)
        assertEquals("State Inspection", parsed.title)
        assertEquals("2026-03-10", parsed.date)
        assertEquals(0, parsed.odometer)
        assertEquals(25.50, parsed.cost ?: 0.0, 0.001)
        assertEquals("Annual emissions and safety inspection.", parsed.description)
    }

    @Test
    fun `parseReceipt falls back to filename on HTTP error or blank API key`() {
        val (prefsWithKey, scope1) = createPrefs("bad-key")
        val (prefsNoKey, scope2) = createPrefs(null)
        try {
            val failingClient = mockClient(
                code = 500,
                responseBody = """{"error":{"message":"Upstream failure"}}"""
            )
            val serviceWithError = GeminiAiService(preferencesManager = prefsWithKey, client = failingClient)
            val errResult = runBlocking {
                serviceWithError.parseReceipt(
                    fileName = "2025-11-04_Oil_Change_62000mi_$78.pdf",
                    mimeType = "application/pdf",
                    fileBytes = "bytes".toByteArray()
                )
            }
            assertEquals("filename", errResult.source)
            assertEquals("Oil & Filter Change", errResult.title)
            assertEquals("2025-11-04", errResult.date)
            assertEquals(62000, errResult.odometer)
            assertEquals(78.0, errResult.cost ?: 0.0, 0.001)
            assertTrue(!errResult.error.isNullOrBlank())
            assertTrue(errResult.error!!.contains("Document parsing failed"))
            assertTrue(errResult.error!!.contains("Upstream failure"))
            assertTrue(!errResult.error!!.contains("Image generation", ignoreCase = true))

            val serviceWithoutKey = GeminiAiService(preferencesManager = prefsNoKey, client = failingClient)
            val noKeyResult = runBlocking {
                serviceWithoutKey.parseReceipt(
                    fileName = "2026-01-15_Brake_Service_71000mi.jpg",
                    mimeType = "image/jpeg",
                    fileBytes = "bytes".toByteArray()
                )
            }
            assertEquals("filename", noKeyResult.source)
            assertEquals("Brake Service", noKeyResult.title)
            assertEquals(71000, noKeyResult.odometer)
            assertNull(noKeyResult.error)
        } finally {
            scope1.cancel()
            scope2.cancel()
        }
    }

    @Test
    fun `parseDocumentParsingError formats auth, rate limit, JSON, and blank bodies without image-generation text`() {
        val auth401 = GeminiAiService.parseDocumentParsingError(401, """{"error":{"message":"API key invalid"}}""")
        assertTrue(auth401.contains("Invalid or unauthorized Gemini API key"))

        val auth403 = GeminiAiService.parseDocumentParsingError(403, "")
        assertTrue(auth403.contains("Invalid or unauthorized Gemini API key"))

        val rate429 = GeminiAiService.parseDocumentParsingError(
            429,
            """{"error":{"message":"Quota exceeded for metric: free_tier_requests, limit: 0"}}"""
        )
        assertTrue(rate429.contains("parsing document"))
        assertTrue(!rate429.contains("image generation", ignoreCase = true))
        assertTrue(!rate429.contains("billing", ignoreCase = true))

        val server500 = GeminiAiService.parseDocumentParsingError(500, """{"error":{"message":"Backend error"}}""")
        assertEquals("Document parsing failed: Backend error", server500)

        val blankBody = GeminiAiService.parseDocumentParsingError(502, "   ")
        assertEquals("Document parsing failed: HTTP 502", blankBody)
    }

    @Test
    fun `parseReceipt on HTTP 429 reports document-parsing rate limit rather than image generation`() {
        val (prefs, scope) = createPrefs("rate-limit-key")
        try {
            val client = mockClient(
                code = 429,
                responseBody = """{"error":{"message":"Quota exceeded"}}"""
            )
            val service = GeminiAiService(preferencesManager = prefs, client = client)
            val result = runBlocking {
                service.parseReceipt(
                    fileName = "2026-06-01_Oil_Change.pdf",
                    mimeType = "application/pdf",
                    fileBytes = "bytes".toByteArray()
                )
            }
            assertEquals("filename", result.source)
            assertTrue(result.error!!.contains("parsing document"))
            assertTrue(!result.error!!.contains("image generation", ignoreCase = true))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `executeMultimodalJsonRequest and electricity parsers handle HTTP error responses cleanly`() {
        fun executeExpectingFailure(code: Int, body: String): IllegalStateException {
            val httpClient = GeminiHttpClient(mockClient(code, body))
            return try {
                httpClient.executeMultimodalJsonRequest("k", "p", "application/pdf", "bytes".toByteArray())
                error("Expected IllegalStateException for HTTP $code")
            } catch (e: IllegalStateException) {
                e
            }
        }

        val ex429 = executeExpectingFailure(429, """{"error":{"message":"Too many requests"}}""")
        assertTrue(ex429.message!!.contains("HTTP 429"))
        assertTrue(ex429.message!!.contains("parsing document"))
        assertTrue(!ex429.message!!.contains("image generation", ignoreCase = true))

        val ex500 = executeExpectingFailure(500, """{"error":{"message":"Model overloaded"}}""")
        assertTrue(ex500.message!!.contains("Document parsing failed: Model overloaded"))
        assertTrue(!ex500.message!!.contains("Image generation", ignoreCase = true))

        val ex502Blank = executeExpectingFailure(502, "")
        assertEquals("Document parsing failed: HTTP 502", ex502Blank.message)

        val (prefs, scope) = createPrefs("elec-error-key")
        try {
            val service = GeminiAiService(preferencesManager = prefs, client = mockClient(500, """{"error":{"message":"Model overloaded"}}"""))
            val billDraft = runBlocking {
                service.parseUtilityBill("2026-05_dte_bill.pdf", "application/pdf", "pdf".toByteArray())
            }
            assertEquals("manual", billDraft.source)
            assertTrue(!billDraft.error.isNullOrBlank())

            val chargerResult = runBlocking {
                service.parseChargerUsage("charge_stats.png", "image/png", "png".toByteArray())
            }
            assertEquals("manual", chargerResult.source)
            assertTrue(!chargerResult.error.isNullOrBlank())
        } finally {
            scope.cancel()
        }
    }
}
