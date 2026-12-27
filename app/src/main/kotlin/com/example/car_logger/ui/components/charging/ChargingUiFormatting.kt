package com.example.car_logger.ui.components.charging

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
internal data class ChargingVenueUiStyle(
    val icon: ImageVector,
    val iconBg: Color,
    val iconTint: Color,
    val bannerBg: Color,
    val bannerAccent: Color
)

@Composable
internal fun chargingVenueUiStyle(venue: ChargingVenue): ChargingVenueUiStyle = when (venue) {
    ChargingVenue.HOME -> ChargingVenueUiStyle(
        icon = Icons.Rounded.Home,
        iconBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        iconTint = MaterialTheme.colorScheme.primary,
        bannerBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        bannerAccent = MaterialTheme.colorScheme.primary
    )
    ChargingVenue.WORK -> ChargingVenueUiStyle(
        icon = Icons.Rounded.Work,
        iconBg = ExpressiveThemeTokens.workIconContainer,
        iconTint = ExpressiveThemeTokens.workIconTint,
        bannerBg = ExpressiveThemeTokens.savingsContainer.copy(alpha = 0.72f),
        bannerAccent = ExpressiveThemeTokens.savingsAccent
    )
    ChargingVenue.PUBLIC -> ChargingVenueUiStyle(
        icon = Icons.Rounded.EvStation,
        iconBg = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
        iconTint = MaterialTheme.colorScheme.tertiary,
        bannerBg = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
        bannerAccent = MaterialTheme.colorScheme.tertiary
    )
}

internal fun ChargingSessionEntity.chargingVenue(): ChargingVenue = when (ElectricityImportParser.normalizeVenue(venue)) {
    ElectricityImportParser.VENUE_WORK -> ChargingVenue.WORK
    ElectricityImportParser.VENUE_PUBLIC -> ChargingVenue.PUBLIC
    else -> ChargingVenue.HOME
}

internal fun formatChargingKwh(kwh: Double): String = if (kwh >= 100.0) {
    String.format(Locale.US, "%.0f", kwh)
} else {
    String.format(Locale.US, "%.1f", kwh)
}

internal fun formatChargingSessionTimestamp(
    session: ChargingSessionEntity,
    includeYear: Boolean,
    zoneId: ZoneId = ZoneId.systemDefault()
): String {
    val periodFormatter = if (includeYear) {
        ElectricityImportParser::formatPeriodWithYear
    } else {
        ElectricityImportParser::formatPeriodShort
    }
    val startZdt = Instant.ofEpochMilli(session.startDateMs).atZone(zoneId)
    val endZdt = Instant.ofEpochMilli(session.endDateMs).atZone(zoneId)
    val sameDay = startZdt.toLocalDate() == endZdt.toLocalDate()
    val hasStartTime = startZdt.hour != 0 || startZdt.minute != 0
    return if (!session.isSummary && sameDay && hasStartTime) {
        val datePattern = if (includeYear) "MMM d, yyyy" else "MMM d"
        val dateFmt = DateTimeFormatter.ofPattern(datePattern, Locale.US)
        val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        val endIsMeaningful = session.endDateMs > session.startDateMs + 60_000L &&
            !(endZdt.hour == 23 && endZdt.minute == 59)
        if (endIsMeaningful) {
            "${startZdt.format(dateFmt)} · ${startZdt.format(timeFmt)} – ${endZdt.format(timeFmt)}"
        } else {
            "${startZdt.format(dateFmt)} · ${startZdt.format(timeFmt)}"
        }
    } else {
        periodFormatter(session.startDateMs, session.endDateMs, zoneId)
    }
}
