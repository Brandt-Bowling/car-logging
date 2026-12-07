package com.example.car_logger.services

import kotlinx.serialization.Serializable

enum class SmartScanDocumentType {
    SERVICE_RECEIPT,
    FUEL_RECEIPT,
    UTILITY_BILL,
    CHARGER_USAGE,
    UNKNOWN
}

@Serializable
data class ScanVehicleHint(
    val id: String,
    val year: Int,
    val make: String,
    val model: String
)

data class ParsedFuelReceiptDraft(
    val date: String,
    val gallons: Double? = null,
    val totalCost: Double? = null,
    val pricePerGallon: Double? = null,
    val odometer: Int? = null,
    val stationName: String? = null,
    val isFullTank: Boolean = true,
    val notes: String? = null
)

data class SmartDocumentScanResult(
    val documentType: SmartScanDocumentType,
    val matchedVehicleId: String? = null,
    val serviceReceipt: ParsedReceiptResult? = null,
    val fuelReceipt: ParsedFuelReceiptDraft? = null,
    val utilityBill: ParsedUtilityBillDraft? = null,
    val chargerImport: ParsedChargerImportResult? = null,
    val error: String? = null
)
