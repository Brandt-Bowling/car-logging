package com.example.car_logger.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.FileNotFoundException
import org.json.JSONArray
import org.json.JSONObject

/**
 * JVM/Robolectric test helper that reads Room-exported `<database>/<version>.json` snapshots
 * from the `test` classpath resources.
 *
 * AGP 9.1.1's `generateDebugUnitTestConfig` points Robolectric's `AssetManager` solely at
 * `build/intermediates/assets/debug/mergeDebugAssets` and ignores `sourceSets.test.assets`.
 * Rather than bundling Room schema JSONs into `src/main/assets` or `src/debug/assets`, this
 * helper loads the committed schema files from `test` resources (`app/schemas`) while
 * `androidTest` continues using `androidx.room.testing.MigrationTestHelper` directly via the
 * `androidx.room` Gradle plugin's `copyRoomSchemas` task.
 */
internal class ClasspathMigrationTestHelper(
    private val context: Context,
    private val databaseClass: Class<*> = AppDatabase::class.java,
    private val classLoader: ClassLoader = requireNotNull(databaseClass.classLoader)
) {

    fun loadSchemaJson(version: Int): JSONObject {
        val resourcePath = "${databaseClass.canonicalName}/$version.json"
        val stream = classLoader.getResourceAsStream(resourcePath)
            ?: throw FileNotFoundException(
                "Missing exported Room schema on test classpath: $resourcePath"
            )
        val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return JSONObject(raw)
    }

    fun createDatabase(name: String, version: Int): SupportSQLiteDatabase {
        val dbFile = context.getDatabasePath(name)
        if (dbFile.exists() && !dbFile.delete()) {
            throw IllegalStateException("Could not delete existing test database: ${dbFile.path}")
        }
        dbFile.parentFile?.mkdirs()

        val databaseJson = loadSchemaJson(version).getJSONObject("database")
        val db = openSupportDatabase(name, version)
        db.beginTransaction()
        try {
            execSchemaCreateStatements(db, databaseJson)
            db.version = version
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return db
    }

    fun runMigrationsAndValidate(
        name: String,
        version: Int,
        validateDroppedTables: Boolean,
        vararg migrations: Migration
    ): SupportSQLiteDatabase {
        val dbFile = context.getDatabasePath(name)
        if (!dbFile.exists()) {
            throw IllegalStateException("Test database does not exist: ${dbFile.path}")
        }

        val targetSchema = loadSchemaJson(version).getJSONObject("database")
        val db = openSupportDatabase(name, version)
        val currentVersion = db.version
        if (currentVersion != version) {
            val path = findMigrationPath(currentVersion, version, migrations.toList())
                ?: throw IllegalStateException(
                    "No migration path found from version $currentVersion to $version"
                )
            db.beginTransaction()
            try {
                path.forEach { it.migrate(db) }
                db.version = version
                val identityHash = targetSchema.getString("identityHash")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)"
                )
                db.execSQL(
                    "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES(42, ?)",
                    arrayOf(identityHash)
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

        validateSchema(db, targetSchema, validateDroppedTables)
        return db
    }

    private fun openSupportDatabase(name: String, version: Int): SupportSQLiteDatabase {
        val existingVersion = readExistingUserVersion(name)
        val openVersion = existingVersion ?: version
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(openVersion) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int
                        ) = Unit

                        override fun onDowngrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int
                        ) = Unit
                    }
                )
                .build()
        )
        return helper.writableDatabase
    }

    private fun readExistingUserVersion(name: String): Int? {
        val dbFile = context.getDatabasePath(name)
        if (!dbFile.exists()) return null
        val sqlite = SQLiteDatabase.openDatabase(
            dbFile.path,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        return try {
            sqlite.version.takeIf { it > 0 }
        } finally {
            sqlite.close()
        }
    }

    private fun execSchemaCreateStatements(db: SupportSQLiteDatabase, databaseJson: JSONObject) {
        val entities = databaseJson.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val tableName = entity.getString("tableName")
            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
            val indices = entity.optJSONArray("indices") ?: JSONArray()
            for (j in 0 until indices.length()) {
                val indexSql = indices.getJSONObject(j)
                    .getString("createSql")
                    .replace("\${TABLE_NAME}", tableName)
                db.execSQL(indexSql)
            }
        }
        val setupQueries = databaseJson.optJSONArray("setupQueries") ?: JSONArray()
        for (i in 0 until setupQueries.length()) {
            db.execSQL(setupQueries.getString(i))
        }
    }

    private fun findMigrationPath(
        startVersion: Int,
        endVersion: Int,
        migrations: List<Migration>
    ): List<Migration>? {
        val byStart = migrations.groupBy { it.startVersion }
        val result = mutableListOf<Migration>()
        var current = startVersion
        val visited = mutableSetOf<Int>()
        while (current < endVersion) {
            if (!visited.add(current)) return null
            val next = byStart[current]
                ?.filter { it.endVersion in (current + 1)..endVersion }
                ?.maxByOrNull { it.endVersion }
                ?: return null
            result.add(next)
            current = next.endVersion
        }
        return if (current == endVersion) result else null
    }

    private fun validateSchema(
        db: SupportSQLiteDatabase,
        targetSchema: JSONObject,
        validateDroppedTables: Boolean
    ) {
        val entities = targetSchema.getJSONArray("entities")
        val expectedTableNames = mutableSetOf<String>()
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val tableName = entity.getString("tableName")
            expectedTableNames.add(tableName)
            validateColumns(db, tableName, entity)
            validateForeignKeys(db, tableName, entity.optJSONArray("foreignKeys") ?: JSONArray())
            validateIndices(db, tableName, entity.optJSONArray("indices") ?: JSONArray())
        }

        val expectedHash = targetSchema.getString("identityHash")
        val actualHash = db.query("SELECT identity_hash FROM room_master_table WHERE id = 42")
            .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        if (actualHash != expectedHash) {
            throw IllegalStateException(
                "room_master_table identity hash mismatch: expected=$expectedHash, actual=$actualHash"
            )
        }

        if (validateDroppedTables) {
            val actualTables = readUserTables(db)
            val unexpected = actualTables - expectedTableNames
            if (unexpected.isNotEmpty()) {
                throw IllegalStateException(
                    "Unexpected tables remained after migration: ${unexpected.sorted()}"
                )
            }
        }
    }

    private fun validateColumns(
        db: SupportSQLiteDatabase,
        tableName: String,
        entity: JSONObject
    ) {
        val expectedColumns = mutableMapOf<String, ColumnSpec>()
        val pkColumns = entity.getJSONObject("primaryKey").getJSONArray("columnNames")
        val pkPositions = (0 until pkColumns.length()).associate { pkColumns.getString(it) to it + 1 }
        val fields = entity.getJSONArray("fields")
        for (i in 0 until fields.length()) {
            val field = fields.getJSONObject(i)
            val name = field.getString("columnName")
            expectedColumns[name] = ColumnSpec(
                name = name,
                affinity = field.getString("affinity"),
                notNull = field.optBoolean("notNull", false),
                defaultValue = field.optString("defaultValue", "").ifEmpty { null },
                primaryKeyPosition = pkPositions[name] ?: 0
            )
        }

        val actualColumns = readColumns(db, tableName)
        if (actualColumns.keys != expectedColumns.keys) {
            throw IllegalStateException(
                "Column mismatch for $tableName: expected=${expectedColumns.keys.sorted()}, " +
                    "actual=${actualColumns.keys.sorted()}"
            )
        }
        expectedColumns.forEach { (name, expected) ->
            val actual = actualColumns.getValue(name)
            if (actual.affinity != expected.affinity ||
                actual.notNull != expected.notNull ||
                actual.primaryKeyPosition != expected.primaryKeyPosition ||
                (
                    expected.defaultValue != null &&
                        !defaultValuesEqual(expected.defaultValue, actual.defaultValue)
                    )
            ) {
                throw IllegalStateException(
                    "Column definition mismatch for $tableName.$name: " +
                        "expected=$expected, actual=$actual"
                )
            }
        }
    }

    private fun validateForeignKeys(
        db: SupportSQLiteDatabase,
        tableName: String,
        expectedJson: JSONArray
    ) {
        val expected = (0 until expectedJson.length()).map { idx ->
            val fk = expectedJson.getJSONObject(idx)
            ForeignKeySpec(
                table = fk.getString("table"),
                onDelete = fk.getString("onDelete"),
                onUpdate = fk.getString("onUpdate"),
                columns = fk.getJSONArray("columns").toStringList(),
                referencedColumns = fk.getJSONArray("referencedColumns").toStringList()
            )
        }.toSet()
        val actual = readForeignKeys(db, tableName)
        if (actual != expected) {
            throw IllegalStateException(
                "Foreign key mismatch for $tableName: expected=$expected, actual=$actual"
            )
        }
    }

    private fun validateIndices(
        db: SupportSQLiteDatabase,
        tableName: String,
        expectedJson: JSONArray
    ) {
        val expected = (0 until expectedJson.length()).map { idx ->
            val index = expectedJson.getJSONObject(idx)
            IndexSpec(
                name = index.getString("name"),
                unique = index.optBoolean("unique", false),
                columns = index.getJSONArray("columnNames").toStringList()
            )
        }.toSet()
        val actual = readIndices(db, tableName)
        if (actual != expected) {
            throw IllegalStateException(
                "Index mismatch for $tableName: expected=$expected, actual=$actual"
            )
        }
    }

    private fun readUserTables(db: SupportSQLiteDatabase): Set<String> {
        val tables = mutableSetOf<String>()
        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' " +
                "AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata', 'room_master_table')"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                tables.add(cursor.getString(0))
            }
        }
        return tables
    }

    private fun readColumns(db: SupportSQLiteDatabase, tableName: String): Map<String, ColumnSpec> {
        val result = mutableMapOf<String, ColumnSpec>()
        db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                val type = cursor.getString(cursor.getColumnIndexOrThrow("type"))
                val notNull = cursor.getInt(cursor.getColumnIndexOrThrow("notnull")) == 1
                val dfltIdx = cursor.getColumnIndexOrThrow("dflt_value")
                val defaultValue = if (cursor.isNull(dfltIdx)) null else cursor.getString(dfltIdx)
                val pk = cursor.getInt(cursor.getColumnIndexOrThrow("pk"))
                result[name] = ColumnSpec(
                    name = name,
                    affinity = findAffinity(type),
                    notNull = notNull,
                    defaultValue = defaultValue,
                    primaryKeyPosition = pk
                )
            }
        }
        return result
    }

    private fun readForeignKeys(db: SupportSQLiteDatabase, tableName: String): Set<ForeignKeySpec> {
        data class RawFkRow(
            val id: Int,
            val seq: Int,
            val table: String,
            val from: String,
            val to: String,
            val onUpdate: String,
            val onDelete: String
        )

        val rows = mutableListOf<RawFkRow>()
        db.query("PRAGMA foreign_key_list(`$tableName`)").use { cursor ->
            while (cursor.moveToNext()) {
                rows.add(
                    RawFkRow(
                        id = cursor.getInt(cursor.getColumnIndexOrThrow("id")),
                        seq = cursor.getInt(cursor.getColumnIndexOrThrow("seq")),
                        table = cursor.getString(cursor.getColumnIndexOrThrow("table")),
                        from = cursor.getString(cursor.getColumnIndexOrThrow("from")),
                        to = cursor.getString(cursor.getColumnIndexOrThrow("to")),
                        onUpdate = cursor.getString(cursor.getColumnIndexOrThrow("on_update")),
                        onDelete = cursor.getString(cursor.getColumnIndexOrThrow("on_delete"))
                    )
                )
            }
        }
        return rows.groupBy { it.id }.values.map { group ->
            val sorted = group.sortedBy { it.seq }
            ForeignKeySpec(
                table = sorted.first().table,
                onDelete = sorted.first().onDelete,
                onUpdate = sorted.first().onUpdate,
                columns = sorted.map { it.from },
                referencedColumns = sorted.map { it.to }
            )
        }.toSet()
    }

    private fun readIndices(db: SupportSQLiteDatabase, tableName: String): Set<IndexSpec> {
        val meta = mutableListOf<Pair<String, Boolean>>()
        db.query("PRAGMA index_list(`$tableName`)").use { cursor ->
            while (cursor.moveToNext()) {
                val origin = cursor.getString(cursor.getColumnIndexOrThrow("origin"))
                if (origin == "pk") continue
                val name = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                val unique = cursor.getInt(cursor.getColumnIndexOrThrow("unique")) == 1
                meta.add(name to unique)
            }
        }
        return meta.map { (name, unique) ->
            val columns = mutableListOf<String>()
            db.query("PRAGMA index_info(`$name`)").use { cursor ->
                while (cursor.moveToNext()) {
                    columns.add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
                }
            }
            IndexSpec(name = name, unique = unique, columns = columns)
        }.toSet()
    }

    private fun findAffinity(type: String): String {
        val upper = type.uppercase()
        return when {
            upper.contains("INT") -> "INTEGER"
            upper.contains("CHAR") || upper.contains("CLOB") || upper.contains("TEXT") -> "TEXT"
            upper.contains("BLOB") || upper.isEmpty() -> "BLOB"
            upper.contains("REAL") || upper.contains("FLOA") || upper.contains("DOUB") -> "REAL"
            else -> "NUMERIC"
        }
    }

    private fun defaultValuesEqual(expected: String, actual: String?): Boolean {
        if (actual == null) return false
        return normalizeDefaultValue(expected) == normalizeDefaultValue(actual)
    }

    private fun normalizeDefaultValue(value: String): String {
        var normalized = value.trim()
        while (normalized.startsWith("(") && normalized.endsWith(")")) {
            normalized = normalized.substring(1, normalized.length - 1).trim()
        }
        return normalized
    }

    private fun JSONArray.toStringList(): List<String> = (0 until length()).map { getString(it) }

    private data class ColumnSpec(
        val name: String,
        val affinity: String,
        val notNull: Boolean,
        val defaultValue: String?,
        val primaryKeyPosition: Int
    )

    private data class ForeignKeySpec(
        val table: String,
        val onDelete: String,
        val onUpdate: String,
        val columns: List<String>,
        val referencedColumns: List<String>
    )

    private data class IndexSpec(
        val name: String,
        val unique: Boolean,
        val columns: List<String>
    )
}
