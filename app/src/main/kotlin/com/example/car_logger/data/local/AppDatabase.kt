package com.example.car_logger.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.car_logger.data.insights.ComparisonPowertrain
import com.example.car_logger.data.insights.WinterMpgDegradationCalculator
import com.example.car_logger.data.insights.formatBaselineMpgLabel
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
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.ComparisonBenchmarkEntity
import com.example.car_logger.data.local.entity.FuelFillUpEntity
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.local.entity.GloveboxEntity
import com.example.car_logger.data.local.entity.MaintenanceRecordEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.local.entity.TireEntity
import com.example.car_logger.data.local.entity.UtilityBillEntity
import com.example.car_logger.data.model.ComparisonBenchmark

@Database(
    entities = [
        CarEntity::class,
        MaintenanceRecordEntity::class,
        TireEntity::class,
        GloveboxEntity::class,
        OdometerLogEntity::class,
        UtilityBillEntity::class,
        ChargingSessionEntity::class,
        GasPriceSnapshotEntity::class,
        FuelFillUpEntity::class,
        ComparisonBenchmarkEntity::class
    ],
    version = 13,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun carDao(): CarDao
    abstract fun maintenanceRecordDao(): MaintenanceRecordDao
    abstract fun tireDao(): TireDao
    abstract fun gloveboxDao(): GloveboxDao
    abstract fun odometerLogDao(): OdometerLogDao
    abstract fun utilityBillDao(): UtilityBillDao
    abstract fun chargingSessionDao(): ChargingSessionDao
    abstract fun gasPriceSnapshotDao(): GasPriceSnapshotDao
    abstract fun fuelFillUpDao(): FuelFillUpDao
    abstract fun comparisonBenchmarkDao(): ComparisonBenchmarkDao

    companion object {
        private fun ensureAllCarColumns(db: SupportSQLiteDatabase) {
            val statements = listOf(
                "ALTER TABLE cars ADD COLUMN driveFolderId TEXT",
                "ALTER TABLE cars ADD COLUMN driveFolderName TEXT",
                "ALTER TABLE cars ADD COLUMN telemetryProvider TEXT",
                "ALTER TABLE cars ADD COLUMN telemetryStatus TEXT",
                "ALTER TABLE cars ADD COLUMN lastOdometerSyncTime INTEGER"
            )
            for (sql in statements) {
                try {
                    db.execSQL(sql)
                } catch (_: Exception) {
                    // Column already exists
                }
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureAllCarColumns(db)
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureAllCarColumns(db)
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS odometer_logs (
                        id TEXT PRIMARY KEY NOT NULL,
                        carId TEXT NOT NULL,
                        odometer INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL,
                        source TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_odometer_logs_carId_timestamp ON odometer_logs (carId, timestamp)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS utility_bills (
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
                        uploadedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS charging_sessions (
                        id TEXT PRIMARY KEY NOT NULL,
                        carId TEXT,
                        startDateMs INTEGER NOT NULL,
                        endDateMs INTEGER NOT NULL,
                        kwh REAL NOT NULL,
                        venue TEXT NOT NULL,
                        directCost REAL,
                        chargerName TEXT,
                        isSummary INTEGER NOT NULL,
                        fingerprint TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_charging_sessions_startDateMs_endDateMs ON charging_sessions (startDateMs, endDateMs)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_charging_sessions_fingerprint ON charging_sessions (fingerprint)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                try {
                    db.execSQL("ALTER TABLE charging_sessions ADD COLUMN uploadBatchId TEXT")
                } catch (_: Exception) {
                    // Column already exists
                }
                try {
                    db.execSQL("ALTER TABLE charging_sessions ADD COLUMN uploadedAtMs INTEGER NOT NULL DEFAULT 0")
                } catch (_: Exception) {
                    // Column already exists
                }
                try {
                    db.execSQL("UPDATE charging_sessions SET uploadedAtMs = rowid WHERE uploadedAtMs = 0")
                } catch (_: Exception) {
                    // Ignore if table empty
                }
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val statements = listOf(
                    "ALTER TABLE cars ADD COLUMN comparisonVehicleName TEXT",
                    "ALTER TABLE cars ADD COLUMN comparisonVehicleMpg REAL",
                    "ALTER TABLE cars ADD COLUMN comparisonVehicleYear INTEGER",
                    "ALTER TABLE cars ADD COLUMN comparisonVehicleSource TEXT"
                )
                for (sql in statements) {
                    try {
                        db.execSQL(sql)
                    } catch (_: Exception) {
                        // Column already exists
                    }
                }
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS gas_price_snapshots (
                        dateIso TEXT PRIMARY KEY NOT NULL,
                        epochDay INTEGER NOT NULL,
                        stateCode TEXT NOT NULL,
                        pricePerGallon REAL NOT NULL,
                        fetchedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_gas_price_snapshots_epochDay ON gas_price_snapshots (epochDay)"
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                try {
                    db.execSQL("ALTER TABLE maintenance_records ADD COLUMN localReceiptPath TEXT")
                } catch (_: Exception) {
                    // Column already exists
                }
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS fuel_fill_ups (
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
                        FOREIGN KEY(carId) REFERENCES cars(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_fuel_fill_ups_carId_timestampMs ON fuel_fill_ups (carId, timestampMs)"
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val statements = listOf(
                    "ALTER TABLE cars ADD COLUMN comparisonVehiclePowertrain TEXT",
                    "ALTER TABLE cars ADD COLUMN comparisonVehicleWinterLossPct REAL"
                )
                for (sql in statements) {
                    try {
                        db.execSQL(sql)
                    } catch (_: Exception) {
                        // Column already exists
                    }
                }
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val statements = listOf(
                    "ALTER TABLE utility_bills ADD COLUMN source TEXT",
                    "ALTER TABLE utility_bills ADD COLUMN fileName TEXT",
                    "ALTER TABLE utility_bills ADD COLUMN isTouPlan INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE utility_bills ADD COLUMN offPeakSupplyRate REAL",
                    "ALTER TABLE utility_bills ADD COLUMN onPeakSupplyRate REAL",
                    "ALTER TABLE utility_bills ADD COLUMN distributionRatePerKwh REAL",
                    "ALTER TABLE utility_bills ADD COLUMN offPeakKwh REAL",
                    "ALTER TABLE utility_bills ADD COLUMN onPeakKwh REAL",
                    "ALTER TABLE utility_bills ADD COLUMN breakdownItemsJson TEXT"
                )
                for (sql in statements) {
                    try {
                        db.execSQL(sql)
                    } catch (_: Exception) {
                        // Column already exists
                    }
                }
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS comparison_benchmarks (
                        id TEXT PRIMARY KEY NOT NULL,
                        carId TEXT NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        name TEXT NOT NULL,
                        year INTEGER,
                        source TEXT NOT NULL,
                        powertrain TEXT NOT NULL,
                        ratedMpg REAL NOT NULL,
                        electricMiPerKwh REAL,
                        evMileSharePct INTEGER NOT NULL DEFAULT 65,
                        customWinterLossPct REAL,
                        FOREIGN KEY(carId) REFERENCES cars(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_comparison_benchmarks_carId_sortOrder ON comparison_benchmarks (carId, sortOrder)"
                )
                backfillLegacyComparisonBenchmarks(db)
            }
        }

        private fun backfillLegacyComparisonBenchmarks(db: SupportSQLiteDatabase) {
            val backfillRows = mutableListOf<ContentValues>()
            db.query(
                """
                SELECT id, comparisonVehicleName, comparisonVehicleMpg, comparisonVehicleYear,
                       comparisonVehicleSource, comparisonVehiclePowertrain, comparisonVehicleWinterLossPct
                FROM cars
                """.trimIndent()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    readLegacyComparisonRow(cursor)?.let(backfillRows::add)
                }
            }
            for (values in backfillRows) {
                db.insert("comparison_benchmarks", SQLiteDatabase.CONFLICT_REPLACE, values)
            }
        }

        private fun android.database.Cursor.nullableString(column: String): String? {
            val idx = getColumnIndexOrThrow(column)
            return if (isNull(idx)) null else getString(idx)
        }

        private fun android.database.Cursor.nullablePositiveInt(column: String): Int? {
            val idx = getColumnIndexOrThrow(column)
            return if (isNull(idx)) null else getInt(idx).takeIf { it > 0 }
        }

        private fun android.database.Cursor.nullableFloat(column: String): Float? {
            val idx = getColumnIndexOrThrow(column)
            return if (isNull(idx)) null else getDouble(idx).toFloat()
        }

        private fun readLegacyComparisonRow(cursor: android.database.Cursor): ContentValues? {
            val carId = cursor.nullableString("id")?.takeIf { it.isNotBlank() }
            val mpg = cursor.nullableFloat("comparisonVehicleMpg")?.takeIf { it.isFinite() && it > 0f }
            if (carId == null || mpg == null) return null

            val resolvedName = cursor.nullableString("comparisonVehicleName")
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                ?: formatBaselineMpgLabel(mpg)
            val year = cursor.nullablePositiveInt("comparisonVehicleYear")
            val rawSource = cursor.nullableString("comparisonVehicleSource")
            val rawPowertrain = cursor.nullableString("comparisonVehiclePowertrain")
            val normalizedPowertrain = (
                ComparisonPowertrain.fromStorageValue(rawPowertrain)
                    ?: ComparisonPowertrain.inferFromText(resolvedName)
                ).storageValue
            val winterLoss = WinterMpgDegradationCalculator.sanitizeCustomWinterLossPct(
                cursor.nullableFloat("comparisonVehicleWinterLossPct")
            )

            return ContentValues().apply {
                put("id", "migrated_${carId}_0")
                put("carId", carId)
                put("sortOrder", 0)
                put("name", resolvedName)
                if (year != null) put("year", year) else putNull("year")
                put("source", ComparisonBenchmarkEntity.normalizeSource(rawSource).storageValue)
                put("powertrain", normalizedPowertrain)
                put("ratedMpg", mpg)
                putNull("electricMiPerKwh")
                put("evMileSharePct", ComparisonBenchmark.DEFAULT_EV_MILE_SHARE_PCT)
                if (winterLoss != null) put("customWinterLossPct", winterLoss) else putNull("customWinterLossPct")
            }
        }

        const val DATABASE_NAME = "car_logger_database"

        internal val ALL_MIGRATIONS: List<Migration> = listOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13
        )

        @Volatile
        private var dbInstance: AppDatabase? = null

        // Called once when initializing the database singleton or in migration tests.
        @Suppress("SpreadOperator")
        internal fun createDatabaseBuilder(
            context: Context,
            name: String = DATABASE_NAME
        ): RoomDatabase.Builder<AppDatabase> = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            name
        )
            .addMigrations(*ALL_MIGRATIONS.toTypedArray())

        fun getInstance(context: Context): AppDatabase = dbInstance ?: synchronized(this) {
            val instance = createDatabaseBuilder(context).build()
            dbInstance = instance
            instance
        }
    }
}
