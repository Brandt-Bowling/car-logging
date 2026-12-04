package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.data.insights.GasPriceResolver
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.ui.screens.home.tabs.settings.GasPriceStatePickerDialog
import com.example.car_logger.ui.screens.home.tabs.settings.isLocalGasPriceErrorStatus
import com.example.car_logger.ui.theme.AmberUrgent
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val snapshotDateFormatter = DateTimeFormatter.ofPattern("M/d", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalGasPriceSheet(
    state: InsightsUiState,
    onDismiss: () -> Unit,
    onSelectStateCode: (String) -> Unit,
    onSetUseCustomGasPrice: (Boolean) -> Unit,
    onSaveCustomGasPrice: (Float) -> Unit,
    onSyncGasPriceNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isCustomMode by remember(state.useCustomGasPrice) { mutableStateOf(state.useCustomGasPrice) }
    var showStatePicker by remember { mutableStateOf(false) }
    var customPriceText by remember(state.gasPrice) {
        mutableStateOf(String.format(Locale.US, "%.2f", state.gasPrice))
    }
    var customPriceError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LocalGasPriceSheetHeader(state = state)

            LocalGasPriceModeToggle(
                isCustomMode = isCustomMode,
                onSelectAuto = {
                    isCustomMode = false
                    customPriceError = null
                    if (state.useCustomGasPrice) {
                        onSetUseCustomGasPrice(false)
                    }
                },
                onSelectCustom = {
                    isCustomMode = true
                }
            )

            if (!isCustomMode) {
                AutoDailyGasPriceContent(
                    state = state,
                    onOpenStatePicker = { showStatePicker = true },
                    onSyncGasPriceNow = onSyncGasPriceNow
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Done")
                    }
                }
            } else {
                CustomFixedGasPriceContent(
                    priceText = customPriceText,
                    priceError = customPriceError,
                    onPriceChange = {
                        customPriceText = it
                        customPriceError = null
                    },
                    onCancel = onDismiss,
                    onSave = {
                        val parsed = customPriceText.toFloatOrNull()
                        if (parsed == null || parsed <= 0f) {
                            customPriceError = "Enter a price above $0"
                        } else {
                            onSaveCustomGasPrice(parsed)
                        }
                    }
                )
            }
        }

        if (showStatePicker) {
            GasPriceStatePickerDialog(
                selectedCode = state.gasPriceStateCode,
                onDismiss = { showStatePicker = false },
                onSelectState = { code ->
                    onSelectStateCode(code)
                    showStatePicker = false
                }
            )
        }
    }
}

@Composable
private fun LocalGasPriceSheetHeader(
    state: InsightsUiState,
    modifier: Modifier = Modifier
) {
    val effectiveText = String.format(Locale.US, "$%.2f/gal", state.effectiveGasPrice)
    val subtitle = GasComparisonDisplayFormatter.formatLocalGasPriceChipSubtitle(
        areaLabel = state.gasPriceAreaLabel,
        isStale = state.gasPriceIsStale,
        asOfDateIso = state.gasPriceAsOfDateIso
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Local gas price",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.gasPriceIsStale) AmberUrgent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            Text(
                text = effectiveText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun LocalGasPriceModeToggle(
    isCustomMode: Boolean,
    onSelectAuto: () -> Unit,
    onSelectCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = !isCustomMode,
            onClick = onSelectAuto,
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
        ) {
            Text("Auto (Daily)")
        }
        SegmentedButton(
            selected = isCustomMode,
            onClick = onSelectCustom,
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
        ) {
            Text("Custom Fixed")
        }
    }
}

@Composable
private fun AutoDailyGasPriceContent(
    state: InsightsUiState,
    onOpenStatePicker: () -> Unit,
    onSyncGasPriceNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedState = remember(state.gasPriceStateCode) {
        UsStateCatalog.findByCode(state.gasPriceStateCode)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // U.S. State selector
        Surface(
            onClick = onOpenStatePicker,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "U.S. State",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = selectedState?.let { "${it.name} (${it.code})" } ?: "Select a U.S. state",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = "Choose U.S. state",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // OilPriceAPI sync status + manual Refresh
        GasPriceSyncStatusCard(
            state = state,
            onSyncGasPriceNow = onSyncGasPriceNow
        )

        // Compact 7-day Gas Price Snapshots chart
        GasPriceSnapshotsChartCard(
            snapshots = state.recentGasPriceSnapshots
        )
    }
}

@Composable
private fun GasPriceSyncStatusCard(
    state: InsightsUiState,
    onSyncGasPriceNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasError = isLocalGasPriceErrorStatus(state.lastGasPriceSyncStatus)
    val statusText = remember(
        state.oilPriceApiKeyConfigured,
        state.gasPriceIsStale,
        state.gasPriceAsOfDateIso,
        state.lastGasPriceSyncStatus,
        state.lastGasPriceSyncTimeMs,
        state.gasPriceStateCode
    ) {
        buildSyncStatusText(state)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (hasError) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "OilPriceAPI Sync",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        hasError -> MaterialTheme.colorScheme.error
                        !state.oilPriceApiKeyConfigured -> AmberUrgent
                        state.gasPriceIsStale -> AmberUrgent
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            FilledTonalButton(
                onClick = onSyncGasPriceNow,
                enabled = !state.isSyncingGasPrice,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (state.isSyncingGasPrice) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Syncing")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Refresh")
                }
            }
        }
    }
}

