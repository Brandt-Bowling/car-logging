package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import com.example.car_logger.data.insights.MultiBenchmarkComparisonCalculator
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.services.ComparisonPresetPack
import com.example.car_logger.ui.components.LabelWithInfoTooltip
import com.example.car_logger.ui.theme.AmberUrgent
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

private val HERO_CORNER_RADIUS = 24.dp
private val TOGGLE_OUTER_RADIUS = 20.dp
private val TOGGLE_INNER_RADIUS = 6.dp
private val SOFT_BURST_SIZE = 74.dp
private val DRAWER_TILE_RADIUS = 12.dp
private const val SOFT_BURST_ROTATION_STEP_DEG = 45f

@Immutable
data class GasComparisonCardCallbacks(
    val onOpenEditSheet: () -> Unit = {},
    val onToggleWinterMpgAdjustment: (Boolean) -> Unit = {},
    val onUpdatePhevEvSharePct: (carId: String, benchmarkId: String, evMileSharePct: Int) -> Unit = { _, _, _ -> },
    val onOpenAddComparisonPicker: (carId: String) -> Unit = {},
    val onOpenSwapComparisonPicker: (carId: String, benchmark: ComparisonBenchmark) -> Unit = { _, _ -> },
    val onRemoveComparisonBenchmark: (carId: String, benchmarkId: String) -> Unit = { _, _ -> },
    val onApplyComparisonPresetPack: (carId: String, pack: ComparisonPresetPack) -> Unit = { _, _ -> },
    val onAddComparisonArchetype: (carId: String, powertrain: ComparisonPowertrain) -> Unit = { _, _ -> },
    val onResetComparisonBenchmarks: (carId: String) -> Unit = {}
)

@Immutable
private data class BenchmarkTrackFractions(
    val benchmarkBarFraction: Float,
    val evMarkerFraction: Float?,
    val phevElectricFraction: Float? = null,
    val phevGasFraction: Float? = null
)

@Immutable
private data class BenchmarkRowConfig(
    val index: Int,
    val totalCount: Int,
    val displayMode: GasComparisonDisplayMode,
    val isExpanded: Boolean,
    val canRemove: Boolean,
    val evChargingCost: Double?,
    val winterClimateLabel: String?,
    val sliderEvSharePct: Float
)

@Immutable
private data class BenchmarkRowCallbacks(
    val onClick: () -> Unit,
    val onDraftEvShareChange: (Float) -> Unit,
    val onCommitEvShare: (Int) -> Unit,
    val onSwap: () -> Unit,
    val onRemove: () -> Unit
)

