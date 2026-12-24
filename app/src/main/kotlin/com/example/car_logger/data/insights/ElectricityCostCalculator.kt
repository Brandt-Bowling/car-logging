package com.example.car_logger.data.insights

import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.services.ElectricityImportParser
import java.time.Instant
import kotlin.math.roundToInt

internal object ElectricityCostCalculator {

    private data class AttributedMetrics(
        val fleetKwh: Double,
        val fleetCost: Double,
        val kwhByCarId: Map<String, Double>,
        val costByCarId: Map<String, Double>,
        val car1Id: String?,
        val car2Id: String?
    ) {
        val car1Kwh: Double get() = car1Id?.let { kwhByCarId[it] } ?: 0.0
        val car1Cost: Double get() = car1Id?.let { costByCarId[it] } ?: 0.0
        val car2Kwh: Double get() = car2Id?.let { kwhByCarId[it] } ?: 0.0
        val car2Cost: Double get() = car2Id?.let { costByCarId[it] } ?: 0.0

        fun kwhFor(carId: String): Double = kwhByCarId[carId] ?: 0.0
        fun costFor(carId: String): Double = costByCarId[carId] ?: 0.0

        fun filteredKwh(selectedCarId: String?): Double =
            if (selectedCarId == null) fleetKwh else (kwhByCarId[selectedCarId] ?: 0.0)

        fun filteredCost(selectedCarId: String?): Double =
            if (selectedCarId == null) fleetCost else (costByCarId[selectedCarId] ?: 0.0)

        fun sharePcts(): Pair<Int, Int> {
            val allocatedSum = car1Kwh + car2Kwh
            val c1Pct = if (allocatedSum > 0.0) ((car1Kwh / allocatedSum) * 100.0).roundToInt().coerceIn(0, 100) else 0
            val c2Pct = if (allocatedSum > 0.0) (100 - c1Pct).coerceIn(0, 100) else 0
            return c1Pct to c2Pct
        }
    }

    private data class SharedAttributionModel(
        val milesByCarId: Map<String, Int>,
        val sharedWeightByCarId: Map<String, Double>,
        val sharedEvIds: Set<String>,
        val car1Id: String?,
        val car2Id: String?,
        val selectedCarId: String?
    ) {
        fun attributionForSelectedCar(sessionCarId: String?): Pair<Double, Boolean>? {
            if (selectedCarId == null) return 1.0 to false
            val selectedWeight = sharedWeightByCarId[selectedCarId] ?: 0.0
            return when (sessionCarId) {
                null -> if (selectedWeight > 0.0) selectedWeight to (selectedWeight < 0.9999) else null
                selectedCarId -> 1.0 to false
                else -> null
            }
        }
    }

    private data class HomeRateSummary(
        val displayRate: Double,
        val sourceLabel: String,
        val sourceBillId: String?,
        val isEstimated: Boolean,
        val hasMatchedBill: Boolean
    )

    fun computeElectricityCost(context: ElectricityCalculationContext): ElectricityCostData {
        val rateConfig = context.rateConfig
        val latestBill = UtilityRateResolver.findLatestBill(rateConfig.utilityBills)
        val latestBillLabel = latestBill?.let { bill ->
            val period = ElectricityImportParser.formatPeriodShort(bill.startDateMs, bill.endDateMs, rateConfig.zoneId)
            val provider = bill.providerName.ifBlank { "Electric bill" }
            "$provider · $period"
        }

        if (context.intervals.isEmpty()) {
            return buildEmptyIntervalsData(context, latestBill, latestBillLabel)
        }

        val attribution = resolveSharedAttribution(context)
        val accumulated = slicePeriodSessions(context, attribution)
        val windowMidMs = (context.intervals.first().startMs + context.intervals.last().endMs) / 2

        return assembleElectricityCostData(
            context = context,
            attribution = attribution,
            accumulated = accumulated,
            windowMidMs = windowMidMs,
            latestBill = latestBill,
            latestBillLabel = latestBillLabel
        )
    }

    private fun buildEmptyIntervalsData(
        context: ElectricityCalculationContext,
        latestBill: UtilityBillEntity?,
        latestBillLabel: String?
    ): ElectricityCostData {
        val rateConfig = context.rateConfig
        val defaultRateVal = rateConfig.defaultElectricityRate.toDouble().coerceAtLeast(0.0)
        return ElectricityCostData(
            homeEffectiveRate = if (rateConfig.useCustomElectricityRate) {
                defaultRateVal
            } else {
                latestBill?.effectiveRate ?: defaultRateVal
            },
            homeRateSourceLabel = if (rateConfig.useCustomElectricityRate) {
                "Custom rate"
            } else {
                latestBillLabel ?: "Default rate"
            },
            homeSourceBillId = if (rateConfig.useCustomElectricityRate) null else latestBill?.id,
            homeIsEstimatedRate = !rateConfig.useCustomElectricityRate && latestBill == null,
            homeIsCustomRate = rateConfig.useCustomElectricityRate,
            latestBillEffectiveRate = latestBill?.effectiveRate,
            latestBillLabel = latestBillLabel
        )
    }

