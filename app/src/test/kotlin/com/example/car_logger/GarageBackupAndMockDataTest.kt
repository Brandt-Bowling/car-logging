package com.example.car_logger

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.car_logger.data.backup.BackupPreferences
import com.example.car_logger.data.backup.BackupSummary
import com.example.car_logger.data.backup.CarBackup
import com.example.car_logger.data.backup.ChargingSessionBackup
import com.example.car_logger.data.backup.ComparisonBenchmarkBackup
import com.example.car_logger.data.backup.FuelFillUpBackup
import com.example.car_logger.data.backup.GarageBackupManager
import com.example.car_logger.data.backup.GarageBackupPayload
import com.example.car_logger.data.backup.GasPriceSnapshotBackup
import com.example.car_logger.data.backup.GloveboxBackup
import com.example.car_logger.data.backup.MaintenanceRecordBackup
import com.example.car_logger.data.backup.OdometerLogBackup
import com.example.car_logger.data.backup.TireBackup
import com.example.car_logger.data.backup.UtilityBillBackup
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.dao.FuelFillUpDao
import com.example.car_logger.data.local.dao.GloveboxDao
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.dao.TireDao
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.GloveboxEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.mock.MockDataSeeder
import com.example.car_logger.data.security.AesGcmSecretCipher
import com.example.car_logger.services.BillLineItemCategory
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.services.UtilityBillSource
import com.example.car_logger.telemetry.TelemetryTestFixtures
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GarageBackupAndMockDataTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `backup JSON round-trip preserves all 7 tables and non-secret preferences`() {
        val original = GarageBackupPayload(
            schemaVersion = GarageBackupManager.CURRENT_SCHEMA_VERSION,
            exportedAtMs = 1_750_000_000_000L,
            appVersionName = "1.1.42-beta",
            preferences = BackupPreferences(
                garageName = "My Test Garage",
                gasPrice = 3.89f,
                baselineMpg = 29.5f,
                defaultElectricityRate = 0.19f,
                useCustomElectricityRate = true,
                wallConnectorGen3CarId = "car_1",
                wallConnectorUniversalCarId = "car_2"
            ),
            cars = listOf(
                CarBackup(
                    id = "car_1",
                    make = "Tesla",
                    model = "Model 3",
                    year = 2023,
                    licensePlate = "EV-101",
                    vin = "5YJ3E1EB4PF100001",
                    odometer = 24500,
                    isEv = true,
                    isArchived = false,
                    trim = "Long Range AWD",
                    bodyStyle = "Sedan",
                    tireRotationInterval = 6250,
                    telemetryProvider = "TESLA_FLEET",
                    telemetryStatus = "Synced",
                    lastOdometerSyncTime = 1_749_999_000_000L,
                    driveFolderId = "folder_1",
                    driveFolderName = "Model 3 Receipts"
                ),
                CarBackup(
                    id = "car_2",
                    make = "Honda",
                    model = "Civic",
                    year = 2020,
                    odometer = 58000,
                    isEv = false,
                    isArchived = true
                )
            ),
            maintenanceRecords = listOf(
                MaintenanceRecordBackup(
                    id = "rec_1",
                    carId = "car_1",
                    title = "Tire Rotation",
                    date = "2026-05-10",
                    odometer = 22000,
                    description = "Rotated tires",
                    receiptUrl = "https://drive.google.com/file/d/abc/view",
                    cost = 55.0,
                    driveFileId = "abc"
                )
            ),
            tires = listOf(
                TireBackup(
                    id = "tire_1",
                    carId = "car_1",
                    manufacturer = "Michelin",
                    model = "Pilot Sport AS4",
                    dateInstalled = "2025-02-01",
                    odometerInstalled = 10000,
                    estimatedTreadLifeMiles = 45000,
                    lastRotationDate = "2026-05-10",
                    lastRotationOdometer = 22000,
                    receiptUrl = "https://example.com/tire.pdf"
                )
            ),
            gloveboxes = listOf(
                GloveboxBackup(
                    carId = "car_1",
                    registrationUrl = "https://example.com/reg.pdf",
                    insuranceUrl = "https://example.com/ins.pdf",
                    manualUrl = "https://example.com/manual.pdf"
                )
            ),
            odometerLogs = listOf(
                OdometerLogBackup(
                    id = "odo_1",
                    carId = "car_1",
                    odometer = 24500,
                    timestamp = 1_749_999_000_000L,
                    source = "TESLA_FLEET"
                )
            ),
            utilityBills = listOf(
                UtilityBillBackup(
                    id = "bill_1",
                    providerName = "Metro Electric",
                    startDateMs = 1_746_057_600_000L,
                    endDateMs = 1_748_649_600_000L,
                    totalKwh = 1150.0,
                    totalAmount = 212.0,
                    fixedCharges = 16.5,
                    calculatedRate = 0.17,
                    overrideRate = 0.18,
                    effectiveRate = 0.18,
                    uploadedAtMs = 1_748_736_000_000L,
                    source = "gemini",
                    fileName = "metro_may.pdf",
                    isTouPlan = true,
                    offPeakSupplyRate = 0.09,
                    onPeakSupplyRate = 0.19,
                    distributionRatePerKwh = 0.08,
                    offPeakKwh = 850.0,
                    onPeakKwh = 300.0,
                    breakdownItems = listOf(
                        com.example.car_logger.services.ParsedBillLineItem(
                            label = "Off-Peak Supply",
                            category = "OFF_PEAK_SUPPLY",
                            kwh = 850.0,
                            ratePerKwh = 0.09,
                            amount = 76.50
                        ),
                        com.example.car_logger.services.ParsedBillLineItem(
                            label = "Customer Charge",
                            category = "FIXED",
                            amount = 16.50
                        )
                    )
                )
            ),
            chargingSessions = listOf(
                ChargingSessionBackup(
                    id = "chg_1",
                    carId = "car_1",
                    startDateMs = 1_748_500_000_000L,
                    endDateMs = 1_748_510_800_000L,
                    kwh = 34.5,
                    venue = ElectricityImportParser.VENUE_HOME,
                    directCost = null,
                    chargerName = "Wall Connector Gen 3",
                    isSummary = false,
                    fingerprint = "fp_1",
                    uploadBatchId = "batch_1",
                    uploadedAtMs = 1_748_520_000_000L
                )
            )
        )

        val encoded = GarageBackupManager.encodeToJson(original)
        val decoded = GarageBackupManager.decodeFromJson(encoded)

        assertEquals(original, decoded)
        assertFalse(encoded.contains("access_token"))
        assertFalse(encoded.contains("client_secret"))
        assertFalse(encoded.contains("gemini_api_key"))

        val entityRoundTrip = UtilityBillBackup.fromEntity(decoded.utilityBills.single().toEntity())
        assertEquals(decoded.utilityBills.single(), entityRoundTrip)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `decodeFromJson rejects empty input`() {
        GarageBackupManager.decodeFromJson("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `decodeFromJson rejects malformed JSON`() {
        GarageBackupManager.decodeFromJson("{not-valid-json")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `decodeFromJson rejects unsupported schema version`() {
        val raw = """{"schemaVersion":0,"exportedAtMs":1000}"""
        GarageBackupManager.decodeFromJson(raw)
    }

    @Test
    fun `decodeFromJson ignores unknown fields for forward compatibility`() {
        val raw = """
            {
              "schemaVersion": 1,
              "exportedAtMs": 123456789,
              "futureTopLevelFlag": true,
              "cars": [
                {
                  "id": "c1",
                  "make": "Rivian",
                  "model": "R1S",
                  "year": 2025,
                  "futureField": "ignored"
                }
              ]
            }
        """.trimIndent()

        val decoded = GarageBackupManager.decodeFromJson(raw)
        assertEquals(1, decoded.cars.size)
        assertEquals("Rivian", decoded.cars.first().make)
    }

    @Test
    fun `decodeFromJson loads legacy utility bills without breakdown metadata`() {
        val raw = """
            {
              "schemaVersion": 1,
              "exportedAtMs": 123456789,
              "utilityBills": [
                {
                  "id": "legacy_bill",
                  "providerName": "Old Utility",
                  "startDateMs": 1000,
                  "endDateMs": 2000,
                  "totalKwh": 800.0,
                  "totalAmount": 140.0,
                  "fixedCharges": 12.0,
                  "calculatedRate": 0.16,
                  "overrideRate": null,
                  "effectiveRate": 0.16,
                  "uploadedAtMs": 3000
                }
              ]
            }
        """.trimIndent()

        val decoded = GarageBackupManager.decodeFromJson(raw)
        val bill = decoded.utilityBills.single()
        assertEquals("legacy_bill", bill.id)
        assertNull(bill.source)
        assertNull(bill.fileName)
        assertFalse(bill.isTouPlan)
        assertTrue(bill.breakdownItems.isEmpty())
    }

    @Test
    fun `sanitizePayload removes orphaned child rows and duplicate charging fingerprints`() {
        val payload = GarageBackupPayload(
            exportedAtMs = 1000L,
            cars = listOf(CarBackup(id = "car_valid", make = "Tesla", model = "Model 3", year = 2023)),
            maintenanceRecords = listOf(
                MaintenanceRecordBackup("r1", "car_valid", "Rotation", "2026-05-01", 1000),
                MaintenanceRecordBackup("r2", "car_missing", "Oil", "2026-05-02", 2000)
            ),
            tires = listOf(
                TireBackup("t1", "car_valid", "Michelin", "AS4", "2025-01-01", 500, 45000),
                TireBackup("t2", "car_missing", "Goodyear", "Max", "2025-01-01", 500, 45000)
            ),
            gloveboxes = listOf(
                GloveboxBackup(carId = "car_valid", manualUrl = "https://example.com/a"),
                GloveboxBackup(carId = "car_missing", manualUrl = "https://example.com/b")
            ),
            chargingSessions = listOf(
                ChargingSessionBackup("s1", "car_valid", 100L, 200L, 20.0, "HOME", fingerprint = "dup_fp"),
                ChargingSessionBackup("s2", "car_valid", 100L, 200L, 20.0, "HOME", fingerprint = "dup_fp"),
                ChargingSessionBackup("s3", "car_valid", 300L, 400L, 15.0, "WORK", fingerprint = "unique_fp")
            )
        )

        val sanitized = GarageBackupManager.sanitizePayload(payload)
        assertEquals(listOf("r1"), sanitized.maintenanceRecords.map { it.id })
        assertEquals(listOf("t1"), sanitized.tires.map { it.id })
        assertEquals(listOf("car_valid"), sanitized.gloveboxes.map { it.carId })
        assertEquals(listOf("s1", "s3"), sanitized.chargingSessions.map { it.id })
    }

    @Test
    fun `defaultBackupFileName formats ISO date`() {
        assertEquals(
            "garage_journal_backup_2026-06-15.json",
            GarageBackupManager.defaultBackupFileName(LocalDate.of(2026, 6, 15))
        )
    }

    @Test
    fun `BackupSummary formatSummary produces readable counts`() {
        val summary = BackupSummary(
            carCount = 3,
            maintenanceRecordCount = 11,
            tireCount = 3,
            gloveboxCount = 3,
            odometerLogCount = 90,
            utilityBillCount = 3,
            chargingSessionCount = 24
        )
        assertEquals("3 vehicles, 11 records, 24 charging sessions", summary.formatSummary())
    }

    @Test
    fun `MockDataSeeder builds consistent payload anchored to today across all 7 tables`() {
        val anchorDate = LocalDate.of(2026, 6, 15)
        val payload = MockDataSeeder.buildMockPayload(today = anchorDate, zoneId = ZoneOffset.UTC)

        assertEquals(3, payload.cars.size)
        assertTrue(payload.cars.any { it.isEv })
        assertTrue(payload.cars.any { !it.isEv })
        assertTrue(payload.maintenanceRecords.isNotEmpty())
        assertEquals(3, payload.tires.size)
        assertEquals(3, payload.gloveboxes.size)
        assertTrue(payload.odometerLogs.size >= 60)
        assertEquals(3, payload.utilityBills.size)
        assertTrue(payload.chargingSessions.size >= 20)

        val carIds = payload.cars.map { it.id }.toSet()
        assertTrue(payload.maintenanceRecords.all { it.carId in carIds })
        assertTrue(payload.tires.all { it.carId in carIds })
        assertTrue(payload.gloveboxes.all { it.carId in carIds })
        assertTrue(payload.odometerLogs.all { it.carId in carIds })

        // Verify odometer logs satisfy OdometerLogDao.getAllLogs() query filters and monotonicity.
        for (log in payload.odometerLogs) {
            assertFalse(log.source == "MAINTENANCE" || log.source == "INITIAL")
            assertFalse(log.id.startsWith("rec_") || log.id.startsWith("car_odo_"))
        }
        payload.odometerLogs.groupBy { it.carId }.forEach { (carId, logs) ->
            val sorted = logs.sortedBy { it.timestamp }
            for (i in 1 until sorted.size) {
                assertTrue(sorted[i].odometer >= sorted[i - 1].odometer)
            }
            val carOdometer = payload.cars.first { it.id == carId }.odometer
            assertEquals(carOdometer, sorted.last().odometer)
            val latestDate = Instant.ofEpochMilli(sorted.last().timestamp)
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
            assertEquals(anchorDate, latestDate)
        }

        // Verify charging sessions cover HOME, WORK, and PUBLIC with unique fingerprints.
        val venues = payload.chargingSessions.map { it.venue }.toSet()
        assertEquals(
            setOf(
                ElectricityImportParser.VENUE_HOME,
                ElectricityImportParser.VENUE_WORK,
                ElectricityImportParser.VENUE_PUBLIC
            ),
            venues
        )
        assertEquals(
            payload.chargingSessions.size,
            payload.chargingSessions.map { it.fingerprint }.distinct().size
        )

        // Verify mock_bill_3 carries itemized breakdown metadata and consistent totals.
        val mockBill3 = payload.utilityBills.first { it.id == "mock_bill_3" }
        assertEquals(UtilityBillSource.GEMINI, mockBill3.source)
        assertEquals("metro_electric_statement.pdf", mockBill3.fileName)
        assertEquals(1125.0, mockBill3.totalKwh, 0.001)
        assertEquals(207.75, mockBill3.totalAmount, 0.001)
        assertEquals(16.50, mockBill3.fixedCharges, 0.001)
        assertEquals(0.170, mockBill3.effectiveRate, 0.0001)
        assertEquals(3, mockBill3.breakdownItems.size)
        assertEquals(
            listOf(
                BillLineItemCategory.OFF_PEAK_SUPPLY,
                BillLineItemCategory.DISTRIBUTION,
                BillLineItemCategory.FIXED
            ),
            mockBill3.breakdownItems.map { it.category }
        )

        // Verify mock payload round-trips through Backup JSON encoding/decoding.
        val roundTripped = GarageBackupManager.decodeFromJson(GarageBackupManager.encodeToJson(payload))
        assertEquals(payload, roundTripped)
    }

    @Test
    fun `mock seed initialized preference defaults to false and persists`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder("mock_seed_prefs"), "prefs.preferences_pb") }
            )
            val prefs = PreferencesManager(dataStore)

            assertEquals("beta_mock_seed_initialized", PreferencesManager.KEY_MOCK_SEED_INITIALIZED.name)
            assertFalse(prefs.isMockSeedInitialized())

            prefs.setMockSeedInitialized(true)
            assertTrue(prefs.isMockSeedInitialized())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `round-trip export and restore preserves per-vehicle comparison vehicle fields`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val sourceDb = createFakeBackupDb()
            sourceDb.carDao.insertCar(
                CarEntity(
                    id = "car_ev_1",
                    make = "Tesla",
                    model = "Model Y",
                    year = 2024,
                    isEv = true,
                    comparisonVehicleName = "Toyota RAV4",
                    comparisonVehicleMpg = 27.5f,
                    comparisonVehicleYear = 2022,
                    comparisonVehicleSource = "EPA",
                    comparisonVehiclePowertrain = "HYBRID",
                    comparisonVehicleWinterLossPct = 24.5f
                )
            )
            sourceDb.carDao.insertCar(
                CarEntity(
                    id = "car_ev_2",
                    make = "Chevrolet",
                    model = "Blazer EV",
                    year = 2025,
                    isEv = true
                )
            )

            val sourcePrefs = createPrefs(scope, "src_comp_${System.nanoTime()}")
            sourcePrefs.setWinterMpgAdjustmentEnabled(false)
            val payload = GarageBackupManager.createPayload(sourceDb.daos, sourcePrefs)
            val json = GarageBackupManager.encodeToJson(payload)
            val decoded = GarageBackupManager.decodeFromJson(json)
            assertEquals(false, decoded.preferences?.winterMpgAdjustmentEnabled)

            val targetDb = createFakeBackupDb()
            val targetPrefs = createPrefs(scope, "dst_comp_${System.nanoTime()}")
            GarageBackupManager.restorePayload(targetDb.daos, targetPrefs, decoded)

            val restoredEv1 = targetDb.carDao.getCarById("car_ev_1")!!
            assertEquals("Toyota RAV4", restoredEv1.comparisonVehicleName)
            assertEquals(27.5f, restoredEv1.comparisonVehicleMpg)
            assertEquals(2022, restoredEv1.comparisonVehicleYear)
            assertEquals("EPA", restoredEv1.comparisonVehicleSource)
            assertEquals("HYBRID", restoredEv1.comparisonVehiclePowertrain)
            assertEquals(24.5f, restoredEv1.comparisonVehicleWinterLossPct)
            assertFalse(targetPrefs.getWinterMpgAdjustmentEnabled())

            val restoredEv2 = targetDb.carDao.getCarById("car_ev_2")!!
            assertNull(restoredEv2.comparisonVehicleName)
            assertNull(restoredEv2.comparisonVehicleMpg)
            assertNull(restoredEv2.comparisonVehicleYear)
            assertNull(restoredEv2.comparisonVehicleSource)
            assertNull(restoredEv2.comparisonVehiclePowertrain)
            assertNull(restoredEv2.comparisonVehicleWinterLossPct)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `sanitizePayload normalizes comparison powertrain and clamps winter loss percentages`() {
        val payload = GarageBackupPayload(
            exportedAtMs = 1000L,
            cars = listOf(
                CarBackup(
                    id = "c_hybrid",
                    make = "Ford",
                    model = "Mach-E",
                    year = 2025,
                    isEv = true,
                    comparisonVehiclePowertrain = "hybrid",
                    comparisonVehicleWinterLossPct = 95f
                ),
                CarBackup(
                    id = "c_invalid",
                    make = "Tesla",
                    model = "Model 3",
                    year = 2024,
                    isEv = true,
                    comparisonVehiclePowertrain = "HYDROGEN",
                    comparisonVehicleWinterLossPct = -5f
                ),
                CarBackup(
                    id = "c_nan",
                    make = "Chevrolet",
                    model = "Bolt",
                    year = 2023,
                    isEv = true,
                    comparisonVehiclePowertrain = "Gas",
                    comparisonVehicleWinterLossPct = Float.NaN
                )
            )
        )

        val sanitized = GarageBackupManager.sanitizePayload(payload)
        val hybrid = sanitized.cars.first { it.id == "c_hybrid" }
        assertEquals("HYBRID", hybrid.comparisonVehiclePowertrain)
        assertEquals(60f, hybrid.comparisonVehicleWinterLossPct!!, 0.001f)

        val invalid = sanitized.cars.first { it.id == "c_invalid" }
        assertNull(invalid.comparisonVehiclePowertrain)
        assertEquals(0f, invalid.comparisonVehicleWinterLossPct!!, 0.001f)

        val nanCar = sanitized.cars.first { it.id == "c_nan" }
        assertEquals("GAS", nanCar.comparisonVehiclePowertrain)
        assertNull(nanCar.comparisonVehicleWinterLossPct)
    }

    @Test
    fun `export and restore preserves non-secret gas price preferences and excludes oilPriceApiKey`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val sourceDb = createFakeBackupDb()
            val sourcePrefs = createPrefs(scope, "src_gas_prefs_${System.nanoTime()}")
            sourcePrefs.setGasPrice(3.49f)
            sourcePrefs.setBaselineMpg(31.5f)
            sourcePrefs.setGasPriceStateCode("oh")
            sourcePrefs.setUseCustomGasPrice(true)
            sourcePrefs.setOilPriceApiKey("oil_secret_key_do_not_export_12345")

            val payload = GarageBackupManager.createPayload(sourceDb.daos, sourcePrefs)
            val json = GarageBackupManager.encodeToJson(payload)

            assertFalse(json.contains("oil_secret_key_do_not_export_12345"))
            assertFalse(json.contains("oilPriceApiKey"))

            val decoded = GarageBackupManager.decodeFromJson(json)
            assertEquals("OH", decoded.preferences?.gasPriceStateCode)
            assertEquals(true, decoded.preferences?.useCustomGasPrice)

            val targetDb = createFakeBackupDb()
            val targetPrefs = createPrefs(scope, "dst_gas_prefs_${System.nanoTime()}")
            GarageBackupManager.restorePayload(targetDb.daos, targetPrefs, decoded)

            assertEquals(3.49f, targetPrefs.getGasPrice(), 0.001f)
            assertEquals(31.5f, targetPrefs.getBaselineMpg(), 0.001f)
            assertEquals("OH", targetPrefs.getGasPriceStateCode())
            assertTrue(targetPrefs.getUseCustomGasPrice())
            assertNull(targetPrefs.getOilPriceApiKey())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `export and restore preserves gas price snapshots and clears stale snapshots in transaction`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val sourceDb = createFakeBackupDb()
            sourceDb.gasPriceSnapshotDao.upsertSnapshots(
                listOf(
                    GasPriceSnapshotEntity(
                        dateIso = "2026-11-19",
                        epochDay = LocalDate.of(2026, 11, 19).toEpochDay(),
                        stateCode = "OH",
                        pricePerGallon = 3.12,
                        fetchedAtMs = 1_795_000_000_000L
                    ),
                    GasPriceSnapshotEntity(
                        dateIso = "2026-11-20",
                        epochDay = LocalDate.of(2026, 11, 20).toEpochDay(),
                        stateCode = "OH",
                        pricePerGallon = 3.15,
                        fetchedAtMs = 1_795_086_400_000L
                    )
                )
            )
            val sourcePrefs = createPrefs(scope, "src_snap_${System.nanoTime()}")

            val payload = GarageBackupManager.createPayload(sourceDb.daos, sourcePrefs)
            val json = GarageBackupManager.encodeToJson(payload)
            val decoded = GarageBackupManager.decodeFromJson(json)
            assertEquals(2, decoded.gasPriceSnapshots.size)

            val targetDb = createFakeBackupDb()
            targetDb.gasPriceSnapshotDao.upsertSnapshot(
                GasPriceSnapshotEntity(
                    dateIso = "2026-11-01",
                    epochDay = LocalDate.of(2026, 11, 1).toEpochDay(),
                    stateCode = "CA",
                    pricePerGallon = 4.95,
                    fetchedAtMs = 1_793_500_000_000L
                )
            )
            val targetPrefs = createPrefs(scope, "dst_snap_${System.nanoTime()}")

            val summary = GarageBackupManager.restorePayload(targetDb.daos, targetPrefs, decoded)

            assertEquals(1, targetDb.transactionCount)
            assertEquals(2, summary.gasPriceSnapshotCount)
            val restored = targetDb.gasPriceSnapshotDao.getAllSnapshotsList()
            assertEquals(listOf("2026-11-20", "2026-11-19"), restored.map { it.dateIso })
            assertEquals(3.15, restored[0].pricePerGallon, 0.0001)
            assertEquals("OH", restored[0].stateCode)
            assertEquals(1_795_086_400_000L, restored[0].fetchedAtMs)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `sanitizePayload filters invalid gas price snapshots and normalizes valid ones`() {
        val validEpoch = LocalDate.of(2026, 11, 20).toEpochDay()
        val payload = GarageBackupPayload(
            exportedAtMs = 1000L,
            gasPriceSnapshots = listOf(
                GasPriceSnapshotBackup("  ", validEpoch, "OH", 3.15, 100L),
                GasPriceSnapshotBackup("2026-11-18", validEpoch - 2, "OH", 0.0, 100L),
                GasPriceSnapshotBackup("2026-11-18", validEpoch - 2, "OH", -2.50, 100L),
                GasPriceSnapshotBackup("2026-11-18", validEpoch - 2, "OH", Double.NaN, 100L),
                GasPriceSnapshotBackup("2026-11-18", validEpoch - 2, "OH", Double.POSITIVE_INFINITY, 100L),
                GasPriceSnapshotBackup("2026-11-18", validEpoch - 2, "   ", 3.10, 100L),
                GasPriceSnapshotBackup("2026-11-18", validEpoch - 2, "ZZ", 3.10, 100L),
                GasPriceSnapshotBackup(" 2026-11-20 ", validEpoch, " oh ", 3.25, 200L),
                GasPriceSnapshotBackup("2026-11-20", validEpoch, "CA", 4.50, 300L)
            )
        )

        val sanitized = GarageBackupManager.sanitizePayload(payload)
        assertEquals(1, sanitized.gasPriceSnapshots.size)
        val kept = sanitized.gasPriceSnapshots.single()
        assertEquals("2026-11-20", kept.dateIso)
        assertEquals("OH", kept.stateCode)
        assertEquals(3.25, kept.pricePerGallon, 0.0001)
    }

    @Test
    fun `legacy v1 backup JSON missing new fields decodes and restores cleanly`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val legacyJson = """
                {
                  "schemaVersion": 1,
                  "exportedAtMs": 1750000000000,
                  "appVersionName": "1.1.42-beta",
                  "preferences": {
                    "garageName": "Legacy Garage",
                    "gasPrice": 3.75,
                    "baselineMpg": 27.0,
                    "defaultElectricityRate": 0.16,
                    "useCustomElectricityRate": false
                  },
                  "cars": [
                    {
                      "id": "legacy_car_1",
                      "make": "Tesla",
                      "model": "Model 3",
                      "year": 2022,
                      "isEv": true
                    }
                  ]
                }
            """.trimIndent()

            val decoded = GarageBackupManager.decodeFromJson(legacyJson)
            assertTrue(decoded.gasPriceSnapshots.isEmpty())
            assertTrue(decoded.fuelFillUps.isEmpty())
            assertNull(decoded.preferences?.gasPriceStateCode)
            assertNull(decoded.preferences?.useCustomGasPrice)
            assertNull(decoded.preferences?.winterMpgAdjustmentEnabled)
            val legacyCar = decoded.cars.single()
            assertNull(legacyCar.comparisonVehicleName)
            assertNull(legacyCar.comparisonVehicleMpg)
            assertNull(legacyCar.comparisonVehicleYear)
            assertNull(legacyCar.comparisonVehicleSource)
            assertNull(legacyCar.comparisonVehiclePowertrain)
            assertNull(legacyCar.comparisonVehicleWinterLossPct)

            val targetDb = createFakeBackupDb()
            val targetPrefs = createPrefs(scope, "legacy_restore_${System.nanoTime()}")
            val summary = GarageBackupManager.restorePayload(targetDb.daos, targetPrefs, decoded)

            assertEquals(1, summary.carCount)
            assertEquals(0, summary.gasPriceSnapshotCount)
            assertEquals(0, summary.fuelFillUpCount)
            assertEquals("Legacy Garage", targetPrefs.getGarageName())
            assertEquals(3.75f, targetPrefs.getGasPrice(), 0.001f)
            assertEquals(27.0f, targetPrefs.getBaselineMpg(), 0.001f)
            assertNull(targetPrefs.getGasPriceStateCode())
            assertFalse(targetPrefs.getUseCustomGasPrice())
            assertTrue(targetPrefs.getWinterMpgAdjustmentEnabled())

            val restoredCar = targetDb.carDao.getCarById("legacy_car_1")!!
            assertNull(restoredCar.comparisonVehicleName)
            assertNull(restoredCar.comparisonVehicleMpg)
            assertNull(restoredCar.comparisonVehicleYear)
            assertNull(restoredCar.comparisonVehicleSource)
            assertNull(restoredCar.comparisonVehiclePowertrain)
            assertNull(restoredCar.comparisonVehicleWinterLossPct)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `export and restore round-trips fuelFillUps and filters orphaned fill-ups`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val sourceDb = createFakeBackupDb()
            sourceDb.carDao.insertCar(
                CarEntity(id = "gas_1", make = "Honda", model = "Civic", year = 2021, isEv = false)
            )
            sourceDb.fuelFillUpDao.insertFillUp(
                FuelFillUpEntity(
                    id = "fill_1",
                    carId = "gas_1",
                    date = "2026-11-21",
                    timestampMs = 1_795_200_000_000L,
                    gallons = 11.2,
                    totalCost = 36.40,
                    pricePerGallon = 3.25,
                    odometer = 41_200,
                    isFullTank = true,
                    stationName = "Costco",
                    notes = "87 octane"
                )
            )
            val sourcePrefs = createPrefs(scope, "src_fuel_${System.nanoTime()}")
            val payload = GarageBackupManager.createPayload(sourceDb.daos, sourcePrefs)
            val json = GarageBackupManager.encodeToJson(payload)
            val decoded = GarageBackupManager.decodeFromJson(json)
            assertEquals(1, decoded.fuelFillUps.size)

            val withOrphan = decoded.copy(
                fuelFillUps = decoded.fuelFillUps + FuelFillUpBackup(
                    id = "orphan_fill",
                    carId = "missing_car",
                    date = "2026-11-22",
                    timestampMs = 1_795_286_400_000L,
                    gallons = 5.0,
                    totalCost = 15.0,
                    pricePerGallon = 3.0
                )
            )

            val targetDb = createFakeBackupDb()
            val targetPrefs = createPrefs(scope, "dst_fuel_${System.nanoTime()}")
            val summary = GarageBackupManager.restorePayload(targetDb.daos, targetPrefs, withOrphan)

            assertEquals(1, summary.fuelFillUpCount)
            val restored = targetDb.fuelFillUpDao.getAllFillUpsList()
            assertEquals(1, restored.size)
            assertEquals("fill_1", restored.single().id)
            assertEquals(11.2, restored.single().gallons, 0.001)
            assertEquals("Costco", restored.single().stationName)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `export and restore round-trips ordered multi-vehicle comparison benchmarks and mirrors slot zero`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val sourceDb = createFakeBackupDb()
            sourceDb.carDao.insertCar(
                CarEntity(
                    id = "ev_1",
                    make = "Tesla",
                    model = "Model Y",
                    year = 2024,
                    isEv = true,
                    comparisonVehicleName = "Stale Legacy Name",
                    comparisonVehicleMpg = 19.0f,
                    comparisonVehicleYear = 2019,
                    comparisonVehicleSource = "CUSTOM",
                    comparisonVehiclePowertrain = "GAS",
                    comparisonVehicleWinterLossPct = 5.0f
                )
            )
            sourceDb.carDao.insertCar(
                CarEntity(
                    id = "ev_2",
                    make = "Chevrolet",
                    model = "Blazer EV",
                    year = 2025,
                    isEv = true
                )
            )
            sourceDb.comparisonBenchmarkDao.insertBenchmarks(
                listOf(
                    ComparisonBenchmarkEntity(
                        id = "b_ev1_2",
                        carId = "ev_1",
                        sortOrder = 2,
                        name = "Toyota RAV4 Prime",
                        year = 2025,
                        source = "FUELECONOMY_LIVE",
                        powertrain = "PHEV",
                        ratedMpg = 38.0f,
                        electricMiPerKwh = 2.75f,
                        evMileSharePct = 70,
                        customWinterLossPct = 22.5f
                    ),
                    ComparisonBenchmarkEntity(
                        id = "b_ev1_0",
                        carId = "ev_1",
                        sortOrder = 0,
                        name = "Ford Explorer EcoBoost",
                        year = 2024,
                        source = "EPA_CATALOG",
                        powertrain = "GAS",
                        ratedMpg = 23.0f,
                        electricMiPerKwh = null,
                        evMileSharePct = 65,
                        customWinterLossPct = 14.0f
                    ),
                    ComparisonBenchmarkEntity(
                        id = "b_ev1_1",
                        carId = "ev_1",
                        sortOrder = 1,
                        name = "Honda CR-V Hybrid",
                        year = 2025,
                        source = "EPA_CATALOG",
                        powertrain = "HYBRID",
                        ratedMpg = 37.0f,
                        electricMiPerKwh = null,
                        evMileSharePct = 65,
                        customWinterLossPct = null
                    ),
                    ComparisonBenchmarkEntity(
                        id = "b_ev2_0",
                        carId = "ev_2",
                        sortOrder = 0,
                        name = "Chevrolet Tahoe 5.3L",
                        year = 2025,
                        source = "CUSTOM",
                        powertrain = "GAS",
                        ratedMpg = 16.5f,
                        electricMiPerKwh = null,
                        evMileSharePct = 65,
                        customWinterLossPct = 10.0f
                    )
                )
            )
            val sourcePrefs = createPrefs(scope, "src_bench_${System.nanoTime()}")

            val payload = GarageBackupManager.createPayload(sourceDb.daos, sourcePrefs)
            assertEquals(2, GarageBackupManager.CURRENT_SCHEMA_VERSION)
            assertEquals(2, payload.schemaVersion)
            assertEquals(
                listOf("b_ev1_0", "b_ev1_1", "b_ev1_2", "b_ev2_0"),
                payload.comparisonBenchmarks.map { it.id }
            )

            // Slot 0 must be mirrored onto CarBackup.comparisonVehicle* even when car entity was stale.
            val exportedEv1 = payload.cars.first { it.id == "ev_1" }
            assertEquals("Ford Explorer EcoBoost", exportedEv1.comparisonVehicleName)
            assertEquals(23.0f, exportedEv1.comparisonVehicleMpg)
            assertEquals(2024, exportedEv1.comparisonVehicleYear)
            assertEquals("EPA_CATALOG", exportedEv1.comparisonVehicleSource)
            assertEquals("GAS", exportedEv1.comparisonVehiclePowertrain)
            assertEquals(14.0f, exportedEv1.comparisonVehicleWinterLossPct)

            val exportedEv2 = payload.cars.first { it.id == "ev_2" }
            assertEquals("Chevrolet Tahoe 5.3L", exportedEv2.comparisonVehicleName)
            assertEquals(16.5f, exportedEv2.comparisonVehicleMpg)
            assertEquals(2025, exportedEv2.comparisonVehicleYear)
            assertEquals("CUSTOM", exportedEv2.comparisonVehicleSource)
            assertEquals("GAS", exportedEv2.comparisonVehiclePowertrain)
            assertEquals(10.0f, exportedEv2.comparisonVehicleWinterLossPct)

            val encoded = GarageBackupManager.encodeToJson(payload)
            assertTrue(encoded.contains("\"schemaVersion\": 2"))
            val decoded = GarageBackupManager.decodeFromJson(encoded)
            assertEquals(payload.comparisonBenchmarks, decoded.comparisonBenchmarks)

            val targetDb = createFakeBackupDb()
            targetDb.comparisonBenchmarkDao.insertBenchmark(
                ComparisonBenchmarkEntity(
                    id = "stale_bench",
                    carId = "old_car",
                    sortOrder = 0,
                    name = "Stale Benchmark",
                    source = "CUSTOM",
                    powertrain = "GAS",
                    ratedMpg = 20.0f
                )
            )
            val targetPrefs = createPrefs(scope, "dst_bench_${System.nanoTime()}")

            val summary = GarageBackupManager.restorePayload(targetDb.daos, targetPrefs, decoded)

            assertEquals(1, targetDb.transactionCount)
            assertEquals(4, summary.comparisonBenchmarkCount)

            val restoredAll = targetDb.comparisonBenchmarkDao.getAllBenchmarksList()
            assertEquals(listOf("b_ev1_0", "b_ev1_1", "b_ev1_2", "b_ev2_0"), restoredAll.map { it.id })
            val restoredPhev = restoredAll.first { it.id == "b_ev1_2" }
            assertEquals("PHEV", restoredPhev.powertrain)
            assertEquals("FUELECONOMY_LIVE", restoredPhev.source)
            assertEquals(38.0f, restoredPhev.ratedMpg, 0.001f)
            assertEquals(2.75f, restoredPhev.electricMiPerKwh!!, 0.001f)
            assertEquals(70, restoredPhev.evMileSharePct)
            assertEquals(22.5f, restoredPhev.customWinterLossPct!!, 0.001f)
            val restoredHybrid = restoredAll.first { it.id == "b_ev1_1" }
            assertEquals("HYBRID", restoredHybrid.powertrain)
            assertNull(restoredHybrid.electricMiPerKwh)
            assertNull(restoredHybrid.customWinterLossPct)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `sanitizePayload cleans invalid comparison benchmarks normalizes enums bounds and sortOrder`() {
        val payload = GarageBackupPayload(
            exportedAtMs = 1000L,
            cars = listOf(
                CarBackup(id = "car_1", make = "Tesla", model = "Model Y", year = 2024, isEv = true),
                CarBackup(id = "car_2", make = "Rivian", model = "R1S", year = 2025, isEv = true)
            ),
            comparisonBenchmarks = listOf(
                // Dropped rows
                ComparisonBenchmarkBackup(id = "  ", carId = "car_1", name = "Blank Id", ratedMpg = 25f),
                ComparisonBenchmarkBackup(id = "orphan", carId = "missing_car", name = "Orphan", ratedMpg = 25f),
                ComparisonBenchmarkBackup(id = "mpg_zero", carId = "car_1", name = "Zero MPG", ratedMpg = 0f),
                ComparisonBenchmarkBackup(id = "mpg_neg", carId = "car_1", name = "Neg MPG", ratedMpg = -12f),
                ComparisonBenchmarkBackup(id = "mpg_nan", carId = "car_1", name = "NaN MPG", ratedMpg = Float.NaN),
                ComparisonBenchmarkBackup(id = "mpg_pos_inf", carId = "car_1", name = "PosInf MPG", ratedMpg = Float.POSITIVE_INFINITY),
                ComparisonBenchmarkBackup(id = "mpg_neg_inf", carId = "car_1", name = "NegInf MPG", ratedMpg = Float.NEGATIVE_INFINITY),
                // Valid rows with sanitization needs (intentionally out-of-order sortOrder)
                ComparisonBenchmarkBackup(
                    id = " b_c1_phev ",
                    carId = "car_1",
                    sortOrder = 10,
                    name = " Toyota RAV4 Prime ",
                    year = 0,
                    source = "EPA",
                    powertrain = "phev",
                    ratedMpg = 38.0f,
                    electricMiPerKwh = 2.8f,
                    evMileSharePct = 140,
                    customWinterLossPct = 95f
                ),
                ComparisonBenchmarkBackup(
                    id = "b_c1_hybrid",
                    carId = "car_1",
                    sortOrder = -5,
                    name = "Honda CR-V Hybrid",
                    year = -2020,
                    source = "fueleconomy_live",
                    powertrain = "Hybrid",
                    ratedMpg = 40.0f,
                    electricMiPerKwh = Float.NaN,
                    evMileSharePct = -15,
                    customWinterLossPct = -10f
                ),
                ComparisonBenchmarkBackup(
                    id = "b_c1_invalid_pt",
                    carId = "car_1",
                    sortOrder = 3,
                    name = "Honda Civic",
                    year = 2024,
                    source = "UNKNOWN_SOURCE",
                    powertrain = "HYDROGEN",
                    ratedMpg = 36.0f,
                    electricMiPerKwh = Float.POSITIVE_INFINITY,
                    evMileSharePct = 50,
                    customWinterLossPct = Float.NaN
                ),
                // Duplicate ID across cars: first wins on car_1, duplicate on car_2 is dropped
                ComparisonBenchmarkBackup(
                    id = "b_c1_invalid_pt",
                    carId = "car_2",
                    sortOrder = 0,
                    name = "Duplicate ID Row",
                    source = "CUSTOM",
                    powertrain = "GAS",
                    ratedMpg = 22.0f
                ),
                // car_2 valid rows: blank name + "null" name + bad electric eff + inf winter loss + inferred PHEV
                ComparisonBenchmarkBackup(
                    id = "b_c2_blank_name",
                    carId = "car_2",
                    sortOrder = 7,
                    name = "   ",
                    source = "   ",
                    powertrain = "HYDROGEN",
                    ratedMpg = 28.0f,
                    electricMiPerKwh = 0f,
                    evMileSharePct = 65,
                    customWinterLossPct = Float.POSITIVE_INFINITY
                ),
                ComparisonBenchmarkBackup(
                    id = "b_c2_null_name",
                    carId = "car_2",
                    sortOrder = 4,
                    name = "null",
                    source = "CUSTOM",
                    powertrain = "",
                    ratedMpg = 27.5f,
                    electricMiPerKwh = -2.5f,
                    evMileSharePct = 65,
                    customWinterLossPct = Float.NEGATIVE_INFINITY
                ),
                ComparisonBenchmarkBackup(
                    id = "b_c2_infer_phev",
                    carId = "car_2",
                    sortOrder = 9,
                    name = "Jeep Wrangler 4xe",
                    source = "EPA_CATALOG",
                    powertrain = "HYDROGEN",
                    ratedMpg = 20.0f,
                    electricMiPerKwh = Float.NEGATIVE_INFINITY,
                    evMileSharePct = 35,
                    customWinterLossPct = 25f
                )
            )
        )

        val sanitized = GarageBackupManager.sanitizePayload(payload)
        assertEquals(
            listOf("b_c1_hybrid", "b_c1_invalid_pt", "b_c1_phev", "b_c2_null_name", "b_c2_blank_name", "b_c2_infer_phev"),
            sanitized.comparisonBenchmarks.map { it.id }
        )

        val c1 = sanitized.comparisonBenchmarks.filter { it.carId == "car_1" }
        assertEquals(listOf(0, 1, 2), c1.map { it.sortOrder })

        assertEquals("HYBRID", c1[0].powertrain)
        assertEquals("FUELECONOMY_LIVE", c1[0].source)
        assertNull(c1[0].year)
        assertNull(c1[0].electricMiPerKwh)
        assertEquals(0, c1[0].evMileSharePct)
        assertEquals(0f, c1[0].customWinterLossPct!!, 0.001f)

        assertEquals("GAS", c1[1].powertrain)
        assertEquals("CUSTOM", c1[1].source)
        assertEquals(2024, c1[1].year)
        assertNull(c1[1].electricMiPerKwh)
        assertEquals(50, c1[1].evMileSharePct)
        assertNull(c1[1].customWinterLossPct)

        assertEquals("Toyota RAV4 Prime", c1[2].name)
        assertEquals("PHEV", c1[2].powertrain)
        assertEquals("EPA_CATALOG", c1[2].source)
        assertNull(c1[2].year)
        assertEquals(2.8f, c1[2].electricMiPerKwh!!, 0.001f)
        assertEquals(100, c1[2].evMileSharePct)
        assertEquals(60f, c1[2].customWinterLossPct!!, 0.001f)

        val c2 = sanitized.comparisonBenchmarks.filter { it.carId == "car_2" }
        assertEquals(listOf(0, 1, 2), c2.map { it.sortOrder })

        assertEquals("27.5 MPG", c2[0].name)
        assertEquals("GAS", c2[0].powertrain)
        assertNull(c2[0].electricMiPerKwh)
        assertNull(c2[0].customWinterLossPct)

        assertEquals("28 MPG", c2[1].name)
        assertEquals("CUSTOM", c2[1].source)
        assertEquals("GAS", c2[1].powertrain)
        assertNull(c2[1].electricMiPerKwh)
        assertNull(c2[1].customWinterLossPct)

        assertEquals("PHEV", c2[2].powertrain)
        assertNull(c2[2].electricMiPerKwh)
        assertEquals(35, c2[2].evMileSharePct)
        assertEquals(25f, c2[2].customWinterLossPct!!, 0.001f)
    }

    @Test
    fun `restorePayload mirrors explicit slot zero benchmark onto restored CarEntity`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val payload = GarageBackupPayload(
                exportedAtMs = 2000L,
                cars = listOf(
                    CarBackup(
                        id = "ev_mirror",
                        make = "Tesla",
                        model = "Model 3",
                        year = 2024,
                        isEv = true,
                        comparisonVehicleName = "Stale Car Name",
                        comparisonVehicleMpg = 19.0f,
                        comparisonVehicleYear = 2018,
                        comparisonVehicleSource = "CUSTOM",
                        comparisonVehiclePowertrain = "GAS",
                        comparisonVehicleWinterLossPct = 5.0f
                    )
                ),
                comparisonBenchmarks = listOf(
                    ComparisonBenchmarkBackup(
                        id = "b_slot0",
                        carId = "ev_mirror",
                        sortOrder = 0,
                        name = "Toyota RAV4 Plug-in Hybrid PHEV AWD",
                        year = 2025,
                        source = "EPA_CATALOG",
                        powertrain = "PHEV",
                        ratedMpg = 38.0f,
                        electricMiPerKwh = 2.7f,
                        evMileSharePct = 65,
                        customWinterLossPct = 18.0f
                    )
                )
            )
            val targetDb = createFakeBackupDb()
            val targetPrefs = createPrefs(scope, "dst_mirror_${System.nanoTime()}")
            GarageBackupManager.restorePayload(targetDb.daos, targetPrefs, payload)

            val restoredCar = targetDb.carDao.getCarById("ev_mirror")!!
            assertEquals("Toyota RAV4 Plug-in Hybrid PHEV AWD", restoredCar.comparisonVehicleName)
            assertEquals(38.0f, restoredCar.comparisonVehicleMpg!!, 0.001f)
            assertEquals(2025, restoredCar.comparisonVehicleYear)
            assertEquals("EPA_CATALOG", restoredCar.comparisonVehicleSource)
            assertEquals("PHEV", restoredCar.comparisonVehiclePowertrain)
            assertEquals(18.0f, restoredCar.comparisonVehicleWinterLossPct!!, 0.001f)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `ComparisonBenchmarkBackup toEntity nulls electricMiPerKwh for non-PHEV powertrains`() {
        val gasBackup = ComparisonBenchmarkBackup(
            id = "b_gas",
            carId = "car_1",
            sortOrder = 0,
            name = "Honda Civic",
            year = 2025,
            source = "EPA_CATALOG",
            powertrain = "GAS",
            ratedMpg = 36.0f,
            electricMiPerKwh = 3.2f
        )
        assertNull(gasBackup.toEntity().electricMiPerKwh)

        val hybridBackup = gasBackup.copy(id = "b_hev", powertrain = "HYBRID")
        assertNull(hybridBackup.toEntity().electricMiPerKwh)

        val phevBackup = gasBackup.copy(id = "b_phev", powertrain = "PHEV")
        assertEquals(3.2f, phevBackup.toEntity().electricMiPerKwh!!, 0.001f)
    }

    @Test
    fun `sanitizePayload infers missing powertrain and defaults missing evMileSharePct from JSON`() {
        val rawJson = """
            {
              "schemaVersion": 2,
              "exportedAtMs": 1750000000000,
              "cars": [
                { "id": "car_1", "make": "Tesla", "model": "Model 3", "year": 2024, "isEv": true }
              ],
              "comparisonBenchmarks": [
                {
                  "id": "b_json_1",
                  "carId": "car_1",
                  "name": "2025 Toyota RAV4 Hybrid",
                  "ratedMpg": 40.0
                }
              ]
            }
        """.trimIndent()

        val decoded = GarageBackupManager.decodeFromJson(rawJson)
        val sanitized = GarageBackupManager.sanitizePayload(decoded)
        val benchmark = sanitized.comparisonBenchmarks.single()
        assertEquals("HYBRID", benchmark.powertrain)
        assertEquals("CUSTOM", benchmark.source)
        assertEquals(65, benchmark.evMileSharePct)
        assertEquals(0, benchmark.sortOrder)
    }

    @Test
    fun `clearAllData clears comparison benchmarks table`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val db = createFakeBackupDb()
            db.carDao.insertCar(CarEntity(id = "ev_1", make = "Tesla", model = "Model 3", year = 2024, isEv = true))
            db.comparisonBenchmarkDao.insertBenchmark(
                ComparisonBenchmarkEntity(
                    id = "b1",
                    carId = "ev_1",
                    sortOrder = 0,
                    name = "Honda Civic",
                    source = "EPA_CATALOG",
                    powertrain = "GAS",
                    ratedMpg = 36f
                )
            )
            val prefs = createPrefs(scope, "clear_bench_${System.nanoTime()}")

            GarageBackupManager.clearAllData(db.daos, prefs)

            assertTrue(db.comparisonBenchmarkDao.getAllBenchmarksList().isEmpty())
            assertTrue(db.carDao.getAllCarsList().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `legacy v12 backup without comparisonBenchmarks synthesizes slot zero from car comparison fields`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val legacyJson = """
                {
                  "schemaVersion": 1,
                  "exportedAtMs": 1750000000000,
                  "cars": [
                    {
                      "id": "car_phev",
                      "make": "Tesla",
                      "model": "Model Y",
                      "year": 2024,
                      "isEv": true,
                      "comparisonVehicleName": "2022 Toyota RAV4 Prime",
                      "comparisonVehicleMpg": 38.0,
                      "comparisonVehicleYear": 2022,
                      "comparisonVehicleSource": "EPA",
                      "comparisonVehicleWinterLossPct": 90.0
                    },
                    {
                      "id": "car_blank_name",
                      "make": "Rivian",
                      "model": "R1S",
                      "year": 2025,
                      "isEv": true,
                      "comparisonVehicleName": "   ",
                      "comparisonVehicleMpg": 27.5,
                      "comparisonVehicleSource": "CUSTOM",
                      "comparisonVehiclePowertrain": "GAS"
                    },
                    {
                      "id": "car_zero_mpg",
                      "make": "Lucid",
                      "model": "Air",
                      "year": 2024,
                      "isEv": true,
                      "comparisonVehicleName": "Honda Civic",
                      "comparisonVehicleMpg": 0.0
                    },
                    {
                      "id": "car_none",
                      "make": "Chevrolet",
                      "model": "Bolt EV",
                      "year": 2023,
                      "isEv": true
                    }
                  ]
                }
            """.trimIndent()

            val decoded = GarageBackupManager.decodeFromJson(legacyJson)
            assertTrue(decoded.comparisonBenchmarks.isEmpty())

            val targetDb = createFakeBackupDb()
            val targetPrefs = createPrefs(scope, "legacy_v12_bench_${System.nanoTime()}")
            val summary = GarageBackupManager.restorePayload(targetDb.daos, targetPrefs, decoded)

            assertEquals(4, summary.carCount)
            assertEquals(2, summary.comparisonBenchmarkCount)

            val restored = targetDb.comparisonBenchmarkDao.getAllBenchmarksList()
            assertEquals(
                listOf("migrated_car_blank_name_0", "migrated_car_phev_0"),
                restored.map { it.id }
            )

            val phev = restored.first { it.id == "migrated_car_phev_0" }
            assertEquals("car_phev", phev.carId)
            assertEquals(0, phev.sortOrder)
            assertEquals("2022 Toyota RAV4 Prime", phev.name)
            assertEquals(2022, phev.year)
            assertEquals("EPA_CATALOG", phev.source)
            assertEquals("PHEV", phev.powertrain)
            assertEquals(38.0f, phev.ratedMpg, 0.001f)
            assertNull(phev.electricMiPerKwh)
            assertEquals(65, phev.evMileSharePct)
            assertEquals(60.0f, phev.customWinterLossPct!!, 0.001f)

            val blankName = restored.first { it.id == "migrated_car_blank_name_0" }
            assertEquals("car_blank_name", blankName.carId)
            assertEquals(0, blankName.sortOrder)
            assertEquals("27.5 MPG", blankName.name)
            assertNull(blankName.year)
            assertEquals("CUSTOM", blankName.source)
            assertEquals("GAS", blankName.powertrain)
            assertEquals(27.5f, blankName.ratedMpg, 0.001f)
            assertNull(blankName.electricMiPerKwh)
            assertEquals(65, blankName.evMileSharePct)
            assertNull(blankName.customWinterLossPct)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `sanitizePayload synthesizes legacy slot zero only for cars without explicit comparison benchmarks`() {
        val payload = GarageBackupPayload(
            exportedAtMs = 1000L,
            cars = listOf(
                CarBackup(
                    id = "car_explicit",
                    make = "Tesla",
                    model = "Model 3",
                    year = 2024,
                    isEv = true,
                    comparisonVehicleName = "Legacy Fallback",
                    comparisonVehicleMpg = 25.0f,
                    comparisonVehicleSource = "EPA"
                ),
                CarBackup(
                    id = "car_legacy_only",
                    make = "Hyundai",
                    model = "Ioniq 5",
                    year = 2025,
                    isEv = true,
                    comparisonVehicleName = "Toyota Camry Hybrid",
                    comparisonVehicleMpg = 51.0f,
                    comparisonVehicleYear = 2025,
                    comparisonVehicleSource = "EPA",
                    comparisonVehiclePowertrain = "hybrid",
                    comparisonVehicleWinterLossPct = 22.0f
                )
            ),
            comparisonBenchmarks = listOf(
                ComparisonBenchmarkBackup(
                    id = "b_explicit",
                    carId = "car_explicit",
                    sortOrder = 0,
                    name = "Honda Civic",
                    source = "EPA_CATALOG",
                    powertrain = "GAS",
                    ratedMpg = 36.0f
                )
            )
        )

        val sanitized = GarageBackupManager.sanitizePayload(payload)
        assertEquals(
            listOf("b_explicit", "migrated_car_legacy_only_0"),
            sanitized.comparisonBenchmarks.map { it.id }
        )
        val synthesized = sanitized.comparisonBenchmarks.first { it.carId == "car_legacy_only" }
        assertEquals("EPA_CATALOG", synthesized.source)
        assertEquals("HYBRID", synthesized.powertrain)
        assertEquals(51.0f, synthesized.ratedMpg, 0.001f)
        assertEquals(22.0f, synthesized.customWinterLossPct!!, 0.001f)
        assertEquals(65, synthesized.evMileSharePct)
        assertNull(synthesized.electricMiPerKwh)
    }

    private fun createPrefs(scope: CoroutineScope, folderName: String): PreferencesManager {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.newFolder(folderName), "prefs.preferences_pb") }
        )
        return PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())
    }

    private class FakeBackupDb {
        val carDao = TelemetryTestFixtures.FakeCarDao()
        val maintenanceRecordDao = NoOpMaintenanceRecordDao()
        val tireDao = NoOpTireDao()
        val gloveboxDao = NoOpGloveboxDao()
        val odometerLogDao = TelemetryTestFixtures.FakeOdometerLogDao()
        val utilityBillDao = NoOpUtilityBillDao()
        val chargingSessionDao = TelemetryTestFixtures.FakeChargingSessionDao()
        val gasPriceSnapshotDao = GasPriceSyncServiceTest.FakeGasPriceSnapshotDao()
        val fuelFillUpDao = FakeFuelFillUpDao()
        val comparisonBenchmarkDao = FakeComparisonBenchmarkDao()
        var transactionCount = 0

        val daos = GarageBackupManager.BackupDaos(
            carDao = carDao,
            maintenanceRecordDao = maintenanceRecordDao,
            tireDao = tireDao,
            gloveboxDao = gloveboxDao,
            odometerLogDao = odometerLogDao,
            utilityBillDao = utilityBillDao,
            chargingSessionDao = chargingSessionDao,
            gasPriceSnapshotDao = gasPriceSnapshotDao,
            runInTransaction = { block ->
                transactionCount++
                block()
            },
            fuelFillUpDao = fuelFillUpDao,
            comparisonBenchmarkDao = comparisonBenchmarkDao
        )
    }

    private class FakeFuelFillUpDao : FuelFillUpDao {
        private val items = mutableListOf<FuelFillUpEntity>()
        override fun getAllFillUps(): Flow<List<FuelFillUpEntity>> = flowOf(items.toList())
        override suspend fun getAllFillUpsList(): List<FuelFillUpEntity> = items.toList()
        override fun getFillUpsForCar(carId: String): Flow<List<FuelFillUpEntity>> = flowOf(items.filter { it.carId == carId })
        override suspend fun getFillUpById(id: String): FuelFillUpEntity? = items.firstOrNull { it.id == id }
        override suspend fun insertFillUp(fillUp: FuelFillUpEntity) {
            items.removeAll { it.id == fillUp.id }
            items.add(fillUp)
        }
        override suspend fun insertFillUps(fillUps: List<FuelFillUpEntity>) {
            fillUps.forEach { insertFillUp(it) }
        }
        override suspend fun deleteFillUpById(id: String) {
            items.removeAll { it.id == id }
        }
        override suspend fun deleteAllFillUps() {
            items.clear()
        }
    }

    private fun createFakeBackupDb(): FakeBackupDb = FakeBackupDb()

    private class NoOpMaintenanceRecordDao : MaintenanceRecordDao {
        override fun getAllRecords(): Flow<List<MaintenanceRecordEntity>> = flowOf(emptyList())
        override suspend fun getAllRecordsList(): List<MaintenanceRecordEntity> = emptyList()
        override fun getRecordsForCar(carId: String): Flow<List<MaintenanceRecordEntity>> = flowOf(emptyList())
        override suspend fun getRecordsListForCar(carId: String): List<MaintenanceRecordEntity> = emptyList()
        override suspend fun getRecordByDriveFileId(driveFileId: String): MaintenanceRecordEntity? = null
        override suspend fun getRecordById(id: String): MaintenanceRecordEntity? = null
        override suspend fun insertRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun insertRecords(records: List<MaintenanceRecordEntity>) = Unit
        override suspend fun updateRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecordById(id: String) = Unit
        override suspend fun deleteRecordsForCar(carId: String) = Unit
        override suspend fun deleteAllRecords() = Unit
    }

    private class NoOpTireDao : TireDao {
        override fun getActiveTireForCar(carId: String): Flow<TireEntity?> = flowOf(null)
        override fun getAllTiresForCar(carId: String): Flow<List<TireEntity>> = flowOf(emptyList())
        override fun getAllTires(): Flow<List<TireEntity>> = flowOf(emptyList())
        override suspend fun getAllTiresList(): List<TireEntity> = emptyList()
        override suspend fun insertTire(tire: TireEntity) = Unit
        override suspend fun insertTires(tires: List<TireEntity>) = Unit
        override suspend fun updateTire(tire: TireEntity) = Unit
        override suspend fun deleteTire(tire: TireEntity) = Unit
        override suspend fun deleteAllTires() = Unit
    }

    private class NoOpGloveboxDao : GloveboxDao {
        override fun getGloveboxForCar(carId: String): Flow<GloveboxEntity?> = flowOf(null)
        override suspend fun getGloveboxDirect(carId: String): GloveboxEntity? = null
        override suspend fun getAllGloveboxesList(): List<GloveboxEntity> = emptyList()
        override suspend fun upsertGlovebox(glovebox: GloveboxEntity) = Unit
        override suspend fun upsertGloveboxes(gloveboxes: List<GloveboxEntity>) = Unit
        override suspend fun deleteAllGloveboxes() = Unit
    }

    private class NoOpUtilityBillDao : UtilityBillDao {
        override fun getAllBills(): Flow<List<UtilityBillEntity>> = flowOf(emptyList())
        override suspend fun getAllBillsList(): List<UtilityBillEntity> = emptyList()
        override suspend fun findByPeriod(startDateMs: Long, endDateMs: Long): UtilityBillEntity? = null
        override suspend fun insertBill(bill: UtilityBillEntity) = Unit
        override suspend fun insertBills(bills: List<UtilityBillEntity>) = Unit
        override suspend fun deleteBillById(id: String) = Unit
        override suspend fun deleteAllBills() = Unit
    }
}
