package com.example.car_logger.ui.components.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TireRepair
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.activity.CarActivityItem
import com.example.car_logger.data.activity.OdometerLogKind
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.Tire
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.text.NumberFormat
import java.util.Locale

@Composable
fun TireInstallDetailSheet(
    item: CarActivityItem.TireInstall,
    car: Car?,
    onDeleteTire: (Tire) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onAttachmentClick: ((Tire) -> Unit)? = null,
    onViewVehicle: ((Car) -> Unit)? = null
) {
    val tire = item.tire
    val numberFmt = remember { NumberFormat.getNumberInstance(Locale.US) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showDeleteConfirm) {
        ConfirmActivityDeleteDialog(
            title = "Delete tire set?",
            body = "This removes ${tire.manufacturer} ${tire.model} from your vehicle history.",
            onConfirm = {
                showDeleteConfirm = false
                onDeleteTire(tire)
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    ActivityDetailBottomSheetShell(
        header = ActivityDetailSheetHeader(
            icon = Icons.Rounded.TireRepair,
            iconBg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            iconTint = MaterialTheme.colorScheme.secondary,
            title = "${tire.manufacturer} ${tire.model}",
            subtitle = "Installed ${formatActivityDate(item.timestampMs, includeTime = false).ifEmpty { tire.dateInstalled }}"
        ),
        onDeleteClick = { showDeleteConfirm = true },
        onDismiss = onDismiss,
        onViewVehicleClick = if (onViewVehicle != null && car != null) {
            { onViewVehicle(car) }
        } else {
            null
        },
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                car?.let { ActivityDetailMetaRow("Vehicle", it.displayName) }
                ActivityDetailMetaRow("Odometer installed", "${numberFmt.format(tire.odometerInstalled)} mi")
                ActivityDetailMetaRow("Estimated tread life", "${numberFmt.format(tire.estimatedTreadLifeMiles)} mi")
                car?.odometer?.let { currentOdo ->
                    ActivityDetailMetaRow("Remaining estimated tread", "${numberFmt.format(tire.remainingMiles(currentOdo))} mi")
                }
                if (!tire.lastRotationDate.isNullOrBlank() || tire.lastRotationOdometer != null) {
                    val rotationParts = listOfNotNull(
                        tire.lastRotationDate?.takeIf { it.isNotBlank() },
                        tire.lastRotationOdometer?.let { "${numberFmt.format(it)} mi" }
                    )
                    ActivityDetailMetaRow("Last rotation", rotationParts.joinToString(" • "))
                }
            }
        }

        if (item.hasAttachment && onAttachmentClick != null) {
            FilledTonalButton(
                onClick = { onAttachmentClick(tire) },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .expressiveBounceClick()
            ) {
                Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("View receipt")
            }
        }
    }
}

@Composable
fun OdometerLogDetailSheet(
    item: CarActivityItem.OdometerUpdate,
    car: Car?,
    onDeleteLog: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onViewVehicle: ((Car) -> Unit)? = null
) {
    val numberFmt = remember { NumberFormat.getNumberInstance(Locale.US) }
    val isManual = item.kind == OdometerLogKind.MANUAL
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showDeleteConfirm) {
        ConfirmActivityDeleteDialog(
            title = "Delete odometer reading?",
            body = "This removes the ${numberFmt.format(item.log.odometer)} mi reading from Activity and driving history.",
            onConfirm = {
                showDeleteConfirm = false
                onDeleteLog(item.log.id)
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    ActivityDetailBottomSheetShell(
        header = ActivityDetailSheetHeader(
            icon = if (isManual) Icons.Rounded.Speed else Icons.Rounded.Sync,
            iconBg = MaterialTheme.colorScheme.surfaceContainerHighest,
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
            title = "${numberFmt.format(item.log.odometer)} mi",
            subtitle = formatActivityDate(item.timestampMs, includeTime = true)
        ),
        onDeleteClick = { showDeleteConfirm = true },
        onDismiss = onDismiss,
        onViewVehicleClick = if (onViewVehicle != null && car != null) {
            { onViewVehicle(car) }
        } else {
            null
        },
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                car?.let { ActivityDetailMetaRow("Vehicle", it.displayName) }
                ActivityDetailMetaRow("Source", item.kind.label)
                item.deltaMiles?.let { delta ->
                    ActivityDetailMetaRow("Distance since previous", "+${numberFmt.format(delta)} mi")
                }
            }
        }
    }
}