    private fun resolveSharedAttribution(context: ElectricityCalculationContext): SharedAttributionModel {
        val milesByCarId = buildMap {
            if (context.car1 != null) put(context.car1.id, context.car1Miles)
            if (context.car2 != null) put(context.car2.id, context.car2Miles)
            putAll(context.evMilesByCarId)
            putAll(context.milesByCarId)
        }
        val evCars = context.activeCars.filter { it.isEv }
        val totalEvMiles = evCars.sumOf { milesByCarId[it.id] ?: 0 }

        val sharedWeightByCarId = buildMap {
            for (car in evCars) {
                val weight = if (totalEvMiles > 0) {
                    (milesByCarId[car.id] ?: 0).toDouble() / totalEvMiles.toDouble()
                } else {
                    1.0 / evCars.size.toDouble()
                }
                put(car.id, weight)
            }
        }

        return SharedAttributionModel(
            milesByCarId = milesByCarId,
            sharedWeightByCarId = sharedWeightByCarId,
            sharedEvIds = evCars.map { it.id }.toSet(),
            car1Id = context.car1?.id,
            car2Id = context.car2?.id,
            selectedCarId = context.selectedCarId
        )
    }

    private fun slicePeriodSessions(
        context: ElectricityCalculationContext,
        attribution: SharedAttributionModel
    ): SliceAccumulationResult {
        val zoneId = context.rateConfig.zoneId
        val windowStartMs = context.intervals.first().startMs
        val windowEndMs = context.intervals.last().endMs
        val orderedSessions = context.chargingSessions.sortedWith(
            compareByDescending<ChargingSessionEntity> { it.startDateMs }
                .thenByDescending { it.uploadedAtMs }
                .thenByDescending { it.id }
        )
        val slicingContext = SessionSlicingContext(
            car1Id = context.car1?.id,
            car2Id = context.car2?.id,
            sharedEvIds = attribution.sharedEvIds,
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            windowStartDay = Instant.ofEpochMilli(windowStartMs).atZone(zoneId).toLocalDate(),
            windowEndDay = Instant.ofEpochMilli(windowEndMs).atZone(zoneId).toLocalDate(),
            rateConfig = context.rateConfig,
            attributionForSelectedCar = attribution::attributionForSelectedCar
        )
        return ElectricitySessionSlicer.sliceSessions(orderedSessions, slicingContext)
    }

    private fun attributeSlices(
        slices: List<EnergySlice>,
        attribution: SharedAttributionModel
    ): AttributedMetrics {
        var fleetKwh = 0.0
        var fleetCost = 0.0
        val kwhByCarId = mutableMapOf<String, Double>()
        val costByCarId = mutableMapOf<String, Double>()

        for (s in slices) {
            fleetKwh += s.kwh
            fleetCost += s.cost
            if (s.carId == null) {
                for ((evId, weight) in attribution.sharedWeightByCarId) {
                    if (weight <= 0.0) continue
                    kwhByCarId[evId] = (kwhByCarId[evId] ?: 0.0) + (s.kwh * weight)
                    costByCarId[evId] = (costByCarId[evId] ?: 0.0) + (s.cost * weight)
                }
            } else {
                kwhByCarId[s.carId] = (kwhByCarId[s.carId] ?: 0.0) + s.kwh
                costByCarId[s.carId] = (costByCarId[s.carId] ?: 0.0) + s.cost
            }
        }
        return AttributedMetrics(
            fleetKwh = fleetKwh,
            fleetCost = fleetCost,
            kwhByCarId = kwhByCarId,
            costByCarId = costByCarId,
            car1Id = attribution.car1Id,
            car2Id = attribution.car2Id
        )
    }

