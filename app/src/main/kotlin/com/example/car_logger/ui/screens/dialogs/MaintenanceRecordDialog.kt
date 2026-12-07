package com.example.car_logger.ui.screens.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.MaintenanceRecord
import java.time.LocalDate
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MaintenanceRecordDialog(
    cars: List<Car>,
    initialCarId: String?,
    onDismissRequest: () -> Unit,
    onSave: (MaintenanceRecord) -> Unit,
    modifier: Modifier = Modifier,
    record: MaintenanceRecord? = null,
    initialDraft: MaintenanceRecord? = null,
    onDelete: ((String) -> Unit)? = null
) {
    val isEditing = record != null
    val seed = record ?: initialDraft
    val selectableCars = remember(cars, record?.carId) {
        cars.filter { !it.isArchived || it.id == record?.carId }.ifEmpty { cars }
    }

    var selectedCarId by remember {
        mutableStateOf(
            seed?.carId?.takeIf { id -> selectableCars.any { it.id == id } }
                ?: initialCarId?.takeIf { id -> selectableCars.any { it.id == id } }
                ?: selectableCars.firstOrNull()?.id
                ?: ""
        )
    }
    var title by remember { mutableStateOf(seed?.title ?: "") }
    var date by remember { mutableStateOf(seed?.date?.take(10) ?: LocalDate.now().toString()) }
    var odometer by remember {
        val defaultOdo = seed?.odometer?.takeIf { it > 0 }?.toString()
            ?: selectableCars.find { it.id == selectedCarId }?.odometer?.toString()
            ?: ""
        mutableStateOf(defaultOdo)
    }
    var cost by remember { mutableStateOf(seed?.cost?.toString() ?: "") }
    var description by remember { mutableStateOf(seed?.description ?: "") }

    val suggestions = listOf(
        "Oil & filter change",
        "Tire rotation",
        "Brake pad replacement",
        "State inspection",
        "Cabin air filter",
        "Battery replacement"
    )

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = { Text(if (isEditing) "Edit service record" else "Add service record") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Vehicle selection dropdown (if multiple active vehicles)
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
                                        if (odometer.isBlank() && car.odometer != null) {
                                            odometer = car.odometer.toString()
                                        }
                                        carDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Title
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Service") },
                    placeholder = { Text("e.g., Oil change") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Quick suggestions flow row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestions.forEach { chip ->
                        InputChip(
                            selected = title == chip,
                            onClick = { title = chip },
                            label = { Text(chip, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                // Date
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Odometer
                OutlinedTextField(
                    value = odometer,
                    onValueChange = { odometer = it },
                    label = { Text("Odometer (miles)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Cost
                OutlinedTextField(
                    value = cost,
                    onValueChange = { cost = it },
                    label = { Text("Total cost ($)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Description
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!seed?.localReceiptPath.isNullOrBlank()) {
                    AssistChip(
                        onClick = {},
                        enabled = false,
                        label = { Text("Receipt attached locally") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.AttachFile,
                                contentDescription = null
                            )
                        }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank() && selectedCarId.isNotBlank()) {
                        val newRecord = MaintenanceRecord(
                            id = record?.id ?: seed?.id ?: UUID.randomUUID().toString(),
                            carId = selectedCarId,
                            title = title.trim(),
                            date = date.trim(),
                            odometer = odometer.toIntOrNull() ?: 0,
                            cost = cost.toDoubleOrNull(),
                            description = description.trim().ifEmpty { null },
                            receiptUrl = seed?.receiptUrl,
                            driveFileId = seed?.driveFileId,
                            localReceiptPath = seed?.localReceiptPath
                        )
                        onSave(newRecord)
                    }
                },
                enabled = title.isNotBlank() && selectedCarId.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (isEditing && onDelete != null) {
                    TextButton(onClick = { onDelete(record!!.id) }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                }
                TextButton(onClick = onDismissRequest) {
                    Text("Cancel")
                }
            }
        }
    )
}
