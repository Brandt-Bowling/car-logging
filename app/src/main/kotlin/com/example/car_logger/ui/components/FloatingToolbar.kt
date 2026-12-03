package com.example.car_logger.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.FabSquircleShape
import com.example.car_logger.ui.theme.FloatingToolbarShape
import com.example.car_logger.ui.theme.expressiveBounceClick
import kotlin.math.abs
import kotlin.math.roundToInt

enum class VehicleSubView(
    val title: String,
    val icon: ImageVector
) {
    VEHICLE("Vehicle", Icons.Filled.DirectionsCar),
    GLOVEBOX("Glovebox", Icons.Filled.Folder)
}

internal data class FloatingToolbarFabMorph(
    val activeSubView: VehicleSubView,
    val scale: Float,
    val alpha: Float,
    val rotationDegrees: Float
)

internal object FloatingToolbarTransitionMath {
    fun itemActiveWeight(selectionFraction: Float, itemIndex: Int): Float =
        (1f - abs(selectionFraction - itemIndex)).coerceIn(0f, 1f)

    fun labelAlpha(activeWeight: Float): Float =
        ((activeWeight - 0.2f) / 0.8f).coerceIn(0f, 1f)

    fun fabMorph(selectionFraction: Float): FloatingToolbarFabMorph {
        val clamped = selectionFraction.coerceIn(0f, 1f)
        return if (clamped < 0.5f) {
            val t = (clamped / 0.5f).coerceIn(0f, 1f)
            FloatingToolbarFabMorph(
                activeSubView = VehicleSubView.VEHICLE,
                scale = lerp(1f, 0.45f, t),
                alpha = (1f - t).coerceIn(0f, 1f),
                rotationDegrees = lerp(0f, 45f, t)
            )
        } else {
            val t = ((clamped - 0.5f) / 0.5f).coerceIn(0f, 1f)
            FloatingToolbarFabMorph(
                activeSubView = VehicleSubView.GLOVEBOX,
                scale = lerp(0.45f, 1f, t),
                alpha = t,
                rotationDegrees = lerp(-30f, 0f, t)
            )
        }
    }
}

/**
 * Material 3 Expressive Floating Toolbar with attached FAB.
 * Replaces the bottom navigation bar on VehicleDetailsScreen with an elevated,
 * pill-shaped floating container (64dp container height) holding the subview destinations
 * and an attached 56dp squircle FAB, adhering to Google Material 3 design specifications.
 * Supports a collapsible state (expanded = false) that collapses the toolbar destinations
 * into the FAB when scrolling, and continuous swipe-progress interpolation via [selectionFraction].
 */
