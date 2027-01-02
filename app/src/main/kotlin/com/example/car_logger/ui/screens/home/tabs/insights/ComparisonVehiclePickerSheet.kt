package com.example.car_logger.ui.screens.home.tabs.insights

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.CustomWinterLossParseResult
import com.example.car_logger.data.insights.ElectricEfficiencyParseResult
import com.example.car_logger.data.insights.EvMileShareParseResult
import com.example.car_logger.data.insights.WinterDegradationConfig
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.data.insights.formatCompactMpgValue
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.data.vehicle.ComparisonVehicleSelection
import com.example.car_logger.data.vehicle.ComparisonVehicleSource
import com.example.car_logger.data.vehicle.EpaCatalogVehicle
import com.example.car_logger.services.FuelEconomyVehicleDetail
import com.example.car_logger.ui.components.rememberAppModalSheetState
import com.example.car_logger.ui.theme.CarLoggerTheme
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.util.Locale
import kotlin.math.abs

private enum class ComparisonPickerMode(
    val shortLabel: String,
    val icon: ImageVector
) {
    EPA_CATALOG("Catalog", Icons.Rounded.DirectionsCar),
    LIVE_LOOKUP("Live EPA", Icons.Rounded.TravelExplore),
    CUSTOM("Custom", Icons.Rounded.Tune)
}

