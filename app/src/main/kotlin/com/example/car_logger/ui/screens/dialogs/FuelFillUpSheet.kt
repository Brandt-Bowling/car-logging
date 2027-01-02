package com.example.car_logger.ui.screens.dialogs

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.example.car_logger.data.insights.FuelFillUpCalculator
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.ui.components.rememberAppModalSheetState
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FuelFillUpSheet(
    cars: List<Car>,
    onDismiss: () -> Unit,
    onSave: (FuelFillUp) -> Unit,
    modifier: Modifier = Modifier,
    editingFillUp: FuelFillUp? = null,
    initialDraft: FuelFillUp? = null,
    initialCarId: String? = null,
    attachmentPath: String? = null,
    onAttachReceiptUri: ((Uri) -> Unit)? = null,
    onRemoveAttachment: (() -> Unit)? = null,
    onDelete: ((String) -> Unit)? = null,
    onPreviewAttachment: ((String) -> Unit)? = null
) {
    val sheetState = rememberAppModalSheetState(skipPartiallyExpanded = true)
    val isEditing = editingFillUp != null
    val seed = editingFillUp ?: initialDraft
    val effectiveAttachmentPath = attachmentPath ?: if (onAttachReceiptUri == null) seed?.localReceiptPath else null
    val selectableCars = remember(cars, editingFillUp?.carId) {
        cars.filter { (!it.isArchived && !it.isEv) || it.id == editingFillUp?.carId }
            .ifEmpty { cars.filter { !it.isEv } }
    }
    val attachmentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onAttachReceiptUri?.invoke(uri)
        }
    }

    var selectedCarId by remember(seed?.id, initialCarId, selectableCars) {
        mutableStateOf(
            seed?.carId?.takeIf { id -> selectableCars.any { it.id == id } }
                ?: initialCarId?.takeIf { id -> selectableCars.any { it.id == id } }
                ?: selectableCars.firstOrNull()?.id
                ?: ""
        )
    }
    var dateText by remember(seed?.id) {
        mutableStateOf(seed?.date?.take(10) ?: LocalDate.now().toString())
    }
    var gallonsText by remember(seed?.id) {
        mutableStateOf(seed?.gallons?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.3f", it).trimEnd('0').trimEnd('.') } ?: "")
    }
    var pricePerGallonText by remember(seed?.id) {
        mutableStateOf(seed?.pricePerGallon?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.3f", it) } ?: "")
    }
    var totalCostText by remember(seed?.id) {
        mutableStateOf(seed?.totalCost?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.2f", it) } ?: "")
    }
    var hasEditedOdometer by remember(seed?.id) {
        mutableStateOf(seed?.odometer != null && seed.odometer > 0)
    }
    var odometerText by remember(seed?.id) {
        val defaultOdo = seed?.odometer?.takeIf { it > 0 }?.toString()
            ?: selectableCars.find { it.id == selectedCarId }?.odometer?.toString()
            ?: ""
        mutableStateOf(defaultOdo)
    }
    var isFullTank by remember(seed?.id) { mutableStateOf(seed?.isFullTank ?: true) }
    var stationName by remember(seed?.id) { mutableStateOf(seed?.stationName ?: "") }
    var notes by remember(seed?.id) { mutableStateOf(seed?.notes ?: "") }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val parsedGallons = gallonsText.toDoubleOrNull()
    val parsedTotal = totalCostText.toDoubleOrNull()
    val parsedPpg = pricePerGallonText.toDoubleOrNull()
    val canSave = selectedCarId.isNotBlank() &&
        parsedGallons != null && parsedGallons > 0.0 &&
        parsedTotal != null && parsedTotal >= 0.0

    val topInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    val topClearance = maxOf(topInset + 8.dp, 72.dp)

    if (showDeleteConfirm && editingFillUp != null && onDelete != null) {
        DeleteFuelFillUpConfirmDialog(
            onConfirm = {
                showDeleteConfirm = false
                onDelete(editingFillUp.id)
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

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
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (isEditing) "Edit fuel fill-up" else "Log fuel fill-up",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (selectableCars.size > 1) {
                var carDropdownExpanded by remember { mutableStateOf(false) }
                val selectedCar = selectableCars.find { it.id == selectedCarId }
                ExposedDropdownMenuBox(
                    expanded = carDropdownExpanded,
                    onExpandedChange = { carDropdownExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedCar?.displayName ?: "Select vehicle",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Vehicle") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = carDropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = carDropdownExpanded,
                        onDismissRequest = { carDropdownExpanded = false }
                    ) {
                        selectableCars.forEach { car ->
                            DropdownMenuItem(
                                text = { Text(car.displayName) },
                                onClick = {
                                    selectedCarId = car.id
                                    if (!hasEditedOdometer) {
                                        odometerText = car.odometer?.takeIf { it > 0 }?.toString() ?: ""
                                    }
                                    carDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            } else if (selectableCars.size == 1) {
                Text(
                    text = selectableCars.first().displayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it },
                label = { Text("Date (YYYY-MM-DD)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = gallonsText,
                    onValueChange = { next ->
                        gallonsText = next
                        val (nextPpg, nextTotal) = FuelFillUpCalculator.recalculateFromGallons(
                            gallonsText = next,
                            pricePerGallonText = pricePerGallonText,
                            totalCostText = totalCostText
                        )
                        pricePerGallonText = nextPpg
                        totalCostText = nextTotal
                    },
                    label = { Text("Gallons") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )

                OutlinedTextField(
                    value = pricePerGallonText,
                    onValueChange = { next ->
                        pricePerGallonText = next
                        val (nextGallons, nextTotal) = FuelFillUpCalculator.recalculateFromPricePerGallon(
                            gallonsText = gallonsText,
                            pricePerGallonText = next,
                            totalCostText = totalCostText
                        )
                        gallonsText = nextGallons
                        totalCostText = nextTotal
                    },
                    label = { Text("Price / gal ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = totalCostText,
                    onValueChange = { next ->
                        totalCostText = next
                        val (nextGallons, nextPpg) = FuelFillUpCalculator.recalculateFromTotalCost(
                            gallonsText = gallonsText,
                            pricePerGallonText = pricePerGallonText,
                            totalCostText = next
                        )
                        gallonsText = nextGallons
                        pricePerGallonText = nextPpg
                    },
                    label = { Text("Total cost ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )

                OutlinedTextField(
                    value = odometerText,
                    onValueChange = {
                        odometerText = it
                        hasEditedOdometer = true
                    },
                    label = { Text("Odometer (mi)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Full tank",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Turn off for partial top-offs; gallons roll into the next full tank for MPG.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = isFullTank,
                    onCheckedChange = { isFullTank = it }
                )
            }

            OutlinedTextField(
                value = stationName,
                onValueChange = { stationName = it },
                label = { Text("Station (optional)") },
                placeholder = { Text("e.g., Shell, Costco") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            if (!effectiveAttachmentPath.isNullOrBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(
                        onClick = { onPreviewAttachment?.invoke(effectiveAttachmentPath) },
                        label = { Text("Receipt attached locally") },
                        leadingIcon = {
                            Icon(imageVector = Icons.Filled.AttachFile, contentDescription = null)
                        }
                    )
                    if (onAttachReceiptUri != null) {
                        TextButton(
                            onClick = {
                                attachmentLauncher.launch(arrayOf("image/*", "application/pdf"))
                            }
                        ) {
                            Text("Change")
                        }
                    }
                    if (onRemoveAttachment != null) {
                        TextButton(onClick = onRemoveAttachment) {
                            Text("Remove")
                        }
                    }
                }
            } else if (onAttachReceiptUri != null) {
                AssistChip(
                    onClick = {
                        attachmentLauncher.launch(arrayOf("image/*", "application/pdf"))
                    },
                    label = { Text("Attach receipt (photo or PDF)") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.AttachFile, contentDescription = null)
                    }
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isEditing && onDelete != null) {
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Button(
                        enabled = canSave,
                        onClick = {
                            val gallonsVal = parsedGallons ?: return@Button
                            val totalVal = parsedTotal ?: return@Button
                            val ppgVal = parsedPpg?.takeIf { it > 0.0 } ?: (totalVal / gallonsVal)
                            val trimmedDate = dateText.trim().ifEmpty { LocalDate.now().toString() }
                            val ts = FuelFillUpCalculator.parseIsoDateToEpochMs(
                                dateStr = trimmedDate,
                                fallbackMs = seed?.timestampMs ?: System.currentTimeMillis()
                            )
                            onSave(
                                FuelFillUp(
                                    id = editingFillUp?.id ?: seed?.id ?: UUID.randomUUID().toString(),
                                    carId = selectedCarId,
                                    date = trimmedDate,
                                    timestampMs = ts,
                                    gallons = gallonsVal,
                                    totalCost = totalVal,
                                    pricePerGallon = ppgVal,
                                    odometer = odometerText.toIntOrNull()?.takeIf { it > 0 },
                                    isFullTank = isFullTank,
                                    stationName = stationName.trim().ifEmpty { null },
                                    notes = notes.trim().ifEmpty { null },
                                    localReceiptPath = effectiveAttachmentPath
                                )
                            )
                        }
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeleteFuelFillUpConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete fuel fill-up?") },
        text = { Text("This removes the fill-up and any locally attached receipt.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
