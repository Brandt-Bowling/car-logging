package com.example.car_logger.ui.screens.home.tabs.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.insights.formatBaselineMpgLabel
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GasPriceSyncStatusDisplay
import com.example.car_logger.ui.theme.ExpressiveThemeTokens

@Immutable
internal data class LocalGasPriceSettingsCallbacks(
    val onOpenApiKeyDialog: () -> Unit = {},
    val onOpenStatePicker: () -> Unit = {},
    val onOpenFallbackBaselineMpgDialog: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onToggleWinterMpgAdjustment: (Boolean) -> Unit = {}
)

@Composable
internal fun LocalGasPriceSettingsSection(
    state: LocalGasPriceSettingsState,
    callbacks: LocalGasPriceSettingsCallbacks,
    modifier: Modifier = Modifier
) {
    val hasError = GasPriceSyncService.isErrorSyncStatus(state.lastSyncStatus)
    val winterSubtitle = WinterMpgDegradationCalculator.formatSettingsSubtitle(
        enabled = state.winterMpgAdjustmentEnabled,
        stateCode = state.stateCode
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SettingsSectionHeader(title = "Local gas price")
        SettingsGroupCard {
            LocalGasPriceStatusRow(
                state = state,
                hasError = hasError,
                onSyncNow = callbacks.onSyncNow
            )
            SettingsItemDivider()
            SettingsRowItem(
                icon = Icons.Filled.Key,
                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                title = "OilPriceAPI key",
                subtitle = maskOilPriceApiKey(state.oilPriceApiKey),
                onClick = callbacks.onOpenApiKeyDialog,
                trailing = {
                    IconButton(onClick = callbacks.onOpenApiKeyDialog) {
                        Icon(Icons.Filled.Key, contentDescription = "Configure OilPriceAPI key")
                    }
                }
            )
            SettingsItemDivider()
            SettingsRowItem(
                icon = Icons.Filled.LocationOn,
                iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                title = "U.S. state",
                subtitle = formatSelectedStateSubtitle(state.stateCode),
                onClick = callbacks.onOpenStatePicker,
                trailing = {
                    IconButton(onClick = callbacks.onOpenStatePicker) {
                        Icon(Icons.Filled.Edit, contentDescription = "Select U.S. state")
                    }
                }
            )
            SettingsItemDivider()
            SettingsRowItem(
                icon = Icons.Filled.DirectionsCar,
                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                title = "Fallback Baseline MPG",
                subtitle = "${formatBaselineMpgLabel(state.fallbackBaselineMpg)} • Used when no comparison vehicle is assigned",
                onClick = callbacks.onOpenFallbackBaselineMpgDialog,
                trailing = {
                    IconButton(onClick = callbacks.onOpenFallbackBaselineMpgDialog) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit fallback baseline MPG")
                    }
                }
            )
            SettingsItemDivider()
            SettingsRowItem(
                icon = Icons.Rounded.AcUnit,
                iconContainerColor = if (state.winterMpgAdjustmentEnabled) {
                    ExpressiveThemeTokens.winterContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                iconTint = if (state.winterMpgAdjustmentEnabled) {
                    ExpressiveThemeTokens.winterAccent
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                title = "Winter MPG adjustment",
                subtitle = winterSubtitle,
                onClick = { callbacks.onToggleWinterMpgAdjustment(!state.winterMpgAdjustmentEnabled) },
                trailing = {
                    Switch(
                        checked = state.winterMpgAdjustmentEnabled,
                        onCheckedChange = callbacks.onToggleWinterMpgAdjustment
                    )
                }
            )
        }
    }
}

@Composable
private fun LocalGasPriceStatusRow(
    state: LocalGasPriceSettingsState,
    hasError: Boolean,
    onSyncNow: () -> Unit
) {
    val syncSubtitle = formatLocalGasPriceSyncSubtitle(state)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (hasError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.LocalGasStation,
                    contentDescription = null,
                    tint = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = "Daily gas price sync",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = syncSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        hasError -> MaterialTheme.colorScheme.error
                        state.latestPricePerGallon != null -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        FilledTonalButton(
            onClick = onSyncNow,
            enabled = !state.isSyncing,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            if (state.isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(if (state.isSyncing) "Syncing" else "Sync Now")
        }
    }
}

internal fun maskOilPriceApiKey(apiKey: String): String {
    val trimmed = apiKey.trim()
    if (trimmed.isEmpty()) return "Not set up"
    return if (trimmed.length <= 4) {
        "••••"
    } else {
        "••••${trimmed.takeLast(4)}"
    }
}

internal fun formatSelectedStateSubtitle(stateCode: String?): String {
    val state = UsStateCatalog.findByCode(stateCode) ?: return "Select a U.S. state"
    return "${state.name} (${state.code})"
}

internal fun formatLocalGasPriceSyncSubtitle(
    state: LocalGasPriceSettingsState,
    nowMs: Long = System.currentTimeMillis()
): String = GasPriceSyncService.formatSyncStatusSubtitle(
    display = GasPriceSyncStatusDisplay(
        oilPriceApiKeyConfigured = state.oilPriceApiKey.isNotBlank(),
        stateCode = state.stateCode,
        lastSyncTimeMs = state.lastSyncTimeMs,
        lastSyncStatus = state.lastSyncStatus,
        latestPricePerGallon = state.latestPricePerGallon,
        latestSnapshotDateIso = state.latestSnapshotDateIso,
        useCustomGasPrice = state.useCustomGasPrice,
        separator = " • "
    ),
    nowMs = nowMs
)
