package com.example.car_logger.ui.screens.home.tabs.insights.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.UtilityBillBreakdownCodec
import com.example.car_logger.services.UtilityBillBreakdownMetadata
import com.example.car_logger.services.UtilityBillSaveRequest
import com.example.car_logger.services.UtilityBillSource
import com.example.car_logger.ui.screens.home.tabs.insights.UtilityBillSheetMode
import java.time.YearMonth
import java.util.Locale

fun formatRateForInput(rate: Double): String {
    val fourDecimals = String.format(Locale.US, "%.4f", rate)
    return if (fourDecimals.endsWith("0")) fourDecimals.dropLast(1) else fourDecimals
}

@Stable
class UtilityBillReviewState(
    mode: UtilityBillSheetMode.Open,
    defaultStart: String,
    defaultEnd: String,
    initialTouOffPeakTotal: Double?
) {
    private val draft = (mode as? UtilityBillSheetMode.ReviewDraft)?.draft
    private val editingBill = (mode as? UtilityBillSheetMode.EditSaved)?.bill
        ?: (mode as? UtilityBillSheetMode.ReviewDraft)?.editingBill

    val editingBillId: String? = editingBill?.id
    private val preservedUploadedAtMs: Long? = editingBill?.uploadedAtMs
    private val baseMetadata: UtilityBillBreakdownMetadata = when {
        draft != null -> UtilityBillBreakdownCodec.extractMetadata(draft)
        editingBill != null -> UtilityBillBreakdownCodec.extractMetadata(editingBill)
        else -> UtilityBillBreakdownMetadata(source = UtilityBillSource.MANUAL)
    }

    private val initialProvider = draft?.providerName?.ifBlank { "" }
        ?: editingBill?.providerName
        ?: ""
    private val initialStart = draft?.startDateIso?.ifBlank { defaultStart }
        ?: editingBill?.let { ElectricityImportParser.formatEpochMsToIsoDate(it.startDateMs) }
        ?: defaultStart
    private val initialEnd = draft?.endDateIso?.ifBlank { defaultEnd }
        ?: editingBill?.let { ElectricityImportParser.formatEpochMsToIsoDate(it.endDateMs) }
        ?: defaultEnd
    private val initialAmount = draft?.totalAmount ?: editingBill?.totalAmount
    private val initialFixed = draft?.fixedCharges ?: editingBill?.fixedCharges
    private val initialKwh = draft?.totalKwh ?: editingBill?.totalKwh
    private val initialOffPeakSupply = baseMetadata.offPeakSupplyRate
    private val initialDistRate = baseMetadata.distributionRatePerKwh

    var providerText by mutableStateOf(initialProvider)
        private set

    var startDateText by mutableStateOf(initialStart)
        private set

    var endDateText by mutableStateOf(initialEnd)
        private set

    var totalAmountText by mutableStateOf(
        initialAmount?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.2f", it) } ?: ""
    )
        private set

    var fixedChargesText by mutableStateOf(
        initialFixed?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.2f", it) } ?: "0.00"
    )
        private set

    var totalKwhText by mutableStateOf(
        initialKwh?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) } ?: ""
    )
        private set

    var offPeakSupplyText by mutableStateOf(
        initialOffPeakSupply?.takeIf { it > 0.0 }?.let(::formatRateForInput) ?: ""
    )
        private set

    var distributionRateText by mutableStateOf(
        initialDistRate?.takeIf { it >= 0.0 }?.let(::formatRateForInput) ?: ""
    )
        private set

    var useOverrideRate by mutableStateOf(
        when {
            draft != null -> draft.isTouPlan && initialTouOffPeakTotal != null
            editingBill != null -> editingBill.overrideRate != null
            else -> false
        }
    )
        private set

    var overrideRateText by mutableStateOf(
        when {
            draft != null -> initialTouOffPeakTotal?.let(::formatRateForInput)
                ?: editingBill?.overrideRate?.let(::formatRateForInput)
                ?: ""
            editingBill != null -> editingBill.overrideRate?.let(::formatRateForInput)
                ?: initialTouOffPeakTotal?.let(::formatRateForInput)
                ?: ""
            else -> ""
        }
    )
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    val parsedAmount: Double get() = totalAmountText.toDoubleOrNull() ?: 0.0
    val parsedFixed: Double get() = fixedChargesText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val parsedKwh: Double get() = totalKwhText.toDoubleOrNull() ?: 0.0
    val calculatedRate: Double
        get() = ElectricityImportParser.calculateVariableBlendedRate(
            totalAmount = parsedAmount,
            fixedCharges = parsedFixed,
            totalKwh = parsedKwh
        )
    val parsedSupplyComponent: Double? get() = offPeakSupplyText.toDoubleOrNull()?.takeIf { it >= 0.0 }
    val parsedDistComponent: Double? get() = distributionRateText.toDoubleOrNull()?.takeIf { it >= 0.0 }
    val parsedOverride: Double? get() = if (useOverrideRate) overrideRateText.toDoubleOrNull() else null
    val hasBreakdownContent: Boolean
        get() = draft != null || editingBill != null || parsedAmount > 0.0 || parsedKwh > 0.0

    fun toBreakdownState(): UtilityBillBreakdownState =
        UtilityBillBreakdownState(
            breakdownItems = baseMetadata.breakdownItems,
            offPeakKwh = baseMetadata.offPeakKwh,
            onPeakKwh = baseMetadata.onPeakKwh,
            offPeakSupplyRate = parsedSupplyComponent,
            onPeakSupplyRate = baseMetadata.onPeakSupplyRate,
            distributionRatePerKwh = parsedDistComponent,
            totalAmount = parsedAmount,
            fixedCharges = parsedFixed,
            totalKwh = parsedKwh,
            calculatedEffectiveRate = calculatedRate,
            useOverrideRate = useOverrideRate,
            overrideRate = parsedOverride
        )

    fun updateProvider(value: String) {
        providerText = value
        errorMessage = null
    }

    fun updateStartDate(value: String) {
        startDateText = value
        errorMessage = null
    }

    fun updateEndDate(value: String) {
        endDateText = value
        errorMessage = null
    }

    fun updateTotalAmount(value: String) {
        totalAmountText = value
        errorMessage = null
    }

    fun updateFixedCharges(value: String) {
        fixedChargesText = value
        errorMessage = null
    }

    fun updateTotalKwh(value: String) {
        totalKwhText = value
        errorMessage = null
    }

    fun updateUseOverrideRate(enabled: Boolean) {
        useOverrideRate = enabled
    }

    fun updateOffPeakSupply(newVal: String) {
        offPeakSupplyText = newVal
        errorMessage = null
        val s = newVal.toDoubleOrNull()
        val d = distributionRateText.toDoubleOrNull() ?: 0.0
        if (s != null && s >= 0.0) {
            overrideRateText = formatRateForInput(s + d.coerceAtLeast(0.0))
        }
    }

    fun updateDistributionRate(newVal: String) {
        distributionRateText = newVal
        errorMessage = null
        val s = offPeakSupplyText.toDoubleOrNull() ?: 0.0
        val d = newVal.toDoubleOrNull()
        if (d != null && d >= 0.0) {
            overrideRateText = formatRateForInput(s.coerceAtLeast(0.0) + d)
        } else if (newVal.isBlank() && offPeakSupplyText.toDoubleOrNull() != null) {
            overrideRateText = formatRateForInput(s.coerceAtLeast(0.0))
        }
    }

    fun updateOverrideRate(value: String) {
        overrideRateText = value
        errorMessage = null
    }

    fun findExactMatchingBill(existingBills: List<UtilityBillEntity>): UtilityBillEntity? {
        val parsedStartMs = ElectricityImportParser.parseDateToStartOfDayMs(startDateText) ?: return null
        val parsedEndMs = ElectricityImportParser.parseDateToEndOfDayMs(endDateText) ?: return null
        val startIso = ElectricityImportParser.formatEpochMsToIsoDate(parsedStartMs)
        val endIso = ElectricityImportParser.formatEpochMsToIsoDate(parsedEndMs)
        return existingBills.firstOrNull { bill ->
            bill.id != editingBillId &&
                ElectricityImportParser.formatEpochMsToIsoDate(bill.startDateMs) == startIso &&
                ElectricityImportParser.formatEpochMsToIsoDate(bill.endDateMs) == endIso
        }
    }

    fun submit(
        replaceExistingId: String?,
        onSave: (UtilityBillSaveRequest) -> Unit
    ) {
        val sMs = ElectricityImportParser.parseDateToStartOfDayMs(startDateText)
        val eMs = ElectricityImportParser.parseDateToEndOfDayMs(endDateText)
        val kwh = totalKwhText.toDoubleOrNull()
        val amount = totalAmountText.toDoubleOrNull()
        val fixed = fixedChargesText.toDoubleOrNull() ?: 0.0
        val custom = if (useOverrideRate) overrideRateText.toDoubleOrNull() else null

        when {
            sMs == null || eMs == null -> errorMessage = "Enter valid start and end dates (YYYY-MM-DD)."
            eMs < sMs -> errorMessage = "End date cannot be before start date."
            kwh == null || kwh <= 0.0 -> errorMessage = "Enter billed usage above 0 kWh."
            amount == null || amount <= 0.0 -> errorMessage = "Enter a bill amount above $0."
            useOverrideRate && (custom == null || custom <= 0.0) ->
                errorMessage = "Enter a custom rate above $0."
            else -> {
                val supplyRate = parsedSupplyComponent?.takeIf { it > 0.0 }
                val resolvedIsTouPlan = baseMetadata.isTouPlan || (useOverrideRate && supplyRate != null)
                onSave(
                    UtilityBillSaveRequest(
                        providerName = providerText.trim().ifBlank { "Electric bill" },
                        startDateMs = sMs,
                        endDateMs = eMs,
                        totalKwh = kwh,
                        totalAmount = amount,
                        fixedCharges = fixed.coerceAtLeast(0.0),
                        overrideRate = custom,
                        editingBillId = editingBillId,
                        replaceExistingId = replaceExistingId,
                        preservedUploadedAtMs = preservedUploadedAtMs,
                        metadata = baseMetadata.copy(
                            isTouPlan = resolvedIsTouPlan,
                            offPeakSupplyRate = supplyRate,
                            distributionRatePerKwh = parsedDistComponent
                        )
                    )
                )
            }
        }
    }
}

