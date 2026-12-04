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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.gas.UsStateCatalog
import com.example.car_logger.services.OdometerSyncService
import java.util.Locale

@Composable
internal fun LocalGasPriceSettingsSection(
    state: LocalGasPriceSettingsState,
    onOpenApiKeyDialog: () -> Unit,
    onOpenStatePicker: () -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasError = isLocalGasPriceErrorStatus(state.lastSyncStatus)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SettingsSectionHeader(title = "Local gas price")
        SettingsGroupCard {
            LocalGasPriceStatusRow(
                state = state,
                hasError = hasError,
                onSyncNow = onSyncNow
            )
            SettingsItemDivider()
            SettingsRowItem(
                icon = Icons.Filled.Key,
                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                title = "OilPriceAPI key",
                subtitle = maskOilPriceApiKey(state.oilPriceApiKey),
                onClick = onOpenApiKeyDialog,
                trailing = {
                    IconButton(onClick = onOpenApiKeyDialog) {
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
                onClick = onOpenStatePicker,
                trailing = {
                    IconButton(onClick = onOpenStatePicker) {
                        Icon(Icons.Filled.Edit, contentDescription = "Select U.S. state")
                    }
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
                        if (hasError) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.primaryContainer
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

internal fun isLocalGasPriceErrorStatus(status: String?): Boolean {
    if (status.isNullOrBlank()) return false
    return status.contains("error", ignoreCase = true) ||
        status.contains("failed", ignoreCase = true) ||
        status.contains("rate limited", ignoreCase = true) ||
        status.contains("401") ||
        status.contains("402") ||
        status.contains("429")
}

internal fun formatLocalGasPriceSyncSubtitle(
    state: LocalGasPriceSettingsState,
    nowMs: Long = System.currentTimeMillis()
): String {
    val parts = mutableListOf<String>()
    val price = state.latestPricePerGallon
    if (price != null) {
        val formattedPrice = String.format(Locale.US, "$%.2f/gal", price)
        val dateSuffix = state.latestSnapshotDateIso?.let { " ($it)" }.orEmpty()
        parts.add("$formattedPrice$dateSuffix")
    }
    val relTime = OdometerSyncService.formatRelativeTime(state.lastSyncTimeMs.takeIf { it > 0L }, nowMs)
    val status = state.lastSyncStatus?.trim()?.takeIf { it.isNotEmpty() }
    when {
        relTime != null && status != null -> parts.add("$status • $relTime")
        status != null -> parts.add(status)
        relTime != null -> parts.add("Synced $relTime")
    }
    if (parts.isEmpty()) {
        return when {
            state.oilPriceApiKey.isBlank() && state.stateCode.isNullOrBlank() ->
                "Add OilPriceAPI key & select state"
            state.oilPriceApiKey.isBlank() -> "Add OilPriceAPI key to enable sync"
            state.stateCode.isNullOrBlank() -> "Select a U.S. state to enable sync"
            else -> "Ready • Daily sync at 7:00 AM"
        }
    }
    if (state.useCustomGasPrice) {
        parts.add("Custom override active")
    }
    return parts.joinToString(" • ")
}
