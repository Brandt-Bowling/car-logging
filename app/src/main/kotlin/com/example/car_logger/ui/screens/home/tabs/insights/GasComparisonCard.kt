package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.insights.GasComparisonData
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.ui.components.LabelWithInfoTooltip
import com.example.car_logger.ui.theme.AmberUrgent
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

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
    car2Id: String? = null,
    gasPriceSubtitle: String? = null
) {
    val numberFormat = remember { NumberFormat.getNumberInstance(Locale.US) }
    val items = gasComparison.vehicleItems
    val selectedItem = remember(items, selectedCarId) {
        selectedCarId?.let { id -> items.firstOrNull { it.carId == id } }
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
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LabelWithInfoTooltip(
                label = "Gas comparison",
                tooltipDescription = "Estimates what your miles would have cost in a gas or hybrid car using your local gas price, comparison vehicle MPG, and seasonal winter efficiency loss, then compares it with your charging spend.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )

            GasComparisonHeroBanner(
                gasComparison = gasComparison,
                numberFormat = numberFormat
            )

            gasComparison.netFuelSavings?.let { netSavings ->
                NetFuelSavingsBanner(
                    netSavings = netSavings,
                    electricityTotalCost = gasComparison.electricityTotalCost
                )
            }

            LocalGasPriceChip(
                gasPrice = gasPrice,
                gasPriceSubtitle = gasPriceSubtitle,
                onClick = callbacks.onOpenEditSheet
            )

            WinterMpgAdjustmentChip(
                gasComparison = gasComparison,
                selectedItem = selectedItem,
                onToggle = callbacks.onToggleWinterMpgAdjustment
            )

            if (items.isNotEmpty()) {
                if (selectedCarId == null) {
                    SegmentedVehicleComparisonList(
                        items = items,
                        car1Id = car1Id,
                        car2Id = car2Id,
                        numberFormat = numberFormat,
                        onOpenComparisonVehiclePicker = callbacks.onOpenComparisonVehiclePicker
                    )
                } else {
                    val singleItem = items.firstOrNull { it.carId == selectedCarId } ?: items.first()
                    val accentSlot = GasComparisonDisplayFormatter.resolveVehicleAccentSlot(
                        carId = singleItem.carId,
                        index = 0,
                        car1Id = car1Id,
                        car2Id = car2Id
                    )
                    SingleVehicleMatchupSplitPill(
                        item = singleItem,
                        accentSlot = accentSlot,
                        numberFormat = numberFormat,
                        onSwapClick = { callbacks.onOpenComparisonVehiclePicker(singleItem.carId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GasComparisonHeroBanner(
    gasComparison: GasComparisonData,
    numberFormat: NumberFormat,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = AmberUrgent.copy(alpha = 0.15f),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "ESTIMATED GAS COST",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = AmberUrgent,
                    letterSpacing = 0.5.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = GasComparisonDisplayFormatter.formatCurrency(gasComparison.totalCost),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 32.sp
                )
                Text(
                    text = "${String.format(Locale.US, "%.1f", gasComparison.totalGallons)} gallons of gas saved",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "CO₂ avoided",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "~${numberFormat.format(gasComparison.co2Lbs)} lbs",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun NetFuelSavingsBanner(
    netSavings: Double,
    electricityTotalCost: Double,
    modifier: Modifier = Modifier
) {
    val isPositive = netSavings >= 0.0
    val bannerBg = if (isPositive) {
        ExpressiveThemeTokens.savingsContainer
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
    }
    val bannerAccent = if (isPositive) {
        ExpressiveThemeTokens.savingsAccent
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    val bannerValueColor = if (isPositive) {
        ExpressiveThemeTokens.savingsText
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    val formattedDiff = if (isPositive) {
        "+${GasComparisonDisplayFormatter.formatCurrency(netSavings)}"
    } else {
        "-${GasComparisonDisplayFormatter.formatCurrency(abs(netSavings))}"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = bannerBg
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Savings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = bannerAccent
                    )
                    Text(
                        text = if (isPositive) "NET SAVINGS" else "OVER GAS COST",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = bannerAccent
                    )
                }
                Text(
                    text = "After ${GasComparisonDisplayFormatter.formatCurrency(electricityTotalCost)} in charging",
                    style = MaterialTheme.typography.bodySmall,
                    color = bannerValueColor.copy(alpha = 0.85f)
                )
            }

            Text(
                text = formattedDiff,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = bannerValueColor
            )
        }
    }
}

@Composable
private fun LocalGasPriceChip(
    gasPrice: Float,
    gasPriceSubtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val subtitle = GasComparisonDisplayFormatter.formatGasPriceSubtitle(gasPrice, gasPriceSubtitle)
    val priceText = GasComparisonDisplayFormatter.formatGasPriceChipValue(gasPrice)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .expressiveBounceClick(pressedScale = 0.98f, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = "Local gas price",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = priceText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Edit local gas price",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
private fun WinterMpgAdjustmentChip(
    gasComparison: GasComparisonData,
    selectedItem: VehicleGasComparisonItem?,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = gasComparison.isWinterAdjustmentActive
    val containerColor = if (isActive) {
        ExpressiveThemeTokens.winterContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val accentColor = if (isActive) {
        ExpressiveThemeTokens.winterAccent
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val subtitleColor = if (isActive) {
        ExpressiveThemeTokens.winterText.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val title = GasComparisonDisplayFormatter.formatWinterChipTitle(gasComparison)
    val subtitle = GasComparisonDisplayFormatter.formatWinterChipSubtitle(gasComparison, selectedItem)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .expressiveBounceClick(pressedScale = 0.98f) {
                onToggle(!gasComparison.winterAdjustmentEnabled)
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.AcUnit,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = accentColor
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Switch(
                checked = gasComparison.winterAdjustmentEnabled,
                onCheckedChange = onToggle,
                colors = if (isActive) {
                    SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = ExpressiveThemeTokens.winterAccent
                    )
                } else {
                    SwitchDefaults.colors()
                }
            )
        }
    }
}

@Composable
private fun SegmentedVehicleComparisonList(
    items: List<VehicleGasComparisonItem>,
    car1Id: String?,
    car2Id: String?,
    numberFormat: NumberFormat,
    onOpenComparisonVehiclePicker: (carId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items.forEachIndexed { index, item ->
            val accentSlot = GasComparisonDisplayFormatter.resolveVehicleAccentSlot(
                carId = item.carId,
                index = index,
                car1Id = car1Id,
                car2Id = car2Id
            )
            SegmentedVehicleComparisonRow(
                item = item,
                index = index,
                totalCount = items.size,
                accentSlot = accentSlot,
                numberFormat = numberFormat,
                onClick = { onOpenComparisonVehiclePicker(item.carId) }
            )
        }
    }
}

@Composable
private fun SegmentedVehicleComparisonRow(
    item: VehicleGasComparisonItem,
    index: Int,
    totalCount: Int,
    accentSlot: Int,
    numberFormat: NumberFormat,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember(item.carId) { MutableInteractionSource() }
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
        label = "seg_top_${item.carId}"
    )
    val bottomCorner by animateDpAsState(
        targetValue = bottomTarget.dp,
        animationSpec = morphSpec,
        label = "seg_bottom_${item.carId}"
    )
    val rowShape = RoundedCornerShape(
        topStart = topCorner,
        topEnd = topCorner,
        bottomStart = bottomCorner,
        bottomEnd = bottomCorner
    )
    val dotColor = vehicleAccentDotColor(accentSlot)
    val actualCostText = GasComparisonDisplayFormatter.formatActualChargingCost(item)
    val comparisonLabel = GasComparisonDisplayFormatter.formatAllVehiclesComparisonLabel(item)
    val comparisonCostText = GasComparisonDisplayFormatter.formatCurrency(item.gasEquivalentCost)

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = rowShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = "${item.carName} · ${numberFormat.format(item.miles)} mi",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = actualCostText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (item.hasChargingData) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.isWinterAdjusted) {
                        Icon(
                            imageVector = Icons.Rounded.AcUnit,
                            contentDescription = "Winter adjusted",
                            modifier = Modifier.size(12.dp),
                            tint = ExpressiveThemeTokens.winterAccent
                        )
                    }
                    Text(
                        text = comparisonLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "Change comparison vehicle",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
                Text(
                    text = comparisonCostText,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SingleVehicleMatchupSplitPill(
    item: VehicleGasComparisonItem,
    accentSlot: Int,
    numberFormat: NumberFormat,
    onSwapClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (leftContainerColor, leftContentColor) = vehicleContainerColors(accentSlot)
    val rightInteractionSource = remember(item.carId) { MutableInteractionSource() }
    val isRightPressed by rightInteractionSource.collectIsPressedAsState()
    val rightInnerTargetDp = GasComparisonDisplayFormatter.splitPillInnerRadiusDp(isRightPressed)
    val morphSpec = remember {
        spring<Dp>(
            dampingRatio = ExpressiveMotionTokens.SnappySpring.dampingRatio,
            stiffness = ExpressiveMotionTokens.SnappySpring.stiffness
        )
    }
    val rightInnerRadius by animateDpAsState(
        targetValue = rightInnerTargetDp.dp,
        animationSpec = morphSpec,
        label = "split_inner_${item.carId}"
    )

    val leftShape = RoundedCornerShape(
        topStart = 20.dp,
        bottomStart = 20.dp,
        topEnd = 4.dp,
        bottomEnd = 4.dp
    )
    val rightShape = RoundedCornerShape(
        topStart = rightInnerRadius,
        bottomStart = rightInnerRadius,
        topEnd = 20.dp,
        bottomEnd = 20.dp
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            shape = leftShape,
            color = leftContainerColor,
            contentColor = leftContentColor
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${item.carName} · ${numberFormat.format(item.miles)} mi",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = GasComparisonDisplayFormatter.formatActualChargingCost(item),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = GasComparisonDisplayFormatter.formatSingleVehicleChargingSubtitle(item),
                    style = MaterialTheme.typography.labelSmall,
                    color = leftContentColor.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            onClick = onSwapClick,
            interactionSource = rightInteractionSource,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            shape = rightShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "vs. ${item.comparisonVehicleLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 4.dp)
                    )
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "Change comparison vehicle",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = GasComparisonDisplayFormatter.formatCurrency(item.gasEquivalentCost),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.isWinterAdjusted) {
                        Icon(
                            imageVector = Icons.Rounded.AcUnit,
                            contentDescription = "Winter adjusted",
                            modifier = Modifier.size(12.dp),
                            tint = ExpressiveThemeTokens.winterAccent
                        )
                    }
                    Text(
                        text = GasComparisonDisplayFormatter.formatSingleVehicleComparisonSubtitle(item),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun vehicleAccentDotColor(accentSlot: Int): Color = when (accentSlot) {
    0 -> MaterialTheme.colorScheme.primary
    1 -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.secondary
}

@Composable
private fun vehicleContainerColors(accentSlot: Int): Pair<Color, Color> = when (accentSlot) {
    0 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    1 -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
}
