package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComparisonVehiclePickerSheet(
    car: Car,
    fallbackBaselineMpg: Float,
    onDismiss: () -> Unit,
    onSaveCustom: (name: String, mpg: Float, year: Int?) -> Unit,
    onResetToFallback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var nameText by remember(car.id) {
        mutableStateOf(car.comparisonVehicleName.orEmpty())
    }
    var yearText by remember(car.id) {
        mutableStateOf(car.comparisonVehicleYear?.toString().orEmpty())
    }
    var mpgText by remember(car.id) {
        mutableStateOf(
            car.comparisonVehicleMpg?.let { mpg ->
                if (mpg == mpg.toInt().toFloat()) {
                    mpg.toInt().toString()
                } else {
                    String.format(Locale.US, "%.1f", mpg)
                }
            }.orEmpty()
        )
    }

    var nameError by remember { mutableStateOf<String?>(null) }
    var yearError by remember { mutableStateOf<String?>(null) }
    var mpgError by remember { mutableStateOf<String?>(null) }

    val hasAssignedVehicle = car.effectiveComparisonVehicleDisplay != null || car.comparisonVehicleMpg != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Comparison vehicle",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Set the gas vehicle baseline for ${car.displayName}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Tab header scaffold so EPA catalog & live lookup tabs slot in cleanly (#109)
            PrimaryTabRow(selectedTabIndex = 0) {
                Tab(
                    selected = true,
                    onClick = {},
                    text = { Text("Custom") }
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                val activeBaselineText = car.effectiveComparisonVehicleDisplay?.let { display ->
                    "$display (${formatBaselineMpgLabel(car.effectiveBaselineMpg(fallbackBaselineMpg))})"
                } ?: "Using garage fallback (${formatBaselineMpgLabel(fallbackBaselineMpg)})"
                Text(
                    text = "Current: $activeBaselineText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }

            OutlinedTextField(
                value = nameText,
                onValueChange = {
                    nameText = it
                    nameError = null
                },
                label = { Text("Comparison vehicle name") },
                placeholder = { Text("e.g. Toyota Camry") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.DirectionsCar,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                isError = nameError != null,
                supportingText = nameError?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = yearText,
                    onValueChange = {
                        yearText = it
                        yearError = null
                    },
                    label = { Text("Year (optional)") },
                    placeholder = { Text("2022") },
                    isError = yearError != null,
                    supportingText = yearError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                )

                OutlinedTextField(
                    value = mpgText,
                    onValueChange = {
                        mpgText = it
                        mpgError = null
                    },
                    label = { Text("Combined MPG") },
                    placeholder = { Text(formatBaselineMpgLabel(fallbackBaselineMpg)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.LocalGasStation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    isError = mpgError != null,
                    supportingText = mpgError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1.3f)
                )
            }

            if (hasAssignedVehicle) {
                OutlinedButton(
                    onClick = onResetToFallback,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .expressiveBounceClick()
                ) {
                    Text("Reset to fallback MPG (${formatBaselineMpgLabel(fallbackBaselineMpg)})")
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.expressiveBounceClick()
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val trimmedName = nameText.trim()
                        val parsedMpg = mpgText.trim().toFloatOrNull()
                        val trimmedYear = yearText.trim()
                        val parsedYear = if (trimmedYear.isEmpty()) null else trimmedYear.toIntOrNull()

                        var valid = true
                        if (trimmedName.isEmpty()) {
                            nameError = "Enter a vehicle name"
                            valid = false
                        }
                        if (trimmedYear.isNotEmpty() && (parsedYear == null || parsedYear !in 1980..2035)) {
                            yearError = "Enter valid year"
                            valid = false
                        }
                        if (parsedMpg == null || parsedMpg <= 0f) {
                            mpgError = "Enter MPG above 0"
                            valid = false
                        }
                        if (valid && parsedMpg != null) {
                            onSaveCustom(trimmedName, parsedMpg, parsedYear)
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.expressiveBounceClick()
                ) {
                    Text("Save")
                }
            }
        }
    }
}
