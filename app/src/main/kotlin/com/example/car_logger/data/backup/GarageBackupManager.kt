package com.example.car_logger.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.car_logger.BuildConfig
import com.example.car_logger.data.local.AppDatabase
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.GloveboxEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.mock.MockDataSeeder
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class GarageBackupPayload(
    val schemaVersion: Int = GarageBackupManager.CURRENT_SCHEMA_VERSION,
    val exportedAtMs: Long,
    val appVersionName: String? = null,
    val preferences: BackupPreferences? = null,
    val cars: List<CarBackup> = emptyList(),
    val maintenanceRecords: List<MaintenanceRecordBackup> = emptyList(),
    val tires: List<TireBackup> = emptyList(),
    val gloveboxes: List<GloveboxBackup> = emptyList(),
    val odometerLogs: List<OdometerLogBackup> = emptyList(),
    val utilityBills: List<UtilityBillBackup> = emptyList(),
    val chargingSessions: List<ChargingSessionBackup> = emptyList()
)

@Serializable
data class BackupPreferences(
    val garageName: String? = null,
    val gasPrice: Float? = null,
    val baselineMpg: Float? = null,
    val defaultElectricityRate: Float? = null,
    val useCustomElectricityRate: Boolean? = null,
    val wallConnectorGen3CarId: String? = null,
    val wallConnectorUniversalCarId: String? = null
)

@Serializable
data class CarBackup(
    val id: String,
    val make: String,
    val model: String,
    val year: Int,
    val imageUrl: String? = null,
    val localImagePath: String? = null,
    val licensePlate: String? = null,
    val vin: String? = null,
    val odometer: Int? = null,
    val isEv: Boolean = false,
    val isArchived: Boolean = false,
    val trim: String? = null,
    val bodyStyle: String? = null,
    val tireRotationInterval: Int? = null,
    val telemetryProvider: String? = null,
    val telemetryStatus: String? = null,
    val lastOdometerSyncTime: Long? = null,
    val driveFolderId: String? = null,
    val driveFolderName: String? = null
) {
    fun toEntity(): CarEntity = CarEntity(
        id = id,
        make = make,
        model = model,
        year = year,
        imageUrl = imageUrl,
        localImagePath = localImagePath,
        licensePlate = licensePlate,
        vin = vin,
        odometer = odometer,
        isEv = isEv,
        isArchived = isArchived,
        trim = trim,
        bodyStyle = bodyStyle,
        tireRotationInterval = tireRotationInterval,
        telemetryProvider = telemetryProvider,
        telemetryStatus = telemetryStatus,
        lastOdometerSyncTime = lastOdometerSyncTime,
        driveFolderId = driveFolderId,
        driveFolderName = driveFolderName
    ).cleanNullStrings()

    companion object {
        fun fromEntity(entity: CarEntity): CarBackup = CarBackup(
            id = entity.id,
            make = entity.make,
            model = entity.model,
            year = entity.year,
            imageUrl = entity.imageUrl,
            localImagePath = entity.localImagePath,
            licensePlate = entity.licensePlate,
            vin = entity.vin,
            odometer = entity.odometer,
            isEv = entity.isEv,
            isArchived = entity.isArchived,
            trim = entity.trim,
            bodyStyle = entity.bodyStyle,
            tireRotationInterval = entity.tireRotationInterval,
            telemetryProvider = entity.telemetryProvider,
            telemetryStatus = entity.telemetryStatus,
            lastOdometerSyncTime = entity.lastOdometerSyncTime,
            driveFolderId = entity.driveFolderId,
            driveFolderName = entity.driveFolderName
        )
    }
}

