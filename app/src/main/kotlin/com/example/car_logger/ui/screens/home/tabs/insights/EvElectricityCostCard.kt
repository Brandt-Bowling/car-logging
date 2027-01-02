package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.ElectricityCostData
import com.example.car_logger.ui.screens.home.tabs.insights.ElectricityCostCardCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.electricity.EmptyVenueState
import com.example.car_logger.ui.screens.home.tabs.insights.electricity.ExpressiveChargingSplitButton
import com.example.car_logger.ui.screens.home.tabs.insights.electricity.PopulatedVenueContent
import com.example.car_logger.ui.screens.home.tabs.insights.electricity.VenueConnectedButtonGroup
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import com.example.car_logger.ui.theme.expressiveBounceClick

@Immutable
data class EvElectricityScope(
    val selectedCarId: String?,
    val car1Id: String?,
    val car1Name: String,
    val car2Id: String?,
    val car2Name: String
)

@Composable
fun EvElectricityCostCard(
    data: ElectricityCostData,
    selectedVenue: ChargingVenue,
    onSelectVenue: (ChargingVenue) -> Unit,
    scope: EvElectricityScope,
    isParsingFile: Boolean,
    billCount: Int,
    sessionCount: Int,
    callbacks: ElectricityCostCardCallbacks,
    modifier: Modifier = Modifier
) {
    val workContainerColor = ExpressiveThemeTokens.savingsContainer
    val workContentColor = ExpressiveThemeTokens.savingsAccent

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ChargingCostCardHeader(
                billCount = billCount,
                sessionCount = sessionCount,
                onOpenManageSheet = callbacks.onOpenManageSheet
            )

            VenueConnectedButtonGroup(
                selectedVenue = selectedVenue,
                workContainerColor = workContainerColor,
                workContentColor = workContentColor,
                onSelectVenue = onSelectVenue
            )

            if (isParsingFile) {
                ParsingElectricityFileBanner()
            }

            AnimatedContent(
                targetState = selectedVenue,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "venue_content"
            ) { venue ->
                val hasVenueData = when (venue) {
                    ChargingVenue.HOME -> data.hasHomeData
                    ChargingVenue.WORK -> data.hasWorkData
                    ChargingVenue.PUBLIC -> data.hasPublicData
                }

                if (!hasVenueData) {
                    EmptyVenueState(
                        venue = venue,
                        workAccent = workContentColor,
                        data = data,
                        callbacks = callbacks
                    )
                } else {
                    PopulatedVenueContent(
                        venue = venue,
                        workContainerColor = workContainerColor,
                        workContentColor = workContentColor,
                        data = data,
                        selectedCarId = scope.selectedCarId,
                        car1Id = scope.car1Id,
                        car1Name = scope.car1Name,
                        car2Id = scope.car2Id,
                        car2Name = scope.car2Name,
                        callbacks = callbacks
                    )
                }
            }

            ExpressiveChargingSplitButton(
                onPrimaryAction = callbacks.onOpenManualChargerSheet,
                onUploadChargerUsage = callbacks.onUploadChargerUsage,
                onOpenManualBillSheet = callbacks.onOpenManualBillSheet,
                onSyncWallConnectors = callbacks.onSyncWallConnectors,
                onSyncWorkCharging = callbacks.onSyncWorkCharging,
                onSyncPublicCharging = callbacks.onSyncPublicCharging
            )
        }
    }
}

@Composable
private fun ChargingCostCardHeader(
    billCount: Int,
    sessionCount: Int,
    onOpenManageSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Charging costs",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.expressiveBounceClick { onOpenManageSheet() }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Manage bills and sessions",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                val totalItems = billCount + sessionCount
                Text(
                    text = if (totalItems > 0) "History ($totalItems)" else "History",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ParsingElectricityFileBanner(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Reading your file...",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
            )
        }
    }
}
