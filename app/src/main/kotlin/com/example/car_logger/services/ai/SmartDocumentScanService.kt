package com.example.car_logger.services.ai

import android.util.Log
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.ParsedChargerImportResult
import com.example.car_logger.services.ParsedFuelReceiptDraft
import com.example.car_logger.services.ScanVehicleHint
import com.example.car_logger.services.SmartDocumentScanResult
import com.example.car_logger.services.SmartScanDocumentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.util.Locale

internal class SmartDocumentScanService(
    private val preferencesManager: PreferencesManager? = null,
    private val httpClient: GeminiHttpClient
) {
    companion object {
        private const val TAG = "SmartDocumentScanService"

        internal fun buildVehicleHintsJson(activeVehicles: List<ScanVehicleHint>): String {
            val array = buildJsonArray {
                activeVehicles.forEach { hint ->
                    add(
                        buildJsonObject {
                            put("id", hint.id)
                            put("year", hint.year)
                            put("make", hint.make)
                            put("model", hint.model)
                        }
                    )
                }
            }
            return GeminiHttpClient.json.encodeToString(JsonArray.serializer(), array)
        }

        internal fun parseClassificationJsonResponse(
            rawJson: String,
            fileName: String,
            allowedVehicleIds: Set<String>
        ): SmartDocumentScanResult {
            val cleaned = GeminiHttpClient.stripMarkdownCodeFences(rawJson)
            val root = GeminiHttpClient.json.parseToJsonElement(cleaned).jsonObject
            val rawType = root["documentType"]?.jsonPrimitive?.contentOrNull
                ?.trim()
                ?.uppercase(Locale.US)
                ?: "UNKNOWN"
            val docType = when (rawType) {
                "SERVICE_RECEIPT" -> SmartScanDocumentType.SERVICE_RECEIPT
                "FUEL_RECEIPT" -> SmartScanDocumentType.FUEL_RECEIPT
                "UTILITY_BILL" -> SmartScanDocumentType.UTILITY_BILL
                "CHARGER_USAGE" -> SmartScanDocumentType.CHARGER_USAGE
                else -> SmartScanDocumentType.UNKNOWN
            }
            val matchedId = (root["matchedVehicleId"] as? JsonPrimitive)
                ?.contentOrNull
                ?.trim()
                ?.takeIf { it in allowedVehicleIds }

            return when (docType) {
                SmartScanDocumentType.SERVICE_RECEIPT -> {
                    val obj = (root["serviceReceipt"] as? JsonObject) ?: root
                    val parsed = ReceiptParserService.parseReceiptJsonResponse(obj.toString())
                        .copy(source = "gemini")
                    SmartDocumentScanResult(
                        documentType = SmartScanDocumentType.SERVICE_RECEIPT,
                        matchedVehicleId = matchedId,
                        serviceReceipt = parsed
                    )
                }

                SmartScanDocumentType.FUEL_RECEIPT -> {
                    val obj = (root["fuelReceipt"] as? JsonObject) ?: root
                    SmartDocumentScanResult(
                        documentType = SmartScanDocumentType.FUEL_RECEIPT,
                        matchedVehicleId = matchedId,
                        fuelReceipt = parseFuelReceiptObject(obj)
                    )
                }

                SmartScanDocumentType.UTILITY_BILL -> {
                    val obj = (root["utilityBill"] as? JsonObject) ?: root
                    val bill = ElectricityAiParserService.parseUtilityBillJsonResponse(obj.toString(), fileName)
                    SmartDocumentScanResult(
                        documentType = SmartScanDocumentType.UTILITY_BILL,
                        matchedVehicleId = matchedId,
                        utilityBill = bill
                    )
                }

                SmartScanDocumentType.CHARGER_USAGE -> {
                    val obj = (root["chargerUsage"] as? JsonObject) ?: root
                    val sessions = ElectricityAiParserService.parseChargerUsageJsonResponse(
                        rawJson = obj.toString(),
                        fileName = fileName
                    )
                    if (sessions.isEmpty()) {
                        SmartDocumentScanResult(
                            documentType = SmartScanDocumentType.UNKNOWN,
                            error = "No charging sessions found in scanned document."
                        )
                    } else {
                        SmartDocumentScanResult(
                            documentType = SmartScanDocumentType.CHARGER_USAGE,
                            matchedVehicleId = matchedId,
                            chargerImport = ParsedChargerImportResult(
                                sessions = sessions,
                                fileName = fileName,
                                source = "gemini"
                            )
                        )
                    }
                }

                SmartScanDocumentType.UNKNOWN -> SmartDocumentScanResult(
                    documentType = SmartScanDocumentType.UNKNOWN,
                    matchedVehicleId = null
                )
            }
        }

        internal fun parseFuelReceiptObject(obj: JsonObject): ParsedFuelReceiptDraft {
            val parsedDate = ElectricityImportParser.parseDateToLocalDate(
                (obj["date"] as? JsonPrimitive)?.contentOrNull
            )?.toString() ?: LocalDate.now().toString()
            val gallons = (obj["gallons"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0.0 }
            val totalCost = (obj["totalCost"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it >= 0.0 }
            val pricePerGallon = (obj["pricePerGallon"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0.0 }
            val odometer = (obj["odometer"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
            val stationName = (obj["stationName"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val isFullTank = (obj["isFullTank"] as? JsonPrimitive)?.booleanOrNull ?: true
            val notes = (obj["notes"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            return ParsedFuelReceiptDraft(
                date = parsedDate,
                gallons = gallons,
                totalCost = totalCost,
                pricePerGallon = pricePerGallon,
                odometer = odometer,
                stationName = stationName,
                isFullTank = isFullTank,
                notes = notes
            )
        }
    }

    suspend fun classifyAndExtractDocument(
        fileName: String,
        mimeType: String,
        fileBytes: ByteArray?,
        activeVehicles: List<ScanVehicleHint>
    ): SmartDocumentScanResult = withContext(Dispatchers.IO) {
        if (fileBytes == null || fileBytes.isEmpty()) {
            return@withContext SmartDocumentScanResult(
                documentType = SmartScanDocumentType.UNKNOWN,
                error = "Selected file was empty."
            )
        }

        val apiKey = preferencesManager?.getGeminiApiKey()
        if (apiKey.isNullOrBlank()) {
            return@withContext SmartDocumentScanResult(
                documentType = SmartScanDocumentType.UNKNOWN,
                error = "No Gemini API key configured."
            )
        }

        val vehiclesJson = buildVehicleHintsJson(activeVehicles)
        val prompt = """
            You are an automotive document classifier and structured extractor for a garage logbook app.
            Analyze the attached document (photo or PDF) and classify it into ONE of:
            - "SERVICE_RECEIPT": vehicle maintenance, repair, tire service, inspection, oil change, parts/labor invoice.
            - "FUEL_RECEIPT": gas station / gasoline fuel pump receipt showing gallons, $/gal, and total fuel cost.
            - "UTILITY_BILL": residential electric utility bill showing kWh usage, billing dates, total charges, and fixed/delivery/supply charges.
            - "CHARGER_USAGE": EV charger export screenshot or summary (e.g., Tesla Charge Stats, Wall Connector, Supercharger, ChargePoint, EVgo).
            - "UNKNOWN": if the document does not clearly fit any category above or is unreadable.

            Active garage vehicles (use strictly to set matchedVehicleId if year, make, or model matches the document, otherwise null):
            $vehiclesJson

            Return ONLY a valid JSON object matching:
            {
              "documentType": "SERVICE_RECEIPT" | "FUEL_RECEIPT" | "UTILITY_BILL" | "CHARGER_USAGE" | "UNKNOWN",
              "matchedVehicleId": "<matching vehicle id or null>",
              "serviceReceipt": {
                "title": "...",
                "date": "YYYY-MM-DD",
                "odometer": 12345,
                "cost": 45.67,
                "description": "..."
              },
              "fuelReceipt": {
                "date": "YYYY-MM-DD",
                "gallons": 12.345,
                "totalCost": 42.10,
                "pricePerGallon": 3.41,
                "odometer": 45000,
                "stationName": "Shell",
                "isFullTank": true,
                "notes": null
              },
              "utilityBill": {
                "providerName": "...",
                "billingStartDate": "YYYY-MM-DD",
                "billingEndDate": "YYYY-MM-DD",
                "totalKwh": 1250.0,
                "totalAmount": 195.40,
                "fixedCharges": 12.50,
                "isTouPlan": false,
                "offPeakSupplyRate": null,
                "onPeakSupplyRate": null,
                "distributionRatePerKwh": null,
                "offPeakKwh": null,
                "onPeakKwh": null,
                "breakdownItems": []
              },
              "chargerUsage": {
                "sessions": [
                  {
                    "startDate": "YYYY-MM-DD",
                    "endDate": "YYYY-MM-DD",
                    "kwh": 42.5,
                    "venue": "HOME",
                    "directCost": null,
                    "chargerName": "Home Wall Connector",
                    "isSummary": false
                  }
                ]
              }
            }
            Only populate the object matching documentType and leave the others null.
        """.trimIndent()

        try {
            val rawJson = httpClient.executeMultimodalJsonRequest(apiKey, prompt, mimeType, fileBytes)
            parseClassificationJsonResponse(
                rawJson = rawJson,
                fileName = fileName,
                allowedVehicleIds = activeVehicles.map { it.id }.toSet()
            )
        } catch (e: Exception) {
            Log.w(TAG, "Smart document scan failed: ${e.message}")
            SmartDocumentScanResult(
                documentType = SmartScanDocumentType.UNKNOWN,
                error = e.message ?: "Couldn't classify document."
            )
        }
    }
}