@Serializable
data class MaintenanceRecordBackup(
    val id: String,
    val carId: String,
    val title: String,
    val date: String,
    val odometer: Int,
    val description: String? = null,
    val receiptUrl: String? = null,
    val cost: Double? = null,
    val driveFileId: String? = null
) {
    fun toEntity(): MaintenanceRecordEntity = MaintenanceRecordEntity(
        id = id,
        carId = carId,
        title = title,
        date = date,
        odometer = odometer,
        description = description,
        receiptUrl = receiptUrl,
        cost = cost,
        driveFileId = driveFileId
    ).cleanNullStrings()

    companion object {
        fun fromEntity(entity: MaintenanceRecordEntity): MaintenanceRecordBackup = MaintenanceRecordBackup(
            id = entity.id,
            carId = entity.carId,
            title = entity.title,
            date = entity.date,
            odometer = entity.odometer,
            description = entity.description,
            receiptUrl = entity.receiptUrl,
            cost = entity.cost,
            driveFileId = entity.driveFileId
        )
    }
}

@Serializable
data class TireBackup(
    val id: String,
    val carId: String,
    val manufacturer: String,
    val model: String,
    val dateInstalled: String,
    val odometerInstalled: Int,
    val estimatedTreadLifeMiles: Int,
    val lastRotationDate: String? = null,
    val lastRotationOdometer: Int? = null,
    val receiptUrl: String? = null
) {
    fun toEntity(): TireEntity = TireEntity(
        id = id,
        carId = carId,
        manufacturer = manufacturer,
        model = model,
        dateInstalled = dateInstalled,
        odometerInstalled = odometerInstalled,
        estimatedTreadLifeMiles = estimatedTreadLifeMiles,
        lastRotationDate = lastRotationDate,
        lastRotationOdometer = lastRotationOdometer,
        receiptUrl = receiptUrl
    )

    companion object {
        fun fromEntity(entity: TireEntity): TireBackup = TireBackup(
            id = entity.id,
            carId = entity.carId,
            manufacturer = entity.manufacturer,
            model = entity.model,
            dateInstalled = entity.dateInstalled,
            odometerInstalled = entity.odometerInstalled,
            estimatedTreadLifeMiles = entity.estimatedTreadLifeMiles,
            lastRotationDate = entity.lastRotationDate,
            lastRotationOdometer = entity.lastRotationOdometer,
            receiptUrl = entity.receiptUrl
        )
    }
}

@Serializable
data class GloveboxBackup(
    val carId: String,
    val registrationUrl: String? = null,
    val insuranceUrl: String? = null,
    val manualUrl: String? = null
) {
    fun toEntity(): GloveboxEntity = GloveboxEntity(
        carId = carId,
        registrationUrl = registrationUrl,
        insuranceUrl = insuranceUrl,
        manualUrl = manualUrl
    )

    companion object {
        fun fromEntity(entity: GloveboxEntity): GloveboxBackup = GloveboxBackup(
            carId = entity.carId,
            registrationUrl = entity.registrationUrl,
            insuranceUrl = entity.insuranceUrl,
            manualUrl = entity.manualUrl
        )
    }
}

@Serializable
data class OdometerLogBackup(
    val id: String,
    val carId: String,
    val odometer: Int,
    val timestamp: Long,
    val source: String
) {
    fun toEntity(): OdometerLogEntity = OdometerLogEntity(
        id = id,
        carId = carId,
        odometer = odometer,
        timestamp = timestamp,
        source = source
    )

    companion object {
        fun fromEntity(entity: OdometerLogEntity): OdometerLogBackup = OdometerLogBackup(
            id = entity.id,
            carId = entity.carId,
            odometer = entity.odometer,
            timestamp = entity.timestamp,
            source = entity.source
        )
    }
}

