package com.example.car_logger.ui.screens.home

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.UriContentReader
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.ParsedChargerImportResult
import com.example.car_logger.services.ParsedFuelReceiptDraft
import com.example.car_logger.services.ScanVehicleHint
import com.example.car_logger.services.SmartScanDocumentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

enum class SmartScanFallbackReason {
    NO_API_KEY,
    UNCERTAIN_CLASSIFICATION,
    AI_ERROR,
    READ_ERROR
}

@Immutable
data class SmartScanFallbackState(
    val reason: SmartScanFallbackReason,
    val message: String,
    val fileName: String,
    val stagedLocalReceiptPath: String?,
    val showFuelOption: Boolean,
    val showChargingOption: Boolean
)

@Immutable
data class PendingScannedServiceDraft(
    val draft: MaintenanceRecord,
    val stagedLocalReceiptPath: String?
)

internal class SmartDocumentScanController(
    private val scope: CoroutineScope,
    private val preferencesManager: PreferencesManager,
    private val uriContentReader: UriContentReader,
    private val geminiAiService: GeminiAiService,
    private val localReceiptAttachmentRepository: LocalReceiptAttachmentRepository,
    private val electricityImportController: ElectricityImportController,
    private val onOpenFuelDraft: (ParsedFuelReceiptDraft, String?, String?) -> Unit = { _, _, _ -> }
) {
    private val _isScanningDocument = MutableStateFlow(false)
    val isScanningDocument: StateFlow<Boolean> = _isScanningDocument.asStateFlow()

    private val _smartScanFallbackState = MutableStateFlow<SmartScanFallbackState?>(null)
    val smartScanFallbackState: StateFlow<SmartScanFallbackState?> = _smartScanFallbackState.asStateFlow()

    private val _pendingScannedServiceDraft = MutableStateFlow<PendingScannedServiceDraft?>(null)
    val pendingScannedServiceDraft: StateFlow<PendingScannedServiceDraft?> = _pendingScannedServiceDraft.asStateFlow()

    fun scanDocumentUri(
        uri: Uri,
        cars: List<Car>,
        includeFuelSupport: Boolean = false
    ) {
        scope.launch {
            val activeCars = cars.filter { !it.isArchived }
            val hasActiveEv = activeCars.any { it.isEv }
            val hasActiveGas = includeFuelSupport && activeCars.any { !it.isEv }

            // Clean up any abandoned staged files before starting a new scan
            _smartScanFallbackState.value?.stagedLocalReceiptPath?.let {
                localReceiptAttachmentRepository.deleteReceipt(it)
            }
            _smartScanFallbackState.value = null
            _pendingScannedServiceDraft.value?.stagedLocalReceiptPath?.let {
                localReceiptAttachmentRepository.deleteReceipt(it)
            }
            _pendingScannedServiceDraft.value = null

            _isScanningDocument.value = true
            try {
                val (fileName, mimeType, bytes) = withContext(Dispatchers.IO) {
                    val resolvedName = uriContentReader.resolveFileName(uri) ?: "scanned_document"
                    val resolvedMime = uriContentReader.resolveMimeType(uri, resolvedName)
                    val read = uriContentReader.readBytes(uri)
                    Triple(resolvedName, resolvedMime, read)
                }

                if (bytes == null || bytes.isEmpty()) {
                    _smartScanFallbackState.value = SmartScanFallbackState(
                        reason = SmartScanFallbackReason.READ_ERROR,
                        message = "Couldn't read $fileName. Choose an entry form manually.",
                        fileName = fileName,
                        stagedLocalReceiptPath = null,
                        showFuelOption = hasActiveGas,
                        showChargingOption = hasActiveEv
                    )
                    return@launch
                }

                val isCsv = fileName.endsWith(".csv", ignoreCase = true) ||
                    mimeType.contains("csv", ignoreCase = true) ||
                    mimeType == "text/plain" ||
                    mimeType == "text/comma-separated-values"

                if (isCsv) {
                    val parsed = withContext(Dispatchers.IO) {
                        ElectricityImportParser.parseChargerCsv(fileName, String(bytes, Charsets.UTF_8))
                    }
                    val importResult = if (parsed.isNotEmpty()) {
                        ParsedChargerImportResult(sessions = parsed, fileName = fileName, source = "csv")
                    } else {
                        ParsedChargerImportResult(
                            sessions = emptyList(),
                            fileName = fileName,
                            source = "csv",
                            error = "Couldn't detect date and kWh columns in $fileName. Try a screenshot or PDF, or enter it manually."
                        )
                    }
                    electricityImportController.presentParsedChargerImport(importResult)
                    return@launch
                }

                val stagedPath = localReceiptAttachmentRepository.saveReceiptBytes(
                    prefix = "scan",
                    bytes = bytes,
                    fileName = fileName,
                    mimeType = mimeType
                ).getOrNull()

                val apiKey = withContext(Dispatchers.IO) { preferencesManager.getGeminiApiKey() }
                if (apiKey.isNullOrBlank()) {
                    _smartScanFallbackState.value = SmartScanFallbackState(
                        reason = SmartScanFallbackReason.NO_API_KEY,
                        message = "Add a Gemini API key in Settings to scan photos and PDFs automatically, or choose a form to enter details manually.",
                        fileName = fileName,
                        stagedLocalReceiptPath = stagedPath,
                        showFuelOption = hasActiveGas,
                        showChargingOption = hasActiveEv
                    )
                    return@launch
                }

                val vehicleHints = activeCars.map { car ->
                    ScanVehicleHint(
                        id = car.id,
                        year = car.year,
                        make = car.make,
                        model = car.model
                    )
                }

                val scanResult = geminiAiService.classifyAndExtractDocument(
                    fileName = fileName,
                    mimeType = mimeType,
                    fileBytes = bytes,
                    activeVehicles = vehicleHints
                )

                when (scanResult.documentType) {
                    SmartScanDocumentType.SERVICE_RECEIPT -> {
                        val parsed = scanResult.serviceReceipt
                        val carId = scanResult.matchedVehicleId
                            ?.takeIf { id -> activeCars.any { it.id == id } }
                            ?: activeCars.firstOrNull()?.id
                            ?: ""
                        val matchedCar = activeCars.firstOrNull { it.id == carId }
                        val draft = MaintenanceRecord(
                            id = UUID.randomUUID().toString(),
                            carId = carId,
                            title = parsed?.title ?: "",
                            date = parsed?.date ?: LocalDate.now().toString(),
                            odometer = parsed?.odometer?.takeIf { it > 0 } ?: (matchedCar?.odometer ?: 0),
                            description = parsed?.description,
                            cost = parsed?.cost,
                            localReceiptPath = stagedPath
                        )
                        _pendingScannedServiceDraft.value = PendingScannedServiceDraft(
                            draft = draft,
                            stagedLocalReceiptPath = stagedPath
                        )
                    }

                    SmartScanDocumentType.FUEL_RECEIPT -> {
                        val parsedFuel = scanResult.fuelReceipt
                        if (includeFuelSupport && parsedFuel != null && activeCars.any { !it.isEv }) {
                            val activeGasCars = activeCars.filter { !it.isEv }
                            val matchedGasCarId = scanResult.matchedVehicleId
                                ?.takeIf { id -> activeGasCars.any { it.id == id } }
                                ?: activeGasCars.first().id
                            onOpenFuelDraft(parsedFuel, matchedGasCarId, stagedPath)
                        } else {
                            _smartScanFallbackState.value = SmartScanFallbackState(
                                reason = SmartScanFallbackReason.UNCERTAIN_CLASSIFICATION,
                                message = "Couldn't match this receipt automatically. Choose a form to enter details with your receipt attached.",
                                fileName = fileName,
                                stagedLocalReceiptPath = stagedPath,
                                showFuelOption = hasActiveGas,
                                showChargingOption = hasActiveEv
                            )
                        }
                    }

                    SmartScanDocumentType.UTILITY_BILL -> {
                        localReceiptAttachmentRepository.deleteReceipt(stagedPath)
                        val bill = scanResult.utilityBill
                            ?: ElectricityImportParser.fallbackBillDraftFromFilename(fileName)
                        electricityImportController.presentParsedUtilityBill(bill)
                    }

                    SmartScanDocumentType.CHARGER_USAGE -> {
                        localReceiptAttachmentRepository.deleteReceipt(stagedPath)
                        val charger = scanResult.chargerImport ?: ParsedChargerImportResult(
                            sessions = emptyList(),
                            fileName = fileName,
                            source = "manual",
                            error = "No charging sessions found. Enter usage manually."
                        )
                        electricityImportController.presentParsedChargerImport(charger)
                    }

                    SmartScanDocumentType.UNKNOWN -> {
                        val reason = if (!scanResult.error.isNullOrBlank()) {
                            SmartScanFallbackReason.AI_ERROR
                        } else {
                            SmartScanFallbackReason.UNCERTAIN_CLASSIFICATION
                        }
                        val msg = scanResult.error?.takeIf { it.isNotBlank() }
                            ?: "Couldn't confidently identify $fileName. Choose a document type to continue manually."
                        _smartScanFallbackState.value = SmartScanFallbackState(
                            reason = reason,
                            message = msg,
                            fileName = fileName,
                            stagedLocalReceiptPath = stagedPath,
                            showFuelOption = hasActiveGas,
                            showChargingOption = hasActiveEv
                        )
                    }
                }
            } finally {
                _isScanningDocument.value = false
            }
        }
    }

    fun selectFallbackServiceRecord(cars: List<Car>) {
        val fallback = _smartScanFallbackState.value ?: return
        _smartScanFallbackState.value = null
        val activeCars = cars.filter { !it.isArchived }
        val firstCar = activeCars.firstOrNull()
        val stagedPath = fallback.stagedLocalReceiptPath
        _pendingScannedServiceDraft.value = PendingScannedServiceDraft(
            draft = MaintenanceRecord(
                id = UUID.randomUUID().toString(),
                carId = firstCar?.id ?: "",
                title = "",
                date = LocalDate.now().toString(),
                odometer = firstCar?.odometer ?: 0,
                localReceiptPath = stagedPath
            ),
            stagedLocalReceiptPath = stagedPath
        )
    }

    fun selectFallbackFuelFillUp(cars: List<Car>) {
        val fallback = _smartScanFallbackState.value ?: return
        _smartScanFallbackState.value = null
        val activeGasCar = cars.firstOrNull { !it.isArchived && !it.isEv }
        val stagedPath = fallback.stagedLocalReceiptPath
        onOpenFuelDraft(
            ParsedFuelReceiptDraft(
                date = LocalDate.now().toString(),
                odometer = activeGasCar?.odometer
            ),
            activeGasCar?.id,
            stagedPath
        )
    }

    fun selectFallbackUtilityBill() {
        val fallback = _smartScanFallbackState.value
        _smartScanFallbackState.value = null
        scope.launch {
            localReceiptAttachmentRepository.deleteReceipt(fallback?.stagedLocalReceiptPath)
        }
        electricityImportController.openManualUtilityBillSheet()
    }

    fun selectFallbackChargingSession() {
        val fallback = _smartScanFallbackState.value
        _smartScanFallbackState.value = null
        scope.launch {
            localReceiptAttachmentRepository.deleteReceipt(fallback?.stagedLocalReceiptPath)
        }
        electricityImportController.openManualChargerUsageSheet()
    }

    fun dismissFallback() {
        val fallback = _smartScanFallbackState.value ?: return
        _smartScanFallbackState.value = null
        scope.launch {
            localReceiptAttachmentRepository.deleteReceipt(fallback.stagedLocalReceiptPath)
        }
    }

    fun consumePendingServiceDraftOnSave() {
        _pendingScannedServiceDraft.value = null
    }

    fun dismissPendingServiceDraft() {
        val draft = _pendingScannedServiceDraft.value ?: return
        _pendingScannedServiceDraft.value = null
        scope.launch {
            localReceiptAttachmentRepository.deleteReceipt(draft.stagedLocalReceiptPath)
        }
    }
}
