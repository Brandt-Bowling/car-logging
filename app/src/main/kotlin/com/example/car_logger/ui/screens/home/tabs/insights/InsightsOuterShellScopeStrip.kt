package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.expressiveBounceClick

@Immutable
data class InsightsScopeStripCallbacks(
    val onSelectVehicle: (String?) -> Unit = {}
)

@Immutable
private data class VehicleScopeOption(
    val label: String,
    val carId: String?
)

@Composable
fun InsightsOuterShellScopeStrip(
    headerState: InsightsScopeHeaderState,
    activeCars: List<Car>,
    selectedCarId: String?,
    callbacks: InsightsScopeStripCallbacks,
    modifier: Modifier = Modifier
) {
    if (!headerState.showVehicleFilterRow) return

    val vehicleOptions = remember(activeCars) {
        listOf(VehicleScopeOption(label = "All", carId = null)) +
            activeCars.map { car ->
                VehicleScopeOption(
                    label = car.model.ifBlank { car.displayName },
                    carId = car.id
                )
            }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (headerState.vehicleFilterMode) {
            InsightsVehicleFilterMode.HIDDEN -> Unit
            InsightsVehicleFilterMode.CONNECTED_BUTTON_GROUP -> {
                VehicleScopeConnectedButtonGroup(
                    options = vehicleOptions,
                    selectedCarId = selectedCarId,
                    onSelectVehicle = callbacks.onSelectVehicle,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            InsightsVehicleFilterMode.SCROLLABLE_CHIPS -> {
                VehicleScopeScrollableChips(
                    options = vehicleOptions,
                    selectedCarId = selectedCarId,
                    onSelectVehicle = callbacks.onSelectVehicle
                )
            }
        }
    }
}

@Composable
private fun VehicleScopeConnectedButtonGroup(
    options: List<VehicleScopeOption>,
    selectedCarId: String?,
    onSelectVehicle: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, option ->
            val selected = selectedCarId == option.carId
            val startTarget = if (index == 0 || selected) 24.dp else 6.dp
            val endTarget = if (index == options.lastIndex || selected) 24.dp else 6.dp

            val startRadius by animateDpAsState(
                targetValue = startTarget,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                label = "scope_veh_start_$index"
            )
            val endRadius by animateDpAsState(
                targetValue = endTarget,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                label = "scope_veh_end_$index"
            )
            val bg by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                },
                animationSpec = ExpressiveMotionTokens.ColorSpring,
                label = "scope_veh_bg_$index"
            )
            val fg by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = ExpressiveMotionTokens.ColorSpring,
                label = "scope_veh_fg_$index"
            )

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .expressiveBounceClick { onSelectVehicle(option.carId) },
                shape = RoundedCornerShape(
                    topStart = startRadius,
                    bottomStart = startRadius,
                    topEnd = endRadius,
                    bottomEnd = endRadius
                ),
                color = bg,
                contentColor = fg
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun VehicleScopeScrollableChips(
    options: List<VehicleScopeOption>,
    selectedCarId: String?,
    onSelectVehicle: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val selected = selectedCarId == option.carId
            FilterChip(
                selected = selected,
                onClick = { onSelectVehicle(option.carId) },
                label = {
                    Text(
                        text = option.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            )
        }
    }
}