private fun buildSyncStatusText(state: InsightsUiState): String {
    if (!state.oilPriceApiKeyConfigured) {
        return "Add your OilPriceAPI key in Settings to enable daily state pricing."
    }
    val parts = mutableListOf<String>()
    if (state.gasPriceIsStale && !state.gasPriceAsOfDateIso.isNullOrBlank()) {
        parts.add("Cached ${GasPriceResolver.formatAsOfDate(state.gasPriceAsOfDateIso)}")
    }
    val status = state.lastGasPriceSyncStatus?.trim()?.takeIf { it.isNotEmpty() }
    val relTime = OdometerSyncService.formatRelativeTime(state.lastGasPriceSyncTimeMs)
    when {
        status != null && relTime != null -> parts.add("$status · $relTime")
        status != null -> parts.add(status)
        relTime != null -> parts.add("Synced $relTime")
    }
    if (parts.isNotEmpty()) {
        return parts.joinToString(" · ")
    }
    return if (state.gasPriceStateCode.isNullOrBlank()) {
        "Select a U.S. state above, then tap Refresh."
    } else {
        "Ready to sync ${state.gasPriceStateCode} daily at 7:00 AM"
    }
}

@Composable
private fun GasPriceSnapshotsChartCard(
    snapshots: List<GasPriceSnapshotEntity>,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (snapshots.isEmpty()) {
                Text(
                    text = "Gas Price Snapshots",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "No daily snapshots recorded yet. Using your stored fallback rate until the first state sync.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val minPrice = snapshots.minOf { it.pricePerGallon }
                val maxPrice = snapshots.maxOf { it.pricePerGallon }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Gas Price Snapshots (${snapshots.size}d)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (maxPrice - minPrice < 0.005) {
                            String.format(Locale.US, "$%.2f/gal", maxPrice)
                        } else {
                            String.format(Locale.US, "$%.2f – $%.2f", minPrice, maxPrice)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                SnapshotSparklineCanvas(
                    snapshots = snapshots,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    snapshots.forEach { snap ->
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = String.format(Locale.US, "$%.2f", snap.pricePerGallon),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                            Text(
                                text = formatShortSnapshotDate(snap.dateIso, snap.epochDay),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SnapshotSparklineCanvas(
    snapshots: List<GasPriceSnapshotEntity>,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val fillTop = lineColor.copy(alpha = 0.25f)
    val fillBottom = lineColor.copy(alpha = 0.0f)

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            if (snapshots.isEmpty()) return@Canvas
            val minP = snapshots.minOf { it.pricePerGallon }
            val maxP = snapshots.maxOf { it.pricePerGallon }
            val range = (maxP - minP).takeIf { it > 0.005 } ?: 0.20
            val padX = size.width / (snapshots.size * 2f)
            val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
            val topPad = 10.dp.toPx()
            val botPad = 10.dp.toPx()
            val usableH = (size.height - topPad - botPad).coerceAtLeast(1f)

            val points = snapshots.mapIndexed { index, snap ->
                val x = if (snapshots.size == 1) {
                    size.width / 2f
                } else {
                    padX + usableW * (index.toFloat() / (snapshots.size - 1).toFloat())
                }
                val normalizedY = if (maxP - minP <= 0.005) {
                    0.5f
                } else {
                    ((snap.pricePerGallon - minP) / range).toFloat().coerceIn(0f, 1f)
                }
                val y = topPad + usableH * (1f - normalizedY)
                Offset(x, y)
            }

            if (points.size >= 2) {
                val linePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        lineTo(points[i].x, points[i].y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(points.last().x, size.height)
                    lineTo(points.first().x, size.height)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(listOf(fillTop, fillBottom))
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            points.forEach { pt ->
                drawCircle(
                    color = lineColor,
                    radius = 4.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}

@Composable
private fun CustomFixedGasPriceContent(
    priceText: String,
    priceError: String?,
    onPriceChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Override daily snapshots with a fixed price until switched back to Auto (Daily).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = priceText,
            onValueChange = onPriceChange,
            label = { Text("Custom gas price") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.AttachMoney,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingIcon = {
                Text(
                    text = "/ gal",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp)
                )
            },
            isError = priceError != null,
            supportingText = priceError?.let { { Text(it) } },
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
                onClick = onCancel,
                modifier = Modifier.expressiveBounceClick()
            ) {
                Text("Cancel")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onSave,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.expressiveBounceClick()
            ) {
                Text("Save")
            }
        }
    }
}

private fun formatShortSnapshotDate(dateIso: String, epochDay: Long): String {
    val parsed = runCatching { LocalDate.parse(dateIso) }.getOrElse { LocalDate.ofEpochDay(epochDay) }
    return parsed.format(snapshotDateFormatter)
}
