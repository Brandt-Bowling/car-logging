package com.example.car_logger

import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.services.DriveFileItem
import com.example.car_logger.services.DriveReceiptSyncUseCase
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.telemetry.TelemetryTestFixtures.FakeCarDao
import com.example.car_logger.telemetry.TelemetryTestFixtures.FakeOdometerLogDao
import com.example.car_logger.telemetry.TelemetryTestFixtures.createMockClient
import com.example.car_logger.telemetry.TelemetryTestFixtures.createTestPreferencesManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DriveReceiptSyncUseCaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createPrefs(apiKey: String? = "test-gemini-key"): PreferencesManager {
        val prefs = createTestPreferencesManager(tempFolder, "drive_sync_${System.nanoTime()}")
        if (apiKey != null) {
            runBlocking { prefs.setGeminiApiKey(apiKey) }
        }
        return prefs
    }

    private fun geminiResponseClient(code: Int, innerJson: String): OkHttpClient {
        val body = if (code in 200..299) {
            val escaped = Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(innerJson))
            """{"candidates":[{"content":{"parts":[{"text":$escaped}]}}]}"""
        } else {
            innerJson
        }
        return createMockClient { _, _ -> code to body }
    }

    private fun createUseCase(
        driveService: FakeGoogleDriveService,
        prefs: PreferencesManager,
        httpClient: OkHttpClient,
        recordDao: InMemoryRecordDao,
        carDao: FakeCarDao,
        odometerLogDao: FakeOdometerLogDao
    ): DriveReceiptSyncUseCase = DriveReceiptSyncUseCase(
        googleDriveService = driveService,
        preferencesManager = prefs,
        geminiAiService = GeminiAiService(preferencesManager = prefs, client = httpClient),
        recordDao = recordDao,
        carDao = carDao,
        odometerLogDao = odometerLogDao
    )

    @Test
    fun `syncFolder parses receipt via Gemini, inserts record, marks imported, and advances car odometer`() = runBlocking {
        val prefs = createPrefs()
        val carDao = FakeCarDao().apply {
            insertCar(CarEntity(id = "car-1", make = "Honda", model = "Civic", year = 2021, odometer = 40_000))
        }
        val recordDao = InMemoryRecordDao()
        val odoDao = FakeOdometerLogDao()
        val drive = FakeGoogleDriveService(
            files = listOf(
                DriveFileItem(
                    id = "file-1",
                    name = "receipt.pdf",
                    mimeType = "application/pdf",
                    webViewLink = "https://drive.google.com/file/d/file-1/view"
                )
            ),
            bytesById = mapOf("file-1" to "%PDF-1.4 content".toByteArray())
        )
        val innerJson = """
            {
              "title": "Brake Service",
              "date": "2026-08-14",
              "odometer": 42500,
              "cost": 289.50,
              "description": "Front brake pads replaced."
            }
        """.trimIndent()
        val useCase = createUseCase(drive, prefs, geminiResponseClient(200, innerJson), recordDao, carDao, odoDao)

        useCase.syncFolder(
            carId = "car-1",
            folderId = "folder-1",
            fallbackOdometer = 40_000,
            existingRecords = emptyList()
        )

        assertEquals(listOf("file-1"), drive.downloadedIds)
        assertEquals(1, recordDao.inserted.size)
        val saved = recordDao.inserted.single()
        assertEquals("car-1", saved.carId)
        assertEquals("Brake Service", saved.title)
        assertEquals("2026-08-14", saved.date)
        assertEquals(42_500, saved.odometer)
        assertEquals(289.50, saved.cost ?: 0.0, 0.001)
        assertEquals("file-1", saved.driveFileId)
        assertEquals("https://drive.google.com/file/d/file-1/view", saved.receiptUrl)

        assertTrue("file-1" in prefs.getImportedFileIds())
        assertEquals(42_500, carDao.getCarById("car-1")?.odometer)
        assertEquals(1, odoDao.logs.size)
        assertEquals("rec_${saved.id}", odoDao.logs.single().id)
        assertEquals("MAINTENANCE", odoDao.logs.single().source)
        assertEquals(42_500, odoDao.logs.single().odometer)
    }

    @Test
    fun `syncFolder skips files already recorded in preferences or existingRecords without downloading`() = runBlocking {
        val prefs = createPrefs()
        prefs.markFileAsImported("pref-imported-id")
        val carDao = FakeCarDao().apply {
            insertCar(CarEntity(id = "car-1", make = "Honda", model = "Civic", year = 2021, odometer = 30_000))
        }
        val recordDao = InMemoryRecordDao()
        val odoDao = FakeOdometerLogDao()
        val drive = FakeGoogleDriveService(
            files = listOf(
                DriveFileItem(id = "pref-imported-id", name = "old1.pdf", mimeType = "application/pdf"),
                DriveFileItem(id = "existing-record-id", name = "old2.pdf", mimeType = "application/pdf"),
                DriveFileItem(id = "new-id", name = "2026-09-01_Tire_Rotation_31000mi.pdf", mimeType = "application/pdf")
            ),
            bytesById = mapOf("new-id" to "bytes".toByteArray())
        )
        val innerJson = """{"title":"Tire Rotation","date":"2026-09-01","odometer":31000,"cost":35.0}"""
        val useCase = createUseCase(drive, prefs, geminiResponseClient(200, innerJson), recordDao, carDao, odoDao)

        useCase.syncFolder(
            carId = "car-1",
            folderId = "folder-1",
            fallbackOdometer = 30_000,
            existingRecords = listOf(
                MaintenanceRecord(
                    id = "rec-existing",
                    carId = "car-1",
                    title = "Old",
                    date = "2026-01-01",
                    odometer = 25_000,
                    driveFileId = "existing-record-id"
                )
            )
        )

        assertEquals(listOf("new-id"), drive.downloadedIds)
        assertEquals(1, recordDao.inserted.size)
        assertEquals("new-id", recordDao.inserted.single().driveFileId)
    }

    @Test
    fun `syncFolder uses fallback odometer when parsed is zero and skips odometer log when both missing`() = runBlocking {
        val prefs = createPrefs()
        val carDao = FakeCarDao().apply {
            insertCar(CarEntity(id = "car-1", make = "Tesla", model = "Model 3", year = 2024, odometer = 50_000))
        }
        val recordDao = InMemoryRecordDao()
        val odoDao = FakeOdometerLogDao()
        val drive = FakeGoogleDriveService(
            files = listOf(
                DriveFileItem(id = "f-fallback", name = "alignment.jpg", mimeType = "image/jpeg"),
                DriveFileItem(id = "f-no-odo", name = "wiper_blades.jpg", mimeType = "image/jpeg")
            ),
            bytesById = mapOf(
                "f-fallback" to "img1".toByteArray(),
                "f-no-odo" to "img2".toByteArray()
            )
        )
        val jsonNoOdo = """{"title":"Wheel Alignment","date":"2026-07-04","odometer":0,"cost":120.0}"""
        val useCase = createUseCase(drive, prefs, geminiResponseClient(200, jsonNoOdo), recordDao, carDao, odoDao)

        useCase.syncFolder(
            carId = "car-1",
            folderId = "folder-1",
            fallbackOdometer = 48_000,
            existingRecords = listOf(
                MaintenanceRecord(id = "skip-2", carId = "car-1", title = "Skip", date = "2026-01-01", odometer = 1000, driveFileId = "f-no-odo")
            )
        )

        assertEquals(1, recordDao.inserted.size)
        assertEquals(48_000, recordDao.inserted.single().odometer)
        assertEquals(50_000, carDao.getCarById("car-1")?.odometer)
        assertEquals(1, odoDao.logs.size)
        assertEquals(48_000, odoDao.logs.single().odometer)

        useCase.syncFolder(
            carId = "car-1",
            folderId = "folder-1",
            fallbackOdometer = null,
            existingRecords = emptyList()
        )
        assertEquals(2, recordDao.inserted.size)
        assertEquals(0, recordDao.inserted[1].odometer)
        assertEquals(1, odoDao.logs.size)
    }

    @Test
    fun `syncFolder falls back to filename parsing on Gemini error, tolerates invalid dates, and handles empty folders`() = runBlocking {
        val prefs = createPrefs()
        val carDao = FakeCarDao().apply {
            insertCar(CarEntity(id = "car-1", make = "Subaru", model = "Outback", year = 2022, odometer = 20_000))
        }
        val recordDao = InMemoryRecordDao()
        val odoDao = FakeOdometerLogDao()

        val emptyDrive = FakeGoogleDriveService(files = emptyList(), bytesById = emptyMap())
        createUseCase(emptyDrive, prefs, geminiResponseClient(200, "{}"), recordDao, carDao, odoDao)
            .syncFolder("car-1", "empty-folder", 20_000, emptyList())
        assertTrue(recordDao.inserted.isEmpty())

        val drive = FakeGoogleDriveService(
            files = listOf(
                DriveFileItem(
                    id = "f-http-err",
                    name = "2026-05-12_Oil_Change_24500mi_$89.50.pdf",
                    mimeType = "application/pdf"
                ),
                DriveFileItem(
                    id = "f-null-bytes",
                    name = "2026-06-01_Brake_Service_26000mi.jpg",
                    mimeType = "image/jpeg"
                )
            ),
            bytesById = mapOf("f-http-err" to "pdf".toByteArray())
        )
        val failingClient = geminiResponseClient(500, """{"error":{"message":"Gemini down"}}""")
        createUseCase(drive, prefs, failingClient, recordDao, carDao, odoDao)
            .syncFolder("car-1", "folder-1", 20_000, emptyList())

        assertEquals(2, recordDao.inserted.size)
        assertEquals("Oil & Filter Change", recordDao.inserted[0].title)
        assertEquals("2026-05-12", recordDao.inserted[0].date)
        assertEquals(24_500, recordDao.inserted[0].odometer)
        assertEquals(89.50, recordDao.inserted[0].cost ?: 0.0, 0.001)
        assertEquals("Brake Service", recordDao.inserted[1].title)
        assertEquals(26_000, recordDao.inserted[1].odometer)

        // Invalid date in Gemini response still inserts record and falls back timestamp safely for odometer log
        val invalidDateDrive = FakeGoogleDriveService(
            files = listOf(DriveFileItem(id = "f-bad-date", name = "service.pdf", mimeType = "application/pdf")),
            bytesById = mapOf("f-bad-date" to "pdf".toByteArray())
        )
        val beforeMs = System.currentTimeMillis()
        createUseCase(
            invalidDateDrive,
            prefs,
            geminiResponseClient(200, """{"title":"Coolant Flush","date":"not-a-date","odometer":27000}"""),
            recordDao,
            carDao,
            odoDao
        ).syncFolder("car-1", "folder-1", 20_000, emptyList())

        assertEquals(3, recordDao.inserted.size)
        assertEquals(27_000, carDao.getCarById("car-1")?.odometer)
        assertEquals(3, odoDao.logs.size)
        assertTrue(odoDao.logs.last().timestamp >= beforeMs)
        assertTrue("f-http-err" in prefs.getImportedFileIds())
        assertTrue("f-null-bytes" in prefs.getImportedFileIds())
        assertTrue("f-bad-date" in prefs.getImportedFileIds())
    }

    private class FakeGoogleDriveService(
        private val files: List<DriveFileItem>,
        private val bytesById: Map<String, ByteArray>
    ) : GoogleDriveService(initialUser = null) {
        val downloadedIds = mutableListOf<String>()

        override suspend fun listFiles(folderId: String): List<DriveFileItem> = files

        override suspend fun downloadFileBytes(fileId: String): ByteArray? {
            downloadedIds.add(fileId)
            return bytesById[fileId]
        }
    }

    private class InMemoryRecordDao : MaintenanceRecordDao {
        val inserted = mutableListOf<MaintenanceRecordEntity>()
        override fun getAllRecords(): Flow<List<MaintenanceRecordEntity>> = emptyFlow()
        override suspend fun getAllRecordsList(): List<MaintenanceRecordEntity> = inserted.toList()
        override fun getRecordsForCar(carId: String): Flow<List<MaintenanceRecordEntity>> = emptyFlow()
        override suspend fun getRecordsListForCar(carId: String): List<MaintenanceRecordEntity> = inserted.filter { it.carId == carId }
        override suspend fun getRecordByDriveFileId(driveFileId: String): MaintenanceRecordEntity? = inserted.firstOrNull { it.driveFileId == driveFileId }
        override suspend fun getRecordById(id: String): MaintenanceRecordEntity? = inserted.firstOrNull { it.id == id }
        override suspend fun insertRecord(record: MaintenanceRecordEntity) {
            inserted.add(record)
        }
        override suspend fun insertRecords(records: List<MaintenanceRecordEntity>) {
            inserted.addAll(records)
        }
        override suspend fun updateRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecord(record: MaintenanceRecordEntity) = Unit
        override suspend fun deleteRecordById(id: String) = Unit
        override suspend fun deleteRecordsForCar(carId: String) = Unit
        override suspend fun deleteAllRecords() {
            inserted.clear()
        }
    }
}
