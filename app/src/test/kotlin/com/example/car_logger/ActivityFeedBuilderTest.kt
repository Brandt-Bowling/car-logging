package com.example.car_logger

import com.example.car_logger.data.activity.ActivityCategory
import com.example.car_logger.data.activity.ActivityFeedBuilder
import com.example.car_logger.data.activity.ActivityFeedFilter
import com.example.car_logger.data.activity.ActivityFeedInput
import com.example.car_logger.data.activity.CarActivityItem
import com.example.car_logger.data.activity.OdometerLogKind
import com.example.car_logger.data.insights.ChargingVenue
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.components.VehicleScopeFilterMode
import com.example.car_logger.ui.components.charging.formatChargingSessionTimestamp
import com.example.car_logger.ui.screens.home.resolveInitialChargerCarId
import com.example.car_logger.ui.screens.home.tabs.ActivityScopeHeaderResolver
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityFeedBuilderTest {

    private val zone = ZoneId.of("America/New_York")

    private fun ms(dateIso: String, hour: Int = 12): Long = LocalDate.parse(dateIso).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private val tesla = Car(id = "ev1", make = "Tesla", model = "Model 3", year = 2023, isEv = true, odometer = 25000)
    private val blazer = Car(id = "ev2", make = "Chevrolet", model = "Blazer EV", year = 2024, isEv = true, odometer = 12000)
    private val civic = Car(id = "gas1", make = "Honda", model = "Civic", year = 2020, isEv = false, odometer = 58000)
    private val archivedWithData = Car(id = "arch1", make = "Toyota", model = "Prius", year = 2016, isEv = false, isArchived = true)
    private val archivedEmpty = Car(id = "arch2", make = "Ford", model = "Focus", year = 2014, isEv = false, isArchived = true)

    @Test
    fun `combines all five activity types in descending chronological order`() {
        val input = ActivityFeedInput(
            cars = listOf(tesla, civic),
            records = listOf(
                MaintenanceRecord(id = "r1", carId = "ev1", title = "Cabin Filter", date = "2026-10-05", odometer = 24000, cost = 55.0)
            ),
            fuelFillUps = listOf(
                FuelFillUp(id = "f1", carId = "gas1", date = "2026-10-12", timestampMs = ms("2026-10-12"), gallons = 10.0, totalCost = 35.0, pricePerGallon = 3.5, odometer = 57800)
            ),
            chargingSessions = listOf(
                ChargingSessionEntity(id = "c1", carId = "ev1", startDateMs = ms("2026-10-15", 19), endDateMs = ms("2026-10-15", 22), kwh = 30.0, venue = ElectricityImportParser.VENUE_HOME, fingerprint = "fp1")
            ),
            tires = listOf(
                Tire(id = "t1", carId = "ev1", manufacturer = "Michelin", model = "Pilot Sport", dateInstalled = "2026-10-01", odometerInstalled = 23500, estimatedTreadLifeMiles = 45000)
            ),
            odometerLogs = listOf(
                OdometerLogEntity(id = "o1", carId = "ev1", odometer = 25000, timestamp = ms("2026-10-20", 18), source = "TESLA")
            ),
            defaultElectricityRate = 0.15f
        )

        val result = ActivityFeedBuilder.build(input = input, zoneId = zone)

        assertEquals(
            listOf("odo_o1", "charging_c1", "fuel_f1", "service_r1", "tire_t1"),
            result.filteredItems.map { it.key }
        )
        assertEquals(
            listOf(
                ActivityCategory.ALL,
                ActivityCategory.SERVICE,
                ActivityCategory.FUEL,
                ActivityCategory.CHARGING,
                ActivityCategory.TIRES,
                ActivityCategory.ODOMETER
            ),
            result.availableCategories
        )
    }

    @Test
    fun `excludes duplicate odometer sources and default tires while using FUEL logs for delta`() {
        val input = ActivityFeedInput(
            cars = listOf(civic),
            tires = listOf(
                Tire(id = "default_tire", carId = "gas1", manufacturer = "Factory", model = "tires", dateInstalled = "2026-01-01", odometerInstalled = 0, estimatedTreadLifeMiles = 50000),
                Tire(id = "blank_date", carId = "gas1", manufacturer = "Continental", model = "DWS06", dateInstalled = "", odometerInstalled = 50000, estimatedTreadLifeMiles = 50000),
                Tire(id = "real_tire", carId = "gas1", manufacturer = "Continental", model = "PureContact", dateInstalled = "2026-03-01", odometerInstalled = 51000, estimatedTreadLifeMiles = 60000)
            ),
            odometerLogs = listOf(
                OdometerLogEntity(id = "init1", carId = "gas1", odometer = 50000, timestamp = ms("2026-01-01"), source = "INITIAL"),
                OdometerLogEntity(id = "rec_123", carId = "gas1", odometer = 51500, timestamp = ms("2026-03-05"), source = "MAINTENANCE"),
                OdometerLogEntity(id = "car_odo_1", carId = "gas1", odometer = 51600, timestamp = ms("2026-03-06"), source = "OTHER"),
                OdometerLogEntity(id = "fuel_f1", carId = "gas1", odometer = 52000, timestamp = ms("2026-04-01"), source = "FUEL"),
                OdometerLogEntity(id = "m1", carId = "gas1", odometer = 52450, timestamp = ms("2026-04-10"), source = "MANUAL"),
                OdometerLogEntity(id = "sc1", carId = "gas1", odometer = 52600, timestamp = ms("2026-04-12"), source = "SMARTCAR")
            )
        )

        val result = ActivityFeedBuilder.build(input = input, zoneId = zone)

        assertEquals(listOf("odo_sc1", "odo_m1", "tire_real_tire"), result.allItems.map { it.key })
        val manual = result.allItems.first { it.key == "odo_m1" } as CarActivityItem.OdometerUpdate
        assertEquals(OdometerLogKind.MANUAL, manual.kind)
        assertEquals(450, manual.deltaMiles)

        val smartcar = result.allItems.first { it.key == "odo_sc1" } as CarActivityItem.OdometerUpdate
        assertEquals(OdometerLogKind.SMARTCAR, smartcar.kind)
        assertEquals(150, smartcar.deltaMiles)
    }

    @Test
    fun `resolves Home Work and Public charging costs using utility bill effective rate fallback and override`() {
        val bills = listOf(
            UtilityBillEntity(
                id = "b1",
                providerName = "Metro Electric",
                startDateMs = ms("2026-09-01", 0),
                endDateMs = ms("2026-09-30", 23),
                totalKwh = 1000.0,
                totalAmount = 200.0,
                fixedCharges = 20.0,
                calculatedRate = 0.18,
                overrideRate = null,
                effectiveRate = 0.18,
                uploadedAtMs = ms("2026-10-01")
            )
        )
        val sessions = listOf(
            ChargingSessionEntity(id = "home_matched", carId = "ev1", startDateMs = ms("2026-09-15"), endDateMs = ms("2026-09-15"), kwh = 40.0, venue = ElectricityImportParser.VENUE_HOME, fingerprint = "fp1"),
            ChargingSessionEntity(id = "home_est", carId = "ev1", startDateMs = ms("2026-10-15"), endDateMs = ms("2026-10-15"), kwh = 20.0, venue = ElectricityImportParser.VENUE_HOME, fingerprint = "fp2"),
            ChargingSessionEntity(id = "work_free", carId = "ev1", startDateMs = ms("2026-09-20"), endDateMs = ms("2026-09-20"), kwh = 25.0, venue = ElectricityImportParser.VENUE_WORK, directCost = 0.0, fingerprint = "fp3"),
            ChargingSessionEntity(id = "pub_paid", carId = "ev1", startDateMs = ms("2026-09-21"), endDateMs = ms("2026-09-21"), kwh = 50.0, venue = ElectricityImportParser.VENUE_PUBLIC, directCost = 21.0, fingerprint = "fp4"),
            ChargingSessionEntity(id = "pub_pending", carId = "ev1", startDateMs = ms("2026-09-22"), endDateMs = ms("2026-09-22"), kwh = 30.0, venue = ElectricityImportParser.VENUE_PUBLIC, directCost = null, fingerprint = "fp5")
        )

        val billMode = ActivityFeedBuilder.build(
            input = ActivityFeedInput(cars = listOf(tesla), chargingSessions = sessions, utilityBills = bills, defaultElectricityRate = 0.14f, useCustomElectricityRate = false),
            zoneId = zone
        )
        val byId = billMode.allItems.filterIsInstance<CarActivityItem.Charging>().associateBy { it.session.id }

        assertEquals(7.20, byId["home_matched"]!!.costResolution.cost!!, 0.001)
        assertFalse(byId["home_matched"]!!.costResolution.isEstimatedRate)
        assertTrue(byId["home_matched"]!!.costResolution.rateSourceLabel.contains("Metro Electric"))

        assertEquals(3.60, byId["home_est"]!!.costResolution.cost!!, 0.001)
        assertTrue(byId["home_est"]!!.costResolution.isEstimatedRate)

        assertEquals(ChargingVenue.WORK, byId["work_free"]!!.costResolution.venue)
        assertEquals(0.0, byId["work_free"]!!.costResolution.cost!!, 0.001)
        assertEquals(4.50, byId["work_free"]!!.costResolution.avoidedHomeCost, 0.001)

        assertEquals(21.0, byId["pub_paid"]!!.costResolution.cost!!, 0.001)
        assertEquals(0.42, byId["pub_paid"]!!.costResolution.effectiveRate, 0.001)
        assertEquals("Direct session cost", byId["pub_paid"]!!.costResolution.rateSourceLabel)

        assertNull(byId["pub_pending"]!!.costResolution.cost)
        assertEquals("Cost pending", byId["pub_pending"]!!.costResolution.rateSourceLabel)

        val customMode = ActivityFeedBuilder.build(
            input = ActivityFeedInput(cars = listOf(tesla), chargingSessions = sessions, utilityBills = bills, defaultElectricityRate = 0.12f, useCustomElectricityRate = true),
            zoneId = zone
        )
        val customMatched = customMode.allItems.filterIsInstance<CarActivityItem.Charging>().first { it.session.id == "home_matched" }
        assertEquals(4.80, customMatched.costResolution.cost!!, 0.001)
        assertEquals("Custom rate", customMatched.costResolution.rateSourceLabel)
        assertFalse(customMatched.costResolution.isEstimatedRate)
    }

    @Test
    fun `scopes shared charger usage to EVs only and filters search year and stale categories`() {
        val input = ActivityFeedInput(
            cars = listOf(tesla, civic, archivedWithData, archivedEmpty),
            records = listOf(
                MaintenanceRecord(id = "r_arch", carId = "arch1", title = "Oil Change", date = "2024-06-10", odometer = 100000),
                MaintenanceRecord(id = "r_gas", carId = "gas1", title = "Brake Pads", date = "2025-07-01", odometer = 54000, receiptUrl = "https://example.com/r.pdf")
            ),
            chargingSessions = listOf(
                ChargingSessionEntity(id = "shared", carId = null, startDateMs = ms("2026-08-01"), endDateMs = ms("2026-08-01"), kwh = 32.0, venue = ElectricityImportParser.VENUE_HOME, chargerName = "Garage Wall Connector", fingerprint = "fp_s")
            ),
            tires = listOf(
                Tire(id = "t_ev", carId = "ev1", manufacturer = "Michelin", model = "CrossClimate 2", dateInstalled = "2025-02-01", odometerInstalled = 18000, estimatedTreadLifeMiles = 60000)
            )
        )

        val allFeed = ActivityFeedBuilder.build(input = input, zoneId = zone)
        assertEquals(listOf("ev1", "gas1", "arch1"), allFeed.selectableCars.map { it.id })

        val evFeed = ActivityFeedBuilder.build(
            input = input,
            filter = ActivityFeedFilter(selectedCarId = "ev1"),
            zoneId = zone
        )
        assertTrue(evFeed.allItems.any { it.key == "charging_shared" })

        val gasFeed = ActivityFeedBuilder.build(
            input = input,
            filter = ActivityFeedFilter(selectedCarId = "gas1", category = ActivityCategory.TIRES, selectedYear = 2024),
            zoneId = zone
        )
        assertFalse(gasFeed.allItems.any { it.key == "charging_shared" })
        // Stale category and year reset gracefully when absent from the newly selected vehicle
        assertEquals(ActivityCategory.ALL, gasFeed.effectiveCategory)
        assertNull(gasFeed.effectiveSelectedYear)
        assertEquals(listOf("service_r_gas"), gasFeed.filteredItems.map { it.key })

        val searchCharger = ActivityFeedBuilder.build(
            input = input,
            filter = ActivityFeedFilter(searchQuery = "Garage Wall"),
            zoneId = zone
        )
        assertEquals(listOf("charging_shared"), searchCharger.filteredItems.map { it.key })

        val searchCar = ActivityFeedBuilder.build(
            input = input,
            filter = ActivityFeedFilter(searchQuery = "Prius"),
            zoneId = zone
        )
        assertEquals(listOf("service_r_arch"), searchCar.filteredItems.map { it.key })

        val searchTire = ActivityFeedBuilder.build(
            input = input,
            filter = ActivityFeedFilter(searchQuery = "CrossClimate"),
            zoneId = zone
        )
        assertEquals(listOf("tire_t_ev"), searchTire.filteredItems.map { it.key })
    }

    @Test
    fun `ActivityScopeHeaderResolver controls outer strip visibility and mode by car count`() {
        val threeCars = listOf(tesla, blazer, civic)
        val fourCars = listOf(tesla, blazer, civic, archivedWithData)

        assertFalse(ActivityScopeHeaderResolver.resolve(GarageNavigationTab.GARAGE, threeCars).showOuterStrip)
        assertFalse(ActivityScopeHeaderResolver.resolve(GarageNavigationTab.INSIGHTS, threeCars).showOuterStrip)
        assertFalse(ActivityScopeHeaderResolver.resolve(GarageNavigationTab.ACTIVITY, listOf(tesla)).showOuterStrip)

        val threeState = ActivityScopeHeaderResolver.resolve(GarageNavigationTab.ACTIVITY, threeCars)
        assertTrue(threeState.showOuterStrip)
        assertEquals(VehicleScopeFilterMode.CONNECTED_BUTTON_GROUP, threeState.vehicleFilterMode)

        val fourState = ActivityScopeHeaderResolver.resolve(GarageNavigationTab.ACTIVITY, fourCars)
        assertTrue(fourState.showOuterStrip)
        assertEquals(VehicleScopeFilterMode.SCROLLABLE_CONNECTED_BUTTON_GROUP, fourState.vehicleFilterMode)
    }

    @Test
    fun `home Activity resets unselectable archived car to All and strictCarScope isolates Vehicle Details`() {
        val archivedEmptyEv = Car(id = "ev_arch", make = "Nissan", model = "Leaf", year = 2018, isEv = true, isArchived = true)
        val sharedSession = ChargingSessionEntity(
            id = "c_shared",
            carId = null,
            startDateMs = ms("2026-09-01"),
            endDateMs = ms("2026-09-01"),
            kwh = 25.0,
            venue = ElectricityImportParser.VENUE_HOME,
            fingerprint = "fp_shared"
        )
        val otherCarSession = ChargingSessionEntity(
            id = "c_other",
            carId = "ev2",
            startDateMs = ms("2026-09-02"),
            endDateMs = ms("2026-09-02"),
            kwh = 40.0,
            venue = ElectricityImportParser.VENUE_HOME,
            fingerprint = "fp_other"
        )
        val activeRec = MaintenanceRecord(id = "r_ev1", carId = "ev1", title = "Wipers", date = "2026-09-03", odometer = 26000)

        // Unselectable archived car with 0 activity resets to All (null) on Home Activity.
        val homeFallback = ActivityFeedBuilder.build(
            input = ActivityFeedInput(
                cars = listOf(tesla, archivedEmptyEv),
                records = listOf(activeRec),
                chargingSessions = listOf(sharedSession)
            ),
            filter = ActivityFeedFilter(selectedCarId = "ev_arch", strictCarScope = false),
            zoneId = zone
        )
        assertNull(homeFallback.effectiveSelectedCarId)
        assertEquals(listOf("r_ev1", "c_shared").map { if (it.startsWith("r_")) "service_$it" else "charging_$it" }, homeFallback.filteredItems.map { it.key })

        // strictCarScope = true keeps scope pinned even before allCars emits the vehicle, never leaking other cars.
        val strictMissing = ActivityFeedBuilder.build(
            input = ActivityFeedInput(
                cars = emptyList(),
                records = listOf(activeRec),
                chargingSessions = listOf(sharedSession, otherCarSession)
            ),
            filter = ActivityFeedFilter(selectedCarId = "ev1", strictCarScope = true),
            zoneId = zone
        )
        assertEquals("ev1", strictMissing.effectiveSelectedCarId)
        assertEquals(listOf("service_r_ev1"), strictMissing.allItems.map { it.key })
    }

    @Test
    fun `shared charger usage excludes archived EVs when active cars exist and falls back when all archived`() {
        val archivedEv = Car(id = "ev_arch", make = "Nissan", model = "Leaf", year = 2018, isEv = true, isArchived = true)
        val sharedSession = ChargingSessionEntity(
            id = "c_shared",
            carId = null,
            startDateMs = ms("2026-09-01"),
            endDateMs = ms("2026-09-01"),
            kwh = 20.0,
            venue = ElectricityImportParser.VENUE_HOME,
            fingerprint = "fp_shared"
        )

        val archivedWithActiveGarage = ActivityFeedBuilder.build(
            input = ActivityFeedInput(cars = listOf(tesla, archivedEv), chargingSessions = listOf(sharedSession)),
            filter = ActivityFeedFilter(selectedCarId = "ev_arch", strictCarScope = true),
            zoneId = zone
        )
        assertTrue(archivedWithActiveGarage.allItems.isEmpty())

        val allArchivedGarage = ActivityFeedBuilder.build(
            input = ActivityFeedInput(cars = listOf(archivedEv), chargingSessions = listOf(sharedSession)),
            filter = ActivityFeedFilter(selectedCarId = "ev_arch", strictCarScope = true),
            zoneId = zone
        )
        assertEquals(listOf("charging_c_shared"), allArchivedGarage.allItems.map { it.key })
    }

    @Test
    fun `prorates multi-day Charger Usage Summary across Billing Periods custom rate and Work avoided cost`() {
        val septBill = UtilityBillEntity(
            id = "b_sept",
            providerName = "Utility A",
            startDateMs = ms("2026-09-01", 0),
            endDateMs = ms("2026-09-30", 23),
            totalKwh = 1000.0,
            totalAmount = 100.0,
            fixedCharges = 0.0,
            calculatedRate = 0.10,
            overrideRate = null,
            effectiveRate = 0.10,
            uploadedAtMs = ms("2026-10-01")
        )
        val octBill = septBill.copy(
            id = "b_oct",
            providerName = "Utility B",
            startDateMs = ms("2026-10-01", 0),
            endDateMs = ms("2026-10-31", 23),
            calculatedRate = 0.30,
            effectiveRate = 0.30,
            uploadedAtMs = ms("2026-11-01")
        )
        // 4-day summary: Sep 29, Sep 30 (2 days @ $0.10) + Oct 1, Oct 2 (2 days @ $0.30) -> avg $0.20/kWh.
        val crossBillSummary = ChargingSessionEntity(
            id = "sum_cross",
            carId = "ev1",
            startDateMs = ms("2026-09-29", 0),
            endDateMs = ms("2026-10-02", 23),
            kwh = 40.0,
            venue = ElectricityImportParser.VENUE_HOME,
            isSummary = true,
            fingerprint = "fp_sum_cross"
        )
        val partialSummary = crossBillSummary.copy(
            id = "sum_partial",
            startDateMs = ms("2026-10-31", 0),
            endDateMs = ms("2026-11-01", 23),
            kwh = 20.0,
            fingerprint = "fp_sum_partial"
        )
        val workSummary = crossBillSummary.copy(
            id = "sum_work",
            venue = ElectricityImportParser.VENUE_WORK,
            fingerprint = "fp_sum_work"
        )

        val billMode = ActivityFeedBuilder.build(
            input = ActivityFeedInput(
                cars = listOf(tesla),
                chargingSessions = listOf(crossBillSummary, partialSummary, workSummary),
                utilityBills = listOf(septBill, octBill),
                defaultElectricityRate = 0.15f,
                useCustomElectricityRate = false
            ),
            zoneId = zone
        )
        val byId = billMode.allItems.filterIsInstance<CarActivityItem.Charging>().associateBy { it.session.id }

        assertEquals(8.00, byId["sum_cross"]!!.costResolution.cost!!, 0.001)
        assertEquals(0.20, byId["sum_cross"]!!.costResolution.effectiveRate, 0.001)
        assertFalse(byId["sum_cross"]!!.costResolution.isEstimatedRate)
        assertEquals("2 bills", byId["sum_cross"]!!.costResolution.rateSourceLabel)

        // Oct 31 matched @ $0.30, Nov 1 estimated from latest bill @ $0.30 -> isEstimatedRate = true, "+ est."
        assertEquals(6.00, byId["sum_partial"]!!.costResolution.cost!!, 0.001)
        assertTrue(byId["sum_partial"]!!.costResolution.isEstimatedRate)
        assertEquals("Utility B + est.", byId["sum_partial"]!!.costResolution.rateSourceLabel)

        assertEquals(0.0, byId["sum_work"]!!.costResolution.cost!!, 0.001)
        assertEquals(8.00, byId["sum_work"]!!.costResolution.avoidedHomeCost, 0.001)

        val customMode = ActivityFeedBuilder.build(
            input = ActivityFeedInput(
                cars = listOf(tesla),
                chargingSessions = listOf(crossBillSummary),
                utilityBills = listOf(septBill, octBill),
                defaultElectricityRate = 0.12f,
                useCustomElectricityRate = true
            ),
            zoneId = zone
        )
        val customCross = customMode.allItems.filterIsInstance<CarActivityItem.Charging>().single()
        assertEquals(4.80, customCross.costResolution.cost!!, 0.001)
        assertEquals("Custom rate", customCross.costResolution.rateSourceLabel)
        assertFalse(customCross.costResolution.isEstimatedRate)
    }

    @Test
    fun `formatChargingSessionTimestamp includes year when requested and resolveInitialChargerCarId prevents cross-tab leak`() {
        val summary = ChargingSessionEntity(
            id = "s1",
            carId = "ev1",
            startDateMs = ms("2025-11-01", 0),
            endDateMs = ms("2025-11-30", 23),
            kwh = 120.0,
            venue = ElectricityImportParser.VENUE_HOME,
            isSummary = true,
            fingerprint = "fp1"
        )
        val midnightSingle = summary.copy(id = "s2", endDateMs = ms("2025-11-01", 0), isSummary = false)
        val timedSingle = summary.copy(id = "s3", startDateMs = ms("2025-11-05", 14), endDateMs = ms("2025-11-05", 16), isSummary = false)
        val overnight = summary.copy(id = "s4", startDateMs = ms("2025-11-05", 22), endDateMs = ms("2025-11-06", 6), isSummary = false)

        assertTrue(formatChargingSessionTimestamp(summary, includeYear = true, zoneId = zone).contains("2025"))
        assertFalse(formatChargingSessionTimestamp(summary, includeYear = false, zoneId = zone).contains("2025"))
        assertTrue(formatChargingSessionTimestamp(midnightSingle, includeYear = true, zoneId = zone).contains("2025"))
        assertTrue(formatChargingSessionTimestamp(timedSingle, includeYear = true, zoneId = zone).contains("2025"))
        assertFalse(formatChargingSessionTimestamp(timedSingle, includeYear = false, zoneId = zone).contains("2025"))
        assertTrue(formatChargingSessionTimestamp(overnight, includeYear = true, zoneId = zone).contains("2025"))

        assertNull(resolveInitialChargerCarId(GarageNavigationTab.ACTIVITY, activitySelectedCarId = null, insightsSelectedCarId = "ev1"))
        assertEquals("ev2", resolveInitialChargerCarId(GarageNavigationTab.ACTIVITY, activitySelectedCarId = "ev2", insightsSelectedCarId = "ev1"))
        assertEquals("ev1", resolveInitialChargerCarId(GarageNavigationTab.INSIGHTS, activitySelectedCarId = null, insightsSelectedCarId = "ev1"))
        assertNull(resolveInitialChargerCarId(GarageNavigationTab.GARAGE, activitySelectedCarId = "ev2", insightsSelectedCarId = "ev1"))
    }
}
