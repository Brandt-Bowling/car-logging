package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
import com.example.car_logger.data.insights.ComparisonBenchmarkEvaluation
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.FleetShareSegment
import com.example.car_logger.data.insights.GasComparisonData
import com.example.car_logger.data.insights.GasComparisonHeroAnchor
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.ui.components.LabelWithInfoTooltip
import com.example.car_logger.ui.theme.AmberUrgent
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.text.NumberFormat
import java.util.Locale

private val HERO_CORNER_RADIUS = 24.dp
private val TOGGLE_OUTER_RADIUS = 20.dp
private val TOGGLE_INNER_RADIUS = 6.dp
private val SOFT_BURST_SIZE = 74.dp

@Immutable
data class GasComparisonCardCallbacks(
    val onOpenEditSheet: () -> Unit = {},
    val onOpenComparisonVehiclePicker: (carId: String) -> Unit = {},
    val onToggleWinterMpgAdjustment: (Boolean) -> Unit = {}
)

@Composable
fun GasComparisonCard(
    gasComparison: GasComparisonData,
    gasPrice: Float,
    selectedCarId: String?,
    callbacks: GasComparisonCardCallbacks,
    modifier: Modifier = Modifier,
    car1Id: String? = null,
    gasPriceSubtitle: String? = null,
    gasPriceStateCode: String? = null
) {
    val numberFormat = remember { NumberFormat.getNumberInstance(Locale.US) }
    var displayMode by remember { mutableStateOf(GasComparisonDisplayMode.TOTAL_COST) }

    val heroAnchor = gasComparison.heroAnchor
    val evaluations = gasComparison.benchmarkEvaluations
    val anchorCarId = selectedCarId ?: car1Id ?: evaluations.firstOrNull()?.benchmark?.carId
    val gasChipAccessibilityLabel = remember(gasPrice, gasPriceSubtitle) {
        val subtitle = GasComparisonDisplayFormatter.formatGasPriceSubtitle(gasPrice, gasPriceSubtitle)
        "Local gas price ${GasComparisonDisplayFormatter.formatGasPriceChipValue(gasPrice)}, $subtitle"
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GasComparisonHeaderRow(
                gasPrice = gasPrice,
                gasChipAccessibilityLabel = gasChipAccessibilityLabel,
                winterEnabled = gasComparison.winterAdjustmentEnabled,
                gasPriceStateCode = gasPriceStateCode,
                onGasPriceClick = callbacks.onOpenEditSheet,
                onToggleWinter = {
                    callbacks.onToggleWinterMpgAdjustment(!gasComparison.winterAdjustmentEnabled)
                }
            )

            if (heroAnchor != null) {
                EvHeroAnchorPill(
                    anchor = heroAnchor,
                    displayMode = displayMode,
                    numberFormat = numberFormat
                )

                DisplayModeConnectedToggle(
                    selectedMode = displayMode,
                    onSelectMode = { displayMode = it }
                )

                if (evaluations.isNotEmpty()) {
                    BenchmarkLeaderboard(
                        evaluations = evaluations,
                        anchor = heroAnchor,
                        displayMode = displayMode,
                        onRowClick = {
                            anchorCarId?.let(callbacks.onOpenComparisonVehiclePicker)
                        }
                    )
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Text(
                        text = "Log odometer readings to compare against gas and hybrid vehicles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GasComparisonHeaderRow(
    gasPrice: Float,
    gasChipAccessibilityLabel: String,
    winterEnabled: Boolean,
    gasPriceStateCode: String?,
    onGasPriceClick: () -> Unit,
    onToggleWinter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val winterBg by animateColorAsState(
        targetValue = if (winterEnabled) {
            ExpressiveThemeTokens.winterContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "gas_winter_chip_bg"
    )
    val winterFg by animateColorAsState(
        targetValue = if (winterEnabled) {
            ExpressiveThemeTokens.winterText
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "gas_winter_chip_fg"
    )
    val winterIconTint by animateColorAsState(
        targetValue = if (winterEnabled) {
            ExpressiveThemeTokens.winterAccent
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        },
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "gas_winter_chip_icon"
    )
    val winterLabel = GasComparisonDisplayFormatter.formatWinterChipLabel(gasPriceStateCode)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LabelWithInfoTooltip(
            label = "Gas comparison",
            tooltipDescription = "Compares your EV or EV fleet against multiple gas and hybrid vehicles using daily matched local gas prices, seasonal winter efficiency loss, and your logged charging spend.",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(end = 6.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(CircleShape)
                    .semantics(mergeDescendants = true) {
                        contentDescription = gasChipAccessibilityLabel
                        role = Role.Button
                    }
                    .expressiveBounceClick(pressedScale = 0.95f, onClick = onGasPriceClick)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalGasStation,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = AmberUrgent
                    )
                    Text(
                        text = GasComparisonDisplayFormatter.formatCompactGasPriceChip(gasPrice),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = winterBg,
                contentColor = winterFg,
                modifier = Modifier
                    .clip(CircleShape)
                    .semantics(mergeDescendants = true) {
                        contentDescription = if (winterEnabled) {
                            "Winter MPG adjustment enabled for $winterLabel"
                        } else {
                            "Winter MPG adjustment disabled for $winterLabel"
                        }
                        role = Role.Switch
                        selected = winterEnabled
                    }
                    .expressiveBounceClick(pressedScale = 0.95f, onClick = onToggleWinter)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AcUnit,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = winterIconTint
                    )
                    Text(
                        text = winterLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EvHeroAnchorPill(
    anchor: GasComparisonHeroAnchor,
    displayMode: GasComparisonDisplayMode,
    numberFormat: NumberFormat,
    modifier: Modifier = Modifier
) {
    val primarySpend = when {
        !anchor.hasChargingData -> "—"
        displayMode == GasComparisonDisplayMode.TOTAL_COST ->
            anchor.chargingCost?.let(GasComparisonDisplayFormatter::formatCurrency) ?: "—"
        else -> GasComparisonDisplayFormatter.formatCentsPerMile(anchor.costPerMileDollars)
    }

    val secondarySpecLine = remember(anchor, displayMode) {
        if (!anchor.hasChargingData) {
            "No charging logged"
        } else {
            val leadMetric = if (displayMode == GasComparisonDisplayMode.TOTAL_COST) {
                GasComparisonDisplayFormatter.formatCentsPerMile(anchor.costPerMileDollars)
            } else {
                anchor.chargingCost?.let(GasComparisonDisplayFormatter::formatCurrency) ?: "—"
            }
            val kwhPart = "${String.format(Locale.US, "%.1f", anchor.chargingKwh)} kWh"
            val effPart = anchor.milesPerKwh?.let {
                "${String.format(Locale.US, "%.1f", it)} mi/kWh"
            }
            listOfNotNull(leadMetric, kwhPart, effPart).joinToString(" · ")
        }
    }

    val (burstValue, burstSubtitle) = GasComparisonDisplayFormatter.formatSoftBurstSavings(
        anchor.maxNetFuelSavings
    )
    val burstBg = when {
        anchor.maxNetFuelSavings == null -> MaterialTheme.colorScheme.surfaceContainerHighest
        anchor.maxNetFuelSavings >= 0.0 -> ExpressiveThemeTokens.savingsContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val burstFg = when {
        anchor.maxNetFuelSavings == null -> MaterialTheme.colorScheme.onSurfaceVariant
        anchor.maxNetFuelSavings >= 0.0 -> ExpressiveThemeTokens.savingsText
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HERO_CORNER_RADIUS),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${anchor.title} · ${numberFormat.format(anchor.miles)} mi",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = primarySpend,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum",
                        letterSpacing = (-0.5).sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = secondarySpecLine,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (anchor.isFleetScope && anchor.fleetSegments.size >= 2) {
                    FleetSplitBar(
                        segments = anchor.fleetSegments,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(SOFT_BURST_SIZE)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(burstBg)
                    .semantics(mergeDescendants = true) {
                        contentDescription = when {
                            anchor.maxNetFuelSavings == null -> "No charging spend logged for savings"
                            anchor.maxNetFuelSavings >= 0.0 -> "Maximum net fuel savings $burstValue"
                            else -> "Over gas cost by $burstValue"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = burstValue,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum",
                            fontSize = 13.sp
                        ),
                        color = burstFg,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = burstSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 9.sp,
                            lineHeight = 10.sp
                        ),
                        color = burstFg.copy(alpha = 0.85f),
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun FleetSplitBar(
    segments: List<FleetShareSegment>,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(CircleShape),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        segments.forEach { segment ->
            val weight = segment.shareFraction.coerceAtLeast(0.04f)
            val color = when (segment.accentSlot) {
                0 -> MaterialTheme.colorScheme.primary
                1 -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.secondary
            }
            Box(
                modifier = Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun DisplayModeConnectedToggle(
    selectedMode: GasComparisonDisplayMode,
    onSelectMode: (GasComparisonDisplayMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes(
        shape = RoundedCornerShape(
            topStart = TOGGLE_OUTER_RADIUS,
            bottomStart = TOGGLE_OUTER_RADIUS,
            topEnd = TOGGLE_INNER_RADIUS,
            bottomEnd = TOGGLE_INNER_RADIUS
        ),
        pressedShape = RoundedCornerShape(14.dp),
        checkedShape = RoundedCornerShape(TOGGLE_OUTER_RADIUS)
    )
    val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes(
        shape = RoundedCornerShape(
            topStart = TOGGLE_INNER_RADIUS,
            bottomStart = TOGGLE_INNER_RADIUS,
            topEnd = TOGGLE_OUTER_RADIUS,
            bottomEnd = TOGGLE_OUTER_RADIUS
        ),
        pressedShape = RoundedCornerShape(14.dp),
        checkedShape = RoundedCornerShape(TOGGLE_OUTER_RADIUS)
    )
    val colors = ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            ToggleButton(
                checked = selectedMode == GasComparisonDisplayMode.TOTAL_COST,
                onCheckedChange = { onSelectMode(GasComparisonDisplayMode.TOTAL_COST) },
                modifier = Modifier.weight(1f),
                buttonSize = ToggleButtonSize.ExtraSmall,
                icon = null,
                shapes = leadingShapes,
                colors = colors,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Total $",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selectedMode == GasComparisonDisplayMode.TOTAL_COST) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Medium
                        }
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }

            ToggleButton(
                checked = selectedMode == GasComparisonDisplayMode.COST_PER_MILE,
                onCheckedChange = { onSelectMode(GasComparisonDisplayMode.COST_PER_MILE) },
                modifier = Modifier.weight(1f),
                buttonSize = ToggleButtonSize.ExtraSmall,
                icon = null,
                shapes = trailingShapes,
                colors = colors,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "¢ / mile",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selectedMode == GasComparisonDisplayMode.COST_PER_MILE) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Medium
                        }
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun BenchmarkLeaderboard(
    evaluations: List<ComparisonBenchmarkEvaluation>,
    anchor: GasComparisonHeroAnchor,
    displayMode: GasComparisonDisplayMode,
    onRowClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val evTrackCost = if (displayMode == GasComparisonDisplayMode.TOTAL_COST) {
        anchor.chargingCost
    } else {
        anchor.costPerMileDollars
    }
    val opponentTrackCosts = remember(evaluations, displayMode) {
        evaluations.map { eval ->
            if (displayMode == GasComparisonDisplayMode.TOTAL_COST) {
                eval.gasEquivalentCost
            } else {
                eval.costPerMileDollars ?: 0.0
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        evaluations.forEachIndexed { index, eval ->
            val opponentCost = opponentTrackCosts[index]
            val (evMarkerFraction, opponentFraction) = GasComparisonDisplayFormatter.computeProportionalTrackFractions(
                evCost = evTrackCost,
                opponentCosts = opponentTrackCosts,
                opponentCost = opponentCost
            )
            BenchmarkOpponentRow(
                evaluation = eval,
                index = index,
                totalCount = evaluations.size,
                displayMode = displayMode,
                opponentBarFraction = opponentFraction,
                evMarkerFraction = evMarkerFraction,
                onClick = onRowClick
            )
        }
    }
}

@Composable
private fun BenchmarkOpponentRow(
    evaluation: ComparisonBenchmarkEvaluation,
    index: Int,
    totalCount: Int,
    displayMode: GasComparisonDisplayMode,
    opponentBarFraction: Float,
    evMarkerFraction: Float?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember(evaluation.benchmark.id) { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val (topTarget, bottomTarget) = GasComparisonDisplayFormatter.segmentedCornerRadiiDp(
        index = index,
        totalCount = totalCount,
        isPressed = isPressed
    )
    val morphSpec = remember {
        spring<Dp>(
            dampingRatio = ExpressiveMotionTokens.SnappySpring.dampingRatio,
            stiffness = ExpressiveMotionTokens.SnappySpring.stiffness
        )
    }
    val topCorner by animateDpAsState(
        targetValue = topTarget.dp,
        animationSpec = morphSpec,
        label = "bench_top_${evaluation.benchmark.id}"
    )
    val bottomCorner by animateDpAsState(
        targetValue = bottomTarget.dp,
        animationSpec = morphSpec,
        label = "bench_bottom_${evaluation.benchmark.id}"
    )
    val shape = RoundedCornerShape(
        topStart = topCorner,
        topEnd = topCorner,
        bottomStart = bottomCorner,
        bottomEnd = bottomCorner
    )
    val pressedShape = RoundedCornerShape(18.dp)
    val shapes = ListItemDefaults.shapes(
        shape = shape,
        selectedShape = pressedShape,
        pressedShape = pressedShape,
        focusedShape = shape,
        hoveredShape = shape,
        draggedShape = pressedShape
    )
    val colors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    )

    val powertrain = evaluation.benchmark.powertrain
    val badgeBg = if (powertrain == ComparisonPowertrain.HYBRID) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeFg = if (powertrain == ComparisonPowertrain.HYBRID) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val barColor = if (powertrain == ComparisonPowertrain.HYBRID) {
        MaterialTheme.colorScheme.tertiary
    } else {
        AmberUrgent
    }

    val primaryMetric = if (displayMode == GasComparisonDisplayMode.TOTAL_COST) {
        GasComparisonDisplayFormatter.formatCurrency(evaluation.gasEquivalentCost)
    } else {
        GasComparisonDisplayFormatter.formatCentsPerMile(evaluation.costPerMileDollars)
    }
    val secondaryMetric = if (displayMode == GasComparisonDisplayMode.TOTAL_COST) {
        GasComparisonDisplayFormatter.formatCentsPerMile(evaluation.costPerMileDollars)
    } else {
        GasComparisonDisplayFormatter.formatCurrency(evaluation.gasEquivalentCost)
    }
    val mpgSubtitle = buildString {
        append(formatBaselineMpgLabel(evaluation.effectiveMpg))
        if (evaluation.isWinterAdjusted) {
            append(" (-")
            append(GasComparisonDisplayFormatter.formatWinterLossPercent(evaluation.winterMpgLossPct))
            append(')')
        }
    }

    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        modifier = modifier.fillMaxWidth(),
        colors = colors,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        interactionSource = interactionSource
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeBg)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = GasComparisonDisplayFormatter.formatPowertrainBadge(powertrain),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    letterSpacing = 0.4.sp
                                ),
                                color = badgeFg,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = GasComparisonDisplayFormatter.formatShortBenchmarkName(evaluation.displayLabel),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (evaluation.isWinterAdjusted) {
                            Icon(
                                imageVector = Icons.Rounded.AcUnit,
                                contentDescription = "Winter adjusted",
                                modifier = Modifier.size(11.dp),
                                tint = ExpressiveThemeTokens.winterAccent
                            )
                        }
                        Text(
                            text = mpgSubtitle,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = primaryMetric,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = secondaryMetric,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            ProportionalCostTrack(
                opponentFraction = opponentBarFraction,
                evMarkerFraction = evMarkerFraction,
                barColor = barColor
            )
        }
    }
}

@Composable
private fun ProportionalCostTrack(
    opponentFraction: Float,
    evMarkerFraction: Float?,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val trackBgColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val markerColor = MaterialTheme.colorScheme.primary

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
    ) {
        val trackHeight = 6.dp.toPx()
        val trackTop = (size.height - trackHeight) / 2f
        val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

        drawRoundRect(
            color = trackBgColor,
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackHeight),
            cornerRadius = radius
        )

        if (opponentFraction > 0f) {
            val fillWidth = (size.width * opponentFraction).coerceAtLeast(trackHeight)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(0f, trackTop),
                size = Size(fillWidth.coerceAtMost(size.width), trackHeight),
                cornerRadius = radius
            )
        }

        if (evMarkerFraction != null) {
            val markerX = (size.width * evMarkerFraction).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
            drawLine(
                color = markerColor,
                start = Offset(markerX, 0f),
                end = Offset(markerX, size.height),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f)
            )
        }
    }
}