@Serializable
data class UtilityBillBackup(
    val id: String,
    val providerName: String,
    val startDateMs: Long,
    val endDateMs: Long,
    val totalKwh: Double,
    val totalAmount: Double,
    val fixedCharges: Double,
    val calculatedRate: Double,
    val overrideRate: Double? = null,
    val effectiveRate: Double,
    val uploadedAtMs: Long
) {
    fun toEntity(): UtilityBillEntity = UtilityBillEntity(
        id = id,
        providerName = providerName,
        startDateMs = startDateMs,
        endDateMs = endDateMs,
        totalKwh = totalKwh,
        totalAmount = totalAmount,
        fixedCharges = fixedCharges,
        calculatedRate = calculatedRate,
        overrideRate = overrideRate,
        effectiveRate = effectiveRate,
        uploadedAtMs = uploadedAtMs
    )

    companion object {
        fun fromEntity(entity: UtilityBillEntity): UtilityBillBackup = UtilityBillBackup(
            id = entity.id,
            providerName = entity.providerName,
            startDateMs = entity.startDateMs,
            endDateMs = entity.endDateMs,
            totalKwh = entity.totalKwh,
            totalAmount = entity.totalAmount,
            fixedCharges = entity.fixedCharges,
            calculatedRate = entity.calculatedRate,
            overrideRate = entity.overrideRate,
            effectiveRate = entity.effectiveRate,
            uploadedAtMs = entity.uploadedAtMs
        )
    }
}

@Serializable
data class ChargingSessionBackup(
    val id: String,
    val carId: String? = null,
    val startDateMs: Long,
    val endDateMs: Long,
    val kwh: Double,
    val venue: String,
    val directCost: Double? = null,
    val chargerName: String? = null,
    val isSummary: Boolean = false,
    val fingerprint: String,
    val uploadBatchId: String? = null,
    val uploadedAtMs: Long = 0L
) {
    fun toEntity(): ChargingSessionEntity = ChargingSessionEntity(
        id = id,
        carId = carId,
        startDateMs = startDateMs,
        endDateMs = endDateMs,
        kwh = kwh,
        venue = venue,
        directCost = directCost,
        chargerName = chargerName,
        isSummary = isSummary,
        fingerprint = fingerprint,
        uploadBatchId = uploadBatchId,
        uploadedAtMs = uploadedAtMs
    )

    companion object {
        fun fromEntity(entity: ChargingSessionEntity): ChargingSessionBackup = ChargingSessionBackup(
            id = entity.id,
            carId = entity.carId,
            startDateMs = entity.startDateMs,
            endDateMs = entity.endDateMs,
            kwh = entity.kwh,
            venue = entity.venue,
            directCost = entity.directCost,
            chargerName = entity.chargerName,
            isSummary = entity.isSummary,
            fingerprint = entity.fingerprint,
            uploadBatchId = entity.uploadBatchId,
            uploadedAtMs = entity.uploadedAtMs
        )
    }
}

data class BackupSummary(
    val carCount: Int,
    val maintenanceRecordCount: Int,
    val tireCount: Int,
    val gloveboxCount: Int,
    val odometerLogCount: Int,
    val utilityBillCount: Int,
    val chargingSessionCount: Int
) {
    fun formatSummary(): String {
        val parts = mutableListOf(
            "$carCount ${if (carCount == 1) "vehicle" else "vehicles"}",
            "$maintenanceRecordCount ${if (maintenanceRecordCount == 1) "record" else "records"}"
        )
        if (chargingSessionCount > 0) {
            parts.add("$chargingSessionCount charging ${if (chargingSessionCount == 1) "session" else "sessions"}")
        }
        return parts.joinToString(", ")
    }

    companion object {
        fun fromPayload(payload: GarageBackupPayload): BackupSummary = BackupSummary(
            carCount = payload.cars.size,
            maintenanceRecordCount = payload.maintenanceRecords.size,
            tireCount = payload.tires.size,
            gloveboxCount = payload.gloveboxes.size,
            odometerLogCount = payload.odometerLogs.size,
            utilityBillCount = payload.utilityBills.size,
            chargingSessionCount = payload.chargingSessions.size
        )
    }
}

object GarageBackupManager {

    const val CURRENT_SCHEMA_VERSION = 1

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun defaultBackupFileName(today: LocalDate = LocalDate.now()): String =
        "garage_journal_backup_${today}.json"

    fun encodeToJson(payload: GarageBackupPayload): String = json.encodeToString(payload)