@Composable
fun rememberUtilityBillReviewState(mode: UtilityBillSheetMode.Open): UtilityBillReviewState {
    val defaultMonth = remember { YearMonth.now() }
    val defaultStart = remember { defaultMonth.atDay(1).toString() }
    val defaultEnd = remember { defaultMonth.atEndOfMonth().toString() }
    val stateKey: Any = when (mode) {
        UtilityBillSheetMode.Manual -> "manual"
        is UtilityBillSheetMode.EditSaved -> "edit:${mode.bill.id}:${mode.bill.uploadedAtMs}"
        is UtilityBillSheetMode.ReviewDraft -> mode
    }
    val initialTouOffPeakTotal = remember(stateKey) {
        val draft = (mode as? UtilityBillSheetMode.ReviewDraft)?.draft
        val bill = (mode as? UtilityBillSheetMode.EditSaved)?.bill
            ?: (mode as? UtilityBillSheetMode.ReviewDraft)?.editingBill
        ElectricityImportParser.calculateTouOffPeakRate(
            offPeakSupplyRate = draft?.offPeakSupplyRate ?: bill?.offPeakSupplyRate,
            distributionRatePerKwh = draft?.distributionRatePerKwh ?: bill?.distributionRatePerKwh
        )
    }
    return remember(stateKey) {
        UtilityBillReviewState(
            mode = mode,
            defaultStart = defaultStart,
            defaultEnd = defaultEnd,
            initialTouOffPeakTotal = initialTouOffPeakTotal
        )
    }
}
