package com.example.car_logger.data.mock

import com.example.car_logger.data.backup.BackupPreferences
import com.example.car_logger.data.backup.BackupSummary
import com.example.car_logger.data.backup.CarBackup
import com.example.car_logger.data.backup.ChargingSessionBackup
import com.example.car_logger.data.backup.GarageBackupManager
import com.example.car_logger.data.backup.GarageBackupPayload
import com.example.car_logger.data.backup.GloveboxBackup
import com.example.car_logger.data.backup.MaintenanceRecordBackup
import com.example.car_logger.data.backup.OdometerLogBackup
import com.example.car_logger.data.backup.TireBackup
import com.example.car_logger.data.backup.UtilityBillBackup
import com.example.car_logger.data.local.AppDatabase
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.services.BillLineItemCategory
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.ParsedBillLineItem
import com.example.car_logger.services.UtilityBillSource
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

object MockDataSeeder {

    const val MOCK_CAR_TESLA_ID = "mock_car_tesla"
    const val MOCK_CAR_BLAZER_ID = "mock_car_blazer"
    const val MOCK_CAR_CIVIC_ID = "mock_car_civic"

    fun buildMockPayload(
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): GarageBackupPayload {
        val nowMs = today.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()

        fun dayMs(daysAgo: Long, hour: Int = 18): Long =
            today.minusDays(daysAgo).atTime(hour, 0).atZone(zoneId).toInstant().toEpochMilli()

        fun isoDate(daysAgo: Long): String = today.minusDays(daysAgo).toString()

        val cars = listOf(
            CarBackup(
                id = MOCK_CAR_TESLA_ID,
                make = "Tesla",
                model = "Model 3",
                year = 2023,
                licensePlate = "EV-3042",
                vin = "5YJ3E1EB4PF100001",
                odometer = 24850,
                isEv = true,
                isArchived = false,
                trim = "Long Range AWD",
                bodyStyle = "Sedan",
                tireRotationInterval = 6250,
                telemetryProvider = OdometerSyncService.PROVIDER_TESLA,
                telemetryStatus = "Mock Data",
                lastOdometerSyncTime = nowMs
            ),
            CarBackup(
                id = MOCK_CAR_BLAZER_ID,
                make = "Chevrolet",
                model = "Blazer EV",
                year = 2024,
                licensePlate = "BLZ-2024",
                vin = "3GNKDCRJ8RS100002",
                odometer = 11420,
                isEv = true,
                isArchived = false,
                trim = "RS AWD",
                bodyStyle = "SUV",
                tireRotationInterval = 7500,
                telemetryProvider = OdometerSyncService.PROVIDER_SMARTCAR,
                telemetryStatus = "Mock Data",
                lastOdometerSyncTime = nowMs
            ),
            CarBackup(
                id = MOCK_CAR_CIVIC_ID,
                make = "Honda",
                model = "Civic",
                year = 2020,
                licensePlate = "HND-5830",
                vin = "2HGFC1F99LH100003",
                odometer = 58300,
                isEv = false,
                isArchived = false,
                trim = "Touring",
                bodyStyle = "Sedan",
                tireRotationInterval = 5000
            )
        )

        val maintenanceRecords = listOf(
            MaintenanceRecordBackup(
                id = "mock_rec_1",
                carId = MOCK_CAR_TESLA_ID,
                title = "Tire Rotation",
                date = isoDate(128),
                odometer = 19000,
                description = "Rotated all four Michelin Pilot Sport All Season 4 tires and checked alignment.",
                cost = 55.0
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_2",
                carId = MOCK_CAR_TESLA_ID,
                title = "Cabin Air Filter Replacement",
                date = isoDate(74),
                odometer = 21600,
                description = "Replaced dual HEPA cabin air filters and cleaned evaporator coil.",
                cost = 84.50
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_3",
                carId = MOCK_CAR_TESLA_ID,
                title = "Wiper Blades Replacement",
                date = isoDate(21),
                odometer = 23950,
                description = "Installed OEM Bosch Aerotwin front wiper blades.",
                cost = 42.0
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_4",
                carId = MOCK_CAR_TESLA_ID,
                title = "Tire Rotation",
                date = isoDate(295),
                odometer = 12750,
                description = "Scheduled 6,250-mile tire rotation and tread depth check (7/32\").",
                cost = 50.0
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_5",
                carId = MOCK_CAR_BLAZER_ID,
                title = "Tire Rotation & Multi-Point Inspection",
                date = isoDate(112),
                odometer = 7200,
                description = "Dealer 7,500-mile rotation, brake pad inspection, and software module update.",
                cost = 35.0
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_6",
                carId = MOCK_CAR_BLAZER_ID,
                title = "Cabin Air Filter Replacement",
                date = isoDate(34),
                odometer = 10500,
                description = "Replaced interior particulate filter.",
                cost = 48.75
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_7",
                carId = MOCK_CAR_BLAZER_ID,
                title = "Wheel Alignment Check",
                date = isoDate(18),
                odometer = 10980,
                description = "Four-wheel alignment verified within factory spec.",
                cost = 119.0
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_8",
                carId = MOCK_CAR_CIVIC_ID,
                title = "Synthetic Oil & Filter Change",
                date = isoDate(42),
                odometer = 56200,
                description = "0W-20 full synthetic oil change and Honda OEM oil filter.",
                cost = 78.40
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_9",
                carId = MOCK_CAR_CIVIC_ID,
                title = "Tire Rotation",
                date = isoDate(42),
                odometer = 56200,
                description = "Rotated tires alongside oil service.",
                cost = 25.0
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_10",
                carId = MOCK_CAR_CIVIC_ID,
                title = "Brake Fluid Flush",
                date = isoDate(165),
                odometer = 51400,
                description = "DOT 3 brake fluid exchange and line bleed.",
                cost = 145.0
            ),
            MaintenanceRecordBackup(
                id = "mock_rec_11",
                carId = MOCK_CAR_CIVIC_ID,
                title = "Engine & Cabin Air Filters",
                date = isoDate(240),
                odometer = 48900,
                description = "Replaced engine intake air filter and activated charcoal cabin filter.",
                cost = 64.25
            )
        )

        val tires = listOf(
            TireBackup(
                id = "mock_tire_tesla",
                carId = MOCK_CAR_TESLA_ID,
                manufacturer = "Michelin",
                model = "Pilot Sport All Season 4",
                dateInstalled = isoDate(420),
                odometerInstalled = 6200,
                estimatedTreadLifeMiles = 45000,
                lastRotationDate = isoDate(128),
                lastRotationOdometer = 19000
            ),
            TireBackup(
                id = "mock_tire_blazer",
                carId = MOCK_CAR_BLAZER_ID,
                manufacturer = "Bridgestone",
                model = "Alenza A/S 02 EV",
                dateInstalled = isoDate(360),
                odometerInstalled = 12,
                estimatedTreadLifeMiles = 50000,
                lastRotationDate = isoDate(112),
                lastRotationOdometer = 7200
            ),
            TireBackup(
                id = "mock_tire_civic",
                carId = MOCK_CAR_CIVIC_ID,
                manufacturer = "Continental",
                model = "PureContact LS",
                dateInstalled = isoDate(320),
                odometerInstalled = 44100,
                estimatedTreadLifeMiles = 65000,
                lastRotationDate = isoDate(42),
                lastRotationOdometer = 56200
            )
        )

        val gloveboxes = listOf(
            GloveboxBackup(
                carId = MOCK_CAR_TESLA_ID,
                registrationUrl = "https://example.com/mock/model3-registration.pdf",
                insuranceUrl = "https://example.com/mock/model3-insurance.pdf",
                manualUrl = "https://www.tesla.com/ownersmanual/model3/en_us/"
            ),
            GloveboxBackup(
                carId = MOCK_CAR_BLAZER_ID,
                registrationUrl = "https://example.com/mock/blazer-registration.pdf",
                insuranceUrl = "https://example.com/mock/blazer-insurance.pdf",
                manualUrl = "https://www.chevrolet.com/support/vehicle/manuals-guides"
            ),
            GloveboxBackup(
                carId = MOCK_CAR_CIVIC_ID,
                registrationUrl = "https://example.com/mock/civic-registration.pdf",
                insuranceUrl = "https://example.com/mock/civic-insurance.pdf",
                manualUrl = "https://mygarage.honda.com/"
            )
        )

        // Generate 45 daily odometer logs up to today for both EVs (strictly monotonic).
        val odometerLogs = mutableListOf<OdometerLogBackup>()
        val teslaDailyIncrements = listOf(
            38, 44, 31, 52, 60, 24, 18,
            41, 47, 36, 49, 55, 29, 22,
            45, 39, 51, 43, 62, 33, 21,
            40, 48, 35, 54, 58, 27, 19,
            42, 46, 37, 50, 61, 26, 20,
            44, 39, 48, 53, 57, 28, 24,
            43, 41
        ) // 44 increments -> 45 daily points ending at 24850
        var teslaOdo = 24850 - teslaDailyIncrements.sum()
        for (dayIndex in 0..44) {
            val daysAgo = (44 - dayIndex).toLong()
            if (dayIndex > 0) {
                teslaOdo += teslaDailyIncrements[dayIndex - 1]
            }
            odometerLogs.add(
                OdometerLogBackup(
                    id = "mock_odo_tesla_${dayIndex.toString().padStart(2, '0')}",
                    carId = MOCK_CAR_TESLA_ID,
                    odometer = teslaOdo,
                    timestamp = dayMs(daysAgo, hour = 20),
                    source = OdometerSyncService.PROVIDER_TESLA
                )
            )
        }

        val blazerDailyIncrements = listOf(
            26, 32, 24, 35, 42, 48, 30,
            28, 31, 22, 39, 44, 52, 27,
            25, 34, 29, 36, 41, 46, 23,
            30, 33, 25, 38, 45, 50, 29,
            27, 35, 24, 37, 43, 49, 26,
            29, 31, 28, 36, 40, 47, 25,
            32, 34
        ) // 44 increments -> 45 daily points ending at 11420
        var blazerOdo = 11420 - blazerDailyIncrements.sum()
        for (dayIndex in 0..44) {
            val daysAgo = (44 - dayIndex).toLong()
            if (dayIndex > 0) {
                blazerOdo += blazerDailyIncrements[dayIndex - 1]
            }
            odometerLogs.add(
                OdometerLogBackup(
                    id = "mock_odo_blazer_${dayIndex.toString().padStart(2, '0')}",
                    carId = MOCK_CAR_BLAZER_ID,
                    odometer = blazerOdo,
                    timestamp = dayMs(daysAgo, hour = 21),
                    source = OdometerSyncService.PROVIDER_SMARTCAR
                )
            )
        }

        val utilityBills = listOf(
            UtilityBillBackup(
                id = "mock_bill_1",
                providerName = "Metro Electric",
                startDateMs = dayMs(90, hour = 0),
                endDateMs = dayMs(61, hour = 23),
                totalKwh = 1180.0,
                totalAmount = 221.40,
                fixedCharges = 16.50,
                calculatedRate = 0.1736,
                overrideRate = null,
                effectiveRate = 0.1736,
                uploadedAtMs = dayMs(60, hour = 10)
            ),
            UtilityBillBackup(
                id = "mock_bill_2",
                providerName = "Metro Electric",
                startDateMs = dayMs(60, hour = 0),
                endDateMs = dayMs(31, hour = 23),
                totalKwh = 1240.0,
                totalAmount = 237.30,
                fixedCharges = 16.50,
                calculatedRate = 0.1781,
                overrideRate = null,
                effectiveRate = 0.1781,
                uploadedAtMs = dayMs(30, hour = 10)
            ),
            UtilityBillBackup(
                id = "mock_bill_3",
                providerName = "Metro Electric",
                startDateMs = dayMs(30, hour = 0),
                endDateMs = dayMs(1, hour = 23),
                totalKwh = 1125.0,
                totalAmount = 207.75,
                fixedCharges = 16.50,
                calculatedRate = 0.1700,
                overrideRate = null,
                effectiveRate = 0.1700,
                uploadedAtMs = dayMs(0, hour = 10),
                source = UtilityBillSource.GEMINI,
                fileName = "metro_electric_statement.pdf",
                distributionRatePerKwh = 0.068,
                breakdownItems = listOf(
                    ParsedBillLineItem(
                        label = "Power Supply Energy",
                        category = BillLineItemCategory.OFF_PEAK_SUPPLY,
                        kwh = 1125.0,
                        ratePerKwh = 0.102,
                        amount = 114.75
                    ),
                    ParsedBillLineItem(
                        label = "Delivery & Distribution",
                        category = BillLineItemCategory.DISTRIBUTION,
                        kwh = 1125.0,
                        ratePerKwh = 0.068,
                        amount = 76.50
                    ),
                    ParsedBillLineItem(
                        label = "Customer Service Charge",
                        category = BillLineItemCategory.FIXED,
                        kwh = null,
                        ratePerKwh = null,
                        amount = 16.50
                    )
                )
            )
        )

        data class SessionSpec(
            val daysAgo: Long,
            val carId: String,
            val kwh: Double,
            val venue: String,
            val directCost: Double?,
            val chargerName: String
        )

        val sessionSpecs = listOf(
            SessionSpec(58, MOCK_CAR_TESLA_ID, 38.4, ElectricityImportParser.VENUE_HOME, null, "Wall Connector Gen 3"),
            SessionSpec(55, MOCK_CAR_BLAZER_ID, 44.2, ElectricityImportParser.VENUE_HOME, null, "Universal Wall Connector"),
            SessionSpec(52, MOCK_CAR_TESLA_ID, 22.8, ElectricityImportParser.VENUE_WORK, 0.0, "Workplace Level 2"),
            SessionSpec(49, MOCK_CAR_TESLA_ID, 41.0, ElectricityImportParser.VENUE_HOME, null, "Wall Connector Gen 3"),
            SessionSpec(46, MOCK_CAR_BLAZER_ID, 36.5, ElectricityImportParser.VENUE_PUBLIC, 15.33, "Electrify America"),
            SessionSpec(44, MOCK_CAR_TESLA_ID, 33.7, ElectricityImportParser.VENUE_HOME, null, "Wall Connector Gen 3"),
            SessionSpec(41, MOCK_CAR_BLAZER_ID, 28.9, ElectricityImportParser.VENUE_WORK, 0.0, "Workplace Level 2"),
            SessionSpec(38, MOCK_CAR_TESLA_ID, 46.2, ElectricityImportParser.VENUE_PUBLIC, 17.56, "Tesla Supercharger"),
            SessionSpec(35, MOCK_CAR_BLAZER_ID, 39.6, ElectricityImportParser.VENUE_HOME, null, "Universal Wall Connector"),
            SessionSpec(32, MOCK_CAR_TESLA_ID, 31.5, ElectricityImportParser.VENUE_HOME, null, "Wall Connector Gen 3"),
            SessionSpec(29, MOCK_CAR_TESLA_ID, 24.1, ElectricityImportParser.VENUE_WORK, 0.0, "Workplace Level 2"),
            SessionSpec(26, MOCK_CAR_BLAZER_ID, 42.0, ElectricityImportParser.VENUE_HOME, null, "Universal Wall Connector"),
            SessionSpec(23, MOCK_CAR_TESLA_ID, 35.8, ElectricityImportParser.VENUE_HOME, null, "Wall Connector Gen 3"),
            SessionSpec(20, MOCK_CAR_BLAZER_ID, 31.4, ElectricityImportParser.VENUE_WORK, 0.0, "Workplace Level 2"),
            SessionSpec(18, MOCK_CAR_TESLA_ID, 49.5, ElectricityImportParser.VENUE_PUBLIC, 18.81, "Tesla Supercharger"),
            SessionSpec(15, MOCK_CAR_BLAZER_ID, 37.2, ElectricityImportParser.VENUE_HOME, null, "Universal Wall Connector"),
            SessionSpec(12, MOCK_CAR_TESLA_ID, 34.6, ElectricityImportParser.VENUE_HOME, null, "Wall Connector Gen 3"),
            SessionSpec(10, MOCK_CAR_BLAZER_ID, 27.5, ElectricityImportParser.VENUE_WORK, 0.0, "Workplace Level 2"),
            SessionSpec(8, MOCK_CAR_TESLA_ID, 29.3, ElectricityImportParser.VENUE_HOME, null, "Wall Connector Gen 3"),
            SessionSpec(6, MOCK_CAR_BLAZER_ID, 40.8, ElectricityImportParser.VENUE_PUBLIC, 16.73, "EVgo Fast Charger"),
            SessionSpec(4, MOCK_CAR_TESLA_ID, 21.6, ElectricityImportParser.VENUE_WORK, 0.0, "Workplace Level 2"),
            SessionSpec(3, MOCK_CAR_BLAZER_ID, 33.9, ElectricityImportParser.VENUE_HOME, null, "Universal Wall Connector"),
            SessionSpec(2, MOCK_CAR_TESLA_ID, 36.2, ElectricityImportParser.VENUE_HOME, null, "Wall Connector Gen 3"),
            SessionSpec(1, MOCK_CAR_BLAZER_ID, 25.4, ElectricityImportParser.VENUE_HOME, null, "Universal Wall Connector")
        )

        val chargingSessions = sessionSpecs.mapIndexed { idx, spec ->
            val startMs = dayMs(spec.daysAgo, hour = 19)
            val endMs = dayMs(spec.daysAgo, hour = 22)
            val roundedKwh = (spec.kwh * 10.0).roundToInt() / 10.0
            ChargingSessionBackup(
                id = "mock_session_${idx + 1}",
                carId = spec.carId,
                startDateMs = startMs,
                endDateMs = endMs,
                kwh = roundedKwh,
                venue = spec.venue,
                directCost = spec.directCost,
                chargerName = spec.chargerName,
                isSummary = false,
                fingerprint = "mock_fp_${spec.carId}_${spec.daysAgo}_${spec.venue}_$idx",
                uploadBatchId = "mock_seed_batch",
                uploadedAtMs = nowMs
            )
        }

        val preferences = BackupPreferences(
            garageName = "Beta Garage",
            gasPrice = 3.65f,
            baselineMpg = 28.0f,
            defaultElectricityRate = 0.17f,
            useCustomElectricityRate = false,
            wallConnectorGen3CarId = MOCK_CAR_TESLA_ID,
            wallConnectorUniversalCarId = MOCK_CAR_BLAZER_ID
        )

        return GarageBackupPayload(
            schemaVersion = GarageBackupManager.CURRENT_SCHEMA_VERSION,
            exportedAtMs = nowMs,
            appVersionName = "mock-seed",
            preferences = preferences,
            cars = cars,
            maintenanceRecords = maintenanceRecords,
            tires = tires,
            gloveboxes = gloveboxes,
            odometerLogs = odometerLogs,
            utilityBills = utilityBills,
            chargingSessions = chargingSessions
        )
    }

    suspend fun seedMockData(
        database: AppDatabase,
        preferencesManager: PreferencesManager
    ): BackupSummary = GarageBackupManager.restorePayload(
        database = database,
        preferencesManager = preferencesManager,
        payload = buildMockPayload()
    )

    suspend fun seedIfFirstLaunch(
        database: AppDatabase,
        preferencesManager: PreferencesManager
    ): Boolean {
        if (preferencesManager.isMockSeedInitialized()) {
            return false
        }
        if (database.carDao().getCarCount() > 0) {
            preferencesManager.setMockSeedInitialized(true)
            return false
        }
        seedMockData(database, preferencesManager)
        return true
    }
}