    private fun resolveHomeRateSummary(
        context: ElectricityCalculationContext,
        attribution: SharedAttributionModel,
        homeSlices: List<EnergySlice>,
        homeFilteredKwh: Double,
        homeFilteredCost: Double,
        windowMidMs: Long
    ): HomeRateSummary {
        val rateConfig = context.rateConfig
        val selectedCarId = context.selectedCarId
        val selectedIncludesShared = selectedCarId != null && (attribution.sharedWeightByCarId[selectedCarId] ?: 0.0) > 0.0
        val relevantHomeSlices = if (selectedCarId == null) {
            homeSlices
        } else {
            homeSlices.filter { it.carId == selectedCarId || (it.carId == null && selectedIncludesShared) }
        }
        val matchedBills = relevantHomeSlices
            .mapNotNull { it.resolvedRate?.takeIf { r -> r.matchedInRange }?.bill }
            .distinctBy { it.id }
        val anyUnmatchedInPeriod = relevantHomeSlices.any { it.resolvedRate?.isEstimated == true }
        val periodMidRate = rateConfig.resolveRate(windowMidMs)

        val displayRate = when {
            rateConfig.useCustomElectricityRate -> rateConfig.defaultElectricityRate.toDouble().coerceAtLeast(0.0)
            homeFilteredKwh > 0.0 -> homeFilteredCost / homeFilteredKwh
            else -> periodMidRate.rate
        }
        val isEstimated = when {
            rateConfig.useCustomElectricityRate -> false
            relevantHomeSlices.isNotEmpty() -> anyUnmatchedInPeriod
            else -> periodMidRate.isEstimated
        }
        val hasMatchedBill = when {
            rateConfig.useCustomElectricityRate -> false
            relevantHomeSlices.isNotEmpty() -> matchedBills.isNotEmpty()
            else -> periodMidRate.matchedInRange
        }
        val sourceLabel = UtilityRateResolver.buildHomeRateSourceLabel(
            matchedBills = matchedBills,
            anyEstimated = isEstimated,
            periodFallbackRate = periodMidRate,
            useCustomElectricityRate = rateConfig.useCustomElectricityRate,
            zoneId = rateConfig.zoneId
        )
        val sourceBillId = UtilityRateResolver.resolveHomeSourceBill(
            matchedBills = matchedBills,
            periodFallbackRate = periodMidRate,
            useCustomElectricityRate = rateConfig.useCustomElectricityRate
        )?.id
        return HomeRateSummary(
            displayRate = displayRate,
            sourceLabel = sourceLabel,
            sourceBillId = sourceBillId,
            isEstimated = isEstimated,
            hasMatchedBill = hasMatchedBill
        )
    }

