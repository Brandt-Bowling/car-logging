package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.insights.GasComparisonData
import com.example.car_logger.data.insights.VehicleGasComparisonItem
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.ui.theme.AmberUrgent
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.text.NumberFormat
import java.util.Locale

@Composable
fun GasComparisonCard(
    gasComparison: GasComparisonData,
    gasPrice: Float,
    baselineMpg: Float,
    car1Name: String,
    car1Miles: Int,
    car2Name: String,
    car2Miles: Int,
    selectedCarId: String?,
    car1Id: String?,
    car2Id: String?,
    onOpenEditSheet: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenComparisonVehiclePicker: (carId: String) -> Unit = {}
) {
    val numberFormat = NumberFormat.getNumberInstance(Locale.US)
    val hasTwoCars = !car2Id.isNullOrBlank()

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
            // Header
            Column {
                Text(
                    text = "Gas comparison",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Estimated cost in a gas car",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Hero Tonal Highlight Container (Amber)
            Surface(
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
                            text = "$${String.format(Locale.US, "%.2f", gasComparison.totalCost)}",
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

            // Net Savings vs. Gas banner (shown when EV charging data exists in period)
            val netSavings = gasComparison.netFuelSavings
            if (netSavings != null) {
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
                    "+$${String.format(Locale.US, "%.2f", netSavings)}"
                } else {
                    "-$${String.format(Locale.US, "%.2f", kotlin.math.abs(netSavings))}"
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = bannerBg,
                    modifier = Modifier.fillMaxWidth()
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
                                text = "After $${String.format(Locale.US, "%.2f", gasComparison.electricityTotalCost)} in charging",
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

            // Editable Chips: Gas price & Gas MPG
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Assumptions",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Gas Price Chip
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .expressiveBounceClick(pressedScale = 0.96f, onClick = onOpenEditSheet)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Gas price",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "$${String.format(Locale.US, "%.2f", gasPrice)}/gal",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit gas price",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }

                    // Baseline MPG Chip
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .expressiveBounceClick(pressedScale = 0.96f, onClick = onOpenEditSheet)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Gas MPG",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                                val mpgText = if (baselineMpg == baselineMpg.toInt().toFloat()) {
                                    "${baselineMpg.toInt()} MPG"
                                } else {
                                    "${String.format(Locale.US, "%.1f", baselineMpg)} MPG"
                                }
                                Text(
                                    text = mpgText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit MPG",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }

            // Per-Vehicle Breakdown Sub-rows
            if (gasComparison.vehicleItems.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    gasComparison.vehicleItems.forEachIndexed { index, item ->
                        VehicleComparisonSubRow(
                            item = item,
                            index = index,
                            numberFormat = numberFormat,
                            onClick = { onOpenComparisonVehiclePicker(item.carId) }
                        )
                    }
                }
            } else if (hasTwoCars && selectedCarId == null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LegacyVehicleComparisonRow(
                        carId = car1Id,
                        carName = car1Name,
                        miles = car1Miles,
                        cost = gasComparison.car1Cost,
                        gallons = gasComparison.car1Gallons,
                        accentColor = MaterialTheme.colorScheme.primary,
                        numberFormat = numberFormat,
                        onOpenComparisonVehiclePicker = onOpenComparisonVehiclePicker
                    )
                    LegacyVehicleComparisonRow(
                        carId = car2Id,
                        carName = car2Name,
                        miles = car2Miles,
                        cost = gasComparison.car2Cost,
                        gallons = gasComparison.car2Gallons,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        numberFormat = numberFormat,
                        onOpenComparisonVehiclePicker = onOpenComparisonVehiclePicker
                    )
                }
            }
        }
    }
}

@Composable
private fun LegacyVehicleComparisonRow(
    carId: String?,
    carName: String,
    miles: Int,
    cost: Double,
    gallons: Double,
    accentColor: Color,
    numberFormat: NumberFormat,
    onOpenComparisonVehiclePicker: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !carId.isNullOrBlank()) {
                carId?.let(onOpenComparisonVehiclePicker)
            }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(accentColor))
            Text(
                text = "$carName (${numberFormat.format(miles)} mi)",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = "$${String.format(Locale.US, "%.2f", cost)} (${String.format(Locale.US, "%.1f", gallons)} gal)",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = accentColor
        )
    }
}

@Composable
private fun VehicleComparisonSubRow(
    item: VehicleGasComparisonItem,
    index: Int,
    numberFormat: NumberFormat,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dotColor = when (index % 3) {
        0 -> MaterialTheme.colorScheme.primary
        1 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
    val chargingDisplay = when {
        !item.hasChargingData -> "—"
        item.chargingCost != null -> "$${String.format(Locale.US, "%.2f", item.chargingCost)}"
        else -> "—"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column {
                Text(
                    text = "${item.carName} (${numberFormat.format(item.miles)} mi)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "vs. ${item.comparisonVehicleLabel} (${formatBaselineMpgLabel(item.effectiveBaselineMpg)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Change comparison vehicle",
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "$${String.format(Locale.US, "%.2f", item.gasEquivalentCost)} (${String.format(Locale.US, "%.1f", item.gasGallons)} gal)",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = dotColor
            )
            Text(
                text = if (item.isEv) "EV: $chargingDisplay" else "Gas: $chargingDisplay",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
