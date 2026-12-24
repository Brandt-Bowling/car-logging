package com.example.car_logger

import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.services.BillLineItemCategory
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.ParsedBillLineItem
import com.example.car_logger.services.ParsedUtilityBillDraft
import com.example.car_logger.services.UtilityBillBreakdownCodec
import com.example.car_logger.services.UtilityBillSaveRequest
import com.example.car_logger.services.UtilityBillSource
import com.example.car_logger.ui.screens.home.tabs.insights.UtilityBillSheetMode
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillDetailMapper
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillRateFormatter
import com.example.car_logger.ui.screens.home.tabs.insights.review.UtilityBillReviewState
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UtilityBillBreakdownCodecTest {

    private val utc = ZoneId.of("UTC")

    private fun epochDayMs(dateIso: String): Long =
        LocalDate.parse(dateIso).atStartOfDay(utc).toInstant().toEpochMilli()

    @Test
    fun `encodeLineItems and decodeLineItems round-trip valid items and filter blank labels`() {
        val items = listOf(
            ParsedBillLineItem("  Off-Peak Supply  ", "OFF_PEAK_SUPPLY", kwh = 980.0, ratePerKwh = 0.082, amount = 80.36),
            ParsedBillLineItem("   ", "TAX_OR_OTHER", amount = 1.25),
            ParsedBillLineItem("Customer Charge", "FIXED", amount = 12.50),
            ParsedBillLineItem("Bill Credit", "TAX_OR_OTHER", amount = -5.00)
        )

        val encoded = UtilityBillBreakdownCodec.encodeLineItems(items)
        assertTrue(!encoded.isNullOrBlank())

        val decoded = UtilityBillBreakdownCodec.decodeLineItems(encoded)
        assertEquals(3, decoded.size)
        assertEquals("Off-Peak Supply", decoded[0].label)
        assertEquals(980.0, decoded[0].kwh!!, 0.001)
        assertEquals(0.082, decoded[0].ratePerKwh!!, 0.0001)
        assertEquals(80.36, decoded[0].amount!!, 0.001)
        assertEquals("Customer Charge", decoded[1].label)
        assertNull(decoded[1].kwh)
        assertEquals(-5.00, decoded[2].amount!!, 0.001)

        assertNull(UtilityBillBreakdownCodec.encodeLineItems(emptyList()))
        assertNull(UtilityBillBreakdownCodec.encodeLineItems(listOf(ParsedBillLineItem("  ", "FIXED"))))
    }

    @Test
    fun `decodeLineItems safely returns emptyList for null, blank, or malformed JSON`() {
        assertTrue(UtilityBillBreakdownCodec.decodeLineItems(null).isEmpty())
        assertTrue(UtilityBillBreakdownCodec.decodeLineItems("   ").isEmpty())
        assertTrue(UtilityBillBreakdownCodec.decodeLineItems("{invalid-json").isEmpty())
    }

    @Test
    fun `formatPeriodWithYear formats same-day, same-year, and cross-year ranges`() {
        assertEquals(
            "Oct 15, 2026",
            ElectricityImportParser.formatPeriodWithYear(epochDayMs("2026-10-15"), epochDayMs("2026-10-15"), utc)
        )
        assertEquals(
            "Oct 1 – Oct 31, 2026",
            ElectricityImportParser.formatPeriodWithYear(epochDayMs("2026-10-01"), epochDayMs("2026-10-31"), utc)
        )
        assertEquals(
            "Dec 15, 2025 – Jan 14, 2026",
            ElectricityImportParser.formatPeriodWithYear(epochDayMs("2025-12-15"), epochDayMs("2026-01-14"), utc)
        )
    }

    @Test
    fun `toDetailUiModel maps TOU, custom-modified TOU, flat override, flat, and legacy bills accurately`() {
        val itemsJson = UtilityBillBreakdownCodec.encodeLineItems(
            listOf(
                ParsedBillLineItem("Off-Peak Supply", BillLineItemCategory.OFF_PEAK_SUPPLY, 900.0, 0.082, 73.80),
                ParsedBillLineItem("Delivery", BillLineItemCategory.DISTRIBUTION, 1200.0, 0.068, 81.60)
            )
        )

        val touBill = UtilityBillEntity(
            id = "b_tou",
            providerName = "DTE Energy",
            startDateMs = epochDayMs("2026-10-01"),
            endDateMs = epochDayMs("2026-10-31"),
            totalKwh = 1200.0,
            totalAmount = 210.0,
            fixedCharges = 12.0,
            calculatedRate = 0.165,
            overrideRate = 0.150,
            effectiveRate = 0.150,
            uploadedAtMs = 1L,
            source = UtilityBillSource.GEMINI,
            fileName = "dte_oct.pdf",
            isTouPlan = true,
            offPeakSupplyRate = 0.082,
            onPeakSupplyRate = 0.185,
            distributionRatePerKwh = 0.068,
            offPeakKwh = 900.0,
            onPeakKwh = 300.0,
            breakdownItemsJson = itemsJson
        )
        val touModel = UtilityBillDetailMapper.toDetailUiModel(touBill, utc)
        assertEquals("DTE Energy", touModel.providerTitle)
        assertEquals("Oct 1 – Oct 31, 2026", touModel.periodLabel)
        assertEquals("Scanned from dte_oct.pdf · TOU plan", touModel.sourceMetadataLabel)
        assertTrue(touModel.isAiScanned)
        assertEquals("OFF-PEAK EV RATE", touModel.rateSummary.overline)
        assertEquals("Supply $0.082 + Delivery $0.068", touModel.rateSummary.subtitle)
        assertEquals("$0.150/kWh", touModel.rateSummary.formattedRate)
        assertEquals("$210.00", touModel.formattedTotalAmount)
        assertEquals("$12.00", touModel.formattedFixedCharges)
        assertEquals("1,200 kWh", touModel.formattedTotalKwh)
        assertEquals(2, touModel.breakdownState.breakdownItems.size)
        assertTrue(touModel.breakdownState.useOverrideRate)
        assertEquals(0.150, touModel.breakdownState.overrideRate!!, 0.0001)
        assertFalse(touModel.showNoLineItemsHint)

        val customModifiedTou = touBill.copy(overrideRate = 0.135, effectiveRate = 0.135)
        val customTouModel = UtilityBillDetailMapper.toDetailUiModel(customModifiedTou, utc)
        assertEquals("OFF-PEAK EV RATE", customTouModel.rateSummary.overline)
        assertEquals("Custom off-peak override", customTouModel.rateSummary.subtitle)

        val flatOverrideBill = UtilityBillEntity(
            id = "b_override",
            providerName = "Consumers",
            startDateMs = epochDayMs("2026-10-01"),
            endDateMs = epochDayMs("2026-10-31"),
            totalKwh = 85.5,
            totalAmount = 25.0,
            fixedCharges = 5.0,
            calculatedRate = 0.234,
            overrideRate = 0.14,
            effectiveRate = 0.14,
            uploadedAtMs = 2L
        )
        val overrideModel = UtilityBillDetailMapper.toDetailUiModel(flatOverrideBill, utc)
        assertEquals("CUSTOM RATE", overrideModel.rateSummary.overline)
        assertEquals("Custom rate override", overrideModel.rateSummary.subtitle)
        assertEquals("85.5 kWh", overrideModel.formattedTotalKwh)
        assertTrue(overrideModel.showNoLineItemsHint)

        val legacyBill = flatOverrideBill.copy(id = "b_legacy", overrideRate = null, effectiveRate = 0.234)
        val legacyModel = UtilityBillDetailMapper.toDetailUiModel(legacyBill, utc)
        assertEquals("EFFECTIVE RATE", legacyModel.rateSummary.overline)
        assertNull(legacyModel.sourceMetadataLabel)
        assertFalse(legacyModel.isAiScanned)
        assertTrue(legacyModel.showNoLineItemsHint)
        assertFalse(legacyModel.breakdownState.useOverrideRate)
    }

    @Test
    fun `formatRateSummary handles TOU sum match, boundary mismatch, flat override, volumetric, and zero kWh`() {
        val touMatch = UtilityBillRateFormatter.formatRateSummary(
            totalAmount = 210.0,
            fixedCharges = 12.0,
            totalKwh = 1200.0,
            calculatedRate = 0.165,
            overrideRate = 0.1504,
            offPeakSupplyRate = 0.082,
            distributionRatePerKwh = 0.068,
            emptySubtitle = "Empty"
        )
        assertEquals("OFF-PEAK EV RATE", touMatch.overline)
        assertEquals("Supply $0.082 + Delivery $0.068", touMatch.subtitle)
        assertEquals("$0.150/kWh", touMatch.formattedRate)

        val touBoundaryMismatch = UtilityBillRateFormatter.formatRateSummary(
            totalAmount = 210.0,
            fixedCharges = 12.0,
            totalKwh = 1200.0,
            calculatedRate = 0.165,
            overrideRate = 0.1506,
            offPeakSupplyRate = 0.082,
            distributionRatePerKwh = 0.068,
            emptySubtitle = "Empty"
        )
        assertEquals("OFF-PEAK EV RATE", touBoundaryMismatch.overline)
        assertEquals("Custom off-peak override", touBoundaryMismatch.subtitle)

        val flatOverride = UtilityBillRateFormatter.formatRateSummary(
            totalAmount = 100.0,
            fixedCharges = 10.0,
            totalKwh = 500.0,
            calculatedRate = 0.18,
            overrideRate = 0.125,
            offPeakSupplyRate = null,
            distributionRatePerKwh = null,
            emptySubtitle = "Empty"
        )
        assertEquals("CUSTOM RATE", flatOverride.overline)
        assertEquals("Custom rate override", flatOverride.subtitle)
        assertEquals("$0.125/kWh", flatOverride.formattedRate)

        val volumetric = UtilityBillRateFormatter.formatRateSummary(
            totalAmount = 190.0,
            fixedCharges = 10.0,
            totalKwh = 1000.0,
            calculatedRate = 0.18,
            overrideRate = null,
            offPeakSupplyRate = null,
            distributionRatePerKwh = null,
            emptySubtitle = "Empty"
        )
        assertEquals("EFFECTIVE RATE", volumetric.overline)
        assertEquals("$180.00 ÷ 1,000 kWh", volumetric.subtitle)
        assertEquals("$0.180/kWh", volumetric.formattedRate)

        val zeroKwh = UtilityBillRateFormatter.formatRateSummary(
            totalAmount = 0.0,
            fixedCharges = 0.0,
            totalKwh = 0.0,
            calculatedRate = 0.0,
            overrideRate = null,
            offPeakSupplyRate = null,
            distributionRatePerKwh = null,
            emptySubtitle = "Enter bill totals"
        )
        assertEquals("EFFECTIVE RATE", zeroKwh.overline)
        assertEquals("Enter bill totals", zeroKwh.subtitle)
        assertEquals("$0.000/kWh", zeroKwh.formattedRate)
    }

    @Test
    fun `UtilityBillReviewState handles EditSaved TOU defaults, custom override, date collision, rescan draft, and manual TOU submit`() {
        val startMs = ElectricityImportParser.parseDateToStartOfDayMs("2026-10-01")!!
        val endMs = ElectricityImportParser.parseDateToEndOfDayMs("2026-10-31")!!
        val touNoOverride = UtilityBillEntity(
            id = "bill_tou_no_override",
            providerName = "DTE Energy",
            startDateMs = startMs,
            endDateMs = endMs,
            totalKwh = 1000.0,
            totalAmount = 190.0,
            fixedCharges = 10.0,
            calculatedRate = 0.18,
            overrideRate = null,
            effectiveRate = 0.18,
            uploadedAtMs = 777L,
            source = UtilityBillSource.GEMINI,
            fileName = "dte_oct.pdf",
            isTouPlan = true,
            offPeakSupplyRate = 0.082,
            onPeakSupplyRate = 0.19,
            distributionRatePerKwh = 0.068
        )
        val editNoOverrideState = UtilityBillReviewState(
            mode = UtilityBillSheetMode.EditSaved(touNoOverride),
            defaultStart = "2026-11-01",
            defaultEnd = "2026-11-30",
            initialTouOffPeakTotal = 0.150
        )
        assertFalse(editNoOverrideState.useOverrideRate)
        assertEquals("0.150", editNoOverrideState.overrideRateText)
        assertNull(editNoOverrideState.findExactMatchingBill(listOf(touNoOverride)))

        val otherSameDates = touNoOverride.copy(id = "other_bill")
        assertEquals(otherSameDates, editNoOverrideState.findExactMatchingBill(listOf(touNoOverride, otherSameDates)))

        val touWithOverride = touNoOverride.copy(overrideRate = 0.135, effectiveRate = 0.135)
        val editCustomState = UtilityBillReviewState(
            mode = UtilityBillSheetMode.EditSaved(touWithOverride),
            defaultStart = "2026-11-01",
            defaultEnd = "2026-11-30",
            initialTouOffPeakTotal = 0.150
        )
        assertTrue(editCustomState.useOverrideRate)
        assertEquals("0.135", editCustomState.overrideRateText)

        // ReviewDraft(draft, editingBill) hydrates from draft while preserving editingBillId and uploadedAtMs
        val draftItems = listOf(ParsedBillLineItem("Off-Peak", BillLineItemCategory.OFF_PEAK_SUPPLY, 800.0, 0.075, 60.0))
        val rescannedDraft = ParsedUtilityBillDraft(
            providerName = "DTE Revised",
            startDateIso = "2026-10-02",
            endDateIso = "2026-10-31",
            totalKwh = 1100.0,
            totalAmount = 205.0,
            fixedCharges = 12.0,
            source = UtilityBillSource.GEMINI,
            fileName = "dte_oct_v2.pdf",
            isTouPlan = true,
            offPeakSupplyRate = 0.075,
            onPeakSupplyRate = 0.18,
            distributionRatePerKwh = 0.065,
            breakdownItems = draftItems
        )
        val rescanState = UtilityBillReviewState(
            mode = UtilityBillSheetMode.ReviewDraft(rescannedDraft, editingBill = touWithOverride),
            defaultStart = "2026-11-01",
            defaultEnd = "2026-11-30",
            initialTouOffPeakTotal = 0.140
        )
        assertEquals("DTE Revised", rescanState.providerText)
        assertEquals("2026-10-02", rescanState.startDateText)
        assertTrue(rescanState.useOverrideRate)
        assertEquals("0.140", rescanState.overrideRateText)

        var rescannedRequest: UtilityBillSaveRequest? = null
        rescanState.submit(replaceExistingId = null) { rescannedRequest = it }
        assertNotNull(rescannedRequest)
        assertEquals("bill_tou_no_override", rescannedRequest!!.editingBillId)
        assertEquals(777L, rescannedRequest!!.preservedUploadedAtMs)
        assertEquals(0.140, rescannedRequest!!.overrideRate!!, 0.0001)
        assertTrue(rescannedRequest!!.metadata.isTouPlan)
        assertEquals("dte_oct_v2.pdf", rescannedRequest!!.metadata.fileName)
        assertEquals(draftItems, rescannedRequest!!.metadata.breakdownItems)

        // Manual bill with override enabled and off-peak supply entered marks metadata.isTouPlan = true
        val manualState = UtilityBillReviewState(
            mode = UtilityBillSheetMode.Manual,
            defaultStart = "2026-11-01",
            defaultEnd = "2026-11-30",
            initialTouOffPeakTotal = null
        )
        manualState.updateTotalAmount("180.00")
        manualState.updateTotalKwh("900")
        manualState.updateOffPeakSupply("0.08")
        manualState.updateDistributionRate("0.06")
        manualState.updateUseOverrideRate(true)
        var manualRequest: UtilityBillSaveRequest? = null
        manualState.submit(replaceExistingId = null) { manualRequest = it }
        assertNotNull(manualRequest)
        assertTrue(manualRequest!!.metadata.isTouPlan)
        assertEquals(0.08, manualRequest!!.metadata.offPeakSupplyRate!!, 0.0001)
        assertEquals(0.06, manualRequest!!.metadata.distributionRatePerKwh!!, 0.0001)
        assertEquals(0.14, manualRequest!!.overrideRate!!, 0.0001)
    }
}
