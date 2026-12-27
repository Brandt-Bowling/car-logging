package com.example.car_logger.ui.components.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.activity.CarActivityItem
import com.example.car_logger.data.activity.resolveChargerSourceLabel
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.ChargingCarReassignOptions
import com.example.car_logger.services.ChargingSessionActionService
import com.example.car_logger.services.ChargingSessionReassigner
import com.example.car_logger.ui.components.charging.EditChargingCostDialog
import com.example.car_logger.ui.components.charging.ReassignChargingVenueDialog
import com.example.car_logger.ui.components.charging.chargingVenueUiStyle
import com.example.car_logger.ui.components.charging.formatChargingKwh
import com.example.car_logger.ui.components.charging.formatChargingSessionTimestamp
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.util.Locale

@Composable
fun ChargingSessionDetailSheet(
    item: CarActivityItem.Charging,
    cars: List<Car>,
    actions: ActivityMutationActions,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onViewVehicle: ((Car) -> Unit)? = null
) {
    val session = item.session
    val resolution = item.costResolution
    val venue = resolution.venue
    val venueStyle = chargingVenueUiStyle(venue)
    val assignedCar = remember(cars, session.carId) {
        session.carId?.let { id -> cars.firstOrNull { it.id == id } }
    }
    val reassignOptions = remember(session, cars) {
        ChargingSessionReassigner.resolveCarReassignOptions(session, cars)
    }
    val vehicleDisplay = when {
        session.carId == null -> ChargingSessionActionService.SHARED_CHARGER_LABEL
        assignedCar != null -> assignedCar.displayName
        else -> "Removed vehicle"
    }

    var showCostDialog by remember { mutableStateOf(false) }
    var showVenueDialog by remember { mutableStateOf(false) }
    var showCarDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showCostDialog) {
        EditChargingCostDialog(
            session = session,
            onSave = { cost ->
                actions.onUpdateChargingCost(session.id, cost)
                showCostDialog = false
            },
            onDismiss = { showCostDialog = false }
        )
    }
    if (showVenueDialog) {
        ReassignChargingVenueDialog(
            session = session,
            onReassign = { targetVenue ->
                actions.onReassignChargingVenue(session.id, targetVenue)
                showVenueDialog = false
            },
            onDismiss = { showVenueDialog = false }
        )
    }
    if (showCarDialog) {
        ReassignChargingCarDialog(
            options = reassignOptions,
            onReassign = { targetCarId ->
                actions.onReassignChargingCar(session.id, targetCarId)
                showCarDialog = false
            },
            onDismiss = { showCarDialog = false }
        )
    }
    if (showDeleteConfirm) {
        ConfirmActivityDeleteDialog(
            title = "Delete charging session?",
            body = "This removes the session from Activity history and Insights calculations.",
            onConfirm = {
                showDeleteConfirm = false
                actions.onDeleteChargingSession(session.id)
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    val title = if (session.isSummary) "${venue.shortLabel} Charger Usage Summary" else venue.label
    ActivityDetailBottomSheetShell(
        header = ActivityDetailSheetHeader(
            icon = venueStyle.icon,
            iconBg = venueStyle.bannerBg,
            iconTint = venueStyle.bannerAccent,
            title = title,
            subtitle = formatChargingSessionTimestamp(session, includeYear = true)
        ),
        onDeleteClick = { showDeleteConfirm = true },
        onDismiss = onDismiss,
        onViewVehicleClick = if (onViewVehicle != null && assignedCar != null) {
            { onViewVehicle(assignedCar) }
        } else {
            null
        },
        modifier = modifier
    ) {
        ChargingSummaryBanner(
            item = item,
            bannerBg = venueStyle.bannerBg,
            bannerAccent = venueStyle.bannerAccent
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ChargingDetailRow(
                    label = "Vehicle",
                    value = vehicleDisplay,
                    actionLabel = if (reassignOptions.hasAnyTarget) "Change" else null,
                    onAction = if (reassignOptions.hasAnyTarget) {
                        { showCarDialog = true }
                    } else {
                        null
                    }
                )
                ChargingDetailRow(
                    label = "Venue",
                    value = venue.shortLabel,
                    actionLabel = "Change",
                    onAction = { showVenueDialog = true }
                )
                ChargingDetailRow(
                    label = "Source",
                    value = resolveChargerSourceLabel(session) ?: "Manual entry",
                    actionLabel = null,
                    onAction = null
                )
            }
        }

        if (venue == ChargingVenue.PUBLIC) {
            FilledTonalButton(
                onClick = { showCostDialog = true },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .expressiveBounceClick()
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (session.directCost == null) "Set cost" else "Edit cost")
            }
        }
    }
}

@Composable
private fun ChargingSummaryBanner(
    item: CarActivityItem.Charging,
    bannerBg: Color,
    bannerAccent: Color
) {
    val session = item.session
    val res = item.costResolution
    val costHeadline = when {
        res.venue == ChargingVenue.WORK -> "Free"
        res.cost == null -> "Cost pending"
        else -> String.format(Locale.US, "$%.2f", res.cost)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bannerBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "SESSION TOTAL",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = bannerAccent
                )
                Text(
                    text = costHeadline,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${formatChargingKwh(session.kwh)} kWh",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (res.venue == ChargingVenue.WORK) {
                    Text(
                        text = "~$${String.format(Locale.US, "%.2f", res.avoidedHomeCost)}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = bannerAccent
                    )
                    Text(
                        text = "saved vs. home",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val rateText = if (res.effectiveRate > 0.0) {
                        String.format(Locale.US, "$%.3f / kWh", res.effectiveRate) +
                            if (res.venue == ChargingVenue.HOME && res.isEstimatedRate) " (est.)" else ""
                    } else {
                        "— / kWh"
                    }
                    Text(
                        text = rateText,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = res.rateSourceLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ChargingDetailRow(
    label: String,
    value: String,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ReassignChargingCarDialog(
    options: ChargingCarReassignOptions,
    onReassign: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign vehicle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (options.allowShared) {
                        "Choose which EV this charging session belongs to, or assign it as Shared Charger Usage."
                    } else {
                        "Choose which EV this charging session belongs to."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (options.allowShared) {
                    ReassignCarOptionCard(
                        title = ChargingSessionActionService.SHARED_CHARGER_LABEL,
                        subtitle = "Split by miles driven across active EVs",
                        onClick = { onReassign(null) }
                    )
                }
                options.activeEvTargets.forEach { car ->
                    ReassignCarOptionCard(
                        title = car.displayName,
                        subtitle = null,
                        onClick = { onReassign(car.id) }
                    )
                }
                options.archivedEvTargets.forEach { car ->
                    ReassignCarOptionCard(
                        title = car.displayName,
                        subtitle = "Archived",
                        onClick = { onReassign(car.id) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ReassignCarOptionCard(
    title: String,
    subtitle: String?,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .expressiveBounceClick(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
