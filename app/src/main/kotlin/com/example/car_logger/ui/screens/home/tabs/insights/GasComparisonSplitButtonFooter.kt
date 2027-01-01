package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Commute
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.model.ComparisonBenchmark
import com.example.car_logger.services.ComparisonBenchmarkPresets
import com.example.car_logger.services.ComparisonPresetPack
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.ExpressiveThemeTokens

@Composable
internal fun ComparisonSplitButtonFooter(
    currentBenchmarks: List<ComparisonBenchmark>,
    winterEnabled: Boolean,
    onAddComparison: () -> Unit,
    onApplyPresetPack: (ComparisonPresetPack) -> Unit,
    onAddArchetype: (ComparisonPowertrain) -> Unit,
    onToggleWinter: () -> Unit,
    onResetToDefault: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = ExpressiveMotionTokens.SnappySpring,
        label = "comparison_split_chevron"
    )
    val buttonHeight = SplitButtonDefaults.SmallContainerHeight
    val nextGas = remember(currentBenchmarks) {
        ComparisonBenchmarkPresets.nextArchetypeSelection(ComparisonPowertrain.GAS, currentBenchmarks)
    }
    val nextHev = remember(currentBenchmarks) {
        ComparisonBenchmarkPresets.nextArchetypeSelection(ComparisonPowertrain.HYBRID, currentBenchmarks)
    }
    val nextPhev = remember(currentBenchmarks) {
        ComparisonBenchmarkPresets.nextArchetypeSelection(ComparisonPowertrain.PHEV, currentBenchmarks)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        SplitButtonLayout(
            spacing = SplitButtonDefaults.Spacing,
            leadingButton = {
                SplitButtonDefaults.TonalLeadingButton(
                    onClick = onAddComparison,
                    shapes = SplitButtonDefaults.leadingButtonShapesFor(buttonHeight),
                    contentPadding = SplitButtonDefaults.leadingButtonContentPaddingFor(buttonHeight),
                    modifier = Modifier.height(buttonHeight)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(SplitButtonDefaults.leadingButtonIconSizeFor(buttonHeight))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Add comparison",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            },
            trailingButton = {
                Box {
                    SplitButtonDefaults.TonalTrailingButton(
                        checked = menuExpanded,
                        onCheckedChange = { menuExpanded = it },
                        shapes = SplitButtonDefaults.trailingButtonShapesFor(buttonHeight),
                        contentPadding = SplitButtonDefaults.SmallTrailingButtonContentPadding,
                        modifier = Modifier.height(buttonHeight)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Quick presets and options",
                            modifier = Modifier
                                .size(SplitButtonDefaults.SmallTrailingButtonIconSize)
                                .graphicsLayer { rotationZ = chevronRotation }
                        )
                    }
                    QuickPresetsDropdownMenu(
                        expanded = menuExpanded,
                        winterEnabled = winterEnabled,
                        nextGasName = nextGas?.let { GasComparisonDisplayFormatter.formatShortBenchmarkName(it.name) },
                        nextHevName = nextHev?.let { GasComparisonDisplayFormatter.formatShortBenchmarkName(it.name) },
                        nextPhevName = nextPhev?.let { GasComparisonDisplayFormatter.formatShortBenchmarkName(it.name) },
                        onDismiss = { menuExpanded = false },
                        onApplyPresetPack = onApplyPresetPack,
                        onAddArchetype = onAddArchetype,
                        onToggleWinter = onToggleWinter,
                        onResetToDefault = onResetToDefault
                    )
                }
            }
        )
    }
}

@Composable
private fun QuickPresetsDropdownMenu(
    expanded: Boolean,
    winterEnabled: Boolean,
    nextGasName: String?,
    nextHevName: String?,
    nextPhevName: String?,
    onDismiss: () -> Unit,
    onApplyPresetPack: (ComparisonPresetPack) -> Unit,
    onAddArchetype: (ComparisonPowertrain) -> Unit,
    onToggleWinter: () -> Unit,
    onResetToDefault: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp)
    ) {
        Text(
            text = "Quick presets",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        ComparisonPresetPack.entries.forEach { pack ->
            val icon = when (pack) {
                ComparisonPresetPack.THREE_TIER_MIX -> Icons.Rounded.AutoAwesomeMosaic
                ComparisonPresetPack.SUV_AND_TRUCK -> Icons.Rounded.LocalShipping
                ComparisonPresetPack.COMMUTER -> Icons.Rounded.Commute
            }
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = pack.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = pack.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onApplyPresetPack(pack)
                }
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        Text(
            text = "Quick add",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        val archetypeItems = listOf(
            Triple(ComparisonPowertrain.GAS, "+ ICE", nextGasName),
            Triple(ComparisonPowertrain.HYBRID, "+ HEV", nextHevName),
            Triple(ComparisonPowertrain.PHEV, "+ PHEV", nextPhevName)
        )
        archetypeItems.forEach { (powertrain, label, candidateName) ->
            DropdownMenuItem(
                text = {
                    Text(
                        text = candidateName?.let { "$label · $it" } ?: "$label (all added)",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                enabled = candidateName != null,
                onClick = {
                    onDismiss()
                    onAddArchetype(powertrain)
                }
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        DropdownMenuItem(
            text = {
                Text(
                    text = "Winter MPG Degradation",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.AcUnit,
                    contentDescription = null,
                    tint = if (winterEnabled) ExpressiveThemeTokens.winterAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                Switch(
                    checked = winterEnabled,
                    onCheckedChange = null
                )
            },
            onClick = {
                onDismiss()
                onToggleWinter()
            }
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = "Reset to default",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp)) },
            onClick = {
                onDismiss()
                onResetToDefault()
            }
        )
    }
}
