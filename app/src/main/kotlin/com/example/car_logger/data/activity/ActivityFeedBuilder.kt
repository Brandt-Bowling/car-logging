package com.example.car_logger.data.activity

import com.example.car_logger.data.insights.FuelFillUpCalculator
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.ElectricityImportParser
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

object ActivityFeedBuilder {

    fun build(
        input: ActivityFeedInput,
        filter: ActivityFeedFilter = ActivityFeedFilter(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ActivityFeedResult {
        val carMap = input.cars.associateBy { it.id }
        val allGarageItems = buildAllItems(input, zoneId)
        val selectableCars = resolveSelectableCars(input.cars, allGarageItems)
        val effectiveCarId = if (filter.strictCarScope) {
            filter.selectedCarId
        } else {
            val selectableIds = selectableCars.mapTo(HashSet()) { it.id }
            filter.selectedCarId?.takeIf { it in selectableIds }
        }
        val selectedCar = effectiveCarId?.let { carMap[it] }
        val sharedChargingEvIds = resolveSharedChargingEvIds(input.cars)

        val scopedItems = scopeItemsToCar(allGarageItems, effectiveCarId, sharedChargingEvIds)
        val scopedCars = selectedCar?.let { listOf(it) } ?: selectableCars
        val availableCategories = resolveAvailableCategories(scopedItems, scopedCars)
        val effectiveCategory = if (filter.category in availableCategories) filter.category else ActivityCategory.ALL
        val availableYears = scopedItems.mapNotNull { it.year }.distinct().sortedDescending()
        val effectiveYear = filter.selectedYear?.takeIf { it in availableYears }
        val trimmedQuery = filter.searchQuery.trim()
        val effectiveFilter = filter.copy(
            selectedCarId = effectiveCarId,
            category = effectiveCategory,
            selectedYear = effectiveYear,
            searchQuery = trimmedQuery
        )

        val filteredItems = scopedItems.filter { item ->
            matchesFilter(item, carMap[item.carId], effectiveFilter)
        }

        return ActivityFeedResult(
            allItems = scopedItems,
            filteredItems = filteredItems,
            selectableCars = selectableCars,
            effectiveSelectedCarId = effectiveCarId,
            availableCategories = availableCategories,
            effectiveCategory = effectiveCategory,
            availableYears = availableYears,
            effectiveSelectedYear = effectiveYear,
            hasAnyAttachments = scopedItems.any { it.hasAttachment }
        )
    }

    /**
     * Returns EV IDs eligible to receive unassigned **Shared Charger Usage** under ADR-0002
     * (active EVs, falling back to archived EVs only when the entire garage is archived).
     */
    fun resolveSharedChargingEvIds(cars: List<Car>): Set<String> = InsightsCalculationEngine.resolveActiveCars(cars)
        .asSequence()
        .filter { it.isEv }
        .map { it.id }
        .toSet()

    private fun buildAllItems(
        input: ActivityFeedInput,
        zoneId: ZoneId
    ): List<CarActivityItem> {
        val serviceItems = input.records.map { record ->
            val localDate = ElectricityImportParser.parseDateToLocalDate(record.date)
            val ts = localDate?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli()
                ?: FuelFillUpCalculator.parseIsoDateToEpochMs(record.date, zoneId, fallbackMs = 0L)
            val year = localDate?.year ?: record.date.take(4).toIntOrNull()
            CarActivityItem.Service(record = record, timestampMs = ts, year = year)
        }
        val fuelItems = input.fuelFillUps.map { fillUp ->
            val year = fillUp.date.take(4).toIntOrNull()
                ?: Instant.ofEpochMilli(fillUp.timestampMs).atZone(zoneId).year
            CarActivityItem.Fuel(fillUp = fillUp, year = year)
        }
        val chargingItems = input.chargingSessions.map { session ->
            val sortTs = if (session.isSummary) maxOf(session.startDateMs, session.endDateMs) else session.startDateMs
            val year = Instant.ofEpochMilli(sortTs).atZone(zoneId).year
            val costResolution = ChargingSessionCostResolver.resolve(
                session = session,
                utilityBills = input.utilityBills,
                defaultElectricityRate = input.defaultElectricityRate,
                useCustomElectricityRate = input.useCustomElectricityRate,
                zoneId = zoneId
            )
            CarActivityItem.Charging(
                session = session,
                costResolution = costResolution,
                timestampMs = sortTs,
                year = year
            )
        }
        val tireItems = input.tires
            .filterNot { tire -> tire.dateInstalled.isBlank() || tire.isDefaultRotationPlaceholder() }
            .map { tire ->
                val localDate = ElectricityImportParser.parseDateToLocalDate(tire.dateInstalled)
                val ts = localDate?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli()
                    ?: FuelFillUpCalculator.parseIsoDateToEpochMs(tire.dateInstalled, zoneId, fallbackMs = 0L)
                val year = localDate?.year ?: tire.dateInstalled.take(4).toIntOrNull()
                CarActivityItem.TireInstall(tire = tire, timestampMs = ts, year = year)
            }
        val odometerItems = buildOdometerItems(input.odometerLogs, zoneId)

        return (serviceItems + fuelItems + chargingItems + tireItems + odometerItems).sortedWith(
            compareByDescending<CarActivityItem> { it.timestampMs }
                .thenByDescending { it.odometerSort }
                .thenByDescending { it.key }
        )
    }

    private fun buildOdometerItems(
        logs: List<OdometerLogEntity>,
        zoneId: ZoneId
    ): List<CarActivityItem.OdometerUpdate> {
        val baselineLogsByCar = logs
            .filter { log -> log.odometer > 0 && log.isTelemetryOrMileageBaseline() }
            .groupBy { it.carId }

        val result = mutableListOf<CarActivityItem.OdometerUpdate>()
        baselineLogsByCar.values.forEach { carLogs ->
            val sorted = carLogs.sortedWith(
                compareBy<OdometerLogEntity> { it.timestamp }
                    .thenBy { it.odometer }
                    .thenBy { it.id }
            )
            var previousOdometer: Int? = null
            sorted.forEach { log ->
                val delta = previousOdometer?.let { prev -> (log.odometer - prev).takeIf { it > 0 } }
                previousOdometer = log.odometer
                if (!log.isFuelFillUpLog()) {
                    val kind = when (log.source.uppercase(Locale.US)) {
                        OdometerLogEntity.SOURCE_MANUAL -> OdometerLogKind.MANUAL
                        OdometerLogEntity.SOURCE_TESLA -> OdometerLogKind.TESLA
                        OdometerLogEntity.SOURCE_SMARTCAR -> OdometerLogKind.SMARTCAR
                        else -> OdometerLogKind.OTHER
                    }
                    val year = Instant.ofEpochMilli(log.timestamp).atZone(zoneId).year
                    result.add(
                        CarActivityItem.OdometerUpdate(
                            log = log,
                            kind = kind,
                            deltaMiles = delta,
                            year = year
                        )
                    )
                }
            }
        }
        return result
    }

    private fun resolveSelectableCars(
        cars: List<Car>,
        allItems: List<CarActivityItem>
    ): List<Car> {
        val activeCars = cars.filter { !it.isArchived }
        return if (activeCars.isEmpty()) {
            cars
        } else {
            val carIdsWithActivity = allItems.mapNotNull { it.carId }.toSet()
            val archivedWithActivity = cars.filter { it.isArchived && it.id in carIdsWithActivity }
            activeCars + archivedWithActivity
        }
    }

    private fun scopeItemsToCar(
        allItems: List<CarActivityItem>,
        effectiveCarId: String?,
        sharedChargingEvIds: Set<String>
    ): List<CarActivityItem> = if (effectiveCarId == null) {
        allItems
    } else {
        val includeSharedCharging = effectiveCarId in sharedChargingEvIds
        allItems.filter { item ->
            item.carId == effectiveCarId ||
                (includeSharedCharging && item is CarActivityItem.Charging && item.carId == null)
        }
    }

    private fun resolveAvailableCategories(
        scopedItems: List<CarActivityItem>,
        scopedCars: List<Car>
    ): List<ActivityCategory> {
        val present = scopedItems.map { it.category }.toSet()
        val hasFuelCar = scopedCars.any { !it.isEv }
        val hasEvCar = scopedCars.any { it.isEv }
        return buildList {
            add(ActivityCategory.ALL)
            add(ActivityCategory.SERVICE)
            if (ActivityCategory.FUEL in present || hasFuelCar) add(ActivityCategory.FUEL)
            if (ActivityCategory.CHARGING in present || hasEvCar) add(ActivityCategory.CHARGING)
            if (ActivityCategory.TIRES in present) add(ActivityCategory.TIRES)
            if (ActivityCategory.ODOMETER in present) add(ActivityCategory.ODOMETER)
        }
    }

    private fun matchesFilter(
        item: CarActivityItem,
        car: Car?,
        filter: ActivityFeedFilter
    ): Boolean {
        val matchesCategory = filter.category == ActivityCategory.ALL || item.category == filter.category
        val matchesYear = filter.selectedYear == null || item.year == filter.selectedYear
        val matchesAttachment = !filter.onlyAttachments || item.hasAttachment
        val query = filter.searchQuery
        val matchesSearch = query.isEmpty() ||
            car?.displayName?.contains(query, ignoreCase = true) == true ||
            buildSearchTerms(item).any { it.contains(query, ignoreCase = true) }
        return matchesCategory && matchesYear && matchesAttachment && matchesSearch
    }

    private fun buildSearchTerms(item: CarActivityItem): List<String> = when (item) {
        is CarActivityItem.Service -> listOfNotNull(
            "service",
            "maintenance",
            item.record.title,
            item.record.description
        )
        is CarActivityItem.Fuel -> listOfNotNull(
            "fuel fill-up",
            "fuel",
            "gas",
            item.fillUp.stationName,
            item.fillUp.notes
        )
        is CarActivityItem.Charging -> listOfNotNull(
            "charging",
            item.costResolution.venue.label,
            item.session.chargerName,
            resolveChargerSourceLabel(item.session),
            if (item.session.carId == null) "shared" else null,
            if (item.session.isSummary) "summary" else null
        )
        is CarActivityItem.TireInstall -> listOf(
            "tire",
            "tires",
            item.tire.manufacturer,
            item.tire.model
        )
        is CarActivityItem.OdometerUpdate -> listOf(
            "odometer",
            "mileage",
            item.kind.label,
            item.log.source,
            item.log.odometer.toString()
        )
    }
}