@Immutable
private data class BenchmarkLeaderboardCallbacks(
    val onToggleExpand: (String) -> Unit,
    val onDraftEvShareChange: (String, Float) -> Unit,
    val onCommitEvShare: (String, String, Int) -> Unit,
    val onSwapBenchmark: (ComparisonBenchmark) -> Unit,
    val onRemoveBenchmark: (ComparisonBenchmark) -> Unit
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
    gasPriceStateCode: String? = null,
    initialExpandedBenchmarkId: String? = null
) {
    val numberFormat = remember { NumberFormat.getNumberInstance(Locale.US) }
    var displayMode by remember { mutableStateOf(GasComparisonDisplayMode.TOTAL_COST) }
    val activeScopeKey = selectedCarId ?: car1Id
    var expandedBenchmarkId by remember(activeScopeKey, initialExpandedBenchmarkId) {
        mutableStateOf(initialExpandedBenchmarkId)
    }
    var draftEvShareByBenchmarkId by remember(activeScopeKey) {
        mutableStateOf<Map<String, Float>>(emptyMap())
    }

    val heroAnchor = gasComparison.heroAnchor
    val evaluations = gasComparison.benchmarkEvaluations
    LaunchedEffect(evaluations) {
        val validIds = evaluations.mapTo(hashSetOf()) { it.benchmark.id }
        if (expandedBenchmarkId != null && expandedBenchmarkId !in validIds) {
            expandedBenchmarkId = null
        }
        if (draftEvShareByBenchmarkId.isNotEmpty()) {
            draftEvShareByBenchmarkId = draftEvShareByBenchmarkId.filter { (id, draftVal) ->
                if (id !in validIds) return@filter false
                val persisted = evaluations.firstOrNull { it.benchmark.id == id }
                    ?.let { it.phevBreakdown?.evMileSharePct ?: it.benchmark.evMileSharePct }
                persisted != null && persisted != GasComparisonDisplayFormatter.snapEvSharePct(draftVal)
            }
        }
    }
    val effectiveEvaluations = remember(evaluations, draftEvShareByBenchmarkId, heroAnchor) {
        if (heroAnchor == null || draftEvShareByBenchmarkId.isEmpty()) {
            evaluations
        } else {
            evaluations.map { eval ->
                val draft = draftEvShareByBenchmarkId[eval.benchmark.id]
                if (draft != null && eval.benchmark.powertrain == ComparisonPowertrain.PHEV) {
                    MultiBenchmarkComparisonCalculator.recomputePhevForEvShare(
                        evaluation = eval,
                        evMileSharePct = GasComparisonDisplayFormatter.snapEvSharePct(draft),
                        evChargingCost = heroAnchor.chargingCost,
                        anchorMiles = heroAnchor.miles
                    )
                } else {
                    eval
                }
            }
        }
    }
    val anchorCarId = effectiveEvaluations.firstOrNull()?.benchmark?.carId ?: selectedCarId ?: car1Id
    val activeExpandedId = expandedBenchmarkId?.takeIf { id ->
        effectiveEvaluations.any { it.benchmark.id == id }
    }
    val winterClimateLabel = remember(gasComparison.winterClimateLabel, gasPriceStateCode) {
        gasComparison.winterClimateLabel?.takeIf { it.isNotBlank() }
            ?: gasPriceStateCode?.let(WinterMpgDegradationCalculator::formatClimateSummary)
    }
    val gasChipAccessibilityLabel = remember(gasPrice, gasPriceSubtitle) {
        val subtitle = GasComparisonDisplayFormatter.formatGasPriceSubtitle(gasPrice, gasPriceSubtitle)
        "Local gas price ${GasComparisonDisplayFormatter.formatGasPriceChipValue(gasPrice)}, $subtitle"
    }
    val leaderboardCallbacks = remember(activeExpandedId, callbacks) {
        BenchmarkLeaderboardCallbacks(
            onToggleExpand = { benchmarkId ->
                expandedBenchmarkId = if (activeExpandedId == benchmarkId) null else benchmarkId
            },
            onDraftEvShareChange = { benchmarkId, draftPct ->
                draftEvShareByBenchmarkId = draftEvShareByBenchmarkId + (benchmarkId to draftPct)
            },
            onCommitEvShare = { carId, benchmarkId, snappedPct ->
                draftEvShareByBenchmarkId = draftEvShareByBenchmarkId + (benchmarkId to snappedPct.toFloat())
                callbacks.onUpdatePhevEvSharePct(carId, benchmarkId, snappedPct)
            },
            onSwapBenchmark = { benchmark ->
                callbacks.onOpenSwapComparisonPicker(benchmark.carId, benchmark)
            },
            onRemoveBenchmark = { benchmark ->
                callbacks.onRemoveComparisonBenchmark(benchmark.carId, benchmark.id)
            }
        )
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
                val burstBadge = remember(heroAnchor, effectiveEvaluations, activeExpandedId) {
                    GasComparisonDisplayFormatter.resolveSoftBurstBadge(
                        anchor = heroAnchor,
                        evaluations = effectiveEvaluations,
                        expandedBenchmarkId = activeExpandedId
                    )
                }
                EvHeroAnchorPill(
                    anchor = heroAnchor,
                    displayMode = displayMode,
                    burstBadge = burstBadge,
                    numberFormat = numberFormat
                )

                DisplayModeConnectedToggle(
                    selectedMode = displayMode,
                    onSelectMode = { displayMode = it }
                )

                if (effectiveEvaluations.isNotEmpty()) {
                    BenchmarkLeaderboard(
                        evaluations = effectiveEvaluations,
                        anchor = heroAnchor,
                        displayMode = displayMode,
                        expandedBenchmarkId = activeExpandedId,
                        winterClimateLabel = winterClimateLabel,
                        draftEvShareByBenchmarkId = draftEvShareByBenchmarkId,
                        callbacks = leaderboardCallbacks
                    )
                }

                if (anchorCarId != null) {
                    val footerCallbacks = remember(anchorCarId, gasComparison.winterAdjustmentEnabled, callbacks) {
                        ComparisonFooterCallbacks(
                            onAddComparison = { callbacks.onOpenAddComparisonPicker(anchorCarId) },
                            onApplyPresetPack = { pack -> callbacks.onApplyComparisonPresetPack(anchorCarId, pack) },
                            onAddArchetype = { powertrain -> callbacks.onAddComparisonArchetype(anchorCarId, powertrain) },
                            onToggleWinter = {
                                callbacks.onToggleWinterMpgAdjustment(!gasComparison.winterAdjustmentEnabled)
                            },
                            onResetToDefault = { callbacks.onResetComparisonBenchmarks(anchorCarId) }
                        )
                    }
                    ComparisonSplitButtonFooter(
                        currentBenchmarks = remember(effectiveEvaluations) {
                            effectiveEvaluations.map { it.benchmark }
                        },
                        winterEnabled = gasComparison.winterAdjustmentEnabled,
                        callbacks = footerCallbacks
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
    burstBadge: SoftBurstBadgeDisplay,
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

    val burstBgTarget = when (burstBadge.tone) {
        SoftBurstTone.SAVINGS -> ExpressiveThemeTokens.savingsContainer
        SoftBurstTone.OVERPAY -> MaterialTheme.colorScheme.errorContainer
        SoftBurstTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val burstFgTarget = when (burstBadge.tone) {
        SoftBurstTone.SAVINGS -> ExpressiveThemeTokens.savingsText
        SoftBurstTone.OVERPAY -> MaterialTheme.colorScheme.onErrorContainer
        SoftBurstTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val burstBg by animateColorAsState(
        targetValue = burstBgTarget,
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "soft_burst_bg"
    )
    val burstFg by animateColorAsState(
        targetValue = burstFgTarget,
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "soft_burst_fg"
    )

    var burstSpinStep by remember { mutableIntStateOf(0) }
    var previousTargetKey by remember { mutableStateOf(burstBadge.targetKey) }
    LaunchedEffect(burstBadge.targetKey) {
        if (burstBadge.targetKey != previousTargetKey) {
            previousTargetKey = burstBadge.targetKey
            burstSpinStep += 1
        }
    }
    val burstRotation by animateFloatAsState(
        targetValue = burstSpinStep * SOFT_BURST_ROTATION_STEP_DEG,
        animationSpec = ExpressiveMotionTokens.BouncySpring,
        label = "soft_burst_rotation"
    )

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
                    .semantics(mergeDescendants = true) {
                        contentDescription = burstBadge.contentDescription
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { rotationZ = burstRotation }
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(burstBg)
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = burstBadge.valueText,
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
                        text = burstBadge.subtitleText,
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
    expandedBenchmarkId: String?,
    winterClimateLabel: String?,
    draftEvShareByBenchmarkId: Map<String, Float>,
    callbacks: BenchmarkLeaderboardCallbacks,
    modifier: Modifier = Modifier
) {
    val evTrackCost = if (displayMode == GasComparisonDisplayMode.TOTAL_COST) {
        anchor.chargingCost
    } else {
        anchor.costPerMileDollars
    }
    val benchmarkTrackCosts = remember(evaluations, displayMode) {
        evaluations.map { eval -> GasComparisonDisplayFormatter.resolveTrackCost(eval, displayMode) }
    }
    val canRemove = evaluations.size > 1

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        evaluations.forEachIndexed { index, eval ->
            val benchmarkCost = benchmarkTrackCosts[index]
            val phevTrackCosts = GasComparisonDisplayFormatter.resolvePhevTrackCosts(
                evaluation = eval,
                displayMode = displayMode,
                anchorMiles = anchor.miles
            )
            val dualTrackFractions = phevTrackCosts?.let { (phevElecTrack, phevGasTrack) ->
                GasComparisonDisplayFormatter.computeDualTrackFractions(
                    evCost = evTrackCost,
                    benchmarkCosts = benchmarkTrackCosts,
                    phevElectricCost = phevElecTrack,
                    phevGasCost = phevGasTrack
                )
            }
            val (evMarkerFraction, benchmarkFraction) = if (dualTrackFractions != null) {
                dualTrackFractions.evMarkerFraction to (dualTrackFractions.electricFraction + dualTrackFractions.gasFraction)
            } else {
                GasComparisonDisplayFormatter.computeProportionalTrackFractions(
                    evCost = evTrackCost,
                    benchmarkCosts = benchmarkTrackCosts,
                    benchmarkCost = benchmarkCost
                )
            }
            val sliderValue = draftEvShareByBenchmarkId[eval.benchmark.id]
                ?: (eval.phevBreakdown?.evMileSharePct ?: eval.benchmark.evMileSharePct).toFloat()
            BenchmarkRow(
                evaluation = eval,
                config = BenchmarkRowConfig(
                    index = index,
                    totalCount = evaluations.size,
                    displayMode = displayMode,
                    isExpanded = eval.benchmark.id == expandedBenchmarkId,
                    canRemove = canRemove,
                    evChargingCost = anchor.chargingCost,
                    winterClimateLabel = winterClimateLabel,
                    sliderEvSharePct = sliderValue
                ),
                trackFractions = BenchmarkTrackFractions(
                    benchmarkBarFraction = benchmarkFraction,
                    evMarkerFraction = evMarkerFraction,
                    phevElectricFraction = dualTrackFractions?.electricFraction,
                    phevGasFraction = dualTrackFractions?.gasFraction
                ),
                callbacks = BenchmarkRowCallbacks(
                    onClick = { callbacks.onToggleExpand(eval.benchmark.id) },
                    onDraftEvShareChange = { callbacks.onDraftEvShareChange(eval.benchmark.id, it) },
                    onCommitEvShare = { snappedPct -> callbacks.onCommitEvShare(eval.benchmark.carId, eval.benchmark.id, snappedPct) },
                    onSwap = { callbacks.onSwapBenchmark(eval.benchmark) },
                    onRemove = { callbacks.onRemoveBenchmark(eval.benchmark) }
                )
            )
        }
    }
}

@Composable
private fun BenchmarkRow(
    evaluation: ComparisonBenchmarkEvaluation,
    config: BenchmarkRowConfig,
    trackFractions: BenchmarkTrackFractions,
    callbacks: BenchmarkRowCallbacks,
    modifier: Modifier = Modifier
) {
    val isExpanded = config.isExpanded
    val isNegativeSavings = (evaluation.netFuelSavings ?: 0.0) < 0.0
    val interactionSource = remember(evaluation.benchmark.id) { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val (topTarget, bottomTarget) = GasComparisonDisplayFormatter.segmentedCornerRadiiDp(
        index = config.index,
        totalCount = config.totalCount,
        isPressed = isPressed,
        isExpanded = isExpanded
    )
    val morphSpec = remember {
        spring<Dp>(
            dampingRatio = ExpressiveMotionTokens.SpatialSpring.dampingRatio,
            stiffness = ExpressiveMotionTokens.SpatialSpring.stiffness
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
    val containerTarget = when {
        isNegativeSavings && isExpanded -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        isNegativeSavings -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        isExpanded -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val rowContainerColor by animateColorAsState(
        targetValue = containerTarget,
        animationSpec = ExpressiveMotionTokens.ColorSpring,
        label = "bench_container_${evaluation.benchmark.id}"
    )
    val rowContentColor = if (isNegativeSavings) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = ExpressiveMotionTokens.SnappySpring,
        label = "bench_chevron_${evaluation.benchmark.id}"
    )
    val shape = RoundedCornerShape(
        topStart = topCorner,
        topEnd = topCorner,
        bottomStart = bottomCorner,
        bottomEnd = bottomCorner
    )
    val expandedOrPressedShape = RoundedCornerShape(18.dp)
    val shapes = ListItemDefaults.shapes(
        shape = shape,
        selectedShape = expandedOrPressedShape,
        pressedShape = expandedOrPressedShape,
        focusedShape = shape,
        hoveredShape = shape,
        draggedShape = expandedOrPressedShape
    )
    val colors = ListItemDefaults.segmentedColors(
        containerColor = rowContainerColor,
        contentColor = rowContentColor
    )

    val powertrain = evaluation.benchmark.powertrain
    val badgeBg = when (powertrain) {
        ComparisonPowertrain.PHEV -> MaterialTheme.colorScheme.tertiaryContainer
        ComparisonPowertrain.HYBRID -> MaterialTheme.colorScheme.secondaryContainer
        ComparisonPowertrain.GAS -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeFg = when (powertrain) {
        ComparisonPowertrain.PHEV -> MaterialTheme.colorScheme.onTertiaryContainer
        ComparisonPowertrain.HYBRID -> MaterialTheme.colorScheme.onSecondaryContainer
        ComparisonPowertrain.GAS -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val barColor = when {
        isNegativeSavings -> MaterialTheme.colorScheme.error
        powertrain == ComparisonPowertrain.HYBRID -> MaterialTheme.colorScheme.tertiary
        else -> AmberUrgent
    }
    val markerTint = if (isNegativeSavings) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    val primaryMetric = if (config.displayMode == GasComparisonDisplayMode.TOTAL_COST) {
        GasComparisonDisplayFormatter.formatCurrency(evaluation.gasEquivalentCost)
    } else {
        GasComparisonDisplayFormatter.formatCentsPerMile(evaluation.costPerMileDollars)
    }
    val secondaryMetric = if (config.displayMode == GasComparisonDisplayMode.TOTAL_COST) {
        GasComparisonDisplayFormatter.formatCentsPerMile(evaluation.costPerMileDollars)
    } else {
        GasComparisonDisplayFormatter.formatCurrency(evaluation.gasEquivalentCost)
    }
    val mpgSubtitle = GasComparisonDisplayFormatter.formatBenchmarkMpgSubtitle(evaluation)
    val negativeDeltaText = remember(evaluation.netFuelSavings, config.evChargingCost, evaluation.gasEquivalentCost) {
        GasComparisonDisplayFormatter.formatNegativeSavingsDelta(
            netSavings = evaluation.netFuelSavings,
            evChargingCost = config.evChargingCost,
            benchmarkCost = evaluation.gasEquivalentCost
        )
    }

    SegmentedListItem(
        onClick = callbacks.onClick,
        shapes = shapes,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                stateDescription = if (isExpanded) "Expanded" else "Collapsed"
            },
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
                        .padding(end = 8.dp),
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
                            color = rowContentColor,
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
                            color = if (isNegativeSavings) {
                                MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (negativeDeltaText != null) {
                        Text(
                            text = negativeDeltaText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = primaryMetric,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = rowContentColor,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = secondaryMetric,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isNegativeSavings) {
                                MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                        tint = if (isNegativeSavings) {
                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            ProportionalCostTrack(
                trackFractions = trackFractions,
                barColor = barColor,
                markerColor = markerTint
            )

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(
                    animationSpec = ExpressiveMotionTokens.SpatialSizeSpring,
                    expandFrom = Alignment.Top
                ) + fadeIn(animationSpec = ExpressiveMotionTokens.ItemFadeSpring),
                exit = shrinkVertically(
                    animationSpec = ExpressiveMotionTokens.SpatialSizeSpring,
                    shrinkTowards = Alignment.Top
                ) + fadeOut(animationSpec = ExpressiveMotionTokens.ItemFadeSpring)
            ) {
                BenchmarkExpandedDrawer(
                    evaluation = evaluation,
                    config = config,
                    callbacks = callbacks
                )
            }
        }
    }
}

@Composable
private fun BenchmarkExpandedDrawer(
    evaluation: ComparisonBenchmarkEvaluation,
    config: BenchmarkRowConfig,
    callbacks: BenchmarkRowCallbacks,
    modifier: Modifier = Modifier
) {
    val isPhev = evaluation.benchmark.powertrain == ComparisonPowertrain.PHEV
    val phev = evaluation.phevBreakdown
    val evChargingCost = config.evChargingCost
    val breakEvenText = remember(evChargingCost, evaluation.gasGallons, phev?.electricCost, isPhev) {
        GasComparisonDisplayFormatter.formatBreakEven(
            MultiBenchmarkComparisonCalculator.computeBreakEven(
                evChargingCost = evChargingCost,
                gasGallons = evaluation.gasGallons,
                phevElecCost = phev?.electricCost ?: 0.0,
                isPhev = isPhev
            )
        )
    }
    val gallonsSavedText = remember(evaluation.gasGallons) {
        GasComparisonDisplayFormatter.formatGallonsSaved(evaluation.gasGallons)
    }
    val relativeSavings = remember(evChargingCost, evaluation.gasEquivalentCost) {
        GasComparisonDisplayFormatter.formatRelativeSavings(
            evChargingCost = evChargingCost,
            benchmarkCost = evaluation.gasEquivalentCost
        )
    }
    val savingsTileBg = when (relativeSavings.direction) {
        SavingsDirection.SAVINGS -> ExpressiveThemeTokens.savingsContainer
        SavingsDirection.OVERPAY -> MaterialTheme.colorScheme.errorContainer
        SavingsDirection.TIE,
        SavingsDirection.UNAVAILABLE -> MaterialTheme.colorScheme.surfaceContainer
    }
    val savingsTileFg = when (relativeSavings.direction) {
        SavingsDirection.SAVINGS -> ExpressiveThemeTokens.savingsText
        SavingsDirection.OVERPAY -> MaterialTheme.colorScheme.onErrorContainer
        SavingsDirection.TIE,
        SavingsDirection.UNAVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val winterCaption = remember(evaluation, config.winterClimateLabel) {
        GasComparisonDisplayFormatter.formatWinterSummaryCaption(evaluation, config.winterClimateLabel)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )

        if (isPhev && phev != null) {
            PhevSplitSummaryAndSlider(
                electricCost = phev.electricCost,
                gasCost = phev.gasCost,
                sliderEvSharePct = config.sliderEvSharePct,
                onDraftEvShareChange = callbacks.onDraftEvShareChange,
                onCommitEvShare = callbacks.onCommitEvShare
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DrawerMicroTile(
                label = "Break-even",
                value = breakEvenText,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            DrawerMicroTile(
                label = "Gallons saved",
                value = gallonsSavedText,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            DrawerMicroTile(
                label = "% savings",
                value = relativeSavings.label,
                containerColor = savingsTileBg,
                contentColor = savingsTileFg,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (evaluation.isWinterAdjusted) {
                Icon(
                    imageVector = Icons.Rounded.AcUnit,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = ExpressiveThemeTokens.winterAccent
                )
            }
            Text(
                text = winterCaption,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = if (evaluation.isWinterAdjusted) {
                    ExpressiveThemeTokens.winterText
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = callbacks.onSwap,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(34.dp)
                    .expressiveBounceClick(pressedScale = 0.96f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Swap",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    softWrap = false
                )
            }

            FilledTonalButton(
                onClick = callbacks.onRemove,
                enabled = config.canRemove,
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(34.dp)
                    .semantics {
                        if (!config.canRemove) {
                            contentDescription = "Cannot remove the last comparison vehicle"
                        }
                    }
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Remove",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun PhevSplitSummaryAndSlider(
    electricCost: Double,
    gasCost: Double,
    sliderEvSharePct: Float,
    onDraftEvShareChange: (Float) -> Unit,
    onCommitEvShare: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val snappedShare = GasComparisonDisplayFormatter.snapEvSharePct(sliderEvSharePct)
    val gasShare = ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT - snappedShare
    val shareRange = ComparisonBenchmark.MIN_EV_MILE_SHARE_PCT.toFloat()..ComparisonBenchmark.MAX_EV_MILE_SHARE_PCT.toFloat()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DRAWER_TILE_RADIUS),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(AmberUrgent)
                    )
                    Text(
                        text = GasComparisonDisplayFormatter.formatPhevSplitSummary(electricCost, gasCost),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "EV driving share",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "$snappedShare% EV · $gasShare% gas",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            val sliderState = rememberSliderState(
                value = sliderEvSharePct.coerceIn(shareRange),
                steps = 19,
                trackRange = shareRange
            )
            LaunchedEffect(sliderEvSharePct) {
                val target = sliderEvSharePct.coerceIn(shareRange)
                if (!sliderState.isDragging && abs(sliderState.value - target) > 0.01f) {
                    sliderState.value = target
                }
            }
            Slider(
                state = sliderState,
                onValueChange = { newValue ->
                    sliderState.value = newValue
                    onDraftEvShareChange(newValue)
                },
                onValueChangeFinished = {
                    onCommitEvShare(GasComparisonDisplayFormatter.snapEvSharePct(sliderState.value))
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.tertiary,
                    activeTrackColor = MaterialTheme.colorScheme.tertiary,
                    inactiveTrackColor = AmberUrgent.copy(alpha = 0.5f),
                    activeTickColor = MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.45f),
                    inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = "PHEV EV driving share $snappedShare percent electric, $gasShare percent gas"
                    }
            )
        }
    }
}

@Composable
private fun DrawerMicroTile(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(DRAWER_TILE_RADIUS),
        color = containerColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 5.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ProportionalCostTrack(
    trackFractions: BenchmarkTrackFractions,
    barColor: Color,
    markerColor: Color,
    modifier: Modifier = Modifier
) {
    val trackBgColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val electricColor = MaterialTheme.colorScheme.tertiary
    val phevElectricFraction = trackFractions.phevElectricFraction
    val phevGasFraction = trackFractions.phevGasFraction
    val benchmarkFraction = trackFractions.benchmarkBarFraction
    val evMarkerFraction = trackFractions.evMarkerFraction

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

        if (phevElectricFraction != null && phevGasFraction != null) {
            val totalFraction = (phevElectricFraction + phevGasFraction).coerceIn(0f, 1f)
            if (totalFraction > 0f) {
                val fillWidth = (size.width * totalFraction).coerceAtLeast(trackHeight).coerceAtMost(size.width)
                val elecWidth = if (phevElectricFraction > 0f) {
                    (fillWidth * (phevElectricFraction / totalFraction)).coerceIn(0f, fillWidth)
                } else {
                    0f
                }
                val gapPx = if (phevElectricFraction > 0f && phevGasFraction > 0f) 1.dp.toPx() else 0f
                val clipPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = trackTop,
                            right = fillWidth,
                            bottom = trackTop + trackHeight,
                            cornerRadius = radius
                        )
                    )
                }
                clipPath(clipPath) {
                    if (elecWidth > 0f) {
                        drawRect(
                            color = electricColor,
                            topLeft = Offset(0f, trackTop),
                            size = Size((elecWidth - gapPx / 2f).coerceAtLeast(0f), trackHeight)
                        )
                    }
                    val gasStart = (elecWidth + gapPx / 2f).coerceAtLeast(0f)
                    if (gasStart < fillWidth) {
                        drawRect(
                            color = AmberUrgent,
                            topLeft = Offset(gasStart, trackTop),
                            size = Size((fillWidth - gasStart).coerceAtLeast(0f), trackHeight)
                        )
                    }
                }
            }
        } else if (benchmarkFraction > 0f) {
            val fillWidth = (size.width * benchmarkFraction).coerceAtLeast(trackHeight)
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
