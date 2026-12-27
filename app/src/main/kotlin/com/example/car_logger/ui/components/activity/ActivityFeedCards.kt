package com.example.car_logger.ui.components.activity

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TireRepair
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.activity.CarActivityItem
import com.example.car_logger.data.activity.OdometerLogKind
import com.example.car_logger.data.activity.resolveChargerSourceLabel
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.services.ChargingSessionActionService
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.ui.components.charging.chargingVenueUiStyle
import com.example.car_logger.ui.components.charging.formatChargingKwh
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.text.NumberFormat
import java.util.Locale

@Immutable
data class ActivityCardCallbacks(
    val onServiceClick: (MaintenanceRecord) -> Unit,
    val onServiceAttachmentClick: (MaintenanceRecord) -> Unit,
    val onFuelClick: (FuelFillUp) -> Unit,
    val onFuelAttachmentClick: (FuelFillUp) -> Unit,
    val onChargingClick: (CarActivityItem.Charging) -> Unit,
    val onTireClick: (CarActivityItem.TireInstall) -> Unit,
    val onTireAttachmentClick: (Tire) -> Unit,
    val onOdometerClick: (CarActivityItem.OdometerUpdate) -> Unit
)

@Immutable
private data class ActivityCardContent(
    val icon: ImageVector,
    val iconBg: Color,
    val iconTint: Color,
    val title: String,
    val vehicleLabel: String?,
    val subtitle: String?,
    val metaLine: String,
    val attachmentContentDesc: String? = null,
    val metaHighlightColor: Color? = null
)

@Composable
fun ActivityItemCard(
    item: CarActivityItem,
    car: Car?,
    showVehicleLabel: Boolean,
    callbacks: ActivityCardCallbacks,
    modifier: Modifier = Modifier
) {
    when (item) {
        is CarActivityItem.Service -> ServiceActivityCard(
            item = item,
            car = car,
            showVehicleLabel = showVehicleLabel,
            onClick = { callbacks.onServiceClick(item.record) },
            onAttachmentClick = { callbacks.onServiceAttachmentClick(item.record) },
            modifier = modifier
        )
        is CarActivityItem.Fuel -> FuelActivityCard(
            item = item,
            car = car,
            showVehicleLabel = showVehicleLabel,
            onClick = { callbacks.onFuelClick(item.fillUp) },
            onAttachmentClick = { callbacks.onFuelAttachmentClick(item.fillUp) },
            modifier = modifier
        )
        is CarActivityItem.Charging -> ChargingActivityCard(
            item = item,
            car = car,
            showVehicleLabel = showVehicleLabel,
            onClick = { callbacks.onChargingClick(item) },
            modifier = modifier
        )
        is CarActivityItem.TireInstall -> TireInstallActivityCard(
            item = item,
            car = car,
            showVehicleLabel = showVehicleLabel,
            onClick = { callbacks.onTireClick(item) },
            onAttachmentClick = { callbacks.onTireAttachmentClick(item.tire) },
            modifier = modifier
        )
        is CarActivityItem.OdometerUpdate -> OdometerActivityCard(
            item = item,
            car = car,
            showVehicleLabel = showVehicleLabel,
            onClick = { callbacks.onOdometerClick(item) },
            modifier = modifier
        )
    }
}

@Composable
private fun ServiceActivityCard(
    item: CarActivityItem.Service,
    car: Car?,
    showVehicleLabel: Boolean,
    onClick: () -> Unit,
    onAttachmentClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rec = item.record
    val numberFmt = NumberFormat.getNumberInstance(Locale.US)
    val metaParts = buildList {
        add(formatActivityDate(item.timestampMs, includeTime = false).ifEmpty { rec.date.take(10) })
        add("${numberFmt.format(rec.odometer)} mi")
        rec.cost?.let { add("$${String.format(Locale.US, "%.2f", it)}") }
    }
    StandardActivityCardShell(
        content = ActivityCardContent(
            icon = Icons.Rounded.Build,
            iconBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            iconTint = MaterialTheme.colorScheme.primary,
            title = rec.title,
            vehicleLabel = if (showVehicleLabel) car?.displayName else null,
            subtitle = rec.description?.takeIf { it.isNotBlank() },
            metaLine = metaParts.joinToString(" • "),
            attachmentContentDesc = if (rec.hasReceiptAttachment) "View receipt" else null
        ),
        onClick = onClick,
        onAttachmentClick = onAttachmentClick,
        modifier = modifier
    )
}

@Composable
private fun FuelActivityCard(
    item: CarActivityItem.Fuel,
    car: Car?,
    showVehicleLabel: Boolean,
    onClick: () -> Unit,
    onAttachmentClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fill = item.fillUp
    val heading = if (!fill.stationName.isNullOrBlank()) {
        "${fill.stationName} • Fuel Fill-Up"
    } else {
        "Fuel Fill-Up"
    }
    val metaParts = buildList {
        add(formatActivityDate(item.timestampMs, includeTime = false).ifEmpty { fill.date.take(10) })
        add("${String.format(Locale.US, "%.2f", fill.gallons)} gal")
        fill.odometer?.let { add("${NumberFormat.getNumberInstance(Locale.US).format(it)} mi") }
        add("$${String.format(Locale.US, "%.2f", fill.totalCost)}")
        if (!fill.isFullTank) add("Partial")
    }
    StandardActivityCardShell(
        content = ActivityCardContent(
            icon = Icons.Rounded.LocalGasStation,
            iconBg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            iconTint = MaterialTheme.colorScheme.secondary,
            title = heading,
            vehicleLabel = if (showVehicleLabel) car?.displayName else null,
            subtitle = fill.notes?.takeIf { it.isNotBlank() },
            metaLine = metaParts.joinToString(" • "),
            attachmentContentDesc = if (fill.hasReceiptAttachment) "View fuel receipt" else null
        ),
        onClick = onClick,
        onAttachmentClick = onAttachmentClick,
        modifier = modifier
    )
}

