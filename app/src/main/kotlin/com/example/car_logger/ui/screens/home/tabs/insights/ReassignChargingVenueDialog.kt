package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.util.Locale

/**
 * Lets the user move a misclassified **Charging Session** to another charging venue
 * (e.g. a Tesla auto-captured Work charge that actually happened at Home).
 */
@Composable
internal fun ReassignChargingVenueDialog(
    session: ChargingSessionEntity,
    onReassign: (ChargingVenue) -> Unit,
    onDismiss: () -> Unit
) {
    val currentVenue = session.chargingVenue()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move charging session") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${String.format(Locale.US, "%.1f", session.kwh)} kWh · currently " +
                        currentVenue.shortLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ChargingVenue.entries.filter { it != currentVenue }.forEach { venue ->
                    VenueOption(
                        venue = venue,
                        onClick = { onReassign(venue) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun VenueOption(venue: ChargingVenue, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .expressiveBounceClick(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = venue.icon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = "Move to ${venue.shortLabel}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when (venue) {
                        ChargingVenue.HOME -> "Costed at your home electricity rate"
                        ChargingVenue.WORK -> "Free workplace charging"
                        ChargingVenue.PUBLIC -> "Paid per session — set the cost afterwards"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

internal fun ChargingSessionEntity.chargingVenue(): ChargingVenue =
    when (ElectricityImportParser.normalizeVenue(venue)) {
        ElectricityImportParser.VENUE_WORK -> ChargingVenue.WORK
        ElectricityImportParser.VENUE_PUBLIC -> ChargingVenue.PUBLIC
        else -> ChargingVenue.HOME
    }

private fun ChargingVenue.icon(): ImageVector = when (this) {
    ChargingVenue.HOME -> Icons.Rounded.Home
    ChargingVenue.WORK -> Icons.Rounded.Work
    ChargingVenue.PUBLIC -> Icons.Rounded.EvStation
}
