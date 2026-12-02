package com.example.car_logger

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.mock.MockDataSeeder
import com.example.car_logger.services.ElectricityImportParser
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
                    uploadedAtMs = 1_748_736_000_000L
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
}