@Composable
fun VehicleFloatingToolbar(
    currentSubView: VehicleSubView,
    onSubViewSelected: (VehicleSubView) -> Unit,
    onFabClick: () -> Unit,
    modifier: Modifier = Modifier,
    fabIconForSubView: (VehicleSubView) -> ImageVector = { subView ->
        when (subView) {
            VehicleSubView.VEHICLE -> Icons.Filled.Add
            VehicleSubView.GLOVEBOX -> Icons.Filled.UploadFile
        }
    },
    fabContentDescriptionForSubView: (VehicleSubView) -> String = { subView ->
        when (subView) {
            VehicleSubView.VEHICLE -> "Add record"
            VehicleSubView.GLOVEBOX -> "Upload document"
        }
    },
    selectionFraction: (() -> Float)? = null,
    expanded: Boolean = true
) {
    val fallbackFraction by animateFloatAsState(
        targetValue = currentSubView.ordinal.toFloat(),
        animationSpec = ExpressiveMotionTokens.SpatialSpring,
        label = "toolbar_selection_fraction"
    )
    val maxIndex = (VehicleSubView.entries.size - 1).toFloat().coerceAtLeast(0f)
    val readFraction: () -> Float = {
        (selectionFraction?.invoke() ?: fallbackFraction).coerceIn(0f, maxIndex)
    }

    Row(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        // Collapsible floating pill toolbar for sub views (64dp height per M3 specs)
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(animationSpec = ExpressiveMotionTokens.SnappySpring) + expandHorizontally(
                animationSpec = ExpressiveMotionTokens.SpatialSizeSpring,
                expandFrom = Alignment.End
            ),
            exit = fadeOut(animationSpec = ExpressiveMotionTokens.SnappySpring) + shrinkHorizontally(
                animationSpec = ExpressiveMotionTokens.SpatialSizeSpring,
                shrinkTowards = Alignment.End
            )
        ) {
            Box(
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp, start = 4.dp, end = 12.dp)
            ) {
                Surface(
                    modifier = Modifier.height(64.dp),
                    shape = FloatingToolbarShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                    shadowElevation = 3.dp
                ) {
                    val density = LocalDensity.current
                    val horizontalPadPx = with(density) { 8.dp.roundToPx() }
                    val spacingPx = with(density) { 4.dp.roundToPx() }
                    val itemHeightPx = with(density) { 48.dp.roundToPx() }

                    Layout(
                        modifier = Modifier.fillMaxHeight(),
                        contents = listOf(
                            {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer)
                                )
                            },
                            {
                                val fraction = readFraction()
                                VehicleSubView.entries.forEachIndexed { index, subView ->
                                    val weight = FloatingToolbarTransitionMath.itemActiveWeight(fraction, index)
                                    val contentColor = lerp(
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                        MaterialTheme.colorScheme.onSecondaryContainer,
                                        weight
                                    )
                                    val iconScale = lerp(0.95f, 1.05f, weight)
                                    val labelAlpha = FloatingToolbarTransitionMath.labelAlpha(weight)

                                    Row(
                                        modifier = Modifier
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                            .expressiveBounceClick(pressedScale = 0.96f) {
                                                onSubViewSelected(subView)
                                            }
                                            .padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = subView.icon,
                                            contentDescription = subView.title,
                                            tint = contentColor,
                                            modifier = Modifier
                                                .size(24.dp)
                                                .graphicsLayer {
                                                    scaleX = iconScale
                                                    scaleY = iconScale
                                                }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clipToBounds()
                                                .layout { measurable, constraints ->
                                                    val placeable = measurable.measure(constraints)
                                                    val liveWeight = FloatingToolbarTransitionMath.itemActiveWeight(
                                                        readFraction(),
                                                        index
                                                    )
                                                    val revealedWidth = (placeable.width * liveWeight).roundToInt()
                                                    layout(revealedWidth, placeable.height) {
                                                        placeable.placeRelative(0, 0)
                                                    }
                                                }
                                                .graphicsLayer {
                                                    alpha = labelAlpha
                                                }
                                        ) {
                                            Row {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = subView.title,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = contentColor,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    ) { (indicatorMeasurables, itemMeasurables), constraints ->
                        val itemConstraints = Constraints(
                            minWidth = 0,
                            maxWidth = constraints.maxWidth,
                            minHeight = itemHeightPx,
                            maxHeight = itemHeightPx
                        )
                        val itemPlaceables = itemMeasurables.map { it.measure(itemConstraints) }
                        val xPositions = IntArray(itemPlaceables.size)
                        var cursorX = horizontalPadPx
                        itemPlaceables.forEachIndexed { idx, placeable ->
                            xPositions[idx] = cursorX
                            cursorX += placeable.width
                            if (idx < itemPlaceables.lastIndex) {
                                cursorX += spacingPx
                            }
                        }
                        val totalWidth = (cursorX + horizontalPadPx).coerceIn(constraints.minWidth, constraints.maxWidth)
                        val totalHeight = constraints.maxHeight.coerceAtLeast(itemHeightPx)

                        val liveFraction = readFraction()
                        val lowIdx = liveFraction.toInt().coerceIn(0, (itemPlaceables.size - 1).coerceAtLeast(0))
                        val highIdx = (lowIdx + 1).coerceIn(0, (itemPlaceables.size - 1).coerceAtLeast(0))
                        val localT = (liveFraction - lowIdx).coerceIn(0f, 1f)

                        val indicatorX = if (itemPlaceables.isNotEmpty()) {
                            lerp(xPositions[lowIdx].toFloat(), xPositions[highIdx].toFloat(), localT).roundToInt()
                        } else {
                            0
                        }
                        val indicatorW = if (itemPlaceables.isNotEmpty()) {
                            lerp(itemPlaceables[lowIdx].width.toFloat(), itemPlaceables[highIdx].width.toFloat(), localT).roundToInt()
                        } else {
                            0
                        }

                        val indicatorPlaceables = indicatorMeasurables.map {
                            it.measure(Constraints.fixed(indicatorW.coerceAtLeast(1), itemHeightPx))
                        }

                        layout(totalWidth, totalHeight) {
                            val itemTop = (totalHeight - itemHeightPx) / 2
                            indicatorPlaceables.forEach { it.placeRelative(indicatorX, itemTop) }
                            itemPlaceables.forEachIndexed { idx, placeable ->
                                placeable.placeRelative(xPositions[idx], itemTop)
                            }
                        }
                    }
                }
            }
        }

        // Attached/Docked Floating Action Button (56dp squircle per M3 FAB specs)
        FloatingActionButton(
            onClick = onFabClick,
            shape = FabSquircleShape,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 3.dp,
                pressedElevation = 6.dp
            ),
            modifier = Modifier
                .size(56.dp)
                .expressiveBounceClick(pressedScale = 0.92f)
        ) {
            val morph = FloatingToolbarTransitionMath.fabMorph(readFraction())
            Icon(
                imageVector = fabIconForSubView(morph.activeSubView),
                contentDescription = fabContentDescriptionForSubView(morph.activeSubView),
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = morph.scale
                        scaleY = morph.scale
                        alpha = morph.alpha
                        rotationZ = morph.rotationDegrees
                    }
            )
        }
    }
}
