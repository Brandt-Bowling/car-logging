package com.example.car_logger.ui.screens.home.tabs.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.car_logger.data.activity.resolveChargerSourceLabel
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.insights.ElectricityCostData
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.PeriodChargingLogItem
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.ui.components.charging.EditChargingCostDialog
import com.example.car_logger.ui.components.charging.ReassignChargingVenueDialog
import com.example.car_logger.ui.components.charging.chargingVenueUiStyle
import com.example.car_logger.ui.components.charging.formatChargingKwh
import com.example.car_logger.ui.components.charging.formatChargingSessionTimestamp
import com.example.car_logger.ui.components.rememberAppModalSheetState
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.util.Locale

@Immutable
data class PeriodChargingLogsWindow(
    val granularity: InsightsTimeGranularity,
    val periodText: String,
    val canGoPrevious: Boolean,
    val canGoNext: Boolean
)

@Immutable
data class PeriodChargingLogsCallbacks(
    val onPreviousPeriod: () -> Unit,
    val onNextPeriod: () -> Unit,
    val onDeleteSession: (String) -> Unit,
    val onReassignSession: (String, ChargingVenue) -> Unit = { _, _ -> },
    val onUpdateSessionCost: (String, Double) -> Unit = { _, _ -> },
    val onOpenAddCharger: () -> Unit,
    val onOpenAllHistory: () -> Unit,
    val onDismiss: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodChargingLogsSheet(
    venue: ChargingVenue,
    data: ElectricityCostData,
    window: PeriodChargingLogsWindow,
    selectedCarId: String?,
    cars: List<Car>,
    callbacks: PeriodChargingLogsCallbacks,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberAppModalSheetState(skipPartiallyExpanded = false)
    val topInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    val topClearance = maxOf(topInset + 8.dp, 72.dp)
    val workAccentColor = ExpressiveThemeTokens.savingsAccent

    val isHome = venue == ChargingVenue.HOME
    val isWork = venue == ChargingVenue.WORK
    val isPublic = venue == ChargingVenue.PUBLIC

    val logs = when (venue) {
        ChargingVenue.HOME -> data.homePeriodLogs
        ChargingVenue.WORK -> data.workPeriodLogs
        ChargingVenue.PUBLIC -> data.publicPeriodLogs
    }
    val totalCost = when (venue) {
        ChargingVenue.HOME -> data.homeTotalCost
        ChargingVenue.WORK -> 0.0
        ChargingVenue.PUBLIC -> data.publicTotalCost
    }
    val totalKwh = when (venue) {
        ChargingVenue.HOME -> data.homeTotalKwh
        ChargingVenue.WORK -> data.workTotalKwh
        ChargingVenue.PUBLIC -> data.publicTotalKwh
    }
    val sessionCount = when (venue) {
        ChargingVenue.HOME -> data.homeSessionCount
        ChargingVenue.WORK -> data.workSessionCount
        ChargingVenue.PUBLIC -> data.publicSessionCount
    }
    val effectiveRate = when (venue) {
        ChargingVenue.HOME -> data.homeEffectiveRate
        ChargingVenue.WORK -> 0.0
        ChargingVenue.PUBLIC -> data.publicEffectiveRate
    }
    val rateSourceLabel = when (venue) {
        ChargingVenue.HOME -> data.homeRateSourceLabel
        ChargingVenue.WORK -> "Free workplace"
        ChargingVenue.PUBLIC -> data.publicRateSourceLabel
    }

    var sessionPendingCostEdit by remember { mutableStateOf<ChargingSessionEntity?>(null) }
    var sessionPendingReassign by remember { mutableStateOf<ChargingSessionEntity?>(null) }

    val carNameById = remember(cars) {
        cars.associate { it.id to it.model.ifBlank { it.displayName } }
    }
    val selectedVehicleLabel = remember(selectedCarId, carNameById) {
        selectedCarId?.let { carNameById[it] } ?: "All vehicles"
    }

    val venueStyle = chargingVenueUiStyle(venue)
    val bannerBg = venueStyle.bannerBg
    val bannerAccent = venueStyle.bannerAccent

    sessionPendingCostEdit?.let { target ->
        EditChargingCostDialog(
            session = target,
            onSave = { cost ->
                callbacks.onUpdateSessionCost(target.id, cost)
                sessionPendingCostEdit = null
            },
            onDismiss = { sessionPendingCostEdit = null }
        )
    }

    sessionPendingReassign?.let { target ->
        ReassignChargingVenueDialog(
            session = target,
            onReassign = { newVenue ->
                callbacks.onReassignSession(target.id, newVenue)
                sessionPendingReassign = null
            },
            onDismiss = { sessionPendingReassign = null }
        )
    }

    ModalBottomSheet(
        onDismissRequest = callbacks.onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        modifier = modifier.padding(top = topClearance)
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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = bannerBg
                ) {
                    Icon(
                        imageVector = venueStyle.icon,
                        contentDescription = null,
                        tint = bannerAccent,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = venue.label,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = selectedVehicleLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Inline Period Switcher
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = callbacks.onPreviousPeriod,
                        enabled = window.canGoPrevious
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = "Previous period"
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Text(
                            text = "${window.granularity.label} · ${window.periodText}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    IconButton(
                        onClick = callbacks.onNextPeriod,
                        enabled = window.canGoNext
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Next period"
                        )
                    }
                }
            }

            // Period Summary Banner
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = bannerBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "PERIOD TOTAL",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = bannerAccent
                        )
                        Text(
                            text = String.format(Locale.US, "$%.2f", totalCost),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val countLabel = if (sessionCount == 1) "1 session" else "$sessionCount sessions"
                        Text(
                            text = "${formatChargingKwh(totalKwh)} kWh · $countLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (isWork) {
                            Text(
                                text = "~$${String.format(Locale.US, "%.2f", data.workAvoidedHomeCost)}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = bannerAccent
                            )
                            Text(
                                text = "saved vs. home",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = if (effectiveRate > 0.0) {
                                    String.format(Locale.US, "$%.3f / kWh", effectiveRate) +
                                        if (isHome && data.homeIsEstimatedRate) " (est.)" else ""
                                } else {
                                    "— / kWh"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = rateSourceLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Filtered Charging Sessions List or Empty State
            if (logs.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "No ${venue.shortLabel.lowercase(Locale.US)} charging in ${window.periodText}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (selectedCarId != null) {
                                "Try another period, switch vehicles, or view all history."
                            } else {
                                "Try another period, add a session, or view all history."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = callbacks.onOpenAddCharger,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.expressiveBounceClick()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add charging")
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    logs.forEach { item ->
                        PeriodChargingLogRow(
                            item = item,
                            venue = venue,
                            workAccentColor = workAccentColor,
                            carNameById = carNameById,
                            onEditCost = if (isPublic && item.session.directCost == null) {
                                { sessionPendingCostEdit = item.session }
                            } else {
                                null
                            },
                            onReassign = { sessionPendingReassign = item.session },
                            onDelete = { callbacks.onDeleteSession(item.session.id) }
                        )
                    }
                }
            }

            // Bottom Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = callbacks.onOpenAllHistory,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .expressiveBounceClick()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "All history",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = callbacks.onDismiss,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .expressiveBounceClick()
                ) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
private fun PeriodChargingLogRow(
    item: PeriodChargingLogItem,
    venue: ChargingVenue,
    workAccentColor: Color,
    carNameById: Map<String, String>,
    onEditCost: (() -> Unit)?,
    onReassign: () -> Unit,
    onDelete: () -> Unit
) {
    val session = item.session
    val isHome = venue == ChargingVenue.HOME
    val isWork = venue == ChargingVenue.WORK
    val dateLabel = remember(session.startDateMs, session.endDateMs, session.isSummary) {
        formatChargingSessionTimestamp(session, includeYear = false)
    }
    val vehicleLabel = when {
        session.carId == null && item.isSharedSplit -> "All vehicles (split)"
        session.carId == null -> "All vehicles"
        else -> carNameById[session.carId] ?: "Vehicle"
    }
    val sourceTag = resolveChargerSourceLabel(session)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = buildString {
                        append(dateLabel)
                        if (item.isProratedSummary) {
                            append(" · Prorated")
                        } else if (session.isSummary) {
                            append(" · Summary")
                        }
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = buildString {
                        append("${formatChargingKwh(item.attributedKwh)} kWh")
                        if (item.isSharedSplit || item.isProratedSummary) {
                            append(" (of ${formatChargingKwh(session.kwh)} kWh)")
                        }
                        if (isWork) {
                            append(" · Free")
                            if (item.avoidedHomeCost > 0.0) {
                                append(" · ~$${String.format(Locale.US, "%.2f", item.avoidedHomeCost)} saved")
                            }
                        } else if (venue == ChargingVenue.PUBLIC && session.directCost == null) {
                            append(" · Cost pending")
                        } else {
                            append(" · $${String.format(Locale.US, "%.2f", item.attributedCost)}")
                            if (isHome && item.isEstimatedRate) {
                                append(" est.")
                            }
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isWork) workAccentColor else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = buildString {
                        append(vehicleLabel)
                        if (!isWork && item.effectiveRate > 0.0) {
                            append(" · @$${String.format(Locale.US, "%.3f", item.effectiveRate)}/kWh")
                        }
                        if (!sourceTag.isNullOrBlank()) {
                            append(" · $sourceTag")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onEditCost != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .expressiveBounceClick { onEditCost() }
                ) {
                    Text(
                        text = "Set cost",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            IconButton(onClick = onReassign) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = "Move to another charging category",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete charging session",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
