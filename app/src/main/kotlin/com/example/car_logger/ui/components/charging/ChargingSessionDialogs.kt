package com.example.car_logger.ui.components.charging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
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
                    text = "${formatChargingKwh(session.kwh)} kWh · currently " +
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
    val style = chargingVenueUiStyle(venue)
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
                imageVector = style.icon,
                contentDescription = null,
                tint = style.iconTint,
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

@Composable
internal fun EditChargingCostDialog(
    session: ChargingSessionEntity,
    onSave: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    var costInput by remember(session.id) {
        mutableStateOf(session.directCost?.let { String.format(Locale.US, "%.2f", it) }.orEmpty())
    }
    var inputError by remember(session.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (session.directCost == null) "Set charging cost" else "Edit charging cost") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${formatChargingKwh(session.kwh)} kWh · ${session.chargerName ?: "Public charger"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = costInput,
                    onValueChange = {
                        costInput = it
                        inputError = null
                    },
                    label = { Text("Total paid ($)") },
                    prefix = { Text("$") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                inputError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsed = costInput.trim().toDoubleOrNull()
                    if (parsed == null || !parsed.isFinite() || parsed < 0.0) {
                        inputError = "Enter a valid amount ($0.00 or higher)."
                    } else {
                        onSave(parsed)
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
