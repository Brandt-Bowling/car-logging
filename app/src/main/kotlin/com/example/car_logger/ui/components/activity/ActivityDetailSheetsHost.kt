package com.example.car_logger.ui.components.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.activity.ActivityFeedResult
import com.example.car_logger.data.activity.CarActivityItem
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.Tire
import com.example.car_logger.ui.components.rememberAppModalSheetState
import com.example.car_logger.ui.theme.expressiveBounceClick

@Immutable
data class ActivityMutationActions(
    val onTireAttachmentClick: (Tire) -> Unit = {},
    val onUpdateChargingCost: (String, Double) -> Unit = { _, _ -> },
    val onReassignChargingVenue: (String, ChargingVenue) -> Unit = { _, _ -> },
    val onReassignChargingCar: (String, String?) -> Unit = { _, _ -> },
    val onDeleteChargingSession: (String) -> Unit = {},
    val onDeleteTire: (Tire) -> Unit = {},
    val onDeleteOdometerLog: (String) -> Unit = {}
)

@Immutable
internal data class ActivityDetailSheetHeader(
    val icon: ImageVector,
    val iconBg: Color,
    val iconTint: Color,
    val title: String,
    val subtitle: String
)

/**
 * Shared detail-sheet host driven by a single [selectedItemKey], clearing stale selections
 * whenever an item is deleted or leaves the scoped feed (for example, after reassignment).
 */
@Composable
fun ActivityDetailSheetsHost(
    selectedItemKey: String?,
    feed: ActivityFeedResult,
    cars: List<Car>,
    actions: ActivityMutationActions,
    onClearSelection: () -> Unit,
    onViewVehicle: ((Car) -> Unit)? = null
) {
    val carMap = remember(cars) { cars.associateBy { it.id } }
    val selectedItem = remember(selectedItemKey, feed.allItems) {
        selectedItemKey?.let { key -> feed.allItems.firstOrNull { it.key == key } }
    }

    LaunchedEffect(selectedItemKey, selectedItem) {
        if (selectedItemKey != null && selectedItem == null) {
            onClearSelection()
        }
    }

    when (selectedItem) {
        is CarActivityItem.Charging -> ChargingSessionDetailSheet(
            item = selectedItem,
            cars = cars,
            actions = actions,
            onDismiss = onClearSelection,
            onViewVehicle = onViewVehicle
        )
        is CarActivityItem.TireInstall -> TireInstallDetailSheet(
            item = selectedItem,
            car = carMap[selectedItem.carId],
            onDeleteTire = actions.onDeleteTire,
            onDismiss = onClearSelection,
            onAttachmentClick = actions.onTireAttachmentClick,
            onViewVehicle = onViewVehicle
        )
        is CarActivityItem.OdometerUpdate -> OdometerLogDetailSheet(
            item = selectedItem,
            car = carMap[selectedItem.carId],
            onDeleteLog = actions.onDeleteOdometerLog,
            onDismiss = onClearSelection,
            onViewVehicle = onViewVehicle
        )
        else -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityDetailBottomSheetShell(
    header: ActivityDetailSheetHeader,
    onDeleteClick: () -> Unit,
    onDismiss: () -> Unit,
    onViewVehicleClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberAppModalSheetState(skipPartiallyExpanded = true)
    val topInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    val topClearance = maxOf(topInset + 8.dp, 72.dp)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        modifier = modifier.padding(top = topClearance)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = RoundedCornerShape(14.dp), color = header.iconBg) {
                    Icon(
                        imageVector = header.icon,
                        contentDescription = null,
                        tint = header.iconTint,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = header.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = header.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            content()

            if (onViewVehicleClick != null) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onViewVehicleClick()
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveBounceClick()
                ) {
                    Icon(Icons.Rounded.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open vehicle")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDeleteClick,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .expressiveBounceClick()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .expressiveBounceClick()
                ) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
internal fun ActivityDetailMetaRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun ConfirmActivityDeleteDialog(
    title: String,
    body: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