    fun decodeFromJson(rawJson: String): GarageBackupPayload {
        if (rawJson.isBlank()) {
            throw IllegalArgumentException("Backup file is empty")
        }
        val parsed = try {
            json.decodeFromString<GarageBackupPayload>(rawJson)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid backup JSON format", e)
        }
        if (parsed.schemaVersion < 1) {
            throw IllegalArgumentException("Unsupported backup schema version: ${parsed.schemaVersion}")
        }
        return parsed
    }

    /**
     * Filters child records that reference missing parent cars so Room foreign key constraints
     * cannot fail, and deduplicates charging sessions by their unique fingerprint.
     */
    fun sanitizePayload(payload: GarageBackupPayload): GarageBackupPayload {
        val validCarIds = payload.cars.map { it.id }.toSet()
        return payload.copy(
            maintenanceRecords = payload.maintenanceRecords.filter { it.carId in validCarIds },
            tires = payload.tires.filter { it.carId in validCarIds },
            gloveboxes = payload.gloveboxes.filter { it.carId in validCarIds },
            chargingSessions = payload.chargingSessions.distinctBy { it.fingerprint }
        )
    }

    suspend fun createPayload(
        database: AppDatabase,
        preferencesManager: PreferencesManager
    ): GarageBackupPayload {
        val cars = database.carDao().getAllCarsList().map { CarBackup.fromEntity(it) }
        val maintenanceRecords = database.maintenanceRecordDao().getAllRecordsList()
            .map { MaintenanceRecordBackup.fromEntity(it) }
        val tires = database.tireDao().getAllTiresList().map { TireBackup.fromEntity(it) }
        val gloveboxes = database.gloveboxDao().getAllGloveboxesList()
            .map { GloveboxBackup.fromEntity(it) }
        val odometerLogs = database.odometerLogDao().getAllLogsList()
            .map { OdometerLogBackup.fromEntity(it) }
        val utilityBills = database.utilityBillDao().getAllBillsList()
            .map { UtilityBillBackup.fromEntity(it) }
        val chargingSessions = database.chargingSessionDao().getAllSessionsList()
            .map { ChargingSessionBackup.fromEntity(it) }

        val wallConnectorMapping = preferencesManager.getWallConnectorCarMapping()
        val preferences = BackupPreferences(
            garageName = preferencesManager.getGarageName(),
            gasPrice = preferencesManager.getGasPrice(),
            baselineMpg = preferencesManager.getBaselineMpg(),
            defaultElectricityRate = preferencesManager.getDefaultElectricityRate(),
            useCustomElectricityRate = preferencesManager.getUseCustomElectricityRate(),
            wallConnectorGen3CarId = wallConnectorMapping.first,
            wallConnectorUniversalCarId = wallConnectorMapping.second
        )

        return GarageBackupPayload(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            exportedAtMs = System.currentTimeMillis(),
            appVersionName = BuildConfig.VERSION_NAME,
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

    suspend fun restorePayload(
        database: AppDatabase,
        preferencesManager: PreferencesManager,
        payload: GarageBackupPayload
    ): BackupSummary {
        val sanitized = sanitizePayload(payload)

        database.withTransaction {
            clearDatabaseTables(database)

            // Insert parent cars before foreign-key-constrained child tables.
            if (sanitized.cars.isNotEmpty()) {
                database.carDao().insertCars(sanitized.cars.map { it.toEntity() })
            }
            if (sanitized.maintenanceRecords.isNotEmpty()) {
                database.maintenanceRecordDao()
                    .insertRecords(sanitized.maintenanceRecords.map { it.toEntity() })
            }
            if (sanitized.tires.isNotEmpty()) {
                database.tireDao().insertTires(sanitized.tires.map { it.toEntity() })
            }
            if (sanitized.gloveboxes.isNotEmpty()) {
                database.gloveboxDao().upsertGloveboxes(sanitized.gloveboxes.map { it.toEntity() })
            }
            if (sanitized.odometerLogs.isNotEmpty()) {
                database.odometerLogDao().insertLogs(sanitized.odometerLogs.map { it.toEntity() })
            }
            if (sanitized.utilityBills.isNotEmpty()) {
                database.utilityBillDao().insertBills(sanitized.utilityBills.map { it.toEntity() })
            }
            if (sanitized.chargingSessions.isNotEmpty()) {
                database.chargingSessionDao()
                    .replaceSessions(sanitized.chargingSessions.map { it.toEntity() })
            }
        }

        sanitized.preferences?.let { prefs ->
            prefs.garageName?.let { preferencesManager.setGarageName(it) }
            prefs.gasPrice?.let { preferencesManager.setGasPrice(it) }
            prefs.baselineMpg?.let { preferencesManager.setBaselineMpg(it) }
            prefs.defaultElectricityRate?.let { preferencesManager.setDefaultElectricityRate(it) }
            prefs.useCustomElectricityRate?.let { preferencesManager.setUseCustomElectricityRate(it) }

            val validCarIds = sanitized.cars.map { it.id }.toSet()
            val gen3Id = prefs.wallConnectorGen3CarId?.takeIf { it in validCarIds }
            val universalId = prefs.wallConnectorUniversalCarId?.takeIf { it in validCarIds }
            preferencesManager.setWallConnectorCarMapping(gen3Id, universalId)
        }

        preferencesManager.setMockSeedInitialized(true)
        return BackupSummary.fromPayload(sanitized)
    }

    suspend fun clearAllData(
        database: AppDatabase,
        preferencesManager: PreferencesManager
    ) {
        database.withTransaction {
            clearDatabaseTables(database)
        }
        preferencesManager.setMockSeedInitialized(true)
    }

    suspend fun exportToUri(
        context: Context,
        uri: Uri,
        database: AppDatabase,
        preferencesManager: PreferencesManager
    ): BackupSummary = withContext(Dispatchers.IO) {
        val payload = createPayload(database, preferencesManager)
        val encoded = encodeToJson(payload)
        val outputStream = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Unable to open destination file for writing")
        outputStream.use { stream ->
            stream.write(encoded.toByteArray(Charsets.UTF_8))
            stream.flush()
        }
        BackupSummary.fromPayload(payload)
    }

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        database: AppDatabase,
        preferencesManager: PreferencesManager
    ): BackupSummary = withContext(Dispatchers.IO) {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to open backup file for reading")
        val rawJson = inputStream.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        }
        val payload = decodeFromJson(rawJson)
        restorePayload(database, preferencesManager, payload)
    }

