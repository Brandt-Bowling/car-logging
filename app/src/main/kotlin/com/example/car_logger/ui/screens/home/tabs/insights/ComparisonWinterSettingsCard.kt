package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.CustomWinterLossParseResult
import com.example.car_logger.data.insights.WinterDegradationConfig
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.time.LocalDate
import kotlin.math.abs

private val WINTER_LOSS_PRESETS = listOf(0f, 15f, 25f, 30f)

@Composable
internal fun ComparisonWinterSettingsCard(
    car: Car,
    fallbackBaselineMpg: Float,
    gasPriceStateCode: String?,
    winterAdjustmentEnabled: Boolean,
    onToggleWinterAdjustment: (Boolean) -> Unit,
    onSaveWinterSettings: (powertrain: ComparisonPowertrain, winterLossPct: Float?) -> Unit,
    modifier: Modifier = Modifier
) {
    val initialPowertrain = car.effectiveComparisonPowertrain
    val initialCustomLoss = car.effectiveCustomWinterLossPct

    var isExpanded by remember { mutableStateOf(false) }
    var selectedPowertrain by remember(car.id, initialPowertrain) {
        mutableStateOf(initialPowertrain)
    }
    var customLossText by remember(car.id, initialCustomLoss) {
        mutableStateOf(initialCustomLoss?.let(WinterMpgDegradationCalculator::formatEditableLossPct).orEmpty())
    }
    var customLossError by remember { mutableStateOf<String?>(null) }

    val summaryText = formatWinterSettingsSummary(
        powertrain = initialPowertrain,
        customPeakLossPct = initialCustomLoss,
        gasPriceStateCode = gasPriceStateCode,
        winterAdjustmentEnabled = winterAdjustmentEnabled
    )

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
                        imageVector = Icons.Rounded.AcUnit,
                        contentDescription = null,
                        tint = if (winterAdjustmentEnabled) {
                            ExpressiveThemeTokens.winterAccent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Winter MPG",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (winterAdjustmentEnabled) {
                        Surface(
                            shape = CircleShape,
                            color = if (isExpanded) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (isExpanded) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .expressiveBounceClick(pressedScale = 0.94f) {
                                    selectedPowertrain = initialPowertrain
                                    customLossText = initialCustomLoss?.let(WinterMpgDegradationCalculator::formatEditableLossPct).orEmpty()
                                    customLossError = null
                                    isExpanded = !isExpanded
                                }
                        ) {
                            Text(
                                text = if (isExpanded) "Close" else "Edit",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Switch(
                        checked = winterAdjustmentEnabled,
                        onCheckedChange = { enabled ->
                            if (!enabled) {
                                isExpanded = false
                                customLossError = null
                            }
                            onToggleWinterAdjustment(enabled)
                        },
                        colors = if (winterAdjustmentEnabled) {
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

            AnimatedVisibility(
                visible = winterAdjustmentEnabled && isExpanded,
                enter = expandVertically(animationSpec = ExpressiveMotionTokens.SpatialSizeSpring) + fadeIn(),
                exit = shrinkVertically(animationSpec = ExpressiveMotionTokens.SnappySizeSpring) + fadeOut()
            ) {
                val autoPeakPct = WinterMpgDegradationCalculator.resolvePeakLossPct(
                    WinterDegradationConfig(
                        powertrain = selectedPowertrain,
                        stateCode = gasPriceStateCode
                    )
                )
                val parsedDraftLoss = (WinterMpgDegradationCalculator.parseCustomWinterLossInput(customLossText) as? CustomWinterLossParseResult.Valid)?.value

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PowertrainToggleRow(
                        selectedPowertrain = selectedPowertrain,
                        onSelect = { selectedPowertrain = it },
                        gasPriceStateCode = gasPriceStateCode
                    )

                    WinterPresetChipsRow(
                        customLossText = customLossText,
                        onSelectAuto = {
                            customLossText = ""
                            customLossError = null
                        },
                        onSelectPreset = { preset ->
                            customLossText = WinterMpgDegradationCalculator.formatEditableLossPct(preset)
                            customLossError = null
                        }
                    )

                    OutlinedTextField(
                        value = customLossText,
                        onValueChange = {
                            customLossText = it
                            customLossError = null
                        },
                        label = { Text("Custom peak winter loss % (optional)") },
                        placeholder = { Text("Auto (${WinterMpgDegradationCalculator.formatEditableLossPct(autoPeakPct)}%)") },
                        isError = customLossError != null,
                        supportingText = customLossError?.let { { Text(it) } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val ratedMpg = car.effectiveBaselineMpg(fallbackBaselineMpg)
                    val previewCaption = formatJanPreviewMpg(
                        ratedMpg = ratedMpg,
                        powertrain = selectedPowertrain,
                        gasPriceStateCode = gasPriceStateCode,
                        customPeakLossPct = parsedDraftLoss
                    )
                    Text(
                        text = previewCaption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                isExpanded = false
                                customLossError = null
                            },
                            shape = CircleShape
                        ) {
                            Text("Cancel")
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = {
                                when (val result = WinterMpgDegradationCalculator.parseCustomWinterLossInput(customLossText)) {
                                    CustomWinterLossParseResult.Empty -> {
                                        onSaveWinterSettings(selectedPowertrain, null)
                                        isExpanded = false
                                    }
                                    is CustomWinterLossParseResult.Valid -> {
                                        onSaveWinterSettings(selectedPowertrain, result.value)
                                        isExpanded = false
                                    }
                                    is CustomWinterLossParseResult.Invalid -> {
                                        customLossError = result.message
                                    }
                                }
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            modifier = Modifier.expressiveBounceClick()
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PowertrainToggleRow(
    selectedPowertrain: ComparisonPowertrain,
    onSelect: (ComparisonPowertrain) -> Unit,
    modifier: Modifier = Modifier,
    gasPriceStateCode: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val entries = ComparisonPowertrain.entries
        entries.forEachIndexed { index, powertrain ->
            val selected = powertrain == selectedPowertrain
            val isFirst = index == 0
            val isLast = index == entries.lastIndex
            val shape = RoundedCornerShape(
                topStart = if (isFirst || selected) 20.dp else 6.dp,
                bottomStart = if (isFirst || selected) 20.dp else 6.dp,
                topEnd = if (isLast || selected) 20.dp else 6.dp,
                bottomEnd = if (isLast || selected) 20.dp else 6.dp
            )
            val peakPct = WinterMpgDegradationCalculator.resolvePeakLossPct(
                WinterDegradationConfig(powertrain = powertrain, stateCode = gasPriceStateCode)
            )
            val label = if (peakPct >= WinterMpgDegradationCalculator.ACTIVE_LOSS_DISPLAY_THRESHOLD_PCT) {
                "${powertrain.displayLabel} -${WinterMpgDegradationCalculator.formatEditableLossPct(peakPct)}%"
            } else {
                "${powertrain.displayLabel} 0%"
            }
            Surface(
                shape = shape,
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .expressiveBounceClick(pressedScale = 0.97f) { onSelect(powertrain) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        ),
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun WinterPresetChipsRow(
    customLossText: String,
    onSelectAuto: () -> Unit,
    onSelectPreset: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val parsedValue = customLossText.trim().takeIf { it.isNotEmpty() }?.toFloatOrNull()
    val isAutoSelected = customLossText.isBlank()

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        WinterPresetChip(
            label = "Auto",
            selected = isAutoSelected,
            onClick = onSelectAuto,
            modifier = Modifier.weight(1f)
        )
        WINTER_LOSS_PRESETS.forEach { preset ->
            val selected = parsedValue != null && abs(parsedValue - preset) < 0.05f
            WinterPresetChip(
                label = "${preset.toInt()}%",
                selected = selected,
                onClick = { onSelectPreset(preset) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun WinterPresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = if (selected) {
            ExpressiveThemeTokens.winterContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        contentColor = if (selected) {
            ExpressiveThemeTokens.winterText
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier
            .clip(CircleShape)
            .expressiveBounceClick(pressedScale = 0.94f, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

internal fun formatWinterSettingsSummary(
    powertrain: ComparisonPowertrain,
    customPeakLossPct: Float?,
    gasPriceStateCode: String?,
    winterAdjustmentEnabled: Boolean
): String {
    if (!winterAdjustmentEnabled) {
        return "Off · Using rated EPA MPG"
    }
    val effectivePeakPct = WinterMpgDegradationCalculator.resolvePeakLossPct(
        WinterDegradationConfig(
            powertrain = powertrain,
            stateCode = gasPriceStateCode,
            customPeakLossPct = customPeakLossPct
        )
    )
    val pctStr = WinterMpgDegradationCalculator.formatEditableLossPct(effectivePeakPct)
    return if (customPeakLossPct != null) {
        "${powertrain.displayLabel} · Custom (-$pctStr% peak)"
    } else {
        "${powertrain.displayLabel} (-$pctStr% peak)"
    }
}

internal fun formatJanPreviewMpg(
    ratedMpg: Float,
    powertrain: ComparisonPowertrain,
    gasPriceStateCode: String?,
    customPeakLossPct: Float?
): String {
    val janMpg = WinterMpgDegradationCalculator.effectiveMpgForDate(
        ratedMpg = ratedMpg,
        date = LocalDate.of(2026, 1, 15),
        config = WinterDegradationConfig(
            powertrain = powertrain,
            stateCode = gasPriceStateCode,
            customPeakLossPct = customPeakLossPct,
            enabled = true
        )
    ).toFloat()
    val climateSummary = WinterMpgDegradationCalculator.formatClimateSummary(gasPriceStateCode)
    return "Est. Jan MPG ($climateSummary): ${formatBaselineMpgLabel(janMpg)} from ${formatBaselineMpgLabel(ratedMpg)}"
}
