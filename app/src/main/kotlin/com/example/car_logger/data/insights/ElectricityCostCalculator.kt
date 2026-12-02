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
        val car1Kwh: Double,
        val car1Cost: Double,
        val car2Kwh: Double,
        val car2Cost: Double
    ) {
        fun filteredKwh(selectedCarId: String?, car1Id: String?, car2Id: String?): Double = when (selectedCarId) {
            null -> fleetKwh
            car1Id -> car1Kwh
            car2Id -> car2Kwh
            else -> fleetKwh
        }

        fun filteredCost(selectedCarId: String?, car1Id: String?, car2Id: String?): Double = when (selectedCarId) {
            null -> fleetCost
            car1Id -> car1Cost
            car2Id -> car2Cost
            else -> fleetCost
        }

        fun sharePcts(): Pair<Int, Int> {
            val allocatedSum = car1Kwh + car2Kwh
            val c1Pct = if (allocatedSum > 0.0) ((car1Kwh / allocatedSum) * 100.0).roundToInt().coerceIn(0, 100) else 0
            val c2Pct = if (allocatedSum > 0.0) (100 - c1Pct).coerceIn(0, 100) else 0
            return c1Pct to c2Pct
        }
    }

    private data class SharedAttributionModel(
        val milesByCarId: Map<String, Int>,
        val car1SharedWeight: Double,
        val car2SharedWeight: Double,
        val car1Id: String?,
        val car2Id: String?,
        val selectedCarId: String?
    ) {
        fun attributionForSelectedCar(sessionCarId: String?): Pair<Double, Boolean>? {
            if (selectedCarId == null) return 1.0 to false
            val selectedWeight = when (selectedCarId) {
                car1Id -> car1SharedWeight
                car2Id -> car2SharedWeight
                else -> return 1.0 to false
            }
            return when (sessionCarId) {
                null -> selectedWeight to (selectedWeight < 0.9999)
                selectedCarId -> 1.0 to false
                else -> null
            }
        }
    }

    private data class HomeRateSummary(
        val displayRate: Double,
        val sourceLabel: String,
        val isEstimated: Boolean,
        val hasMatchedBill: Boolean
    )

    fun computeElectricityCost(context: ElectricityCalculationContext): ElectricityCostData {
        val rateConfig = context.rateConfig
        val latestBill = rateConfig.utilityBills.maxWithOrNull(
            compareBy<UtilityBillEntity> { it.endDateMs }.thenBy { it.uploadedAtMs }
        )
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
        }
        val evCars = context.activeCars.filter { it.isEv }
        val totalEvMiles = evCars.sumOf { milesByCarId[it.id] ?: 0 }

        fun sharedWeightFor(carId: String): Double {
            if (evCars.none { it.id == carId }) return 0.0
            return if (totalEvMiles > 0) {
                (milesByCarId[carId] ?: 0).toDouble() / totalEvMiles.toDouble()
            } else {
                1.0 / evCars.size.toDouble()
            }
        }

        return SharedAttributionModel(
            milesByCarId = milesByCarId,
            car1SharedWeight = context.car1?.id?.let(::sharedWeightFor) ?: 0.0,
            car2SharedWeight = context.car2?.id?.let(::sharedWeightFor) ?: 0.0,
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
        var c1Kwh = 0.0
        var c1Cost = 0.0
        var c2Kwh = 0.0
        var c2Cost = 0.0

        for (s in slices) {
            fleetKwh += s.kwh
            fleetCost += s.cost
            when (s.carId) {
                null -> {
                    c1Kwh += s.kwh * attribution.car1SharedWeight
                    c1Cost += s.cost * attribution.car1SharedWeight
                    c2Kwh += s.kwh * attribution.car2SharedWeight
                    c2Cost += s.cost * attribution.car2SharedWeight
                }
                attribution.car1Id -> {
                    c1Kwh += s.kwh
                    c1Cost += s.cost
                }
                attribution.car2Id -> {
                    c2Kwh += s.kwh
                    c2Cost += s.cost
                }
            }
        }
        return AttributedMetrics(fleetKwh, fleetCost, c1Kwh, c1Cost, c2Kwh, c2Cost)
    }

    private fun resolveHomeRateSummary(
        context: ElectricityCalculationContext,
        homeSlices: List<EnergySlice>,
        homeFilteredKwh: Double,
        homeFilteredCost: Double,
        windowMidMs: Long
    ): HomeRateSummary {
        val rateConfig = context.rateConfig
        val relevantHomeSlices = when (context.selectedCarId) {
            null -> homeSlices
            context.car1?.id -> homeSlices.filter { it.carId == null || it.carId == context.car1?.id }
            context.car2?.id -> homeSlices.filter { it.carId == null || it.carId == context.car2?.id }
            else -> homeSlices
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
        return HomeRateSummary(
            displayRate = displayRate,
            sourceLabel = sourceLabel,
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
        val car1Id = context.car1?.id
        val car2Id = context.car2?.id
        val selectedCarId = context.selectedCarId

        val homeAttr = attributeSlices(accumulated.home.slices, attribution)
        val workAttr = attributeSlices(accumulated.work.slices, attribution)
        val publicAttr = attributeSlices(accumulated.publicVenue.slices, attribution)

        val homeFilteredKwh = homeAttr.filteredKwh(selectedCarId, car1Id, car2Id)
        val homeFilteredCost = homeAttr.filteredCost(selectedCarId, car1Id, car2Id)
        val workFilteredKwh = workAttr.filteredKwh(selectedCarId, car1Id, car2Id)
        val workFilteredAvoidedCost = workAttr.filteredCost(selectedCarId, car1Id, car2Id)
        val publicFilteredKwh = publicAttr.filteredKwh(selectedCarId, car1Id, car2Id)
        val publicFilteredCost = publicAttr.filteredCost(selectedCarId, car1Id, car2Id)

        val evMilesInFleet = context.activeCars.filter { car ->
            car.isEv ||
                (car.id == car1Id && (homeAttr.car1Kwh + workAttr.car1Kwh + publicAttr.car1Kwh) > 0.0) ||
                (car.id == car2Id && (homeAttr.car2Kwh + workAttr.car2Kwh + publicAttr.car2Kwh) > 0.0)
        }.sumOf { attribution.milesByCarId[it.id] ?: 0 }

        val milesForEfficiency = when (selectedCarId) {
            null -> evMilesInFleet
            car1Id -> context.car1Miles
            car2Id -> context.car2Miles
            else -> evMilesInFleet
        }

        val combinedKwh = homeFilteredKwh + workFilteredKwh + publicFilteredKwh
        val combinedCost = homeFilteredCost + publicFilteredCost
        val homeSummary = resolveHomeRateSummary(
            context = context,
            homeSlices = accumulated.home.slices,
            homeFilteredKwh = homeFilteredKwh,
            homeFilteredCost = homeFilteredCost,
            windowMidMs = windowMidMs
        )

        val (homeC1Pct, homeC2Pct) = homeAttr.sharePcts()
        val (workC1Pct, workC2Pct) = workAttr.sharePcts()
        val (publicC1Pct, publicC2Pct) = publicAttr.sharePcts()

        fun effectiveCount(state: VenueSliceState): Int = when (selectedCarId) {
            null -> state.sessionCountAllCars
            car1Id -> state.sessionCountCar1
            car2Id -> state.sessionCountCar2
            else -> state.sessionCountAllCars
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
            latestBillLabel = latestBillLabel
        )
    }
}