    private suspend fun clearDatabaseTables(database: AppDatabase) {
        database.maintenanceRecordDao().deleteAllRecords()
        database.tireDao().deleteAllTires()
        database.gloveboxDao().deleteAllGloveboxes()
        database.odometerLogDao().deleteAllLogs()
        database.utilityBillDao().deleteAllBills()
        database.chargingSessionDao().deleteAllSessions()
        database.carDao().deleteAllCars()
    }
}

interface GarageBackupController {
    suspend fun exportBackup(uri: Uri): BackupSummary
    suspend fun importBackup(uri: Uri): BackupSummary
    suspend fun loadMockData(): BackupSummary
    suspend fun resetDatabase()
}

class AndroidGarageBackupController(
    context: Context,
    private val database: AppDatabase,
    private val preferencesManager: PreferencesManager
) : GarageBackupController {

    private val appContext: Context = context.applicationContext ?: context

    override suspend fun exportBackup(uri: Uri): BackupSummary =
        GarageBackupManager.exportToUri(
            context = appContext,
            uri = uri,
            database = database,
            preferencesManager = preferencesManager
        )

    override suspend fun importBackup(uri: Uri): BackupSummary =
        GarageBackupManager.importFromUri(
            context = appContext,
            uri = uri,
            database = database,
            preferencesManager = preferencesManager
        )

    override suspend fun loadMockData(): BackupSummary =
        MockDataSeeder.seedMockData(
            database = database,
            preferencesManager = preferencesManager
        )

    override suspend fun resetDatabase() =
        GarageBackupManager.clearAllData(
            database = database,
            preferencesManager = preferencesManager
        )
}