private enum class PickerSaveAction {
    ADD,
    SWAP,
    SAVE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComparisonVehiclePickerSheet(
    car: Car,
    fallbackBaselineMpg: Float,
    pickerState: ComparisonVehiclePickerUiState,
    callbacks: ComparisonPickerCallbacks,
    modifier: Modifier = Modifier,
    gasPriceStateCode: String? = null,
    winterAdjustmentEnabled: Boolean = true,
    pickerTarget: ComparisonPickerTarget? = null
) {
    val sheetState = rememberAppModalSheetState(skipPartiallyExpanded = true)
    val topInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    val topClearance = maxOf(topInset + 8.dp, 72.dp)

    ModalBottomSheet(
        onDismissRequest = callbacks.onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        modifier = modifier.padding(top = topClearance)
    ) {
        ComparisonVehiclePickerContent(
            car = car,
            fallbackBaselineMpg = fallbackBaselineMpg,
            pickerState = pickerState,
            callbacks = callbacks,
            gasPriceStateCode = gasPriceStateCode,
            winterAdjustmentEnabled = winterAdjustmentEnabled,
            pickerTarget = pickerTarget
        )
    }
}

@Composable
internal fun ComparisonVehiclePickerContent(
    car: Car,
    fallbackBaselineMpg: Float,
    pickerState: ComparisonVehiclePickerUiState,
    callbacks: ComparisonPickerCallbacks,
    modifier: Modifier = Modifier,
    gasPriceStateCode: String? = null,
    winterAdjustmentEnabled: Boolean = true,
    pickerTarget: ComparisonPickerTarget? = null
) {
    val modeKey = when (pickerTarget) {
        is ComparisonPickerTarget.Add -> "add_${pickerTarget.carId}"
        is ComparisonPickerTarget.Replace -> "replace_${pickerTarget.targetBenchmarkId}"
        null -> "legacy_${car.id}"
    }
    val initialSource = when (pickerTarget) {
        is ComparisonPickerTarget.Add -> null
        is ComparisonPickerTarget.Replace -> pickerTarget.currentBenchmark.source
        null -> ComparisonVehicleSource.fromStorageValue(car.comparisonVehicleSource)
    }
    var selectedMode by remember(modeKey) {
        mutableStateOf(
            when (initialSource) {
                ComparisonVehicleSource.CUSTOM -> ComparisonPickerMode.CUSTOM
                ComparisonVehicleSource.FUELECONOMY_LIVE -> ComparisonPickerMode.LIVE_LOOKUP
                else -> ComparisonPickerMode.EPA_CATALOG
            }
        )
    }

    val isAddMode = pickerTarget is ComparisonPickerTarget.Add
    val replacedBenchmark = (pickerTarget as? ComparisonPickerTarget.Replace)?.currentBenchmark
    val showSlotZeroWinterCard = pickerTarget == null || (replacedBenchmark != null && replacedBenchmark.sortOrder == 0)
    val hasAssignedVehicle = when (pickerTarget) {
        is ComparisonPickerTarget.Add -> false
        is ComparisonPickerTarget.Replace -> true
        null -> car.effectiveComparisonVehicleDisplay != null || car.comparisonVehicleMpg != null
    }
    val saveAction = when (pickerTarget) {
        is ComparisonPickerTarget.Add -> PickerSaveAction.ADD
        is ComparisonPickerTarget.Replace -> PickerSaveAction.SWAP
        null -> PickerSaveAction.SAVE
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PickerSheetHeader(
            carDisplayName = car.displayName,
            pickerTarget = pickerTarget,
            onDismiss = callbacks.onDismiss
        )

        if (isAddMode) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Pick from the offline EPA catalog, Live EPA lookup, or enter a custom Gas, Hybrid, or PHEV.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        } else {
            CurrentBaselineHeroCard(
                car = car,
                fallbackBaselineMpg = fallbackBaselineMpg,
                hasAssignedVehicle = hasAssignedVehicle,
                replacedBenchmark = replacedBenchmark,
                onResetToFallback = callbacks.onResetToFallback
            )
        }

        if (showSlotZeroWinterCard) {
            ComparisonWinterSettingsCard(
                car = car,
                fallbackBaselineMpg = fallbackBaselineMpg,
                gasPriceStateCode = gasPriceStateCode,
                winterAdjustmentEnabled = winterAdjustmentEnabled,
                onToggleWinterAdjustment = callbacks.onToggleWinterMpgAdjustment,
                onSaveWinterSettings = callbacks.onUpdateVehicleWinterSettings
            )
        }

        ComparisonModeConnectedGroup(
            selectedMode = selectedMode,
            onSelectMode = { mode ->
                selectedMode = mode
                if (mode == ComparisonPickerMode.LIVE_LOOKUP) {
                    callbacks.onOpenLiveLookup()
                }
            }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
        ) {
            AnimatedContent(
                targetState = selectedMode,
                transitionSpec = {
                    (
                        fadeIn(animationSpec = ExpressiveMotionTokens.SnappySpring) +
                            scaleIn(initialScale = 0.98f, animationSpec = ExpressiveMotionTokens.SnappySpring)
                        ) togetherWith
                        fadeOut(animationSpec = ExpressiveMotionTokens.SnappySpring)
                },
                label = "comparison_picker_mode"
            ) { mode ->
                when (mode) {
                    ComparisonPickerMode.EPA_CATALOG -> EpaCatalogModeContent(
                        car = car,
                        pickerTarget = pickerTarget,
                        searchQuery = pickerState.searchQuery,
                        results = pickerState.searchResults,
                        gasPriceStateCode = gasPriceStateCode,
                        winterAdjustmentEnabled = winterAdjustmentEnabled,
                        onSearchQueryChange = callbacks.onSearchQueryChange,
                        onSelectVehicle = { vehicle ->
                            callbacks.onSaveSelection(
                                ComparisonVehicleSelection(
                                    name = vehicle.displayName,
                                    mpg = vehicle.combinedMpg,
                                    year = vehicle.year,
                                    source = ComparisonVehicleSource.EPA_CATALOG,
                                    powertrain = vehicle.inferredPowertrain,
                                    electricMiPerKwh = vehicle.electricMiPerKwh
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
                        saveAction = saveAction,
                        onSwitchToCustom = { selectedMode = ComparisonPickerMode.CUSTOM }
                    )

                    ComparisonPickerMode.CUSTOM -> CustomMpgModeContent(
                        car = car,
                        pickerTarget = pickerTarget,
                        fallbackBaselineMpg = fallbackBaselineMpg,
                        gasPriceStateCode = gasPriceStateCode,
                        onSaveCustom = callbacks.onSaveSelection
                    )
                }
            }
        }

        if (showSlotZeroWinterCard) {
            GarageFallbackFooterCard(
                fallbackBaselineMpg = fallbackBaselineMpg,
                onUpdateFallbackBaselineMpg = callbacks.onUpdateFallbackBaselineMpg
            )
        }
    }
}

@Composable
private fun PickerSheetHeader(
    carDisplayName: String,
    pickerTarget: ComparisonPickerTarget?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = when (pickerTarget) {
        is ComparisonPickerTarget.Add -> "Add comparison"
        is ComparisonPickerTarget.Replace -> "Swap comparison"
        null -> "Comparison vehicle"
    }
    val subtitle = when (pickerTarget) {
        is ComparisonPickerTarget.Add -> "Add a vehicle to compare with $carDisplayName"
        is ComparisonPickerTarget.Replace -> "Replacing ${pickerTarget.currentBenchmark.displayName}"
        null -> "Baseline gas car for $carDisplayName"
    }
    Row(
        modifier = modifier.fillMaxWidth(),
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
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .expressiveBounceClick(pressedScale = 0.92f, onClick = onDismiss)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun CurrentBaselineHeroCard(
    car: Car,
    fallbackBaselineMpg: Float,
    hasAssignedVehicle: Boolean,
    replacedBenchmark: ComparisonBenchmark?,
    onResetToFallback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val source = replacedBenchmark?.source ?: ComparisonVehicleSource.fromStorageValue(car.comparisonVehicleSource)
    val effectiveMpg = replacedBenchmark?.ratedMpg ?: car.effectiveBaselineMpg(fallbackBaselineMpg)
    val powertrain = replacedBenchmark?.powertrain ?: car.effectiveComparisonPowertrain
    val vehicleLabel = replacedBenchmark?.shortDisplayName
        ?: car.effectiveComparisonVehicleDisplay?.let(ComparisonBenchmark::formatShortDisplayName)
        ?: "Garage fallback"
    val showResetButton = hasAssignedVehicle && replacedBenchmark == null
    val containerColor by animateColorAsState(
        targetValue = if (hasAssignedVehicle) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "baseline_hero_bg"
    )
    val iconContainerColor = if (hasAssignedVehicle) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val iconTint = if (hasAssignedVehicle) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = iconContainerColor,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.LocalGasStation,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = if (hasAssignedVehicle) {
                        "${comparisonSourceBadgeLabel(source)} · ${powertrain.displayLabel.uppercase(Locale.US)}"
                    } else {
                        "ACTIVE BASELINE"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = if (hasAssignedVehicle) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = vehicleLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!hasAssignedVehicle) {
                    Text(
                        text = "Default for unassigned vehicles",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (replacedBenchmark != null && replacedBenchmark.powertrain == ComparisonPowertrain.PHEV) {
                    val elecEff = replacedBenchmark.electricMiPerKwh
                        ?: WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH
                    Text(
                        text = "${formatEditableMpg(elecEff)} mi/kWh · ${replacedBenchmark.evMileSharePct}% EV share",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MpgBadge(
                    combinedMpg = effectiveMpg,
                    containerColor = if (hasAssignedVehicle) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (hasAssignedVehicle) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )

                if (showResetButton) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(CircleShape)
                            .expressiveBounceClick(pressedScale = 0.94f, onClick = onResetToFallback)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Reset to fallback MPG",
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonModeConnectedGroup(
    selectedMode: ComparisonPickerMode,
    onSelectMode: (ComparisonPickerMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val modes = ComparisonPickerMode.entries
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        modes.forEachIndexed { index, mode ->
            val selected = mode == selectedMode
            val startRadius by animateDpAsState(
                targetValue = if (index == 0 || selected) 22.dp else 6.dp,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                label = "picker_mode_start_$index"
            )
            val endRadius by animateDpAsState(
                targetValue = if (index == modes.lastIndex || selected) 22.dp else 6.dp,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                label = "picker_mode_end_$index"
            )
            val containerColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = ExpressiveMotionTokens.ColorSpring,
                label = "picker_mode_bg_$index"
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = ExpressiveMotionTokens.ColorSpring,
                label = "picker_mode_fg_$index"
            )

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .expressiveBounceClick { onSelectMode(mode) },
                shape = RoundedCornerShape(
                    topStart = startRadius,
                    bottomStart = startRadius,
                    topEnd = endRadius,
                    bottomEnd = endRadius
                ),
                color = containerColor,
                contentColor = contentColor
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = mode.icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = mode.shortLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EpaCatalogModeContent(
    car: Car,
    pickerTarget: ComparisonPickerTarget?,
    searchQuery: String,
    results: List<EpaCatalogVehicle>,
    gasPriceStateCode: String?,
    winterAdjustmentEnabled: Boolean,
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
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            TextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        text = "Search EPA catalog (e.g. Escape Hybrid)",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search"
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Text(
            text = if (results.isEmpty()) {
                "No bundled offline matches"
            } else {
                "Showing ${results.size} offline EPA benchmarks — tap to select"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        if (results.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "No bundled EPA match for \"$searchQuery\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = onSwitchToLiveLookup,
                            shape = CircleShape,
                            modifier = Modifier.expressiveBounceClick()
                        ) {
                            Text("Try Live EPA")
                        }
                        TextButton(
                            onClick = onSwitchToCustom,
                            shape = CircleShape,
                            modifier = Modifier.expressiveBounceClick()
                        ) {
                            Text("Custom MPG")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                itemsIndexed(
                    items = results,
                    key = { _, vehicle -> "${vehicle.year}_${vehicle.make}_${vehicle.model}_${vehicle.trim}" }
                ) { index, vehicle ->
                    EpaCatalogVehicleRow(
                        vehicle = vehicle,
                        isSelected = isCatalogVehicleSelectedForTarget(car, pickerTarget, vehicle),
                        index = index,
                        totalCount = results.size,
                        gasPriceStateCode = gasPriceStateCode,
                        winterAdjustmentEnabled = winterAdjustmentEnabled,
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
    isSelected: Boolean,
    index: Int,
    totalCount: Int,
    gasPriceStateCode: String?,
    winterAdjustmentEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember(vehicle) { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val (topTarget, bottomTarget) = GasComparisonDisplayFormatter.segmentedCornerRadiiDp(
        index = index,
        totalCount = totalCount,
        isPressed = isPressed || isSelected
    )
    val morphSpec = remember {
        spring<Dp>(
            dampingRatio = ExpressiveMotionTokens.SnappySpring.dampingRatio,
            stiffness = ExpressiveMotionTokens.SnappySpring.stiffness
        )
    }
    val topCorner by animateDpAsState(targetValue = topTarget.dp, animationSpec = morphSpec, label = "epa_top_$index")
    val bottomCorner by animateDpAsState(targetValue = bottomTarget.dp, animationSpec = morphSpec, label = "epa_bot_$index")
    val rowShape = RoundedCornerShape(
        topStart = topCorner,
        topEnd = topCorner,
        bottomStart = bottomCorner,
        bottomEnd = bottomCorner
    )
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = rowShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${vehicle.year} ${vehicle.make} ${vehicle.model}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = formatEpaCatalogSubtitle(
                    vehicle = vehicle,
                    gasPriceStateCode = gasPriceStateCode,
                    winterAdjustmentEnabled = winterAdjustmentEnabled
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            MpgBadge(
                combinedMpg = vehicle.combinedMpg,
                containerColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
            )
        }
    }
}

@Composable
private fun LiveLookupModeContent(
    pickerState: ComparisonVehiclePickerUiState,
    callbacks: ComparisonPickerCallbacks,
    saveAction: PickerSaveAction,
    onSwitchToCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Look up any model year directly from FuelEconomy.gov.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        if (pickerState.isLiveLoading) {
            LinearProgressIndicator(
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            CascadingSelectorRow(
                stepNumber = 1,
                label = "Model year",
                selectedLabel = pickerState.selectedYear?.toString().orEmpty(),
                placeholder = if (pickerState.isLoadingYears) "Loading years…" else "Select year",
                options = pickerState.availableYears,
                optionLabel = { it.toString() },
                enabled = pickerState.availableYears.isNotEmpty() && !pickerState.isLoadingYears,
                index = 0,
                totalCount = 4,
                onSelect = callbacks.onSelectLiveYear
            )

            CascadingSelectorRow(
                stepNumber = 2,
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
                index = 1,
                totalCount = 4,
                onSelect = callbacks.onSelectLiveMake
            )

            CascadingSelectorRow(
                stepNumber = 3,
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
                index = 2,
                totalCount = 4,
                onSelect = callbacks.onSelectLiveModel
            )

            CascadingSelectorRow(
                stepNumber = 4,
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
                index = 3,
                totalCount = 4,
                onSelect = callbacks.onSelectLiveOption
            )
        }

        pickerState.liveErrorMessage?.let { errorMsg ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        FilledTonalButton(
                            onClick = callbacks.onRetryLiveLookup,
                            shape = CircleShape,
                            modifier = Modifier.expressiveBounceClick()
                        ) {
                            Text("Retry")
                        }
                        TextButton(
                            onClick = onSwitchToCustom,
                            shape = CircleShape,
                            modifier = Modifier.expressiveBounceClick()
                        ) {
                            Text("Use Custom MPG")
                        }
                    }
                }
            }
        }

        pickerState.resolvedVehicle?.let { detail ->
            LiveResolvedVehicleCard(
                detail = detail,
                saveAction = saveAction,
                onSaveLiveVehicle = {
                    callbacks.onSaveSelection(
                        ComparisonVehicleSelection(
                            name = detail.comparisonDisplayName(),
                            mpg = detail.combinedMpg,
                            year = detail.year.takeIf { it > 0 },
                            source = ComparisonVehicleSource.FUELECONOMY_LIVE,
                            powertrain = detail.inferredPowertrain,
                            electricMiPerKwh = detail.electricMiPerKwh
                        )
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> CascadingSelectorRow(
    stepNumber: Int,
    label: String,
    selectedLabel: String,
    placeholder: String,
    options: List<T>,
    optionLabel: (T) -> String,
    enabled: Boolean,
    index: Int,
    totalCount: Int,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val hasSelection = selectedLabel.isNotEmpty()
    val isExpanded = expanded && enabled
    val (topTarget, bottomTarget) = GasComparisonDisplayFormatter.segmentedCornerRadiiDp(
        index = index,
        totalCount = totalCount,
        isPressed = isExpanded
    )
    val morphSpec = remember {
        spring<Dp>(
            dampingRatio = ExpressiveMotionTokens.SnappySpring.dampingRatio,
            stiffness = ExpressiveMotionTokens.SnappySpring.stiffness
        )
    }
    val topCorner by animateDpAsState(targetValue = topTarget.dp, animationSpec = morphSpec, label = "live_top_$index")
    val bottomCorner by animateDpAsState(targetValue = bottomTarget.dp, animationSpec = morphSpec, label = "live_bot_$index")
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = ExpressiveMotionTokens.SnappySpring,
        label = "live_arrow_$index"
    )
    val containerColor = when {
        isExpanded -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
    }

    ExposedDropdownMenuBox(
        expanded = isExpanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = topCorner,
                topEnd = topCorner,
                bottomStart = bottomCorner,
                bottomEnd = bottomCorner
            ),
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                hasSelection -> MaterialTheme.colorScheme.primary
                                enabled -> MaterialTheme.colorScheme.surfaceContainerHighest
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasSelection) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    } else {
                        Text(
                            text = stepNumber.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (enabled) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            }
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        }
                    )
                    Text(
                        text = selectedLabel.ifEmpty { placeholder },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (hasSelection) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            hasSelection -> MaterialTheme.colorScheme.onSurface
                            enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation)
                )
            }
        }

        ExposedDropdownMenu(
            expanded = isExpanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            options.forEach { item ->
                DropdownMenuItem(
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
private fun LiveResolvedVehicleCard(
    detail: FuelEconomyVehicleDetail,
    saveAction: PickerSaveAction,
    onSaveLiveVehicle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    val subtitle = listOfNotNull(
                        detail.inferredPowertrain.displayLabel,
                        detail.drive,
                        detail.transmission
                    ).joinToString(" • ")
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                MpgBadge(
                    combinedMpg = detail.combinedMpg,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }

            Button(
                onClick = onSaveLiveVehicle,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .expressiveBounceClick()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                val ctaLabel = when (saveAction) {
                    PickerSaveAction.ADD -> "Add ${detail.displayName}"
                    PickerSaveAction.SWAP -> "Swap to ${detail.displayName}"
                    PickerSaveAction.SAVE -> "Use ${detail.displayName}"
                }
                Text(
                    text = ctaLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CustomMpgModeContent(
    car: Car,
    pickerTarget: ComparisonPickerTarget?,
    fallbackBaselineMpg: Float,
    gasPriceStateCode: String?,
    onSaveCustom: (ComparisonVehicleSelection) -> Unit,
    modifier: Modifier = Modifier
) {
    val replacedBenchmark = (pickerTarget as? ComparisonPickerTarget.Replace)?.currentBenchmark
    val isAddMode = pickerTarget is ComparisonPickerTarget.Add
    val formKey = when (pickerTarget) {
        is ComparisonPickerTarget.Add -> "add_${pickerTarget.carId}"
        is ComparisonPickerTarget.Replace -> "replace_${pickerTarget.targetBenchmarkId}"
        null -> "legacy_${car.id}"
    }
    val initialName = when {
        isAddMode -> ""
        replacedBenchmark != null -> replacedBenchmark.name
        else -> car.comparisonVehicleName.orEmpty()
    }
    val initialYear = when {
        isAddMode -> ""
        replacedBenchmark != null -> replacedBenchmark.year?.toString().orEmpty()
        else -> car.comparisonVehicleYear?.toString().orEmpty()
    }
    val initialMpg = when {
        isAddMode -> ""
        replacedBenchmark != null -> formatEditableMpg(replacedBenchmark.ratedMpg)
        else -> car.comparisonVehicleMpg?.let(::formatEditableMpg).orEmpty()
    }
    val initialPowertrain = when {
        isAddMode -> ComparisonPowertrain.GAS
        replacedBenchmark != null -> replacedBenchmark.powertrain
        else -> car.effectiveComparisonPowertrain
    }
    val initialWinterLoss = when {
        isAddMode -> ""
        replacedBenchmark != null ->
            replacedBenchmark.sanitizedCustomWinterLossPct?.let(WinterMpgDegradationCalculator::formatEditableLossPct).orEmpty()
        else -> car.effectiveCustomWinterLossPct?.let(WinterMpgDegradationCalculator::formatEditableLossPct).orEmpty()
    }
    val initialElectricEff = when {
        isAddMode -> ""
        replacedBenchmark != null -> replacedBenchmark.electricMiPerKwh?.let(::formatEditableMpg).orEmpty()
        else -> ""
    }
    val initialEvSharePct = replacedBenchmark?.evMileSharePct
        ?: ComparisonBenchmark.DEFAULT_EV_MILE_SHARE_PCT
    val initialEvShareText = if (replacedBenchmark?.powertrain == ComparisonPowertrain.PHEV) {
        initialEvSharePct.toString()
    } else {
        ""
    }
    val defaultElecLabel = formatEditableMpg(WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH)

    var nameText by remember(formKey) { mutableStateOf(initialName) }
    var yearText by remember(formKey) { mutableStateOf(initialYear) }
    var mpgText by remember(formKey) { mutableStateOf(initialMpg) }
    var selectedPowertrain by remember(formKey, initialPowertrain) { mutableStateOf(initialPowertrain) }
    var hasManualPowertrainOverride by remember(formKey, initialPowertrain) {
        mutableStateOf(
            !isAddMode && initialName.isNotBlank() && initialPowertrain != ComparisonPowertrain.inferFromText(initialName)
        )
    }
    var winterLossText by remember(formKey, initialWinterLoss) { mutableStateOf(initialWinterLoss) }
    var electricEffText by remember(formKey, initialElectricEff) { mutableStateOf(initialElectricEff) }
    var evShareText by remember(formKey, initialEvShareText) { mutableStateOf(initialEvShareText) }

    var nameError by remember { mutableStateOf<String?>(null) }
    var yearError by remember { mutableStateOf<String?>(null) }
    var mpgError by remember { mutableStateOf<String?>(null) }
    var winterLossError by remember { mutableStateOf<String?>(null) }
    var electricEffError by remember { mutableStateOf<String?>(null) }
    var evShareError by remember { mutableStateOf<String?>(null) }

    val ctaText = when (pickerTarget) {
        is ComparisonPickerTarget.Add -> "Add custom comparison"
        is ComparisonPickerTarget.Replace -> "Swap custom comparison"
        null -> "Save custom comparison"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        nameError = null
                        if (!hasManualPowertrainOverride && it.isNotBlank()) {
                            selectedPowertrain = ComparisonPowertrain.inferFromText(it)
                        }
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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

                PowertrainToggleRow(
                    selectedPowertrain = selectedPowertrain,
                    gasPriceStateCode = gasPriceStateCode,
                    onSelect = {
                        selectedPowertrain = it
                        hasManualPowertrainOverride = true
                        if (it != ComparisonPowertrain.PHEV) {
                            electricEffError = null
                            evShareError = null
                        }
                    }
                )

                AnimatedVisibility(
                    visible = selectedPowertrain == ComparisonPowertrain.PHEV,
                    enter = expandVertically(animationSpec = ExpressiveMotionTokens.SpatialSizeSpring) +
                        fadeIn(animationSpec = ExpressiveMotionTokens.ItemFadeSpring),
                    exit = shrinkVertically(animationSpec = ExpressiveMotionTokens.SpatialSizeSpring) +
                        fadeOut(animationSpec = ExpressiveMotionTokens.ItemFadeSpring)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = electricEffText,
                            onValueChange = {
                                electricEffText = it
                                electricEffError = null
                            },
                            label = { Text("Electric efficiency (mi/kWh)") },
                            placeholder = { Text("Default ($defaultElecLabel)") },
                            isError = electricEffError != null,
                            supportingText = {
                                Text(electricEffError ?: "Defaults to $defaultElecLabel mi/kWh")
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = evShareText,
                            onValueChange = {
                                evShareText = it
                                evShareError = null
                            },
                            label = { Text("EV share % (optional)") },
                            placeholder = { Text("Default ($initialEvSharePct%)") },
                            isError = evShareError != null,
                            supportingText = {
                                Text(
                                    evShareError
                                        ?: "${ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT}–${ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT}% · Defaults to $initialEvSharePct%"
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                val autoPeakPct = WinterMpgDegradationCalculator.resolvePeakLossPct(
                    WinterDegradationConfig(
                        powertrain = selectedPowertrain,
                        stateCode = gasPriceStateCode
                    )
                )
                OutlinedTextField(
                    value = winterLossText,
                    onValueChange = {
                        winterLossText = it
                        winterLossError = null
                    },
                    label = { Text("Peak winter loss % (optional)") },
                    placeholder = {
                        Text("Auto (${WinterMpgDegradationCalculator.formatEditableLossPct(autoPeakPct)}%)")
                    },
                    isError = winterLossError != null,
                    supportingText = winterLossError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Button(
            onClick = {
                val trimmedName = nameText.trim()
                val parsedMpg = mpgText.trim().toFloatOrNull()
                val trimmedYear = yearText.trim()
                val parsedYear = if (trimmedYear.isEmpty()) null else trimmedYear.toIntOrNull()
                val winterLossParse = WinterMpgDegradationCalculator.parseCustomWinterLossInput(winterLossText)

                var valid = true
                if (trimmedName.isEmpty()) {
                    nameError = "Enter a vehicle name"
                    valid = false
                }
                if (trimmedYear.isNotEmpty() && (parsedYear == null || parsedYear !in 1980..2035)) {
                    yearError = "Enter valid year"
                    valid = false
                }
                if (parsedMpg == null || !parsedMpg.isFinite() || parsedMpg <= 0f) {
                    mpgError = "Enter MPG above 0"
                    valid = false
                }
                val parsedWinterLoss = when (winterLossParse) {
                    CustomWinterLossParseResult.Empty -> null
                    is CustomWinterLossParseResult.Valid -> winterLossParse.value
                    is CustomWinterLossParseResult.Invalid -> {
                        winterLossError = winterLossParse.message
                        valid = false
                        null
                    }
                }
                val parsedElectricEff = if (selectedPowertrain == ComparisonPowertrain.PHEV) {
                    when (val result = WinterMpgDegradationCalculator.parseElectricMiPerKwhInput(electricEffText)) {
                        ElectricEfficiencyParseResult.Empty ->
                            WinterMpgDegradationCalculator.DEFAULT_PHEV_ELECTRIC_MI_PER_KWH
                        is ElectricEfficiencyParseResult.Valid -> result.value
                        is ElectricEfficiencyParseResult.Invalid -> {
                            electricEffError = result.message
                            valid = false
                            null
                        }
                    }
                } else {
                    null
                }
                val parsedEvShare = if (selectedPowertrain == ComparisonPowertrain.PHEV) {
                    when (val result = WinterMpgDegradationCalculator.parseEvMileSharePctInput(evShareText)) {
                        EvMileShareParseResult.Empty -> initialEvSharePct
                        is EvMileShareParseResult.Valid -> result.value
                        is EvMileShareParseResult.Invalid -> {
                            evShareError = result.message
                            valid = false
                            initialEvSharePct
                        }
                    }
                } else {
                    initialEvSharePct
                }
                if (valid && parsedMpg != null) {
                    onSaveCustom(
                        ComparisonVehicleSelection(
                            name = trimmedName,
                            mpg = parsedMpg,
                            year = parsedYear,
                            source = ComparisonVehicleSource.CUSTOM,
                            powertrain = selectedPowertrain,
                            winterLossPct = parsedWinterLoss,
                            electricMiPerKwh = parsedElectricEff,
                            evMileSharePct = parsedEvShare
                        )
                    )
                }
            },
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .expressiveBounceClick()
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(ctaText)
        }
    }
}

@Composable
private fun GarageFallbackFooterCard(
    fallbackBaselineMpg: Float,
    onUpdateFallbackBaselineMpg: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isEditingFallback by remember { mutableStateOf(false) }
    var fallbackMpgText by remember(fallbackBaselineMpg) {
        mutableStateOf(formatEditableMpg(fallbackBaselineMpg))
    }
    var fallbackMpgError by remember { mutableStateOf<String?>(null) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Garage fallback · ${formatBaselineMpgLabel(fallbackBaselineMpg)}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (isEditingFallback) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (isEditingFallback) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .expressiveBounceClick(pressedScale = 0.94f) {
                            fallbackMpgText = formatEditableMpg(fallbackBaselineMpg)
                            fallbackMpgError = null
                            isEditingFallback = !isEditingFallback
                        }
                ) {
                    Text(
                        text = if (isEditingFallback) "Close" else "Edit",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = isEditingFallback,
                enter = expandVertically(animationSpec = ExpressiveMotionTokens.SpatialSizeSpring) + fadeIn(),
                exit = shrinkVertically(animationSpec = ExpressiveMotionTokens.SnappySizeSpring) + fadeOut()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = fallbackMpgText,
                        onValueChange = {
                            fallbackMpgText = it
                            fallbackMpgError = null
                        },
                        label = { Text("Default MPG for unassigned cars") },
                        isError = fallbackMpgError != null,
                        supportingText = fallbackMpgError?.let { { Text(it) } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(16.dp),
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
                            },
                            shape = CircleShape
                        ) {
                            Text("Cancel")
                        }
                        Spacer(modifier = Modifier.width(6.dp))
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
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            modifier = Modifier.expressiveBounceClick()
                        ) {
                            Text("Save fallback")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MpgBadge(
    combinedMpg: Float,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = modifier
    ) {
        Text(
            text = formatBaselineMpgLabel(combinedMpg),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

internal fun isCatalogVehicleSelected(car: Car, vehicle: EpaCatalogVehicle): Boolean {
    val source = ComparisonVehicleSource.fromStorageValue(car.comparisonVehicleSource)
    if (source != null && source != ComparisonVehicleSource.EPA_CATALOG) return false
    val savedName = car.comparisonVehicleName?.trim() ?: return false
    val savedYear = car.comparisonVehicleYear ?: return false
    val savedMpg = car.comparisonVehicleMpg ?: return false
    return savedYear == vehicle.year &&
        savedName.equals(vehicle.displayName, ignoreCase = true) &&
        abs(savedMpg - vehicle.combinedMpg) < 0.05f
}

internal fun comparisonSourceBadgeLabel(source: ComparisonVehicleSource?): String = when (source) {
    ComparisonVehicleSource.EPA_CATALOG -> "EPA CATALOG"
    ComparisonVehicleSource.FUELECONOMY_LIVE -> "LIVE EPA"
    ComparisonVehicleSource.CUSTOM -> "CUSTOM BASELINE"
    null -> "ACTIVE BASELINE"
}

internal fun formatEpaCatalogSubtitle(
    vehicle: EpaCatalogVehicle,
    gasPriceStateCode: String?,
    winterAdjustmentEnabled: Boolean
): String = buildList {
    val trim = vehicle.trim.trim()
    if (trim.isNotEmpty()) add(trim)
    val powertrain = vehicle.inferredPowertrain
    if (powertrain == ComparisonPowertrain.HYBRID || powertrain == ComparisonPowertrain.PHEV) {
        val trimAlreadyMentionsPowertrain = trimMentionsPowertrain(trim, powertrain)
        val peakLoss = WinterMpgDegradationCalculator.resolvePeakLossPct(
            WinterDegradationConfig(
                powertrain = powertrain,
                stateCode = gasPriceStateCode
            )
        )
        val hasActiveWinterLoss = winterAdjustmentEnabled &&
            peakLoss >= WinterMpgDegradationCalculator.ACTIVE_LOSS_DISPLAY_THRESHOLD_PCT
        val peakText = "-${WinterMpgDegradationCalculator.formatEditableLossPct(peakLoss)}% winter"
        val label = powertrain.displayLabel
        when {
            trimAlreadyMentionsPowertrain && hasActiveWinterLoss -> add(peakText)
            trimAlreadyMentionsPowertrain -> Unit
            hasActiveWinterLoss -> add("$label ($peakText)")
            else -> add(label)
        }
    }
}.joinToString(" · ")

private fun trimMentionsPowertrain(trim: String, powertrain: ComparisonPowertrain): Boolean = when (powertrain) {
    ComparisonPowertrain.PHEV -> ComparisonPowertrain.matchesPhevLabel(trim)
    ComparisonPowertrain.HYBRID -> ComparisonPowertrain.matchesHybridLabel(trim)
    ComparisonPowertrain.GAS -> false
}

internal fun formatEditableMpg(mpg: Float): String = formatCompactMpgValue(mpg)

private val previewCatalogResults = listOf(
    EpaCatalogVehicle(2025, "Ford", "Escape HEV FWD", "Hybrid", 39f),
    EpaCatalogVehicle(2025, "BMW", "330i", "Sedan", 30f),
    EpaCatalogVehicle(2025, "BMW", "X3", "xDrive30i AWD", 25f),
    EpaCatalogVehicle(2025, "Chevrolet", "Equinox", "1.5L Turbo FWD", 28f)
)

@Preview(name = "Picker Sheet Content - Assigned Light", showBackground = true)
@Preview(name = "Picker Sheet Content - Assigned Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComparisonPickerAssignedPreview() {
    val car = Car(
        id = "blazer",
        make = "Chevrolet",
        model = "Blazer EV",
        year = 2024,
        isEv = true,
        comparisonVehicleName = "Ford Escape HEV FWD Hybrid",
        comparisonVehicleYear = 2025,
        comparisonVehicleMpg = 39f,
        comparisonVehicleSource = ComparisonVehicleSource.EPA_CATALOG.storageValue
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            ComparisonVehiclePickerContent(
                car = car,
                fallbackBaselineMpg = 28f,
                pickerState = ComparisonVehiclePickerUiState(searchResults = previewCatalogResults),
                callbacks = ComparisonPickerCallbacks(),
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}

@Preview(name = "Picker Sheet Content - Fallback Light", showBackground = true)
@Composable
private fun ComparisonPickerFallbackPreview() {
    val car = Car(
        id = "civic",
        make = "Honda",
        model = "Civic",
        year = 2020,
        isEv = false
    )
    CarLoggerTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            ComparisonVehiclePickerContent(
                car = car,
                fallbackBaselineMpg = 28f,
                pickerState = ComparisonVehiclePickerUiState(searchResults = previewCatalogResults),
                callbacks = ComparisonPickerCallbacks(),
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}
