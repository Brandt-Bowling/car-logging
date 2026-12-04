package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.vehicle.ComparisonVehicleSelection
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.data.vehicle.EpaCatalogVehicle
import com.example.car_logger.services.FuelEconomyVehicleDetail
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.util.Locale

private enum class ComparisonPickerMode(val title: String) {
    EPA_CATALOG("EPA Catalog"),
    LIVE_LOOKUP("Newer Years Live"),
    CUSTOM("Custom MPG")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComparisonVehiclePickerSheet(
    car: Car,
    fallbackBaselineMpg: Float,
    pickerState: ComparisonVehiclePickerUiState,
    callbacks: ComparisonPickerCallbacks,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedMode by remember(car.id) {
        mutableStateOf(
            if (ComparisonVehicleSource.fromStorageValue(car.comparisonVehicleSource) == ComparisonVehicleSource.CUSTOM) {
                ComparisonPickerMode.CUSTOM
            } else {
                ComparisonPickerMode.EPA_CATALOG
            }
        )
    }

    val hasAssignedVehicle = car.effectiveComparisonVehicleDisplay != null || car.comparisonVehicleMpg != null

    ModalBottomSheet(
        onDismissRequest = callbacks.onDismiss,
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
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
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

            PrimaryTabRow(selectedTabIndex = selectedMode.ordinal) {
                ComparisonPickerMode.entries.forEach { mode ->
                    Tab(
                        selected = selectedMode == mode,
                        onClick = {
                            selectedMode = mode
                            if (mode == ComparisonPickerMode.LIVE_LOOKUP) {
                                callbacks.onOpenLiveLookup()
                            }
                        },
                        text = {
                            Text(
                                text = mode.title,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            CurrentBaselineBanner(
                car = car,
                fallbackBaselineMpg = fallbackBaselineMpg
            )

            when (selectedMode) {
                ComparisonPickerMode.EPA_CATALOG -> EpaCatalogModeContent(
                    searchQuery = pickerState.searchQuery,
                    results = pickerState.searchResults,
                    onSearchQueryChange = callbacks.onSearchQueryChange,
                    onSelectVehicle = { vehicle ->
                        callbacks.onSaveSelection(
                            ComparisonVehicleSelection(
                                name = vehicle.displayName,
                                mpg = vehicle.combinedMpg,
                                year = vehicle.year,
                                source = ComparisonVehicleSource.EPA_CATALOG
                            )
                        )
                    },
                    onSwitchToLiveLookup = {
                        selectedMode = ComparisonPickerMode.LIVE_LOOKUP
                        callbacks.onOpenLiveLookup()
                    },
                    onSwitchToCustom = { selectedMode = ComparisonPickerMode.CUSTOM }
                )

                ComparisonPickerMode.LIVE_LOOKUP -> LiveLookupModeContent(
                    pickerState = pickerState,
                    callbacks = callbacks,
                    onSwitchToCustom = { selectedMode = ComparisonPickerMode.CUSTOM }
                )

                ComparisonPickerMode.CUSTOM -> CustomMpgModeContent(
                    car = car,
                    fallbackBaselineMpg = fallbackBaselineMpg,
                    onSaveCustom = { selection -> callbacks.onSaveSelection(selection) }
                )
            }

            FallbackBaselineMpgSection(
                fallbackBaselineMpg = fallbackBaselineMpg,
                hasAssignedVehicle = hasAssignedVehicle,
                onResetToFallback = callbacks.onResetToFallback,
                onUpdateFallbackBaselineMpg = callbacks.onUpdateFallbackBaselineMpg
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = callbacks.onDismiss,
                    modifier = Modifier.expressiveBounceClick()
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun FallbackBaselineMpgSection(
    fallbackBaselineMpg: Float,
    hasAssignedVehicle: Boolean,
    onResetToFallback: () -> Unit,
    onUpdateFallbackBaselineMpg: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isEditingFallback by remember { mutableStateOf(false) }
    var fallbackMpgText by remember(fallbackBaselineMpg) {
        mutableStateOf(formatEditableMpg(fallbackBaselineMpg))
    }
    var fallbackMpgError by remember { mutableStateOf<String?>(null) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Garage fallback MPG",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Default ${formatBaselineMpgLabel(fallbackBaselineMpg)} for unassigned vehicles",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = {
                        fallbackMpgText = formatEditableMpg(fallbackBaselineMpg)
                        fallbackMpgError = null
                        isEditingFallback = !isEditingFallback
                    }
                ) {
                    Text(if (isEditingFallback) "Close" else "Edit")
                }
            }

            if (isEditingFallback) {
                OutlinedTextField(
                    value = fallbackMpgText,
                    onValueChange = {
                        fallbackMpgText = it
                        fallbackMpgError = null
                    },
                    label = { Text("Garage fallback MPG") },
                    isError = fallbackMpgError != null,
                    supportingText = fallbackMpgError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            isEditingFallback = false
                            fallbackMpgError = null
                        }
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val parsed = fallbackMpgText.trim().toFloatOrNull()
                            if (parsed == null || !parsed.isFinite() || parsed <= 0f) {
                                fallbackMpgError = "Enter MPG above 0"
                            } else {
                                onUpdateFallbackBaselineMpg(parsed)
                                isEditingFallback = false
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save fallback")
                    }
                }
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
        }
    }
}

private fun formatEditableMpg(mpg: Float): String =
    if (mpg == mpg.toInt().toFloat()) {
        mpg.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", mpg)
    }

@Composable
private fun CurrentBaselineBanner(
    car: Car,
    fallbackBaselineMpg: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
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
}

@Composable
private fun EpaCatalogModeContent(
    searchQuery: String,
    results: List<EpaCatalogVehicle>,
    onSearchQueryChange: (String) -> Unit,
    onSelectVehicle: (EpaCatalogVehicle) -> Unit,
    onSwitchToLiveLookup: () -> Unit,
    onSwitchToCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            label = { Text("Search EPA catalog") },
            placeholder = { Text("e.g. 2024 Escape Hybrid or Odyssey") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Clear,
                            contentDescription = "Clear search"
                        )
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = if (results.isEmpty()) {
                "No bundled offline matches"
            } else {
                "Showing ${results.size} offline EPA benchmarks — tap to select"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (results.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "No bundled EPA match for \"$searchQuery\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSwitchToLiveLookup) {
                            Text("Try Newer Years Live")
                        }
                        TextButton(onClick = onSwitchToCustom) {
                            Text("Custom MPG")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = results,
                    key = { "${it.year}_${it.make}_${it.model}_${it.trim}" }
                ) { vehicle ->
                    EpaCatalogVehicleRow(
                        vehicle = vehicle,
                        onClick = { onSelectVehicle(vehicle) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EpaCatalogVehicleRow(
    vehicle: EpaCatalogVehicle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .expressiveBounceClick()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${vehicle.year} ${vehicle.make} ${vehicle.model}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (vehicle.trim.isNotBlank()) {
                    Text(
                        text = vehicle.trim,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            MpgBadge(combinedMpg = vehicle.combinedMpg)
        }
    }
}

@Composable
private fun LiveLookupModeContent(
    pickerState: ComparisonVehiclePickerUiState,
    callbacks: ComparisonPickerCallbacks,
    onSwitchToCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Look up any model year directly from FuelEconomy.gov.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (pickerState.isLiveLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        CascadingDropdownSelector(
            label = "Model Year",
            selectedLabel = pickerState.selectedYear?.toString().orEmpty(),
            placeholder = if (pickerState.isLoadingYears) "Loading years…" else "Select year",
            options = pickerState.availableYears,
            optionLabel = { it.toString() },
            enabled = pickerState.availableYears.isNotEmpty() && !pickerState.isLoadingYears,
            onSelect = callbacks.onSelectLiveYear
        )

        CascadingDropdownSelector(
            label = "Make",
            selectedLabel = pickerState.selectedMake.orEmpty(),
            placeholder = when {
                pickerState.selectedYear == null -> "Select year first"
                pickerState.isLoadingMakes -> "Loading makes…"
                else -> "Select make"
            },
            options = pickerState.availableMakes,
            optionLabel = { it },
            enabled = pickerState.selectedYear != null && pickerState.availableMakes.isNotEmpty() && !pickerState.isLoadingMakes,
            onSelect = callbacks.onSelectLiveMake
        )

        CascadingDropdownSelector(
            label = "Model",
            selectedLabel = pickerState.selectedModel.orEmpty(),
            placeholder = when {
                pickerState.selectedMake == null -> "Select make first"
                pickerState.isLoadingModels -> "Loading models…"
                else -> "Select model"
            },
            options = pickerState.availableModels,
            optionLabel = { it },
            enabled = pickerState.selectedMake != null && pickerState.availableModels.isNotEmpty() && !pickerState.isLoadingModels,
            onSelect = callbacks.onSelectLiveModel
        )

        CascadingDropdownSelector(
            label = "Powertrain / Trim",
            selectedLabel = pickerState.selectedOption?.text.orEmpty(),
            placeholder = when {
                pickerState.selectedModel == null -> "Select model first"
                pickerState.isLoadingOptions -> "Loading trims…"
                else -> "Select powertrain"
            },
            options = pickerState.availableOptions,
            optionLabel = { it.text },
            enabled = pickerState.selectedModel != null && pickerState.availableOptions.isNotEmpty() && !pickerState.isLoadingOptions,
            onSelect = callbacks.onSelectLiveOption
        )

        pickerState.liveErrorMessage?.let { errorMsg ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = callbacks.onRetryLiveLookup) {
                            Text("Retry")
                        }
                        TextButton(onClick = onSwitchToCustom) {
                            Text("Use Custom MPG")
                        }
                    }
                }
            }
        }

        pickerState.resolvedVehicle?.let { detail ->
            LiveResolvedVehicleCard(
                detail = detail,
                onSaveLiveVehicle = {
                    callbacks.onSaveSelection(
                        ComparisonVehicleSelection(
                            name = detail.comparisonDisplayName(),
                            mpg = detail.combinedMpg,
                            year = detail.year.takeIf { it > 0 },
                            source = ComparisonVehicleSource.FUELECONOMY_LIVE
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun LiveResolvedVehicleCard(
    detail: FuelEconomyVehicleDetail,
    onSaveLiveVehicle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = detail.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val subtitle = listOfNotNull(detail.drive, detail.transmission)
                        .joinToString(" • ")
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                MpgBadge(combinedMpg = detail.combinedMpg)
            }

            Button(
                onClick = onSaveLiveVehicle,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .expressiveBounceClick()
            ) {
                Text("Use ${detail.displayName}")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> CascadingDropdownSelector(
    label: String,
    selectedLabel: String,
    placeholder: String,
    options: List<T>,
    optionLabel: (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled)
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { item ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Text(
                            text = optionLabel(item),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    }
                )
            }
        }
    }
}

@Composable
private fun CustomMpgModeContent(
    car: Car,
    fallbackBaselineMpg: Float,
    onSaveCustom: (ComparisonVehicleSelection) -> Unit,
    modifier: Modifier = Modifier
) {
    var nameText by remember(car.id) {
        mutableStateOf(car.comparisonVehicleName.orEmpty())
    }
    var yearText by remember(car.id) {
        mutableStateOf(car.comparisonVehicleYear?.toString().orEmpty())
    }
    var mpgText by remember(car.id) {
        mutableStateOf(car.comparisonVehicleMpg?.let(::formatEditableMpg).orEmpty())
    }

    var nameError by remember { mutableStateOf<String?>(null) }
    var yearError by remember { mutableStateOf<String?>(null) }
    var mpgError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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

        Spacer(modifier = Modifier.height(2.dp))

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
                    onSaveCustom(
                        ComparisonVehicleSelection(
                            name = trimmedName,
                            mpg = parsedMpg,
                            year = parsedYear,
                            source = ComparisonVehicleSource.CUSTOM
                        )
                    )
                }
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .expressiveBounceClick()
        ) {
            Text("Save custom comparison")
        }
    }
}

@Composable
private fun MpgBadge(
    combinedMpg: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier
    ) {
        Text(
            text = formatBaselineMpgLabel(combinedMpg),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
