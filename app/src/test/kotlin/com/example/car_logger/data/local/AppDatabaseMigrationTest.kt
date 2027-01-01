package com.example.car_logger.data.local

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.GloveboxEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppDatabaseMigrationTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val schemaHelper: ClasspathMigrationTestHelper
        get() = ClasspathMigrationTestHelper(context)

    @Test
    fun `exported baseline schema v13 matches AppDatabase entities and DAOs`() = runTest {
        val dbName = "migration-test-v13-baseline.db"
        context.deleteDatabase(dbName)

        // Verify exported schema JSON can be loaded from test resources and matches version 13.
        assertEquals(13, schemaHelper.loadSchemaJson(13).getJSONObject("database").getInt("version"))

        // Create database strictly from exported 13.json.
        schemaHelper.createDatabase(dbName, 13).close()

        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val car = CarEntity(
                id = "car-ev-1",
                make = "Rivian",
                model = "R1S",
                year = 2025,
                odometer = 12_400,
                isEv = true,
                comparisonVehicleName = "Honda CR-V Hybrid",
                comparisonVehicleMpg = 37.0f,
                comparisonVehicleYear = 2025,
                comparisonVehicleSource = "EPA_CATALOG",
                comparisonVehiclePowertrain = "HYBRID",
                comparisonVehicleWinterLossPct = 20.0f
            )
            val benchmark = ComparisonBenchmarkEntity(
                id = "bench-1",
                carId = car.id,
                sortOrder = 0,
                name = "Honda CR-V Hybrid",
                year = 2025,
                source = "EPA_CATALOG",
                powertrain = "HYBRID",
                ratedMpg = 37.0f,
                electricMiPerKwh = null,
                evMileSharePct = 65,
                customWinterLossPct = 20.0f
            )
            val serviceRecord = MaintenanceRecordEntity(
                id = "sr-1",
                carId = car.id,
                title = "Tire Rotation",
                date = "2026-10-01",
                odometer = 12_000,
                cost = 95.0,
                localReceiptPath = "/files/receipts/sr-1.jpg"
            )
            val fuelFillUp = FuelFillUpEntity(
                id = "fuel-1",
                carId = car.id,
                date = "2026-10-02",
                timestampMs = 1_759_363_200_000L,
                gallons = 11.5,
                totalCost = 40.25,
                pricePerGallon = 3.50,
                odometer = 12_100,
                isFullTank = true,
                stationName = "Costco"
            )
            val utilityBill = UtilityBillEntity(
                id = "bill-1",
                providerName = "PG&E",
                startDateMs = 1_756_684_800_000L,
                endDateMs = 1_759_276_800_000L,
                totalKwh = 850.0,
                totalAmount = 255.0,
                fixedCharges = 15.0,
                calculatedRate = 0.28235,
                effectiveRate = 0.28235,
                uploadedAtMs = 1_759_363_200_000L,
                source = "SMART_SCAN",
                fileName = "pge-sep.pdf",
                isTouPlan = true,
                offPeakSupplyRate = 0.24,
                onPeakSupplyRate = 0.42,
                distributionRatePerKwh = 0.10,
                offPeakKwh = 700.0,
                onPeakKwh = 150.0,
                breakdownItemsJson = "[]"
            )
            val chargingSession = ChargingSessionEntity(
                id = "chg-1",
                carId = car.id,
                startDateMs = 1_759_276_800_000L,
                endDateMs = 1_759_291_200_000L,
                kwh = 48.2,
                venue = "HOME",
                isSummary = false,
                fingerprint = "fp-chg-1",
                uploadBatchId = "batch-1",
                uploadedAtMs = 1_759_363_200_000L
            )

            db.carDao().insertCar(car)
            db.comparisonBenchmarkDao().insertBenchmark(benchmark)
            db.maintenanceRecordDao().insertRecord(serviceRecord)
            db.fuelFillUpDao().insertFillUp(fuelFillUp)
            db.utilityBillDao().insertBill(utilityBill)
            db.chargingSessionDao().insertSession(chargingSession)

            assertEquals(car, db.carDao().getCarById(car.id))
            assertEquals(listOf(benchmark), db.comparisonBenchmarkDao().getBenchmarksListForCar(car.id))
            assertEquals(serviceRecord, db.maintenanceRecordDao().getRecordById(serviceRecord.id))
            assertEquals(fuelFillUp, db.fuelFillUpDao().getFillUpById(fuelFillUp.id))
            assertEquals(listOf(utilityBill), db.utilityBillDao().getAllBillsList())
            assertEquals(listOf(chargingSession), db.chargingSessionDao().getAllSessionsList())
            assertNotNull(db.openHelper.writableDatabase)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `opening database with unmigrated version throws instead of wiping user data`() {
        val dbName = "migration-test-no-destructive-fallback.db"
        context.deleteDatabase(dbName)

        val rawDb = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            createCarsTable(rawDb, version = 1)
            createMaintenanceRecordsTable(rawDb, includeLocalReceiptPath = false)
            rawDb.execSQL(
                "INSERT INTO cars (id, make, model, year, odometer, isEv, isArchived) " +
                    "VALUES ('car-keep-1', 'Toyota', 'RAV4', 2022, 42000, 0, 0)"
            )
            rawDb.execSQL(
                "INSERT INTO maintenance_records (id, carId, title, date, odometer, cost) " +
                    "VALUES ('sr-keep-1', 'car-keep-1', 'Oil Change', '2026-09-10', 41500, 89.5)"
            )
            rawDb.version = 99
        } finally {
            rawDb.close()
        }

        val db = AppDatabase.createDatabaseBuilder(context, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            assertThrows(IllegalStateException::class.java) {
                db.openHelper.writableDatabase
            }
        } finally {
            db.close()
        }

        val checkDb = SQLiteDatabase.openDatabase(
            context.getDatabasePath(dbName).path,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        try {
            assertEquals(1, queryCount(checkDb, "SELECT COUNT(*) FROM cars WHERE id = 'car-keep-1'"))
            assertEquals(1, queryCount(checkDb, "SELECT COUNT(*) FROM maintenance_records WHERE id = 'sr-keep-1'"))
        } finally {
            checkDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migrating from v1 to v12 preserves vehicle, Service Record, tire, and glovebox rows`() = runTest {
        val dbName = "migration-test-v1-to-v12.db"
        context.deleteDatabase(dbName)

        createHistoricalDatabase(dbName, version = 1) { rawDb ->
            rawDb.execSQL(
                """
                INSERT INTO cars (
                    id, make, model, year, imageUrl, localImagePath, licensePlate, vin,
                    odometer, isEv, isArchived, trim, bodyStyle, tireRotationInterval
                ) VALUES (
                    'car-v1-1', 'Subaru', 'Outback', 2021, 'https://img/outback.png', NULL,
                    'ABC123', '4S4BTANC1M3123456', 38500, 0, 0, 'Limited', 'Wagon', 6000
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO maintenance_records (
                    id, carId, title, date, odometer, description, receiptUrl, cost, driveFileId
                ) VALUES (
                    'sr-v1-1', 'car-v1-1', 'Oil Change', '2025-11-15', 36000,
                    'Synthetic 0W-20', 'https://drive/rec-1', 92.50, 'drive-file-1'
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO tires (
                    id, carId, manufacturer, model, dateInstalled, odometerInstalled,
                    estimatedTreadLifeMiles, lastRotationDate, lastRotationOdometer, receiptUrl
                ) VALUES (
                    'tire-v1-1', 'car-v1-1', 'Michelin', 'CrossClimate2', '2024-04-01', 20000,
                    60000, '2025-10-01', 35000, 'https://drive/tire-1'
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO glovebox (carId, registrationUrl, insuranceUrl, manualUrl)
                VALUES ('car-v1-1', 'https://drive/reg', 'https://drive/ins', 'https://drive/man')
                """.trimIndent()
            )
        }

        migrateAndValidateToLatest(dbName)

        val db = AppDatabase.createDatabaseBuilder(context, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val expectedCar = CarEntity(
                id = "car-v1-1",
                make = "Subaru",
                model = "Outback",
                year = 2021,
                imageUrl = "https://img/outback.png",
                localImagePath = null,
                licensePlate = "ABC123",
                vin = "4S4BTANC1M3123456",
                odometer = 38_500,
                isEv = false,
                isArchived = false,
                trim = "Limited",
                bodyStyle = "Wagon",
                tireRotationInterval = 6_000
            )
            val expectedRecord = MaintenanceRecordEntity(
                id = "sr-v1-1",
                carId = "car-v1-1",
                title = "Oil Change",
                date = "2025-11-15",
                odometer = 36_000,
                description = "Synthetic 0W-20",
                receiptUrl = "https://drive/rec-1",
                cost = 92.50,
                driveFileId = "drive-file-1",
                localReceiptPath = null
            )
            val expectedTire = TireEntity(
                id = "tire-v1-1",
                carId = "car-v1-1",
                manufacturer = "Michelin",
                model = "CrossClimate2",
                dateInstalled = "2024-04-01",
                odometerInstalled = 20_000,
                estimatedTreadLifeMiles = 60_000,
                lastRotationDate = "2025-10-01",
                lastRotationOdometer = 35_000,
                receiptUrl = "https://drive/tire-1"
            )
            val expectedGlovebox = GloveboxEntity(
                carId = "car-v1-1",
                registrationUrl = "https://drive/reg",
                insuranceUrl = "https://drive/ins",
                manualUrl = "https://drive/man"
            )

            assertEquals(expectedCar, db.carDao().getCarById("car-v1-1"))
            assertEquals(expectedRecord, db.maintenanceRecordDao().getRecordById("sr-v1-1"))
            assertEquals(listOf(expectedTire), db.tireDao().getAllTiresList())
            assertEquals(expectedGlovebox, db.gloveboxDao().getGloveboxDirect("car-v1-1"))

            // Verify all tables introduced across v4-v10 exist and accept queries.
            assertTrue(db.odometerLogDao().getAllLogsList().isEmpty())
            assertTrue(db.utilityBillDao().getAllBillsList().isEmpty())
            assertTrue(db.chargingSessionDao().getAllSessionsList().isEmpty())
            assertTrue(db.gasPriceSnapshotDao().getAllSnapshotsList().isEmpty())
            assertTrue(db.fuelFillUpDao().getAllFillUpsList().isEmpty())
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migrating from v5 to v12 backfills Charging Session upload timestamp and defaults Utility Bill columns`() = runTest {
        val dbName = "migration-test-v5-to-v12.db"
        context.deleteDatabase(dbName)

        createHistoricalDatabase(dbName, version = 5) { rawDb ->
            rawDb.execSQL(
                """
                    INSERT INTO cars (
                        id, make, model, year, odometer, isEv, isArchived,
                        telemetryProvider, telemetryStatus, lastOdometerSyncTime,
                        driveFolderId, driveFolderName
                    ) VALUES (
                        'car-v5-ev', 'Rivian', 'R1T', 2024, 15200, 1, 0,
                        'SMARTCAR', 'CONNECTED', 1740000000000, 'folder-1', 'R1T Docs'
                    )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                    INSERT INTO maintenance_records (id, carId, title, date, odometer, cost)
                    VALUES ('sr-v5-1', 'car-v5-ev', 'Cabin Filter', '2025-02-10', 14800, 45.0)
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                    INSERT INTO utility_bills (
                        id, providerName, startDateMs, endDateMs, totalKwh, totalAmount,
                        fixedCharges, calculatedRate, overrideRate, effectiveRate, uploadedAtMs
                    ) VALUES (
                        'bill-v5-1', 'ConEd', 1735689600000, 1738368000000, 720.0, 216.0,
                        18.0, 0.275, NULL, 0.275, 1738454400000
                    )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                    INSERT INTO charging_sessions (
                        id, carId, startDateMs, endDateMs, kwh, venue,
                        directCost, chargerName, isSummary, fingerprint
                    ) VALUES (
                        'chg-v5-1', 'car-v5-ev', 1736035200000, 1736049600000, 42.5, 'HOME',
                        NULL, 'Garage Wallbox', 0, 'fp-v5-1'
                    )
                """.trimIndent()
            )
        }

        migrateAndValidateToLatest(dbName)

        val db = AppDatabase.createDatabaseBuilder(context, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val car = db.carDao().getCarById("car-v5-ev")
            assertNotNull(car)
            assertEquals("SMARTCAR", car?.telemetryProvider)
            assertEquals("folder-1", car?.driveFolderId)

            val record = db.maintenanceRecordDao().getRecordById("sr-v5-1")
            assertNotNull(record)
            assertEquals("Cabin Filter", record?.title)
            assertNull(record?.localReceiptPath)

            val bills = db.utilityBillDao().getAllBillsList()
            assertEquals(1, bills.size)
            val bill = bills.single()
            assertEquals("bill-v5-1", bill.id)
            assertEquals("ConEd", bill.providerName)
            assertEquals(720.0, bill.totalKwh, 0.0001)
            assertEquals(0.275, bill.effectiveRate, 0.0001)
            assertFalse(bill.isTouPlan)
            assertNull(bill.source)
            assertNull(bill.fileName)
            assertNull(bill.offPeakSupplyRate)
            assertNull(bill.onPeakSupplyRate)
            assertNull(bill.distributionRatePerKwh)
            assertNull(bill.offPeakKwh)
            assertNull(bill.onPeakKwh)
            assertNull(bill.breakdownItemsJson)

            val sessions = db.chargingSessionDao().getAllSessionsList()
            assertEquals(1, sessions.size)
            val session = sessions.single()
            assertEquals("chg-v5-1", session.id)
            assertEquals("fp-v5-1", session.fingerprint)
            assertEquals(42.5, session.kwh, 0.0001)
            assertNull(session.uploadBatchId)
            assertTrue("Expected backfilled uploadedAtMs > 0", session.uploadedAtMs > 0L)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migrating from v10 to v12 preserves gas and EV garage records across all DAOs`() = runTest {
        val dbName = "migration-test-v10-to-v12.db"
        context.deleteDatabase(dbName)

        createHistoricalDatabase(dbName, version = 10) { rawDb ->
            rawDb.execSQL(
                """
                INSERT INTO cars (
                    id, make, model, year, odometer, isEv, isArchived,
                    comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                    comparisonVehicleSource
                ) VALUES (
                    'car-v10-ev', 'Tesla', 'Model Y', 2024, 19000, 1, 0,
                    'Toyota RAV4 Hybrid', 40.0, 2024, 'EPA'
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO cars (id, make, model, year, odometer, isEv, isArchived)
                VALUES ('car-v10-gas', 'Honda', 'Civic', 2020, 54000, 0, 0)
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO maintenance_records (
                    id, carId, title, date, odometer, cost, localReceiptPath
                ) VALUES (
                    'sr-v10-1', 'car-v10-gas', 'Brake Fluid Flush', '2026-03-14', 52000,
                    140.0, '/data/receipts/brake.jpg'
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO fuel_fill_ups (
                    id, carId, date, timestampMs, gallons, totalCost, pricePerGallon,
                    odometer, isFullTank, stationName, notes, localReceiptPath
                ) VALUES (
                    'fuel-v10-1', 'car-v10-gas', '2026-03-15', 1773532800000, 10.4, 37.44,
                    3.60, 52100, 1, 'Shell', 'Regular 87', '/data/receipts/fuel.jpg'
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO utility_bills (
                    id, providerName, startDateMs, endDateMs, totalKwh, totalAmount,
                    fixedCharges, calculatedRate, overrideRate, effectiveRate, uploadedAtMs
                ) VALUES (
                    'bill-v10-1', 'Xcel Energy', 1772323200000, 1774915200000, 910.0, 182.0,
                    14.0, 0.18461, NULL, 0.18461, 1775001600000
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO charging_sessions (
                    id, carId, startDateMs, endDateMs, kwh, venue, directCost,
                    chargerName, isSummary, fingerprint, uploadBatchId, uploadedAtMs
                ) VALUES (
                    'chg-v10-1', 'car-v10-ev', 1773619200000, 1773633600000, 55.0, 'HOME',
                    NULL, 'Wall Connector', 0, 'fp-v10-1', 'batch-10', 1773705600000
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO gas_price_snapshots (dateIso, epochDay, stateCode, pricePerGallon, fetchedAtMs)
                VALUES ('2026-03-15', 20527, 'CO', 3.49, 1773532800000)
                """.trimIndent()
            )
        }

        migrateAndValidateToLatest(dbName)

        val db = AppDatabase.createDatabaseBuilder(context, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val evCar = db.carDao().getCarById("car-v10-ev")
            val gasCar = db.carDao().getCarById("car-v10-gas")
            assertNotNull(evCar)
            assertNotNull(gasCar)
            assertEquals("Toyota RAV4 Hybrid", evCar?.comparisonVehicleName)
            assertNull(evCar?.comparisonVehiclePowertrain)
            assertNull(evCar?.comparisonVehicleWinterLossPct)

            val record = db.maintenanceRecordDao().getRecordById("sr-v10-1")
            assertEquals("/data/receipts/brake.jpg", record?.localReceiptPath)

            val fillUp = db.fuelFillUpDao().getFillUpById("fuel-v10-1")
            assertEquals(
                FuelFillUpEntity(
                    id = "fuel-v10-1",
                    carId = "car-v10-gas",
                    date = "2026-03-15",
                    timestampMs = 1_773_532_800_000L,
                    gallons = 10.4,
                    totalCost = 37.44,
                    pricePerGallon = 3.60,
                    odometer = 52_100,
                    isFullTank = true,
                    stationName = "Shell",
                    notes = "Regular 87",
                    localReceiptPath = "/data/receipts/fuel.jpg"
                ),
                fillUp
            )

            val bill = db.utilityBillDao().getAllBillsList().single()
            assertEquals("bill-v10-1", bill.id)
            assertEquals("Xcel Energy", bill.providerName)
            assertFalse(bill.isTouPlan)
            assertNull(bill.breakdownItemsJson)

            val session = db.chargingSessionDao().getAllSessionsList().single()
            assertEquals("batch-10", session.uploadBatchId)
            assertEquals(1_773_705_600_000L, session.uploadedAtMs)

            assertEquals(
                listOf(
                    GasPriceSnapshotEntity(
                        dateIso = "2026-03-15",
                        epochDay = 20_527L,
                        stateCode = "CO",
                        pricePerGallon = 3.49,
                        fetchedAtMs = 1_773_532_800_000L
                    )
                ),
                db.gasPriceSnapshotDao().getAllSnapshotsList()
            )
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migrating from v11 to v12 preserves winter comparison fields and supports Utility Bill breakdown columns`() = runTest {
        val dbName = "migration-test-v11-to-v12.db"
        context.deleteDatabase(dbName)

        createHistoricalDatabase(dbName, version = 11) { rawDb ->
            rawDb.execSQL(
                """
                    INSERT INTO cars (
                        id, make, model, year, odometer, isEv, isArchived,
                        comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                        comparisonVehicleSource, comparisonVehiclePowertrain,
                        comparisonVehicleWinterLossPct
                    ) VALUES (
                        'car-v11-ev', 'Hyundai', 'Ioniq 5', 2025, 8400, 1, 0,
                        'Toyota Prius', 57.0, 2025, 'EPA', 'HYBRID', 22.5
                    )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                    INSERT INTO utility_bills (
                        id, providerName, startDateMs, endDateMs, totalKwh, totalAmount,
                        fixedCharges, calculatedRate, overrideRate, effectiveRate, uploadedAtMs
                    ) VALUES (
                        'bill-v11-1', 'SDG&E', 1775001600000, 1777593600000, 640.0, 240.0,
                        16.0, 0.35, NULL, 0.35, 1777680000000
                    )
                """.trimIndent()
            )
        }

        val db = AppDatabase.createDatabaseBuilder(context, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val car = db.carDao().getCarById("car-v11-ev")
            assertEquals("HYBRID", car?.comparisonVehiclePowertrain)
            assertEquals(22.5f, car?.comparisonVehicleWinterLossPct)

            val migratedBill = db.utilityBillDao().getAllBillsList().single()
            assertEquals("bill-v11-1", migratedBill.id)
            assertFalse(migratedBill.isTouPlan)
            assertNull(migratedBill.source)
            assertNull(migratedBill.breakdownItemsJson)

            val updatedBill = migratedBill.copy(
                source = "SMART_SCAN",
                fileName = "sdge-apr.pdf",
                isTouPlan = true,
                offPeakSupplyRate = 0.28,
                onPeakSupplyRate = 0.54,
                distributionRatePerKwh = 0.12,
                offPeakKwh = 500.0,
                onPeakKwh = 140.0,
                breakdownItemsJson = "[{\"label\":\"Customer Charge\",\"amount\":16.0}]"
            )
            db.utilityBillDao().insertBill(updatedBill)
            assertEquals(listOf(updatedBill), db.utilityBillDao().getAllBillsList())
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migration harness validates forward migration against exported v12 schema and catches drift`() {
        val dbName = "migration-test-harness-v12.db"
        context.deleteDatabase(dbName)

        // Valid v11 -> v12 migration passes full exported schema validation including dropped tables.
        createHistoricalDatabase(dbName, version = 11) { rawDb ->
            rawDb.execSQL(
                """
                INSERT INTO utility_bills (
                    id, providerName, startDateMs, endDateMs, totalKwh, totalAmount,
                    fixedCharges, calculatedRate, overrideRate, effectiveRate, uploadedAtMs
                ) VALUES (
                    'bill-harness-1', 'PGE', 1775001600000, 1777593600000, 500.0, 150.0,
                    10.0, 0.28, NULL, 0.28, 1777680000000
                )
                """.trimIndent()
            )
        }
        val migratedDb = schemaHelper.runMigrationsAndValidate(
            name = dbName,
            version = 12,
            validateDroppedTables = true,
            AppDatabase.MIGRATION_11_12
        )
        try {
            assertEquals(12, migratedDb.version)
            assertEquals(1, queryCount(migratedDb, "SELECT COUNT(*) FROM utility_bills WHERE id = 'bill-harness-1'"))

            // Verify unexpected leftover tables fail strict dropped-table validation.
            migratedDb.execSQL("CREATE TABLE stale_legacy_table (id TEXT PRIMARY KEY NOT NULL)")
        } finally {
            migratedDb.close()
        }

        try {
            assertThrows(IllegalStateException::class.java) {
                schemaHelper.runMigrationsAndValidate(
                    name = dbName,
                    version = 12,
                    validateDroppedTables = true
                ).close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migrating from v12 to v13 validates schema, backfills legacy comparisons, and cascades deletes`() = runTest {
        val dbName = "migration-test-v12-to-v13.db"
        context.deleteDatabase(dbName)

        createHistoricalDatabase(dbName, version = 12) { rawDb ->
            // 1. Legacy EPA source with explicit HYBRID powertrain & valid winter loss
            rawDb.execSQL(
                """
                INSERT INTO cars (
                    id, make, model, year, odometer, isEv, isArchived,
                    comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                    comparisonVehicleSource, comparisonVehiclePowertrain, comparisonVehicleWinterLossPct
                ) VALUES (
                    'car-epa-hybrid', 'Chevrolet', 'Blazer EV', 2025, 10000, 1, 0,
                    'Toyota RAV4 Hybrid', 40.0, 2025, 'EPA', 'HYBRID', 18.5
                )
                """.trimIndent()
            )
            // 2. Invalid powertrain -> infer HYBRID from name; out-of-range winter loss -> clamp to 60
            rawDb.execSQL(
                """
                INSERT INTO cars (
                    id, make, model, year, odometer, isEv, isArchived,
                    comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                    comparisonVehicleSource, comparisonVehiclePowertrain, comparisonVehicleWinterLossPct
                ) VALUES (
                    'car-infer-hybrid', 'Tesla', 'Model 3', 2024, 15000, 1, 0,
                    '2025 Ford Escape HEV FWD', 39.0, 2025, 'EPA_CATALOG', 'UNKNOWN', 85.0
                )
                """.trimIndent()
            )
            // 3. Mild hybrid with null powertrain -> infer GAS; negative winter loss -> clamp to 0
            rawDb.execSQL(
                """
                INSERT INTO cars (
                    id, make, model, year, odometer, isEv, isArchived,
                    comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                    comparisonVehicleSource, comparisonVehiclePowertrain, comparisonVehicleWinterLossPct
                ) VALUES (
                    'car-mild-hybrid', 'Rivian', 'R1S', 2025, 9000, 1, 0,
                    '2025 Mazda CX-90 3.3L Mild Hybrid AWD', 25.0, 2025, 'CUSTOM', NULL, -5.0
                )
                """.trimIndent()
            )
            // 4. Blank name but valid positive MPG -> fallback label "32 MPG"
            rawDb.execSQL(
                """
                INSERT INTO cars (
                    id, make, model, year, odometer, isEv, isArchived,
                    comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                    comparisonVehicleSource, comparisonVehiclePowertrain, comparisonVehicleWinterLossPct
                ) VALUES (
                    'car-mpg-only', 'Lucid', 'Air', 2025, 5000, 1, 0,
                    '   ', 32.0, NULL, NULL, NULL, NULL
                )
                """.trimIndent()
            )
            // 5. No comparison configured -> skipped
            rawDb.execSQL(
                """
                INSERT INTO cars (
                    id, make, model, year, odometer, isEv, isArchived,
                    comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                    comparisonVehicleSource, comparisonVehiclePowertrain, comparisonVehicleWinterLossPct
                ) VALUES (
                    'car-empty', 'Honda', 'Civic', 2022, 30000, 0, 0,
                    NULL, NULL, NULL, NULL, NULL, NULL
                )
                """.trimIndent()
            )
            // 6. Name present but MPG null -> skipped (cannot invent rated MPG)
            rawDb.execSQL(
                """
                INSERT INTO cars (
                    id, make, model, year, odometer, isEv, isArchived,
                    comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                    comparisonVehicleSource, comparisonVehiclePowertrain, comparisonVehicleWinterLossPct
                ) VALUES (
                    'car-no-mpg', 'Ford', 'Mustang Mach-E', 2024, 12000, 1, 0,
                    'BMW 330i', NULL, 2024, 'EPA', 'GAS', NULL
                )
                """.trimIndent()
            )
        }

        val migratedDb = schemaHelper.runMigrationsAndValidate(
            name = dbName,
            version = 13,
            validateDroppedTables = true,
            AppDatabase.MIGRATION_12_13
        )
        migratedDb.close()

        val db = AppDatabase.createDatabaseBuilder(context, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val allBenchmarks = db.comparisonBenchmarkDao().getAllBenchmarksList()
            assertEquals(4, allBenchmarks.size)

            val b1 = allBenchmarks.single { it.carId == "car-epa-hybrid" }
            assertEquals("migrated_car-epa-hybrid_0", b1.id)
            assertEquals(0, b1.sortOrder)
            assertEquals("Toyota RAV4 Hybrid", b1.name)
            assertEquals(2025, b1.year)
            assertEquals("EPA_CATALOG", b1.source)
            assertEquals("HYBRID", b1.powertrain)
            assertEquals(40.0f, b1.ratedMpg, 0.001f)
            assertNull(b1.electricMiPerKwh)
            assertEquals(65, b1.evMileSharePct)
            assertEquals(18.5f, b1.customWinterLossPct)

            val b2 = allBenchmarks.single { it.carId == "car-infer-hybrid" }
            assertEquals("migrated_car-infer-hybrid_0", b2.id)
            assertEquals("EPA_CATALOG", b2.source)
            assertEquals("HYBRID", b2.powertrain)
            assertEquals(60.0f, b2.customWinterLossPct)

            val b3 = allBenchmarks.single { it.carId == "car-mild-hybrid" }
            assertEquals("migrated_car-mild-hybrid_0", b3.id)
            assertEquals("CUSTOM", b3.source)
            assertEquals("GAS", b3.powertrain)
            assertEquals(0.0f, b3.customWinterLossPct)

            val b4 = allBenchmarks.single { it.carId == "car-mpg-only" }
            assertEquals("migrated_car-mpg-only_0", b4.id)
            assertEquals("32 MPG", b4.name)
            assertEquals("CUSTOM", b4.source)
            assertEquals("GAS", b4.powertrain)
            assertEquals(32.0f, b4.ratedMpg, 0.001f)
            assertNull(b4.customWinterLossPct)

            // Transactional replace affects only target car
            val replacement = listOf(
                b1.copy(id = "r1", sortOrder = 0, name = "Chevy Tahoe", ratedMpg = 16f, powertrain = "GAS"),
                b1.copy(id = "r2", sortOrder = 1, name = "Ford Escape HEV", ratedMpg = 39f, powertrain = "HYBRID")
            )
            db.comparisonBenchmarkDao().replaceBenchmarksForCar("car-epa-hybrid", replacement)
            assertEquals(
                listOf("r1", "r2"),
                db.comparisonBenchmarkDao().getBenchmarksListForCar("car-epa-hybrid").map { it.id }
            )
            assertEquals(1, db.comparisonBenchmarkDao().getBenchmarksListForCar("car-infer-hybrid").size)

            // Foreign-key cascade delete removes benchmarks when parent car is deleted
            db.carDao().deleteCarById("car-epa-hybrid")
            assertTrue(db.comparisonBenchmarkDao().getBenchmarksListForCar("car-epa-hybrid").isEmpty())
            assertEquals(3, db.comparisonBenchmarkDao().getAllBenchmarksList().size)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `schema helper preserves balanced sibling groups and rejects empty-string default mismatch`() {
        assertEquals("(1) + (2)", schemaHelper.normalizeDefaultValue("(1) + (2)"))
        assertEquals("0", schemaHelper.normalizeDefaultValue("((0))"))
        assertEquals("'a)b'", schemaHelper.normalizeDefaultValue("('a)b')"))

        val dbName = "migration-test-empty-default.db"
        context.deleteDatabase(dbName)
        val rawDb = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        rawDb.execSQL("CREATE TABLE sample (id TEXT PRIMARY KEY NOT NULL, note TEXT NOT NULL)")
        rawDb.close()

        val syntheticSchema = JSONObject()
            .put(
                "entities",
                JSONArray().put(
                    JSONObject()
                        .put("tableName", "sample")
                        .put(
                            "primaryKey",
                            JSONObject().put("columnNames", JSONArray().put("id"))
                        )
                        .put(
                            "fields",
                            JSONArray()
                                .put(
                                    JSONObject()
                                        .put("columnName", "id")
                                        .put("affinity", "TEXT")
                                        .put("notNull", true)
                                )
                                .put(
                                    JSONObject()
                                        .put("columnName", "note")
                                        .put("affinity", "TEXT")
                                        .put("notNull", true)
                                        .put("defaultValue", "")
                                )
                        )
                )
            )
        val db = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    }
                )
                .build()
        ).writableDatabase
        try {
            assertThrows(IllegalStateException::class.java) {
                schemaHelper.validateSchema(
                    db = db,
                    targetSchema = syntheticSchema,
                    validateDroppedTables = false,
                    verifyIdentityHash = false
                )
            }
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Suppress("SpreadOperator")
    private fun migrateAndValidateToLatest(dbName: String) {
        schemaHelper.runMigrationsAndValidate(
            name = dbName,
            version = 13,
            validateDroppedTables = true,
            *AppDatabase.ALL_MIGRATIONS.toTypedArray()
        ).close()
    }

    private fun queryCount(db: SupportSQLiteDatabase, sql: String): Int = db.query(sql)
        .use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }

    private fun queryCount(db: SQLiteDatabase, sql: String): Int = db.rawQuery(sql, null)
        .use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }

    private fun createHistoricalDatabase(
        dbName: String,
        version: Int,
        seed: (SQLiteDatabase) -> Unit
    ) {
        val rawDb = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            createCarsTable(rawDb, version)
            createMaintenanceRecordsTable(rawDb, includeLocalReceiptPath = version >= 9)
            createTiresTable(rawDb)
            createGloveboxTable(rawDb)
            if (version >= 4) {
                createOdometerLogsTable(rawDb)
            }
            if (version >= 5) {
                createUtilityBillsTable(rawDb, version = version)
                createChargingSessionsTable(rawDb, includeUploadMetadata = version >= 6)
            }
            if (version >= 8) {
                createGasPriceSnapshotsTable(rawDb)
            }
            if (version >= 10) {
                createFuelFillUpsTable(rawDb)
            }
            seed(rawDb)
            rawDb.version = version
        } finally {
            rawDb.close()
        }
    }

    private fun createCarsTable(db: SQLiteDatabase, version: Int) {
        val columns = mutableListOf(
            "id TEXT PRIMARY KEY NOT NULL",
            "make TEXT NOT NULL",
            "model TEXT NOT NULL",
            "year INTEGER NOT NULL",
            "imageUrl TEXT",
            "localImagePath TEXT",
            "licensePlate TEXT",
            "vin TEXT",
            "odometer INTEGER",
            "isEv INTEGER NOT NULL",
            "isArchived INTEGER NOT NULL",
            "trim TEXT",
            "bodyStyle TEXT",
            "tireRotationInterval INTEGER"
        )
        if (version >= 3) {
            columns.addAll(
                listOf(
                    "telemetryProvider TEXT",
                    "telemetryStatus TEXT",
                    "lastOdometerSyncTime INTEGER",
                    "driveFolderId TEXT",
                    "driveFolderName TEXT"
                )
            )
        }
        if (version >= 7) {
            columns.addAll(
                listOf(
                    "comparisonVehicleName TEXT",
                    "comparisonVehicleMpg REAL",
                    "comparisonVehicleYear INTEGER",
                    "comparisonVehicleSource TEXT"
                )
            )
        }
        if (version >= 11) {
            columns.addAll(
                listOf(
                    "comparisonVehiclePowertrain TEXT",
                    "comparisonVehicleWinterLossPct REAL"
                )
            )
        }
        db.execSQL("CREATE TABLE cars (${columns.joinToString(", ")})")
    }

    private fun createMaintenanceRecordsTable(
        db: SQLiteDatabase,
        includeLocalReceiptPath: Boolean
    ) {
        val extraColumn = if (includeLocalReceiptPath) ", localReceiptPath TEXT" else ""
        db.execSQL(
            """
            CREATE TABLE maintenance_records (
                id TEXT PRIMARY KEY NOT NULL,
                carId TEXT NOT NULL,
                title TEXT NOT NULL,
                date TEXT NOT NULL,
                odometer INTEGER NOT NULL,
                description TEXT,
                receiptUrl TEXT,
                cost REAL,
                driveFileId TEXT$extraColumn,
                FOREIGN KEY(carId) REFERENCES cars(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_maintenance_records_carId ON maintenance_records (carId)")
        db.execSQL("CREATE INDEX index_maintenance_records_driveFileId ON maintenance_records (driveFileId)")
    }

    private fun createTiresTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE tires (
                id TEXT PRIMARY KEY NOT NULL,
                carId TEXT NOT NULL,
                manufacturer TEXT NOT NULL,
                model TEXT NOT NULL,
                dateInstalled TEXT NOT NULL,
                odometerInstalled INTEGER NOT NULL,
                estimatedTreadLifeMiles INTEGER NOT NULL,
                lastRotationDate TEXT,
                lastRotationOdometer INTEGER,
                receiptUrl TEXT,
                FOREIGN KEY(carId) REFERENCES cars(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_tires_carId ON tires (carId)")
    }

    private fun createGloveboxTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE glovebox (
                carId TEXT PRIMARY KEY NOT NULL,
                registrationUrl TEXT,
                insuranceUrl TEXT,
                manualUrl TEXT,
                FOREIGN KEY(carId) REFERENCES cars(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_glovebox_carId ON glovebox (carId)")
    }

    private fun createOdometerLogsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE odometer_logs (
                id TEXT PRIMARY KEY NOT NULL,
                carId TEXT NOT NULL,
                odometer INTEGER NOT NULL,
                timestamp INTEGER NOT NULL,
                source TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX index_odometer_logs_carId_timestamp ON odometer_logs (carId, timestamp)"
        )
    }

    private fun createUtilityBillsTable(db: SQLiteDatabase, version: Int) {
        val v12Columns = if (version >= 12) {
            """,
                source TEXT,
                fileName TEXT,
                isTouPlan INTEGER NOT NULL DEFAULT 0,
                offPeakSupplyRate REAL,
                onPeakSupplyRate REAL,
                distributionRatePerKwh REAL,
                offPeakKwh REAL,
                onPeakKwh REAL,
                breakdownItemsJson TEXT"""
        } else {
            ""
        }
        db.execSQL(
            """
            CREATE TABLE utility_bills (
                id TEXT PRIMARY KEY NOT NULL,
                providerName TEXT NOT NULL,
                startDateMs INTEGER NOT NULL,
                endDateMs INTEGER NOT NULL,
                totalKwh REAL NOT NULL,
                totalAmount REAL NOT NULL,
                fixedCharges REAL NOT NULL,
                calculatedRate REAL NOT NULL,
                overrideRate REAL,
                effectiveRate REAL NOT NULL,
                uploadedAtMs INTEGER NOT NULL$v12Columns
            )
            """.trimIndent()
        )
    }

    private fun createChargingSessionsTable(
        db: SQLiteDatabase,
        includeUploadMetadata: Boolean
    ) {
        val extraColumns = if (includeUploadMetadata) {
            ", uploadBatchId TEXT, uploadedAtMs INTEGER NOT NULL"
        } else {
            ""
        }
        db.execSQL(
            """
            CREATE TABLE charging_sessions (
                id TEXT PRIMARY KEY NOT NULL,
                carId TEXT,
                startDateMs INTEGER NOT NULL,
                endDateMs INTEGER NOT NULL,
                kwh REAL NOT NULL,
                venue TEXT NOT NULL,
                directCost REAL,
                chargerName TEXT,
                isSummary INTEGER NOT NULL,
                fingerprint TEXT NOT NULL$extraColumns
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX index_charging_sessions_startDateMs_endDateMs " +
                "ON charging_sessions (startDateMs, endDateMs)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX index_charging_sessions_fingerprint ON charging_sessions (fingerprint)"
        )
    }

    private fun createGasPriceSnapshotsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE gas_price_snapshots (
                dateIso TEXT PRIMARY KEY NOT NULL,
                epochDay INTEGER NOT NULL,
                stateCode TEXT NOT NULL,
                pricePerGallon REAL NOT NULL,
                fetchedAtMs INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX index_gas_price_snapshots_epochDay ON gas_price_snapshots (epochDay)"
        )
    }

    private fun createFuelFillUpsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE fuel_fill_ups (
                id TEXT PRIMARY KEY NOT NULL,
                carId TEXT NOT NULL,
                date TEXT NOT NULL,
                timestampMs INTEGER NOT NULL,
                gallons REAL NOT NULL,
                totalCost REAL NOT NULL,
                pricePerGallon REAL NOT NULL,
                odometer INTEGER,
                isFullTank INTEGER NOT NULL,
                stationName TEXT,
                notes TEXT,
                localReceiptPath TEXT,
                FOREIGN KEY(carId) REFERENCES cars(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX index_fuel_fill_ups_carId_timestampMs ON fuel_fill_ups (carId, timestampMs)"
        )
    }
}
