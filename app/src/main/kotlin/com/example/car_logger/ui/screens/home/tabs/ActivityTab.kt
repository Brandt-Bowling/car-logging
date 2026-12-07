package com.example.car_logger.ui.screens.home.tabs

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.expressiveBounceClick
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private enum class ActivityTypeFilter(val label: String) {
    ALL("All"),
    SERVICE("Service"),
    FUEL("Fuel")
}

private sealed interface ActivityEntry {
    val key: String
    val carId: String
    val timestampMs: Long
    val odometerSort: Int
    val year: Int?

    data class Service(
        val record: MaintenanceRecord,
        override val timestampMs: Long,
        override val year: Int?
    ) : ActivityEntry {
        override val key: String = "service_${record.id}"
        override val carId: String = record.carId
        override val odometerSort: Int = record.odometer
    }

    data class Fuel(
        val fillUp: FuelFillUp,
        override val year: Int?
    ) : ActivityEntry {
        override val key: String = "fuel_${fillUp.id}"
        override val carId: String = fillUp.carId
        override val timestampMs: Long = fillUp.timestampMs
        override val odometerSort: Int = fillUp.odometer ?: 0
    }
}

@Composable
fun ActivityTab(
    records: List<MaintenanceRecord>,
    cars: List<Car>,
    onRecordClick: (MaintenanceRecord) -> Unit,
    onAttachmentClick: (MaintenanceRecord) -> Unit,
    modifier: Modifier = Modifier,
    fuelFillUps: List<FuelFillUp> = emptyList(),
    onFuelFillUpClick: (FuelFillUp) -> Unit = {},
    onFuelAttachmentClick: (FuelFillUp) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var onlyAttachments by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf(ActivityTypeFilter.ALL) }

    val carMap = remember(cars) { cars.associateBy { it.id } }
    val showTypeFilter = remember(cars, fuelFillUps) {
        fuelFillUps.isNotEmpty() || cars.any { !it.isArchived && !it.isEv }
    }

    val availableYears = remember(records, fuelFillUps) {
        val recordYears = records.mapNotNull { it.date.take(4).toIntOrNull() }
        val fuelYears = fuelFillUps.mapNotNull { it.date.take(4).toIntOrNull() }
        (recordYears + fuelYears).distinct().sortedDescending()
    }

    val unifiedEntries = remember(records, fuelFillUps) {
        val zoneId = ZoneId.systemDefault()
        val serviceEntries = records.map { rec ->
            val ts = try {
                LocalDate.parse(rec.date.take(10)).atStartOfDay(zoneId).toInstant().toEpochMilli()
            } catch (_: Exception) {
                0L
            }
            ActivityEntry.Service(rec, ts, rec.date.take(4).toIntOrNull())
        }
        val fuelEntries = fuelFillUps.map { fill ->
            ActivityEntry.Fuel(fill, fill.date.take(4).toIntOrNull())
        }
        (serviceEntries + fuelEntries).sortedWith(
            compareByDescending<ActivityEntry> { it.timestampMs }
                .thenByDescending { it.odometerSort }
        )
    }

    val filteredEntries = remember(unifiedEntries, searchQuery, selectedYear, onlyAttachments, typeFilter) {
        unifiedEntries.filter { entry ->
            val matchesType = when (typeFilter) {
                ActivityTypeFilter.ALL -> true
                ActivityTypeFilter.SERVICE -> entry is ActivityEntry.Service
                ActivityTypeFilter.FUEL -> entry is ActivityEntry.Fuel
            }
            val matchesYear = selectedYear == null || entry.year == selectedYear
            val matchesDetails = when (entry) {
                is ActivityEntry.Service -> {
                    val rec = entry.record
                    val matchesSearch = searchQuery.isBlank() ||
                        rec.title.contains(searchQuery, ignoreCase = true) ||
                        rec.description?.contains(searchQuery, ignoreCase = true) == true
                    val matchesAttachment = !onlyAttachments || rec.hasReceiptAttachment
                    matchesSearch && matchesAttachment
                }
                is ActivityEntry.Fuel -> {
                    val fill = entry.fillUp
                    val matchesSearch = searchQuery.isBlank() ||
                        "fuel fill-up".contains(searchQuery, ignoreCase = true) ||
                        fill.stationName?.contains(searchQuery, ignoreCase = true) == true ||
                        fill.notes?.contains(searchQuery, ignoreCase = true) == true
                    val matchesAttachment = !onlyAttachments || fill.hasReceiptAttachment
                    matchesSearch && matchesAttachment
                }
            }
            matchesType && matchesYear && matchesDetails
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search service & fuel history") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear")
                    }
                }
            },
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            singleLine = true
        )

        // Filter chips row
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showTypeFilter) {
                items(ActivityTypeFilter.entries) { filter ->
                    FilterChip(
                        selected = typeFilter == filter,
                        onClick = { typeFilter = filter },
                        label = { Text(filter.label) }
                    )
                }
            }
            item {
                FilterChip(
                    selected = selectedYear == null,
                    onClick = { selectedYear = null },
                    label = { Text("All years") }
                )
            }
            items(availableYears) { year ->
                FilterChip(
                    selected = selectedYear == year,
                    onClick = { selectedYear = if (selectedYear == year) null else year },
                    label = { Text(year.toString()) }
                )
            }
            item {
                FilterChip(
                    selected = onlyAttachments,
                    onClick = { onlyAttachments = !onlyAttachments },
                    label = { Text("With receipt") },
                    leadingIcon = {
                        Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (filteredEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No activity entries found",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredEntries, key = { it.key }) { entry ->
                    val car = carMap[entry.carId]
                    val itemModifier = Modifier.animateItem(
                        fadeInSpec = ExpressiveMotionTokens.ItemFadeSpring,
                        fadeOutSpec = ExpressiveMotionTokens.ItemFadeSpring,
                        placementSpec = ExpressiveMotionTokens.ItemPlacementSpring
                    )
                    when (entry) {
                        is ActivityEntry.Service -> RecordListItem(
                            record = entry.record,
                            car = car,
                            onClick = { onRecordClick(entry.record) },
                            onAttachmentClick = { onAttachmentClick(entry.record) },
                            modifier = itemModifier
                        )
                        is ActivityEntry.Fuel -> FuelFillUpListItem(
                            fillUp = entry.fillUp,
                            car = car,
                            onClick = { onFuelFillUpClick(entry.fillUp) },
                            onAttachmentClick = { onFuelAttachmentClick(entry.fillUp) },
                            modifier = itemModifier
                        )
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(80.dp))
                }
            }
        }
    }
}

