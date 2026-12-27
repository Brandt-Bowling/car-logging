package com.example.car_logger.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.car_logger.ui.theme.ExpressiveMotionTokens

private val VEHICLE_PILL_OUTER_RADIUS = 20.dp
private val VEHICLE_PILL_INNER_RADIUS = 8.dp

enum class VehicleScopeFilterMode {
    HIDDEN,
    CONNECTED_BUTTON_GROUP,
    SCROLLABLE_CONNECTED_BUTTON_GROUP
}

@Immutable
internal data class VehicleScopeOption(
    val label: String,
    val carId: String?
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VehicleScopeConnectedButtonGroup(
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

                VehicleScopeSegmentPill(
                    text = option.label,
                    selected = isSelected,
                    isFirst = index == 0,
                    isLast = index == options.lastIndex,
                    animationKey = "scope_veh_$index",
                    horizontalPadding = if (isScrollable) 14.dp else 8.dp,
                    onClick = { onSelectVehicle(option.carId) },
                    modifier = itemModifier
                )
            }
        }
    }
}

@Composable
private fun VehicleScopeSegmentPill(
    text: String,
    selected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    animationKey: String,
    horizontalPadding: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val startTarget = if (isFirst || selected) VEHICLE_PILL_OUTER_RADIUS else VEHICLE_PILL_INNER_RADIUS
    val endTarget = if (isLast || selected) VEHICLE_PILL_OUTER_RADIUS else VEHICLE_PILL_INNER_RADIUS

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
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "${animationKey}_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "${animationKey}_fg"
    )
    val pressedScale = rememberPressedScale(pressedScale = 0.96f, label = "${animationKey}_scale")

    Surface(
        onClick = onClick,
        interactionSource = pressedScale.interactionSource,
        shape = RoundedCornerShape(
            topStart = startRadius,
            bottomStart = startRadius,
            topEnd = endRadius,
            bottomEnd = endRadius
        ),
        color = bg,
        contentColor = fg,
        modifier = modifier
            .scale(pressedScale.scale)
            .height(40.dp)
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = selected
            }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            contentAlignment = Alignment.Center
        ) {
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

internal data class PressedScaleState(
    val interactionSource: MutableInteractionSource,
    val scale: Float
)

@Composable
internal fun rememberPressedScale(
    pressedScale: Float,
    label: String,
    enabled: Boolean = true
): PressedScaleState {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = ExpressiveMotionTokens.SnappySpring,
        label = label
    )
    return PressedScaleState(interactionSource = interactionSource, scale = scale)
}
