package com.example.car_logger.di

import android.content.Context
import com.example.car_logger.CarLoggerApplication
import com.example.car_logger.data.backup.AndroidGarageBackupController
import com.example.car_logger.data.backup.BackupSummary
import com.example.car_logger.data.backup.GarageBackupController
import com.example.car_logger.data.local.AndroidUriContentReader
import com.example.car_logger.data.local.AppDatabase
import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.UriContentReader
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.dao.ComparisonBenchmarkDao
import com.example.car_logger.data.local.dao.FuelFillUpDao
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.dao.GloveboxDao
import com.example.car_logger.data.local.dao.MaintenanceRecordDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.dao.TireDao
import com.example.car_logger.data.local.dao.UtilityBillDao
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.data.vehicle.VehicleImageRepository
import com.example.car_logger.services.AndroidSyncSchedulerController
import com.example.car_logger.services.AndroidWorkLocationGeocoder
import com.example.car_logger.services.AutoDevService
import com.example.car_logger.services.DriveReceiptSyncUseCase
import com.example.car_logger.services.FuelEconomyApiClient
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeminiAiService
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.services.WorkLocationGeocoder
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient

class AppContainer private constructor(
    context: Context?,
    preferencesManagerOverride: PreferencesManager? = null,
    uriContentReaderOverride: UriContentReader? = null,
    syncSchedulerControllerOverride: SyncSchedulerController? = null,
    googleDriveServiceOverride: GoogleDriveService? = null,
    carDaoOverride: CarDao? = null,
    maintenanceRecordDaoOverride: MaintenanceRecordDao? = null,
    tireDaoOverride: TireDao? = null,
    gloveboxDaoOverride: GloveboxDao? = null,
    odometerLogDaoOverride: OdometerLogDao? = null,
    utilityBillDaoOverride: UtilityBillDao? = null,
    chargingSessionDaoOverride: ChargingSessionDao? = null,
    gasPriceSnapshotDaoOverride: GasPriceSnapshotDao? = null,
    fuelFillUpDaoOverride: FuelFillUpDao? = null,
    comparisonBenchmarkDaoOverride: ComparisonBenchmarkDao? = null,
    vehicleImageRepositoryOverride: VehicleImageRepository? = null,
    localReceiptAttachmentRepositoryOverride: LocalReceiptAttachmentRepository? = null,
    driveReceiptSyncUseCaseOverride: DriveReceiptSyncUseCase? = null,
    garageBackupControllerOverride: GarageBackupController? = null,
    comparisonVehicleCatalogOverride: ComparisonVehicleCatalog? = null,
    gasPriceSyncServiceOverride: GasPriceSyncService? = null,
    workLocationGeocoderOverride: WorkLocationGeocoder? = null
) {
    constructor(context: Context) : this(context = context, preferencesManagerOverride = null)

    private val appContext: Context? = context?.let { it.applicationContext ?: it }

    private fun requireAppContext(): Context = checkNotNull(appContext) { "AppContainer requires an Android Context for this dependency" }

    val httpClient: OkHttpClient by lazy { defaultHttpClient }

    val database: AppDatabase by lazy { AppDatabase.getInstance(requireAppContext()) }

    val carDao: CarDao by lazy { carDaoOverride ?: database.carDao() }

    val maintenanceRecordDao: MaintenanceRecordDao by lazy {
        maintenanceRecordDaoOverride ?: database.maintenanceRecordDao()
    }

    val tireDao: TireDao by lazy { tireDaoOverride ?: database.tireDao() }

    val gloveboxDao: GloveboxDao by lazy { gloveboxDaoOverride ?: database.gloveboxDao() }

    val odometerLogDao: OdometerLogDao by lazy {
        odometerLogDaoOverride ?: database.odometerLogDao()
    }

    val utilityBillDao: UtilityBillDao by lazy {
        utilityBillDaoOverride ?: database.utilityBillDao()
    }

    val chargingSessionDao: ChargingSessionDao by lazy {
        chargingSessionDaoOverride ?: database.chargingSessionDao()
    }

    val gasPriceSnapshotDao: GasPriceSnapshotDao by lazy {
        gasPriceSnapshotDaoOverride ?: database.gasPriceSnapshotDao()
    }

    val fuelFillUpDao: FuelFillUpDao by lazy {
        fuelFillUpDaoOverride ?: database.fuelFillUpDao()
    }

    val comparisonBenchmarkDao: ComparisonBenchmarkDao by lazy {
        comparisonBenchmarkDaoOverride ?: database.comparisonBenchmarkDao()
    }

    val preferencesManager: PreferencesManager by lazy {
        preferencesManagerOverride ?: PreferencesManager(requireAppContext())
    }

    val uriContentReader: UriContentReader by lazy {
        uriContentReaderOverride ?: AndroidUriContentReader(requireAppContext())
    }

    val syncSchedulerController: SyncSchedulerController by lazy {
        syncSchedulerControllerOverride ?: AndroidSyncSchedulerController(requireAppContext())
    }

    val googleDriveService: GoogleDriveService by lazy {
        googleDriveServiceOverride ?: GoogleDriveService(
            context = requireAppContext(),
            preferencesManager = preferencesManager,
            httpClient = httpClient
        )
    }

    val vehicleImageRepository: VehicleImageRepository by lazy {
        vehicleImageRepositoryOverride ?: VehicleImageRepository(
            context = requireAppContext(),
            carDao = carDao,
            uriContentReader = uriContentReader
        )
    }

    val localReceiptAttachmentRepository: LocalReceiptAttachmentRepository by lazy {
        localReceiptAttachmentRepositoryOverride ?: LocalReceiptAttachmentRepository(
            context = requireAppContext(),
            uriContentReader = uriContentReader
        )
    }

    val autoDevService: AutoDevService by lazy {
        AutoDevService(
            preferencesManager = preferencesManager,
            client = httpClient.newBuilder()
                .connectTimeout(AUTO_DEV_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(AUTO_DEV_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        )
    }

    val geminiAiService: GeminiAiService by lazy {
        GeminiAiService(
            preferencesManager = preferencesManager,
            client = httpClient.newBuilder()
                .connectTimeout(GEMINI_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        )
    }

    val odometerSyncService: OdometerSyncService by lazy {
        OdometerSyncService(
            preferencesManager = preferencesManager,
            carDao = carDao,
            odometerLogDao = odometerLogDao,
            chargingSessionDao = chargingSessionDao,
            client = httpClient
        )
    }

    val driveReceiptSyncUseCase: DriveReceiptSyncUseCase by lazy {
        driveReceiptSyncUseCaseOverride ?: DriveReceiptSyncUseCase(
            googleDriveService = googleDriveService,
            preferencesManager = preferencesManager,
            geminiAiService = geminiAiService,
            recordDao = maintenanceRecordDao,
            carDao = carDao,
            odometerLogDao = odometerLogDao
        )
    }

    val garageBackupController: GarageBackupController by lazy {
        garageBackupControllerOverride ?: AndroidGarageBackupController(
            context = requireAppContext(),
            database = database,
            preferencesManager = preferencesManager
        )
    }

    val fuelEconomyApiClient: FuelEconomyApiClient by lazy {
        FuelEconomyApiClient(httpClient = httpClient)
    }

    val comparisonVehicleCatalog: ComparisonVehicleCatalog by lazy {
        comparisonVehicleCatalogOverride ?: ComparisonVehicleCatalog(
            bundledEntriesLoader = { requireAppContext().assets.open(EPA_CATALOG_ASSET_NAME) },
            fuelEconomyClient = fuelEconomyApiClient
        )
    }

    val gasPriceSyncService: GasPriceSyncService by lazy {
        gasPriceSyncServiceOverride ?: GasPriceSyncService(
            preferencesManager = preferencesManager,
            gasPriceSnapshotDao = gasPriceSnapshotDao,
            httpClient = httpClient,
            earliestHistoryDateProvider = {
                val minTs = odometerLogDao.getAllLogsList()
                    .asSequence()
                    .filter {
                        it.source != "MAINTENANCE" &&
                            it.source != "INITIAL" &&
                            !it.id.startsWith("rec_") &&
                            !it.id.startsWith("car_odo_") &&
                            it.timestamp > 0L
                    }
                    .minOfOrNull { it.timestamp }
                minTs?.let { ts ->
                    java.time.Instant.ofEpochMilli(ts)
                        .atZone(java.time.ZoneId.systemDefault())
                        .toLocalDate()
                }
            }
        )
    }

    val workLocationGeocoder: WorkLocationGeocoder by lazy {
        workLocationGeocoderOverride ?: AndroidWorkLocationGeocoder(
            context = requireAppContext(),
            httpClient = httpClient.newBuilder()
                .connectTimeout(GEOCODER_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(GEOCODER_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        )
    }

    companion object {
        const val EPA_CATALOG_ASSET_NAME = "epa_comparison_vehicles.json"
        const val CONNECT_TIMEOUT_SECONDS = 20L
        const val READ_TIMEOUT_SECONDS = 60L
        const val WRITE_TIMEOUT_SECONDS = 60L
        const val AUTO_DEV_TIMEOUT_SECONDS = 15L
        const val GEMINI_CONNECT_TIMEOUT_SECONDS = 30L
        const val GEOCODER_TIMEOUT_SECONDS = 10L

        val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        }

        fun newSharedHttpClient(
            connectTimeoutSeconds: Long = CONNECT_TIMEOUT_SECONDS,
            readTimeoutSeconds: Long = READ_TIMEOUT_SECONDS,
            writeTimeoutSeconds: Long = WRITE_TIMEOUT_SECONDS
        ): OkHttpClient = defaultHttpClient.newBuilder()
            .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
            .build()

        fun from(context: Context): AppContainer {
            val appContext = context.applicationContext ?: context
            return (appContext as? CarLoggerApplication)?.container ?: AppContainer(appContext)
        }

        internal fun forTest(
            preferencesManager: PreferencesManager,
            carDao: CarDao,
            maintenanceRecordDao: MaintenanceRecordDao,
            tireDao: TireDao,
            gloveboxDao: GloveboxDao,
            odometerLogDao: OdometerLogDao,
            utilityBillDao: UtilityBillDao,
            chargingSessionDao: ChargingSessionDao,
            uriContentReader: UriContentReader,
            syncSchedulerController: SyncSchedulerController,
            googleDriveService: GoogleDriveService,
            vehicleImageRepository: VehicleImageRepository,
            localReceiptAttachmentRepository: LocalReceiptAttachmentRepository? = null,
            garageBackupController: GarageBackupController? = null,
            comparisonVehicleCatalog: ComparisonVehicleCatalog? = null,
            gasPriceSnapshotDao: GasPriceSnapshotDao? = null,
            fuelFillUpDao: FuelFillUpDao? = null,
            comparisonBenchmarkDao: ComparisonBenchmarkDao? = null,
            gasPriceSyncService: GasPriceSyncService? = null,
            workLocationGeocoder: WorkLocationGeocoder? = null
        ): AppContainer = AppContainer(
            context = null,
            preferencesManagerOverride = preferencesManager,
            uriContentReaderOverride = uriContentReader,
            syncSchedulerControllerOverride = syncSchedulerController,
            googleDriveServiceOverride = googleDriveService,
            carDaoOverride = carDao,
            maintenanceRecordDaoOverride = maintenanceRecordDao,
            tireDaoOverride = tireDao,
            gloveboxDaoOverride = gloveboxDao,
            odometerLogDaoOverride = odometerLogDao,
            utilityBillDaoOverride = utilityBillDao,
            chargingSessionDaoOverride = chargingSessionDao,
            gasPriceSnapshotDaoOverride = gasPriceSnapshotDao ?: NoOpGasPriceSnapshotDao,
            fuelFillUpDaoOverride = fuelFillUpDao ?: NoOpFuelFillUpDao,
            comparisonBenchmarkDaoOverride = comparisonBenchmarkDao ?: NoOpComparisonBenchmarkDao,
            vehicleImageRepositoryOverride = vehicleImageRepository,
            localReceiptAttachmentRepositoryOverride = localReceiptAttachmentRepository
                ?: LocalReceiptAttachmentRepository(
                    receiptsDir = java.nio.file.Files.createTempDirectory("car_logger_test_receipts").toFile(),
                    uriContentReader = uriContentReader
                ),
            garageBackupControllerOverride = garageBackupController ?: object : GarageBackupController {
                override suspend fun exportBackup(uri: android.net.Uri): BackupSummary = BackupSummary(0, 0, 0, 0, 0, 0, 0)
                override suspend fun importBackup(uri: android.net.Uri): BackupSummary = BackupSummary(0, 0, 0, 0, 0, 0, 0)
                override suspend fun loadMockData(): BackupSummary = BackupSummary(0, 0, 0, 0, 0, 0, 0)
                override suspend fun resetDatabase() = Unit
            },
            comparisonVehicleCatalogOverride = comparisonVehicleCatalog ?: ComparisonVehicleCatalog(
                bundledEntriesLoader = { ByteArrayInputStream("[]".toByteArray()) },
                fuelEconomyClient = FuelEconomyApiClient(httpClient = defaultHttpClient)
            ),
            gasPriceSyncServiceOverride = gasPriceSyncService,
            workLocationGeocoderOverride = workLocationGeocoder
                ?: AndroidWorkLocationGeocoder(httpClient = defaultHttpClient)
        )

        private object NoOpGasPriceSnapshotDao : GasPriceSnapshotDao {
            override fun getAllSnapshots(): Flow<List<GasPriceSnapshotEntity>> = flowOf(emptyList())
            override suspend fun getAllSnapshotsList(): List<GasPriceSnapshotEntity> = emptyList()
            override fun getRecentSnapshots(limit: Int): Flow<List<GasPriceSnapshotEntity>> = flowOf(emptyList())
            override suspend fun getLatestSnapshot(): GasPriceSnapshotEntity? = null
            override suspend fun upsertSnapshot(snapshot: GasPriceSnapshotEntity) = Unit
            override suspend fun upsertSnapshots(snapshots: List<GasPriceSnapshotEntity>) = Unit
            override suspend fun deleteAllSnapshots() = Unit
        }

        private object NoOpFuelFillUpDao : FuelFillUpDao {
            override fun getAllFillUps(): Flow<List<FuelFillUpEntity>> = flowOf(emptyList())
            override suspend fun getAllFillUpsList(): List<FuelFillUpEntity> = emptyList()
            override fun getFillUpsForCar(carId: String): Flow<List<FuelFillUpEntity>> = flowOf(emptyList())
            override suspend fun getFillUpById(id: String): FuelFillUpEntity? = null
            override suspend fun insertFillUp(fillUp: FuelFillUpEntity) = Unit
            override suspend fun insertFillUps(fillUps: List<FuelFillUpEntity>) = Unit
            override suspend fun deleteFillUpById(id: String) = Unit
            override suspend fun deleteAllFillUps() = Unit
        }

        private object NoOpComparisonBenchmarkDao : ComparisonBenchmarkDao {
            override fun getAllBenchmarks(): Flow<List<ComparisonBenchmarkEntity>> = flowOf(emptyList())
            override suspend fun getAllBenchmarksList(): List<ComparisonBenchmarkEntity> = emptyList()
            override fun getBenchmarksForCar(carId: String): Flow<List<ComparisonBenchmarkEntity>> = flowOf(emptyList())
            override suspend fun getBenchmarksListForCar(carId: String): List<ComparisonBenchmarkEntity> = emptyList()
            override suspend fun insertBenchmark(benchmark: ComparisonBenchmarkEntity) = Unit
            override suspend fun insertBenchmarks(benchmarks: List<ComparisonBenchmarkEntity>) = Unit
            override suspend fun deleteBenchmarkById(id: String) = Unit
            override suspend fun deleteBenchmarksForCar(carId: String) = Unit
            override suspend fun deleteAllBenchmarks() = Unit
        }
    }
}