@Composable
fun RecordListItem(
    record: MaintenanceRecord,
    car: Car?,
    onClick: () -> Unit,
    onAttachmentClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .expressiveBounceClick(pressedScale = 0.98f, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = record.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (car != null) {
                    Text(
                        text = "${car.year} ${car.make} ${car.model}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val formattedDate = record.date.take(10)
                    Text(
                        text = formattedDate,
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
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Attachment icon button if present
            if (record.hasReceiptAttachment) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier
                        .size(36.dp)
                        .clickable(onClick = onAttachmentClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.AttachFile,
                            contentDescription = "View receipt",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FuelFillUpListItem(
    fillUp: FuelFillUp,
    car: Car?,
    onClick: () -> Unit,
    onAttachmentClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .expressiveBounceClick(pressedScale = 0.98f, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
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
            Icon(
                imageVector = Icons.Filled.LocalGasStation,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val heading = if (!fillUp.stationName.isNullOrBlank()) {
                    "${fillUp.stationName} • Fuel Fill-Up"
                } else {
                    "Fuel Fill-Up"
                }
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (car != null) {
                    Text(
                        text = "${car.year} ${car.make} ${car.model}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                val details = buildList {
                    add(fillUp.date.take(10))
                    add("${String.format(Locale.US, "%.2f", fillUp.gallons)} gal")
                    fillUp.odometer?.let { odo ->
                        add("${NumberFormat.getNumberInstance(Locale.US).format(odo)} mi")
                    }
                    add("$${String.format(Locale.US, "%.2f", fillUp.totalCost)}")
                    if (!fillUp.isFullTank) {
                        add("Partial")
                    }
                }
                Text(
                    text = details.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (fillUp.hasReceiptAttachment) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier
                        .size(36.dp)
                        .clickable(onClick = onAttachmentClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.AttachFile,
                            contentDescription = "View fuel receipt",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
