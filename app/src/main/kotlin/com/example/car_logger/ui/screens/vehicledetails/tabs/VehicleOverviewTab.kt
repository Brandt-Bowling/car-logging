package com.example.car_logger.ui.screens.vehicledetails.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.VehicleFuelMetrics
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleCostHistory
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleCostHistoryCard
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleHeroCard
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoGrid
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoState
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleTireHealthCard
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.text.NumberFormat
import java.util.Locale

@Composable
fun VehicleOverviewTab(
    car: Car,
    records: List<MaintenanceRecord>,
    filteredRecords: List<MaintenanceRecord>,
    costHistory: VehicleCostHistory,
    bentoState: VehicleInsightsBentoState,
    bentoGranularity: InsightsTimeGranularity,
    onSelectBentoGranularity: (InsightsTimeGranularity) -> Unit,
    activeTire: Tire?,
    searchQuery: String,
    selectedYear: Int?,
    onSearchQueryChange: (String) -> Unit,
    onSelectYear: (Int?) -> Unit,
    onOpenPhotoCustomizer: () -> Unit,
    onEditVinClick: () -> Unit,
    onEditLicensePlateClick: () -> Unit,
    onLogRotationClick: () -> Unit,
    onEditIntervalClick: () -> Unit,
    onInstallNewTireClick: () -> Unit,
    onRecordClick: (MaintenanceRecord) -> Unit,
    onAttachmentClick: (MaintenanceRecord) -> Unit,
    onDeleteRecord: (String) -> Unit,
    modifier: Modifier = Modifier,
    fuelFillUps: List<FuelFillUp> = emptyList(),
    fuelMetrics: VehicleFuelMetrics? = null,
    onLogFuelClick: () -> Unit = {},
    onFuelFillUpClick: (FuelFillUp) -> Unit = {},
    onFuelAttachmentClick: (FuelFillUp) -> Unit = {},
    onDeleteFuelFillUp: (String) -> Unit = {}
) {
    var pendingDeleteFuelId by remember { mutableStateOf<String?>(null) }

    pendingDeleteFuelId?.let { targetId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteFuelId = null },
            title = { Text("Delete fuel fill-up?") },
            text = { Text("This removes the fill-up and any locally attached receipt.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteFuelId = null
                        onDeleteFuelFillUp(targetId)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFuelId = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    val availableYears = remember(records) {
        records.mapNotNull { it.date.take(4).toIntOrNull() }.distinct().sortedDescending()
    }
    val activePeriodMetrics = remember(bentoState, bentoGranularity) {
        bentoState.metricsFor(bentoGranularity)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Hero Vehicle Visual Card with Live Telemetry Ribbon
        item {
            VehicleHeroCard(
                car = car,
                onOpenPhotoCustomizer = onOpenPhotoCustomizer,
                onEditVinClick = onEditVinClick,
                onEditLicensePlateClick = onEditLicensePlateClick,
                dailyRate = activePeriodMetrics.dailyRate.takeIf { activePeriodMetrics.hasOdometerData }
            )
        }

        // 2. 2x2 Micro-Visual Bento Grid + Shared Docked Drawer (Concept C - Variation 1)
        item {
            VehicleInsightsBentoGrid(
                state = bentoState,
                granularity = bentoGranularity,
                onSelectGranularity = onSelectBentoGranularity
            )
        }

        // 3. Combined Tires & Next Rotation Card
        item {
            VehicleTireHealthCard(
                car = car,
                activeTire = activeTire,
                records = records,
                onLogRotationClick = onLogRotationClick,
                onEditIntervalClick = onEditIntervalClick,
                onInstallNewTireClick = onInstallNewTireClick
            )
        }

        // 3. Cost History Card (Per Year & Overall based on logs)
        item {
            VehicleCostHistoryCard(
                costHistory = costHistory,
                selectedYear = selectedYear,
                onSelectYear = onSelectYear
            )
        }

        // 3b. Non-EV Fuel Summary & History
        if (!car.isEv) {
            item {
                VehicleFuelSummaryCard(
                    fuelMetrics = fuelMetrics,
                    fuelFillUps = fuelFillUps,
                    onLogFuelClick = onLogFuelClick,
                    onFuelFillUpClick = onFuelFillUpClick,
                    onFuelAttachmentClick = onFuelAttachmentClick,
                    onRequestDeleteFuelFillUp = { pendingDeleteFuelId = it }
                )
            }
        }

        // 4. Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search service history") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        // 5. Year Filter Chips (if multiple years exist)
        if (availableYears.isNotEmpty()) {
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedYear == null,
                            onClick = { onSelectYear(null) },
                            label = { Text("All years") }
                        )
                    }
                    items(availableYears) { year ->
                        FilterChip(
                            selected = selectedYear == year,
                            onClick = { onSelectYear(if (selectedYear == year) null else year) },
                            label = { Text(year.toString()) }
                        )
                    }
                }
            }
        }

        // 6. Section Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedYear != null) "$selectedYear service history" else "Service history",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${filteredRecords.size} record${if (filteredRecords.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 7. Filtered Records List
        if (filteredRecords.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.Build,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (records.isEmpty()) "No service records yet" else "No matching records",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredRecords, key = { it.id }) { record ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .animateItem(
                            fadeInSpec = ExpressiveMotionTokens.ItemFadeSpring,
                            fadeOutSpec = ExpressiveMotionTokens.ItemFadeSpring,
                            placementSpec = ExpressiveMotionTokens.ItemPlacementSpring
                        )
                        .expressiveBounceClick(pressedScale = 0.98f) { onRecordClick(record) },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = record.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (!record.description.isNullOrBlank()) {
                                Text(
                                    text = record.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = record.date.take(10),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text("•", color = MaterialTheme.colorScheme.outlineVariant)
                                val formattedOdo = "${NumberFormat.getNumberInstance(Locale.US).format(record.odometer)} mi"
                                Text(
                                    text = formattedOdo,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (record.cost != null) {
                                    Text("•", color = MaterialTheme.colorScheme.outlineVariant)
                                    val formattedCost = "$${String.format(Locale.US, "%.2f", record.cost)}"
                                    Text(
                                        text = formattedCost,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        if (record.hasReceiptAttachment) {
                            IconButton(onClick = { onAttachmentClick(record) }) {
                                Icon(
                                    Icons.Filled.AttachFile,
                                    contentDescription = "View receipt",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        IconButton(onClick = { onDeleteRecord(record.id) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom space for M3 Floating Toolbar
        item {
            Spacer(modifier = Modifier.height(96.dp))
        }
    }
}

@Composable
private fun VehicleFuelSummaryCard(
    fuelMetrics: VehicleFuelMetrics?,
    fuelFillUps: List<FuelFillUp>,
    onLogFuelClick: () -> Unit,
    onFuelFillUpClick: (FuelFillUp) -> Unit,
    onFuelAttachmentClick: (FuelFillUp) -> Unit,
    onRequestDeleteFuelFillUp: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.LocalGasStation,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Fuel history",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                FilledTonalButton(onClick = onLogFuelClick) {
                    Text("Log fuel")
                }
            }

            val totalSpend = fuelMetrics?.lifetimeTotalCost ?: fuelFillUps.sumOf { it.totalCost }
            val mpgText = fuelMetrics?.lifetimeMpg?.let {
                String.format(Locale.US, "%.1f MPG", it)
            } ?: "Log 2 full tanks for MPG"
            Text(
                text = "Total fuel: $${String.format(Locale.US, "%.2f", totalSpend)} • $mpgText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (fuelFillUps.isEmpty()) {
                Text(
                    text = "No fuel fill-ups logged yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                fuelFillUps.take(5).forEach { fillUp ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .expressiveBounceClick(pressedScale = 0.98f) { onFuelFillUpClick(fillUp) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = fillUp.stationName?.takeIf { it.isNotBlank() } ?: "Fuel Fill-Up",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val subtitleParts = buildList {
                                    add(fillUp.date.take(10))
                                    add("${String.format(Locale.US, "%.2f", fillUp.gallons)} gal")
                                    add("$${String.format(Locale.US, "%.2f", fillUp.totalCost)}")
                                    if (!fillUp.isFullTank) add("Partial")
                                }
                                Text(
                                    text = subtitleParts.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (fillUp.hasReceiptAttachment) {
                                IconButton(onClick = { onFuelAttachmentClick(fillUp) }) {
                                    Icon(
                                        Icons.Filled.AttachFile,
                                        contentDescription = "View fuel receipt",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(onClick = { onRequestDeleteFuelFillUp(fillUp.id) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete fuel fill-up",
                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
