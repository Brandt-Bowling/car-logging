package com.example.car_logger.data.insights

import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.services.ParsedFuelReceiptDraft
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

/**
 * Pure domain calculator for Fuel Fill-Up entry synchronization, ISO date conversion,
 * and AI scan draft assembly.
 */
object FuelFillUpCalculator {

    fun parseIsoDateToEpochMs(
        dateStr: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
        fallbackMs: Long = System.currentTimeMillis()
    ): Long = try {
        LocalDate.parse(dateStr.trim().take(10))
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
    } catch (_: Exception) {
        fallbackMs
    }

    fun buildDraftFromScan(
        parsed: ParsedFuelReceiptDraft,
        resolvedCarId: String,
        fallbackCarOdometer: Int?,
        localReceiptPath: String?
    ): FuelFillUp {
        val gallons = parsed.gallons ?: if (
            parsed.totalCost != null && parsed.pricePerGallon != null && parsed.pricePerGallon > 0.0
        ) {
            parsed.totalCost / parsed.pricePerGallon
        } else {
            0.0
        }
        val pricePerGallon = parsed.pricePerGallon ?: if (parsed.totalCost != null && gallons > 0.0) {
            parsed.totalCost / gallons
        } else {
            0.0
        }
        val totalCost = parsed.totalCost ?: if (gallons > 0.0 && pricePerGallon > 0.0) {
            gallons * pricePerGallon
        } else {
            0.0
        }
        val timestampMs = parseIsoDateToEpochMs(parsed.date)
        return FuelFillUp(
            id = UUID.randomUUID().toString(),
            carId = resolvedCarId,
            date = parsed.date,
            timestampMs = timestampMs,
            gallons = gallons,
            totalCost = totalCost,
            pricePerGallon = pricePerGallon,
            odometer = parsed.odometer ?: fallbackCarOdometer,
            isFullTank = parsed.isFullTank,
            stationName = parsed.stationName,
            notes = parsed.notes,
            localReceiptPath = localReceiptPath
        )
    }

    /** Returns updated (pricePerGallonText, totalCostText) when gallons text changes. */
    fun recalculateFromGallons(
        gallonsText: String,
        pricePerGallonText: String,
        totalCostText: String
    ): Pair<String, String> {
        val g = gallonsText.toDoubleOrNull() ?: return pricePerGallonText to totalCostText
        if (g <= 0.0) return pricePerGallonText to totalCostText
        val ppg = pricePerGallonText.toDoubleOrNull()
        val total = totalCostText.toDoubleOrNull()
        return when {
            ppg != null && ppg > 0.0 -> pricePerGallonText to String.format(Locale.US, "%.2f", g * ppg)
            total != null && total > 0.0 -> String.format(Locale.US, "%.3f", total / g) to totalCostText
            else -> pricePerGallonText to totalCostText
        }
    }

    /** Returns updated (gallonsText, totalCostText) when price-per-gallon text changes. */
    fun recalculateFromPricePerGallon(
        gallonsText: String,
        pricePerGallonText: String,
        totalCostText: String
    ): Pair<String, String> {
        val ppg = pricePerGallonText.toDoubleOrNull() ?: return gallonsText to totalCostText
        if (ppg <= 0.0) return gallonsText to totalCostText
        val g = gallonsText.toDoubleOrNull()
        val total = totalCostText.toDoubleOrNull()
        return when {
            g != null && g > 0.0 -> gallonsText to String.format(Locale.US, "%.2f", g * ppg)
            total != null && total > 0.0 -> String.format(Locale.US, "%.3f", total / ppg) to totalCostText
            else -> gallonsText to totalCostText
        }
    }

    /** Returns updated (gallonsText, pricePerGallonText) when total cost text changes. */
    fun recalculateFromTotalCost(
        gallonsText: String,
        pricePerGallonText: String,
        totalCostText: String
    ): Pair<String, String> {
        val total = totalCostText.toDoubleOrNull() ?: return gallonsText to pricePerGallonText
        if (total < 0.0) return gallonsText to pricePerGallonText
        val g = gallonsText.toDoubleOrNull()
        val ppg = pricePerGallonText.toDoubleOrNull()
        return when {
            g != null && g > 0.0 -> gallonsText to String.format(Locale.US, "%.3f", total / g)
            ppg != null && ppg > 0.0 -> String.format(Locale.US, "%.3f", total / ppg) to pricePerGallonText
            else -> gallonsText to pricePerGallonText
        }
    }
}
