package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.ObservationWindowDisplayLabel
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.theme.ExpressiveMotionTokens

@Immutable
data class InsightsObservationWindowStripState(
    val granularity: InsightsTimeGranularity,
    val observationWindowLabel: String,
    val displayLabel: ObservationWindowDisplayLabel = ObservationWindowDisplayLabel(
        primaryRange = observationWindowLabel
    ),
    val canGoPrevious: Boolean,
    val canGoNext: Boolean,
    val showResetAffordance: Boolean
)

@Immutable
data class InsightsScopeStripCallbacks(
    val onSelectVehicle: (String?) -> Unit = {},
    val onSelectGranularity: (InsightsTimeGranularity) -> Unit = {},
    val onPreviousPeriod: () -> Unit = {},
    val onNextPeriod: () -> Unit = {},
    val onResetPeriod: () -> Unit = {}
)

@Immutable
private data class VehicleScopeOption(
    val label: String,
    val carId: String?
)

@Composable
fun InsightsOuterShellScopeStrip(
    headerState: InsightsScopeHeaderState,
    activeCars: List<Car>,
    selectedCarId: String?,
    observationWindowState: InsightsObservationWindowStripState,
    callbacks: InsightsScopeStripCallbacks,
    modifier: Modifier = Modifier
) {
    if (!headerState.showOuterStrip) return

    val vehicleOptions = remember(activeCars) {
        listOf(VehicleScopeOption(label = "All", carId = null)) +
            activeCars.map { car ->
                VehicleScopeOption(
                    label = car.model.ifBlank { car.displayName },
                    carId = car.id
                )
            }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (headerState.vehicleFilterMode) {
            InsightsVehicleFilterMode.HIDDEN -> Unit
            InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP -> {
                VehicleScopeConnectedButtonGroup(
                    options = vehicleOptions,
                    selectedCarId = selectedCarId,
                    isScrollable = false,
                    onSelectVehicle = callbacks.onSelectVehicle
                )
            }
            InsightsVehicleFilterMode.SCROLLABLE_CONNECTED_BUTTON_GROUP -> {
                VehicleScopeConnectedButtonGroup(
                    options = vehicleOptions,
                    selectedCarId = selectedCarId,
                    isScrollable = true,
                    onSelectVehicle = callbacks.onSelectVehicle
                )
            }
        }

        if (headerState.showObservationWindowRow) {
            ObservationWindowConnectedRow(
                state = observationWindowState,
                callbacks = callbacks,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VehicleScopeConnectedButtonGroup(
    options: List<VehicleScopeOption>,
    selectedCarId: String?,
    isScrollable: Boolean,
    onSelectVehicle: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val rowModifier = if (isScrollable) {
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    }

    // Disable Material's implicit 48.dp interactive expansion so fixed 40.dp connected segments do not
    // get clamped off-center relative to ButtonGroupDefaults.ConnectedSpaceBetween on odd-px densities.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = selectedCarId == option.carId
                val itemModifier = if (isScrollable) {
                    Modifier.widthIn(min = 56.dp)
                } else {
                    val segmentWeight = if (options.size == 4 && option.carId == null) 0.68f else 1f
                    Modifier.weight(segmentWeight)
                }

                ExpressiveConnectedSegmentPill(
                    text = option.label,
                    selected = isSelected,
                    isFirst = index == 0,
                    isLast = index == options.lastIndex,
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    animationKey = "scope_veh_$index",
                    onClick = { onSelectVehicle(option.carId) },
                    modifier = itemModifier,
                    outerCornerRadius = 20.dp,
                    innerCornerRadius = 8.dp,
                    contentPadding = PaddingValues(horizontal = if (isScrollable) 14.dp else 8.dp),
                    showSelectedCheck = !isScrollable && options.size <= 3
                )
            }
        }
    }
}

@Composable
private fun ObservationWindowConnectedRow(
    state: InsightsObservationWindowStripState,
    callbacks: InsightsScopeStripCallbacks,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ObservationWindowGranularityTrigger(
            granularity = state.granularity,
            onSelectGranularity = callbacks.onSelectGranularity
        )

        ObservationWindowConnectedStepper(
            state = state,
            callbacks = callbacks,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ObservationWindowGranularityTrigger(
    granularity: InsightsTimeGranularity,
    onSelectGranularity: (InsightsTimeGranularity) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = ExpressiveMotionTokens.SnappySpring,
        label = "gran_trigger_scale"
    )
    val bg by animateColorAsState(
        targetValue = if (menuExpanded) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "gran_trigger_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (menuExpanded) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "gran_trigger_fg"
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = ExpressiveMotionTokens.SnappySpring,
        label = "gran_trigger_chevron"
    )

    Box(modifier = modifier) {
        // Keep trigger Surface at its exact 44.dp height while preserving standard 48.dp menu items below.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Surface(
                onClick = { menuExpanded = !menuExpanded },
                interactionSource = interactionSource,
                shape = CircleShape,
                color = bg,
                contentColor = fg,
                modifier = Modifier
                    .scale(scale)
                    .widthIn(min = 84.dp)
                    .height(44.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Observation window: ${granularity.label}"
                    }
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = granularity.triggerLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = RoundedCornerShape(18.dp)
        ) {
            InsightsTimeGranularity.entries.forEach { gran ->
                val isSelected = gran == granularity
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = gran.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                            Text(
                                text = gran.menuSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        menuExpanded = false
                        onSelectGranularity(gran)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ObservationWindowConnectedStepper(
    state: InsightsObservationWindowStripState,
    callbacks: InsightsScopeStripCallbacks,
    modifier: Modifier = Modifier
) {
    // Disable Material's implicit 48.dp minimum interactive expansion so fixed 40.dp/44.dp stepper
    // segments are not shifted off-center when clamped back to their declared dimensions.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepperArrowButton(
                isPrevious = true,
                enabled = state.canGoPrevious,
                onClick = callbacks.onPreviousPeriod
            )

            ObservationWindowDatePill(
                observationWindowLabel = state.observationWindowLabel,
                displayLabel = state.displayLabel,
                showResetAffordance = state.showResetAffordance,
                onResetPeriod = callbacks.onResetPeriod,
                modifier = Modifier.weight(1f)
            )

            StepperArrowButton(
                isPrevious = false,
                enabled = state.canGoNext,
                onClick = callbacks.onNextPeriod
            )
        }
    }
}

@Composable
private fun StepperArrowButton(
    isPrevious: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = if (isPrevious) {
        RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 8.dp, bottomEnd = 8.dp)
    } else {
        RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 22.dp, bottomEnd = 22.dp)
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.94f else 1f,
        animationSpec = ExpressiveMotionTokens.SnappySpring,
        label = if (isPrevious) "prev_arrow_scale" else "next_arrow_scale"
    )

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f)
        },
        modifier = modifier
            .scale(scale)
            .width(40.dp)
            .height(44.dp)
            .semantics {
                contentDescription = if (isPrevious) {
                    "Previous observation window"
                } else {
                    "Next observation window"
                }
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isPrevious) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ObservationWindowDatePill(
    observationWindowLabel: String,
    displayLabel: ObservationWindowDisplayLabel,
    showResetAffordance: Boolean,
    onResetPeriod: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cornerRadius by animateDpAsState(
        targetValue = if (showResetAffordance) 22.dp else 8.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "obs_window_pill_radius"
    )
    val pillBg by animateColorAsState(
        targetValue = if (showResetAffordance) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "obs_window_pill_bg"
    )
    val pillFg by animateColorAsState(
        targetValue = if (showResetAffordance) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "obs_window_pill_fg"
    )

    val pillShape = RoundedCornerShape(cornerRadius)

    if (showResetAffordance) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (isPressed) 0.96f else 1f,
            animationSpec = ExpressiveMotionTokens.SnappySpring,
            label = "obs_window_pill_scale"
        )
        Surface(
            onClick = onResetPeriod,
            interactionSource = interactionSource,
            shape = pillShape,
            color = pillBg,
            contentColor = pillFg,
            modifier = modifier
                .scale(scale)
                .height(44.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$observationWindowLabel. Reset to current observation window"
                }
        ) {
            DatePillContent(
                displayLabel = displayLabel,
                showResetAffordance = true,
                contentColor = pillFg
            )
        }
    } else {
        Surface(
            shape = pillShape,
            color = pillBg,
            contentColor = pillFg,
            modifier = modifier
                .height(44.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = observationWindowLabel
                }
        ) {
            DatePillContent(
                displayLabel = displayLabel,
                showResetAffordance = false,
                contentColor = pillFg
            )
        }
    }
}

