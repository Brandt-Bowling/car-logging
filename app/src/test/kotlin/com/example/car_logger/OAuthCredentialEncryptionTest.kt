package com.example.car_logger

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.ChargingSessionDao
import com.example.car_logger.data.local.dao.OdometerLogDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.local.entity.ChargingSessionEntity
import com.example.car_logger.data.local.entity.OdometerLogEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.security.AesGcmSecretCipher
import com.example.car_logger.services.OdometerSyncResult
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.WallConnectorSyncResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.util.Base64

class OAuthCredentialEncryptionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun withTestDataStore(
        folderName: String,
        block: suspend (DataStore<Preferences>) -> Unit
    ) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder(folderName), "oauth_prefs.preferences_pb") }
            )
            block(dataStore)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `Tesla and Smartcar secrets and tokens are encrypted at rest and round-trip cleanly`() =
        withTestDataStore("oauth_roundtrip") { dataStore ->
            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())

            prefs.setSmartcarCredentials("sc_client_id", "sc_secret_123")
            prefs.saveSmartcarTokens("sc_access_abc", "sc_refresh_xyz", 3600L, vehicleId = "veh_1")
            prefs.setTeslaCredentials("tesla_client_id", "tesla_secret_456")
            prefs.saveTeslaTokens("tesla_access_abc", "tesla_refresh_xyz", 28800L)

            val raw = dataStore.data.first()
            // Client IDs and vehicle IDs remain readable metadata; secrets and tokens are encrypted
            assertEquals("sc_client_id", raw[PreferencesManager.KEY_SMARTCAR_CLIENT_ID])
            assertEquals("tesla_client_id", raw[PreferencesManager.KEY_TESLA_CLIENT_ID])

            val encryptedKeys = listOf(
                kotlin.Pair(PreferencesManager.KEY_SMARTCAR_CLIENT_SECRET, "sc_secret_123"),
                kotlin.Pair(PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN, "sc_access_abc"),
                kotlin.Pair(PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN, "sc_refresh_xyz"),
                kotlin.Pair(PreferencesManager.KEY_TESLA_CLIENT_SECRET, "tesla_secret_456"),
                kotlin.Pair(PreferencesManager.KEY_TESLA_ACCESS_TOKEN, "tesla_access_abc"),
                kotlin.Pair(PreferencesManager.KEY_TESLA_REFRESH_TOKEN, "tesla_refresh_xyz")
            )
            for (entry in encryptedKeys) {
                val key = entry.first
                val plain = entry.second
                val stored = raw[key]!!
                assertTrue("${key.name} should start with enc:v1:", stored.startsWith("enc:v1:"))
                assertFalse("${key.name} should not contain plaintext", stored.contains(plain))
            }

            assertEquals(Pair("sc_client_id", "sc_secret_123"), prefs.getSmartcarCredentials())
            val scTokens = prefs.getSmartcarTokens()
            assertEquals("sc_access_abc", scTokens.first)
            assertEquals("sc_refresh_xyz", scTokens.second)
            assertTrue(scTokens.third > System.currentTimeMillis())

            assertEquals(Pair("tesla_client_id", "tesla_secret_456"), prefs.getTeslaCredentials())
            val teslaTokens = prefs.getTeslaTokens()
            assertEquals("tesla_access_abc", teslaTokens.first)
            assertEquals("tesla_refresh_xyz", teslaTokens.second)
            assertTrue(teslaTokens.third > System.currentTimeMillis())

            assertTrue(prefs.smartcarConnectedFlow.first())
            assertTrue(prefs.teslaConnectedFlow.first())
            assertEquals("tesla_access_abc", prefs.teslaAccessTokenFlow.first())
        }

    @Test
    fun `saving unchanged access token via credential dialog preserves refresh token and expiry`() =
        withTestDataStore("preserve_refresh_on_save") { dataStore ->
            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())

            prefs.setTeslaCredentials("tesla_cid", "tesla_sec")
            prefs.saveTeslaTokens("oauth_access_1", "oauth_refresh_1", 28800L)
            val originalExpiry = prefs.getTeslaTokens().third

            // Simulate Settings Tesla dialog Save without modifying the displayed accessToken
            prefs.setTeslaCredentials("tesla_cid", "tesla_sec_updated", "oauth_access_1")
            val afterSave = prefs.getTeslaTokens()
            assertEquals("oauth_access_1", afterSave.first)
            assertEquals("oauth_refresh_1", afterSave.second)
            assertEquals(originalExpiry, afterSave.third)
            assertEquals("tesla_sec_updated", prefs.getTeslaCredentials().second)

            prefs.setSmartcarCredentials("sc_cid", "sc_sec")
            prefs.saveSmartcarTokens("sc_access_1", "sc_refresh_1", 7200L)
            val scExpiry = prefs.getSmartcarTokens().third
            prefs.setSmartcarCredentials("sc_cid", "sc_sec_updated", "sc_access_1")
            val scAfterSave = prefs.getSmartcarTokens()
            assertEquals("sc_access_1", scAfterSave.first)
            assertEquals("sc_refresh_1", scAfterSave.second)
            assertEquals(scExpiry, scAfterSave.third)
        }

    @Test
    fun `legacy plaintext Tesla and Smartcar credentials read transparently and migrate to ciphertext`() =
        withTestDataStore("oauth_legacy_upgrade") { dataStore ->
            dataStore.edit {
                it[PreferencesManager.KEY_SMARTCAR_CLIENT_ID] = "sc_cid"
                it[PreferencesManager.KEY_SMARTCAR_CLIENT_SECRET] = "legacy_sc_secret"
                it[PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN] = "legacy_sc_access"
                it[PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN] = "legacy_sc_refresh"
                it[PreferencesManager.KEY_SMARTCAR_TOKEN_EXPIRY] = System.currentTimeMillis() + 3600_000L

                it[PreferencesManager.KEY_TESLA_CLIENT_ID] = "tesla_cid"
                it[PreferencesManager.KEY_TESLA_CLIENT_SECRET] = "legacy_tesla_secret"
                it[PreferencesManager.KEY_TESLA_ACCESS_TOKEN] = "legacy_tesla_access"
                it[PreferencesManager.KEY_TESLA_REFRESH_TOKEN] = "legacy_tesla_refresh"
                it[PreferencesManager.KEY_TESLA_TOKEN_EXPIRY] = System.currentTimeMillis() + 3600_000L
            }

            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())

            // Active connections remain connected before any write/migration
            assertTrue(prefs.smartcarConnectedFlow.first())
            assertTrue(prefs.teslaConnectedFlow.first())
            assertEquals("legacy_tesla_access", prefs.teslaAccessTokenFlow.first())

            // Reading credentials/tokens returns plaintext and transparently migrates them
            assertEquals(Pair("sc_cid", "legacy_sc_secret"), prefs.getSmartcarCredentials())
            assertEquals("legacy_sc_access", prefs.getSmartcarTokens().first)
            assertEquals("legacy_sc_refresh", prefs.getSmartcarTokens().second)

            assertEquals(Pair("tesla_cid", "legacy_tesla_secret"), prefs.getTeslaCredentials())
            assertEquals("legacy_tesla_access", prefs.getTeslaTokens().first)
            assertEquals("legacy_tesla_refresh", prefs.getTeslaTokens().second)

            val raw = dataStore.data.first()
            assertTrue(raw[PreferencesManager.KEY_SMARTCAR_CLIENT_SECRET]!!.startsWith("enc:v1:"))
            assertTrue(raw[PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN]!!.startsWith("enc:v1:"))
            assertTrue(raw[PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN]!!.startsWith("enc:v1:"))
            assertTrue(raw[PreferencesManager.KEY_TESLA_CLIENT_SECRET]!!.startsWith("enc:v1:"))
            assertTrue(raw[PreferencesManager.KEY_TESLA_ACCESS_TOKEN]!!.startsWith("enc:v1:"))
            assertTrue(raw[PreferencesManager.KEY_TESLA_REFRESH_TOKEN]!!.startsWith("enc:v1:"))
        }

    @Test
    fun `token refresh rotation and disconnect cleanup work end-to-end with encrypted storage`() =
        withTestDataStore("oauth_refresh_disconnect") { dataStore ->
            val futureExp = Instant.now().epochSecond + 3600L
            val oldJwt = createJwt(scp = listOf("openid", "energy_device_data"), expEpochSec = futureExp)
            val rotatedJwt = createJwt(scp = listOf("openid", "energy_device_data"), expEpochSec = futureExp + 7200L)

            // Seed with legacy plaintext Tesla credentials to test seamless upgrade + refresh rotation
            dataStore.edit {
                it[PreferencesManager.KEY_TESLA_CLIENT_ID] = "tesla_cid"
                it[PreferencesManager.KEY_TESLA_CLIENT_SECRET] = "tesla_csec_plain"
                it[PreferencesManager.KEY_TESLA_ACCESS_TOKEN] = oldJwt
                it[PreferencesManager.KEY_TESLA_REFRESH_TOKEN] = "tesla_refresh_1"
                it[PreferencesManager.KEY_TESLA_TOKEN_EXPIRY] = System.currentTimeMillis() + 3_600_000L

                it[PreferencesManager.KEY_SMARTCAR_CLIENT_ID] = "sc_cid"
                it[PreferencesManager.KEY_SMARTCAR_CLIENT_SECRET] = "sc_csec_plain"
                it[PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN] = "expired_sc_access"
                it[PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN] = "sc_refresh_1"
                it[PreferencesManager.KEY_SMARTCAR_TOKEN_EXPIRY] = 1_000L
                it[PreferencesManager.KEY_SMARTCAR_VEHICLE_ID] = "veh_1"
            }

            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())
            var teslaRefreshSawSecret = false
            var smartcarRefreshBody = ""

            val mockClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    val url = req.url.toString()
                    val auth = req.header("Authorization")
                    val reqBody = req.body?.let { body ->
                        Buffer().also { body.writeTo(it) }.readUtf8()
                    }.orEmpty()

                    val (code, jsonBody) = when {
                        url.contains("fleet-auth.prd.vn.cloud.tesla.com") -> {
                            teslaRefreshSawSecret = reqBody.contains("client_secret=tesla_csec_plain") &&
                                reqBody.contains("refresh_token=tesla_refresh_1")
                            200 to """{"access_token":"$rotatedJwt","refresh_token":"tesla_refresh_2","expires_in":28800}"""
                        }
                        url.endsWith("/api/1/products") && auth == "Bearer $oldJwt" -> {
                            401 to """{"error":"expired"}"""
                        }
                        url.endsWith("/api/1/products") && auth == "Bearer $rotatedJwt" -> {
                            200 to """{"response":[]}"""
                        }
                        url.contains("auth.smartcar.com/oauth/token") -> {
                            smartcarRefreshBody = reqBody
                            200 to """{"access_token":"sc_access_2","refresh_token":"sc_refresh_2","expires_in":7200}"""
                        }
                        url.contains("/v2.0/vehicles/veh_1/odometer") && auth == "Bearer sc_access_2" -> {
                            200 to """{"distance":15234.0}"""
                        }
                        else -> error("Unexpected request: $url auth=$auth")
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("HTTP $code")
                        .body(jsonBody.toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()

            val carDao = TestCarDao().apply {
                cars["gm_1"] = CarEntity(
                    id = "gm_1", make = "Chevrolet", model = "Blazer EV", year = 2024, isEv = true
                )
            }
            val syncService = OdometerSyncService(prefs, carDao, TestOdometerLogDao(), TestChargingSessionDao(), mockClient)

            // Tesla refresh rotation on 401
            val wcResult = syncService.syncWallConnectorCharging(emptyList())
            assertTrue(wcResult is WallConnectorSyncResult.NoDevices)
            assertTrue(teslaRefreshSawSecret)
            assertEquals(rotatedJwt, prefs.getTeslaTokens().first)
            assertEquals("tesla_refresh_2", prefs.getTeslaTokens().second)
            assertTrue(dataStore.data.first()[PreferencesManager.KEY_TESLA_ACCESS_TOKEN]!!.startsWith("enc:v1:"))
            assertTrue(dataStore.data.first()[PreferencesManager.KEY_TESLA_REFRESH_TOKEN]!!.startsWith("enc:v1:"))

            // Smartcar refresh rotation on expired token
            val blazer = carDao.cars["gm_1"]!!.toModel()
            val scResult = syncService.syncVehicle(blazer, isManual = true, forceWake = true)
            assertTrue(scResult is OdometerSyncResult.Updated)
            assertTrue(smartcarRefreshBody.contains("refresh_token=sc_refresh_1"))
            assertEquals("sc_access_2", prefs.getSmartcarTokens().first)
            assertEquals("sc_refresh_2", prefs.getSmartcarTokens().second)
            assertTrue(dataStore.data.first()[PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN]!!.startsWith("enc:v1:"))
            assertTrue(dataStore.data.first()[PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN]!!.startsWith("enc:v1:"))

            // Disconnect clearing wipes tokens and flips connected flows false
            prefs.disconnectTesla()
            assertFalse(prefs.teslaConnectedFlow.first())
            assertNull(prefs.teslaAccessTokenFlow.first())
            assertNull(prefs.getTeslaTokens().first)
            assertNull(prefs.getTeslaTokens().second)
            assertNull(dataStore.data.first()[PreferencesManager.KEY_TESLA_ACCESS_TOKEN])
            assertNull(dataStore.data.first()[PreferencesManager.KEY_TESLA_REFRESH_TOKEN])

            prefs.disconnectSmartcar()
            assertFalse(prefs.smartcarConnectedFlow.first())
            assertNull(prefs.getSmartcarTokens().first)
            assertNull(prefs.getSmartcarTokens().second)
            assertNull(dataStore.data.first()[PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN])
            assertNull(dataStore.data.first()[PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN])
        }

    @Test
    fun `corrupted or invalidated OAuth ciphertext fails safely without crashing`() =
        withTestDataStore("oauth_corrupted") { dataStore ->
            val oldPrefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())
            oldPrefs.setTeslaCredentials("tesla_cid", "tesla_secret")
            oldPrefs.saveTeslaTokens("tesla_access", "tesla_refresh", 3600L)
            oldPrefs.setSmartcarCredentials("sc_cid", "sc_secret")
            oldPrefs.saveSmartcarTokens("sc_access", "sc_refresh", 3600L)

            val newPrefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())
            assertEquals(Pair("tesla_cid", null), newPrefs.getTeslaCredentials())
            assertNull(newPrefs.getTeslaTokens().first)
            assertNull(newPrefs.getTeslaTokens().second)
            assertFalse(newPrefs.teslaConnectedFlow.first())
            assertNull(newPrefs.teslaAccessTokenFlow.first())

            assertEquals(Pair("sc_cid", null), newPrefs.getSmartcarCredentials())
            assertNull(newPrefs.getSmartcarTokens().first)
            assertNull(newPrefs.getSmartcarTokens().second)
            assertFalse(newPrefs.smartcarConnectedFlow.first())
        }

    @Test
    fun `migrateLegacySecrets upgrades all six Tesla and Smartcar keys in batch`() =
        withTestDataStore("oauth_batch_migrate") { dataStore ->
            dataStore.edit {
                it[PreferencesManager.KEY_SMARTCAR_CLIENT_SECRET] = "sc_sec"
                it[PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN] = "sc_acc"
                it[PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN] = "sc_ref"
                it[PreferencesManager.KEY_TESLA_CLIENT_SECRET] = "t_sec"
                it[PreferencesManager.KEY_TESLA_ACCESS_TOKEN] = "t_acc"
                it[PreferencesManager.KEY_TESLA_REFRESH_TOKEN] = "t_ref"
            }

            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())
            prefs.migrateLegacySecrets()

            val raw = dataStore.data.first()
            listOf(
                PreferencesManager.KEY_SMARTCAR_CLIENT_SECRET,
                PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN,
                PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN,
                PreferencesManager.KEY_TESLA_CLIENT_SECRET,
                PreferencesManager.KEY_TESLA_ACCESS_TOKEN,
                PreferencesManager.KEY_TESLA_REFRESH_TOKEN
            ).forEach { key ->
                assertTrue("${key.name} should be encrypted", raw[key]!!.startsWith("enc:v1:"))
            }

            assertEquals("sc_sec", prefs.getSmartcarCredentials().second)
            assertEquals("sc_acc", prefs.getSmartcarTokens().first)
            assertEquals("sc_ref", prefs.getSmartcarTokens().second)
            assertEquals("t_sec", prefs.getTeslaCredentials().second)
            assertEquals("t_acc", prefs.getTeslaTokens().first)
            assertEquals("t_ref", prefs.getTeslaTokens().second)
        }

    private fun createJwt(scp: List<String>, expEpochSec: Long): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val arr = scp.joinToString(",") { "\"$it\"" }
        val payload = encoder.encodeToString("""{"scp":[$arr],"exp":$expEpochSec}""".toByteArray())
        return "$header.$payload.sig"
    }

    private class TestCarDao : CarDao {
        val cars = mutableMapOf<String, CarEntity>()
        override fun getAllCars(): Flow<List<CarEntity>> = emptyFlow()
        override suspend fun getAllCarsList(): List<CarEntity> = cars.values.toList()
        override suspend fun getCarById(carId: String): CarEntity? = cars[carId]
        override fun observeCarById(carId: String): Flow<CarEntity?> = emptyFlow()
        override suspend fun insertCar(car: CarEntity) { cars[car.id] = car }
        override suspend fun insertCars(cars: List<CarEntity>) { cars.forEach { this.cars[it.id] = it } }
        override suspend fun updateCar(car: CarEntity) { cars[car.id] = car }
        override suspend fun toggleArchive(carId: String) {}
        override suspend fun updateOdometer(carId: String, odometer: Int) {}
        override suspend fun updateOdometerFromTelemetry(
            carId: String, odometer: Int, provider: String, status: String, syncTime: Long
        ) {
            cars[carId]?.let { cars[carId] = it.copy(odometer = odometer, telemetryProvider = provider, telemetryStatus = status, lastOdometerSyncTime = syncTime) }
        }
        override suspend fun updateTelemetryStatus(carId: String, provider: String, status: String) {}
        override suspend fun updateDriveFolder(carId: String, folderId: String?, folderName: String?) {}
        override suspend fun updateComparisonVehicle(
            carId: String,
            name: String?,
            mpg: Float?,
            year: Int?,
            source: String?
        ) {}
        override suspend fun deleteCar(car: CarEntity) { cars.remove(car.id) }
        override suspend fun deleteCarById(carId: String) { cars.remove(carId) }
        override suspend fun deleteAllCars() { cars.clear() }
        override suspend fun getCarCount(): Int = cars.size
    }

    private class TestOdometerLogDao : OdometerLogDao {
        val logs = mutableListOf<OdometerLogEntity>()
        override fun getAllLogs(): Flow<List<OdometerLogEntity>> = emptyFlow()
        override suspend fun getAllLogsList(): List<OdometerLogEntity> = logs.toList()
        override fun getLogsForCar(carId: String): Flow<List<OdometerLogEntity>> = emptyFlow()
        override suspend fun getLogsForCarList(carId: String): List<OdometerLogEntity> = logs.filter { it.carId == carId }
        override suspend fun getLatestLogForCar(carId: String): OdometerLogEntity? = logs.filter { it.carId == carId }.maxByOrNull { it.timestamp }
        override suspend fun getLogCount(): Int = logs.size
        override suspend fun insertLog(log: OdometerLogEntity) { logs.add(log) }
        override suspend fun insertLogs(logs: List<OdometerLogEntity>) { this.logs.addAll(logs) }
        override suspend fun deleteLogById(id: String) { logs.removeAll { it.id == id } }
        override suspend fun deleteLogsForCar(carId: String) {}
        override suspend fun deleteAllLogs() { logs.clear() }
        override suspend fun deleteNonTelemetryLogs() {}
    }

    private class TestChargingSessionDao : ChargingSessionDao {
        override fun getAllSessions(): Flow<List<ChargingSessionEntity>> = emptyFlow()
        override suspend fun getAllSessionsList(): List<ChargingSessionEntity> = emptyList()
        override suspend fun getAllFingerprints(): List<String> = emptyList()
        override suspend fun insertSessions(sessions: List<ChargingSessionEntity>) {}
        override suspend fun insertSession(session: ChargingSessionEntity) {}
        override suspend fun replaceSessions(sessions: List<ChargingSessionEntity>) {}
        override suspend fun deleteSessionById(id: String) {}
        override suspend fun deleteSessionsByIds(ids: List<String>) {}
        override suspend fun deleteSessionsByBatchId(batchId: String) {}
        override suspend fun deleteAllSessions() {}
    }
}
