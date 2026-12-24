package com.example.car_logger.ui.screens.home.tabs.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.car_logger.services.GeocodedWorkLocation
import java.util.Locale

private val WORK_RADIUS_PRESETS_METERS = listOf(0.25, 0.5, 1.0).map(::milesToMeters)

@Immutable
internal data class WorkLocationDialogCallbacks(
    val onQueryChange: (String) -> Unit = {},
    val onRadiusChange: (Int) -> Unit = {},
    val onSearch: () -> Unit = {},
    val onSelectCandidate: (GeocodedWorkLocation) -> Unit = {},
    val onSave: () -> Unit = {}
)

@Composable
internal fun WorkLocationAddressDialog(
    state: SettingsDialogState.WorkLocation,
    onDismiss: () -> Unit,
    callbacks: WorkLocationDialogCallbacks
) {
    val canSave = !state.isSearching && (state.selectedLocation != null || state.query.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (state.hasSavedLocation) "Edit work location" else "Set work location") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Enter your work address and we'll log free charging when your car is parked there.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = state.query,
                    onValueChange = callbacks.onQueryChange,
                    label = { Text("Work address") },
                    placeholder = { Text("e.g. 123 Main St, City, ST") },
                    maxLines = 2,
                    isError = state.errorMessage != null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { callbacks.onSearch() }),
                    trailingIcon = when {
                        state.isSearching -> {
                            {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                        }
                        state.query.isNotBlank() -> {
                            {
                                IconButton(onClick = callbacks.onSearch) {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = "Look up address"
                                    )
                                }
                            }
                        }
                        else -> null
                    },
                    supportingText = {
                        val text = state.errorMessage
                            ?: state.infoMessage
                            ?: "Street address or workplace name"
                        val color = if (state.errorMessage != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(text = text, color = color)
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (state.selectedLocation == null && state.query.isNotBlank() && !state.isSearching) {
                    FilledTonalButton(
                        onClick = callbacks.onSearch,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Look up address")
                    }
                }

                if (state.candidates.isNotEmpty()) {
                    WorkLocationCandidatesList(
                        candidates = state.candidates,
                        selectedLocation = state.selectedLocation,
                        onSelectCandidate = callbacks.onSelectCandidate
                    )
                } else if (state.selectedLocation != null) {
                    WorkLocationSelectedPreviewCard(
                        location = state.selectedLocation,
                        isLegacyCoordinateOnly = state.isLegacyCoordinateOnly
                    )
                }

                WorkLocationRadiusSelector(
                    radiusMeters = state.radiusMeters,
                    onRadiusChange = callbacks.onRadiusChange
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = callbacks.onSave
            ) {
                Text(if (state.isSearching) "Looking up..." else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun WorkLocationCandidatesList(
    candidates: List<GeocodedWorkLocation>,
    selectedLocation: GeocodedWorkLocation?,
    onSelectCandidate: (GeocodedWorkLocation) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Matching locations",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        candidates.forEach { candidate ->
            val isSelected = selectedLocation == candidate
            Surface(
                onClick = { onSelectCandidate(candidate) },
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = candidate.formattedAddress,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.4f, %.4f",
                                candidate.latitude,
                                candidate.longitude
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isSelected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkLocationSelectedPreviewCard(
    location: GeocodedWorkLocation,
    isLegacyCoordinateOnly: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Work location",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = location.formattedAddress,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            if (!isLegacyCoordinateOnly) {
                Text(
                    text = String.format(
                        Locale.US,
                        "%.4f, %.4f",
                        location.latitude,
                        location.longitude
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WorkLocationRadiusSelector(
    radiusMeters: Int,
    onRadiusChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "How close counts as at work? (${formatGeofenceRadius(radiusMeters)})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            WORK_RADIUS_PRESETS_METERS.forEach { presetMeters ->
                val selected = nearestPresetMeters(radiusMeters, WORK_RADIUS_PRESETS_METERS) == presetMeters
                FilterChip(
                    selected = selected,
                    onClick = { onRadiusChange(presetMeters) },
                    leadingIcon = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        null
                    },
                    label = { Text(formatGeofenceRadius(presetMeters)) }
                )
            }
        }
    }
}