@Composable
private fun DatePillContent(
    displayLabel: ObservationWindowDisplayLabel,
    showResetAffordance: Boolean,
    contentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (showResetAffordance) {
            Icon(
                imageVector = Icons.Filled.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = contentColor
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            val hasYearSublabel = displayLabel.yearSublabel != null
            Text(
                text = displayLabel.primaryRange,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (hasYearSublabel) 12.5.sp else 13.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            displayLabel.yearSublabel?.let { yearText ->
                Text(
                    text = yearText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = contentColor.copy(alpha = 0.82f),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun ExpressiveConnectedSegmentPill(
    text: String,
    selected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    selectedContainerColor: Color,
    selectedContentColor: Color,
    animationKey: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outerCornerRadius: Dp = 20.dp,
    innerCornerRadius: Dp = 8.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp),
    showSelectedCheck: Boolean = false
) {
    val startTarget = if (isFirst || selected) outerCornerRadius else innerCornerRadius
    val endTarget = if (isLast || selected) outerCornerRadius else innerCornerRadius

    val startRadius by animateDpAsState(
        targetValue = startTarget,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "${animationKey}_start"
    )
    val endRadius by animateDpAsState(
        targetValue = endTarget,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "${animationKey}_end"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) {
            selectedContainerColor
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "${animationKey}_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            selectedContentColor
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "${animationKey}_fg"
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = ExpressiveMotionTokens.SnappySpring,
        label = "${animationKey}_scale"
    )

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(
            topStart = startRadius,
            bottomStart = startRadius,
            topEnd = endRadius,
            bottomEnd = endRadius
        ),
        color = bg,
        contentColor = fg,
        modifier = modifier
            .scale(scale)
            .height(40.dp)
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = selected
            }
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (showSelectedCheck && selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