@Composable
private fun ChargingActivityCard(
    item: CarActivityItem.Charging,
    car: Car?,
    showVehicleLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val session = item.session
    val resolution = item.costResolution
    val venue = resolution.venue
    val style = chargingVenueUiStyle(venue)
    val title = if (session.isSummary) "${venue.shortLabel} Charger Usage Summary" else venue.label
    val vehicleLabel = when {
        session.carId == null -> ChargingSessionActionService.SHARED_CHARGER_LABEL
        showVehicleLabel -> car?.displayName
        else -> null
    }
    val dateLabel = if (session.isSummary) {
        ElectricityImportParser.formatPeriodWithYear(session.startDateMs, session.endDateMs)
    } else {
        formatActivityDate(item.timestampMs, includeTime = true)
    }
    val kwhLabel = "${formatChargingKwh(session.kwh)} kWh"
    val costLabel = when {
        venue == ChargingVenue.WORK -> {
            if (resolution.avoidedHomeCost > 0.0) {
                "Free · ~$${String.format(Locale.US, "%.2f", resolution.avoidedHomeCost)} saved"
            } else {
                "Free"
            }
        }
        resolution.cost == null -> "Cost pending"
        resolution.isEstimatedRate -> "$${String.format(Locale.US, "%.2f", resolution.cost)} est."
        else -> "$${String.format(Locale.US, "%.2f", resolution.cost)}"
    }
    val sourceLabel = resolveChargerSourceLabel(session)
    val ratePart = if (venue != ChargingVenue.WORK && resolution.effectiveRate > 0.0) {
        "@$${String.format(Locale.US, "%.3f", resolution.effectiveRate)}/kWh"
    } else {
        null
    }
    StandardActivityCardShell(
        content = ActivityCardContent(
            icon = style.icon,
            iconBg = style.iconBg,
            iconTint = style.iconTint,
            title = title,
            vehicleLabel = vehicleLabel,
            subtitle = listOfNotNull(sourceLabel, ratePart).joinToString(" • ").ifBlank { null },
            metaLine = "$dateLabel • $kwhLabel • $costLabel",
            metaHighlightColor = if (venue == ChargingVenue.WORK) ExpressiveThemeTokens.savingsAccent else null
        ),
        onClick = onClick,
        onAttachmentClick = {},
        modifier = modifier
    )
}

@Composable
private fun TireInstallActivityCard(
    item: CarActivityItem.TireInstall,
    car: Car?,
    showVehicleLabel: Boolean,
    onClick: () -> Unit,
    onAttachmentClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tire = item.tire
    val numberFmt = NumberFormat.getNumberInstance(Locale.US)
    val metaParts = buildList {
        add(formatActivityDate(item.timestampMs, includeTime = false).ifEmpty { tire.dateInstalled.take(10) })
        add("${numberFmt.format(tire.odometerInstalled)} mi")
        if (tire.estimatedTreadLifeMiles > 0) {
            add("${numberFmt.format(tire.estimatedTreadLifeMiles)} mi life")
        }
    }
    StandardActivityCardShell(
        content = ActivityCardContent(
            icon = Icons.Rounded.TireRepair,
            iconBg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            iconTint = MaterialTheme.colorScheme.secondary,
            title = "New Tires · ${tire.manufacturer} ${tire.model}",
            vehicleLabel = if (showVehicleLabel) car?.displayName else null,
            subtitle = null,
            metaLine = metaParts.joinToString(" • "),
            attachmentContentDesc = if (item.hasAttachment) "View tire receipt" else null
        ),
        onClick = onClick,
        onAttachmentClick = onAttachmentClick,
        modifier = modifier
    )
}

@Composable
private fun OdometerActivityCard(
    item: CarActivityItem.OdometerUpdate,
    car: Car?,
    showVehicleLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val numberFmt = NumberFormat.getNumberInstance(Locale.US)
    val isManual = item.kind == OdometerLogKind.MANUAL
    val dateLabel = formatActivityDate(item.timestampMs, includeTime = true)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .expressiveBounceClick(pressedScale = 0.985f, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isManual) Icons.Rounded.Speed else Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${numberFmt.format(item.log.odometer)} mi",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    item.deltaMiles?.let { delta ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "+${numberFmt.format(delta)} mi",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (showVehicleLabel && car != null) {
                    Text(
                        text = car.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    text = "$dateLabel • ${item.kind.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StandardActivityCardShell(
    content: ActivityCardContent,
    onClick: () -> Unit,
    onAttachmentClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .expressiveBounceClick(pressedScale = 0.98f, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = content.iconBg,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = content.icon,
                        contentDescription = null,
                        tint = content.iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = content.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!content.vehicleLabel.isNullOrBlank()) {
                    Text(
                        text = content.vehicleLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!content.subtitle.isNullOrBlank()) {
                    Text(
                        text = content.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = content.metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = content.metaHighlightColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (content.attachmentContentDesc != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier
                        .size(36.dp)
                        .clickable(onClick = onAttachmentClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.AttachFile,
                            contentDescription = content.attachmentContentDesc,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