    private fun assembleElectricityCostData(
        context: ElectricityCalculationContext,
        attribution: SharedAttributionModel,
        accumulated: SliceAccumulationResult,
        windowMidMs: Long,
        latestBill: UtilityBillEntity?,
        latestBillLabel: String?
    ): ElectricityCostData {
        val selectedCarId = context.selectedCarId

        val homeAttr = attributeSlices(accumulated.home.slices, attribution)
        val workAttr = attributeSlices(accumulated.work.slices, attribution)
        val publicAttr = attributeSlices(accumulated.publicVenue.slices, attribution)

        val homeFilteredKwh = homeAttr.filteredKwh(selectedCarId)
        val homeFilteredCost = homeAttr.filteredCost(selectedCarId)
        val workFilteredKwh = workAttr.filteredKwh(selectedCarId)
        val workFilteredAvoidedCost = workAttr.filteredCost(selectedCarId)
        val publicFilteredKwh = publicAttr.filteredKwh(selectedCarId)
        val publicFilteredCost = publicAttr.filteredCost(selectedCarId)

        val allCarIds = (context.sortedCars.map { it.id } + context.activeCars.map { it.id }).distinct()
        val perCarMetrics = allCarIds.associateWith { id ->
            val kwh = homeAttr.kwhFor(id) + workAttr.kwhFor(id) + publicAttr.kwhFor(id)
            val cost = homeAttr.costFor(id) + publicAttr.costFor(id)
            val sessions = (accumulated.home.sessionCountByCarId[id] ?: 0) +
                (accumulated.work.sessionCountByCarId[id] ?: 0) +
                (accumulated.publicVenue.sessionCountByCarId[id] ?: 0)
            CarElectricityMetrics(
                kwh = kwh,
                cost = cost,
                sessionCount = sessions
            )
        }

        val evMilesInFleet = context.activeCars.filter { car ->
            car.isEv || (perCarMetrics[car.id]?.kwh ?: 0.0) > 0.0
        }.sumOf { attribution.milesByCarId[it.id] ?: 0 }

        val milesForEfficiency = if (selectedCarId == null) {
            evMilesInFleet
        } else {
            attribution.milesByCarId[selectedCarId] ?: 0
        }

        val combinedKwh = homeFilteredKwh + workFilteredKwh + publicFilteredKwh
        val combinedCost = homeFilteredCost + publicFilteredCost
        val homeSummary = resolveHomeRateSummary(
            context = context,
            attribution = attribution,
            homeSlices = accumulated.home.slices,
            homeFilteredKwh = homeFilteredKwh,
            homeFilteredCost = homeFilteredCost,
            windowMidMs = windowMidMs
        )

        val (homeC1Pct, homeC2Pct) = homeAttr.sharePcts()
        val (workC1Pct, workC2Pct) = workAttr.sharePcts()
        val (publicC1Pct, publicC2Pct) = publicAttr.sharePcts()

        fun effectiveCount(state: VenueSliceState): Int = if (selectedCarId == null) {
            state.sessionCountAllCars
        } else {
            state.sessionCountByCarId[selectedCarId] ?: 0
        }

        val effectiveHomeSessionCount = effectiveCount(accumulated.home)
        val effectiveWorkSessionCount = effectiveCount(accumulated.work)
        val effectivePublicSessionCount = effectiveCount(accumulated.publicVenue)

        return ElectricityCostData(
            hasHomeData = homeFilteredKwh > 0.0 || effectiveHomeSessionCount > 0,
            hasWorkData = workFilteredKwh > 0.0 || effectiveWorkSessionCount > 0,
            hasPublicData = publicFilteredKwh > 0.0 || effectivePublicSessionCount > 0,
            hasAnyData = context.chargingSessions.isNotEmpty() || context.rateConfig.utilityBills.isNotEmpty(),
            homeTotalCost = homeFilteredCost,
            homeTotalKwh = homeFilteredKwh,
            homeMilesPerKwh = if (milesForEfficiency > 0 && homeFilteredKwh > 0.0) milesForEfficiency / homeFilteredKwh else null,
            homeCostPerMile = if (milesForEfficiency > 0 && homeFilteredCost > 0.0) homeFilteredCost / milesForEfficiency else null,
            homeEffectiveRate = homeSummary.displayRate,
            homeRateSourceLabel = homeSummary.sourceLabel,
            homeSourceBillId = homeSummary.sourceBillId,
            homeIsEstimatedRate = homeSummary.isEstimated,
            homeIsCustomRate = context.rateConfig.useCustomElectricityRate,
            homeHasMatchedBill = homeSummary.hasMatchedBill,
            homeCar1Cost = homeAttr.car1Cost,
            homeCar1Kwh = homeAttr.car1Kwh,
            homeCar1SharePct = homeC1Pct,
            homeCar2Cost = homeAttr.car2Cost,
            homeCar2Kwh = homeAttr.car2Kwh,
            homeCar2SharePct = homeC2Pct,
            homeSessionCount = effectiveHomeSessionCount,
            homePeriodLogs = accumulated.home.periodLogs,
            workTotalKwh = workFilteredKwh,
            workAvoidedHomeCost = workFilteredAvoidedCost,
            workCar1Kwh = workAttr.car1Kwh,
            workCar1SharePct = workC1Pct,
            workCar2Kwh = workAttr.car2Kwh,
            workCar2SharePct = workC2Pct,
            workSessionCount = effectiveWorkSessionCount,
            workPeriodLogs = accumulated.work.periodLogs,
            publicTotalCost = publicFilteredCost,
            publicTotalKwh = publicFilteredKwh,
            publicMilesPerKwh = if (milesForEfficiency > 0 && publicFilteredKwh > 0.0) milesForEfficiency / publicFilteredKwh else null,
            publicCostPerMile = if (milesForEfficiency > 0 && publicFilteredKwh > 0.0) publicFilteredCost / milesForEfficiency else null,
            publicEffectiveRate = if (publicFilteredKwh > 0.0) publicFilteredCost / publicFilteredKwh else 0.0,
            publicRateSourceLabel = if (effectivePublicSessionCount == 1) "1 session" else "$effectivePublicSessionCount sessions",
            publicCar1Cost = publicAttr.car1Cost,
            publicCar1Kwh = publicAttr.car1Kwh,
            publicCar1SharePct = publicC1Pct,
            publicCar2Cost = publicAttr.car2Cost,
            publicCar2Kwh = publicAttr.car2Kwh,
            publicCar2SharePct = publicC2Pct,
            publicSessionCount = effectivePublicSessionCount,
            publicPeriodLogs = accumulated.publicVenue.periodLogs,
            combinedTotalCost = combinedCost,
            combinedTotalKwh = combinedKwh,
            combinedMilesPerKwh = if (milesForEfficiency > 0 && combinedKwh > 0.0) milesForEfficiency / combinedKwh else null,
            combinedCostPerMile = if (milesForEfficiency > 0 && combinedKwh > 0.0) combinedCost / milesForEfficiency else null,
            latestBillEffectiveRate = latestBill?.effectiveRate,
            latestBillLabel = latestBillLabel,
            perCarMetrics = perCarMetrics
        )
    }
}
