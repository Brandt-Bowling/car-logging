package com.example.car_logger

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.security.AesGcmSecretCipher
import com.example.car_logger.data.security.DecryptResult
import com.example.car_logger.data.security.SecretKeyProvider
import com.example.car_logger.services.AutoDevService
import com.example.car_logger.services.GeminiAiService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class ApiKeyEncryptionTest {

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
                produceFile = { File(tempFolder.newFolder(folderName), "prefs.preferences_pb") }
            )
            block(dataStore)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `AesGcmSecretCipher round trips plaintext with versioned format and random IV`() {
        val cipher = AesGcmSecretCipher.createInMemory()
        val secret = "AIzaSyTestSecretKey123456"

        val enc1 = cipher.encrypt(secret, associatedData = "gemini_api_key")
        val enc2 = cipher.encrypt(secret, associatedData = "gemini_api_key")

        assertTrue(enc1.startsWith("enc:v1:"))
        assertTrue(enc2.startsWith("enc:v1:"))
        assertNotEquals(enc1, enc2)
        assertFalse(enc1.contains(secret))
        assertTrue(cipher.isEncrypted(enc1))

        val dec1 = cipher.decrypt(enc1, associatedData = "gemini_api_key")
        val dec2 = cipher.decrypt(enc2, associatedData = "gemini_api_key")
        assertEquals(DecryptResult.Success(secret), dec1)
        assertEquals(DecryptResult.Success(secret), dec2)
    }

    @Test
    fun `AesGcmSecretCipher binds associated data and treats legacy or unknown versions safely`() {
        val cipherA = AesGcmSecretCipher.createInMemory()
        val cipherB = AesGcmSecretCipher.createInMemory()

        val encrypted = cipherA.encrypt("at_key_123", associatedData = "auto_dev_api_key")

        assertTrue(cipherA.decrypt(encrypted, associatedData = "gemini_api_key") is DecryptResult.Corrupted)
        assertTrue(cipherB.decrypt(encrypted, associatedData = "auto_dev_api_key") is DecryptResult.Corrupted)

        assertFalse(cipherA.isEncrypted("AIzaPlaintextKey"))
        assertEquals(DecryptResult.LegacyPlaintext, cipherA.decrypt("AIzaPlaintextKey", "gemini_api_key"))

        assertTrue(cipherA.isEncrypted("enc:v99:abc"))
        assertTrue(cipherA.decrypt("enc:v99:abc", "gemini_api_key") is DecryptResult.Corrupted)

        assertTrue(cipherA.decrypt("enc:v1:!!!not_base64!!!", "gemini_api_key") is DecryptResult.Corrupted)
        assertTrue(cipherA.decrypt("enc:v1:AAAA", "gemini_api_key") is DecryptResult.Corrupted)
    }

    @Test
    fun `AesGcmSecretCipher resets key and retries once on GeneralSecurityException`() {
        var calls = 0
        val freshKey: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val provider = object : SecretKeyProvider {
            override fun getOrCreateKey(): SecretKey {
                calls++
                if (calls == 1) {
                    throw UnrecoverableKeyException("Simulated invalidated key")
                }
                return freshKey
            }

            override fun resetKey(): SecretKey = freshKey
        }
        val cipher = AesGcmSecretCipher(provider)
        val encrypted = cipher.encrypt("test_secret", "gemini_api_key")
        assertEquals(DecryptResult.Success("test_secret"), cipher.decrypt(encrypted, "gemini_api_key"))
    }

    @Test
    fun `Gemini and AutoDev keys are encrypted before persisting to DataStore and cleared on blank`() =
        withTestDataStore("enc_roundtrip") { dataStore ->
            val cipher = AesGcmSecretCipher.createInMemory()
            val prefs = PreferencesManager(dataStore, cipher)

            prefs.setGeminiApiKey("  AIzaSyRealGeminiKey123  ")
            prefs.setAutoDevApiKey("  at_real_autodev_key_456  ")

            val rawPrefs = dataStore.data.first()
            val rawGemini = rawPrefs[PreferencesManager.KEY_GEMINI_API_KEY]!!
            val rawAutoDev = rawPrefs[PreferencesManager.KEY_AUTO_DEV_API_KEY]!!

            assertTrue(rawGemini.startsWith("enc:v1:"))
            assertTrue(rawAutoDev.startsWith("enc:v1:"))
            assertFalse(rawGemini.contains("AIzaSyRealGeminiKey123"))
            assertFalse(rawAutoDev.contains("at_real_autodev_key_456"))

            assertEquals("AIzaSyRealGeminiKey123", prefs.geminiApiKeyFlow.first())
            assertEquals("AIzaSyRealGeminiKey123", prefs.getGeminiApiKey())
            assertEquals("at_real_autodev_key_456", prefs.autoDevApiKeyFlow.first())
            assertEquals("at_real_autodev_key_456", prefs.getAutoDevApiKey())

            prefs.setGeminiApiKey("   ")
            prefs.setAutoDevApiKey(null)
            assertNull(prefs.getGeminiApiKey())
            assertNull(prefs.getAutoDevApiKey())
            assertNull(dataStore.data.first()[PreferencesManager.KEY_GEMINI_API_KEY])
            assertNull(dataStore.data.first()[PreferencesManager.KEY_AUTO_DEV_API_KEY])
        }

    @Test
    fun `legacy plaintext keys are read transparently and migrated to encrypted storage`() =
        withTestDataStore("legacy_migrate") { dataStore ->
            dataStore.edit {
                it[PreferencesManager.KEY_GEMINI_API_KEY] = "AIzaLegacyPlaintextKey"
                it[PreferencesManager.KEY_AUTO_DEV_API_KEY] = "at_legacy_plaintext"
            }

            val cipher = AesGcmSecretCipher.createInMemory()
            val prefs = PreferencesManager(dataStore, cipher)

            assertEquals("AIzaLegacyPlaintextKey", prefs.geminiApiKeyFlow.first())
            assertEquals("at_legacy_plaintext", prefs.autoDevApiKeyFlow.first())

            assertEquals("AIzaLegacyPlaintextKey", prefs.getGeminiApiKey())
            assertTrue(dataStore.data.first()[PreferencesManager.KEY_GEMINI_API_KEY]!!.startsWith("enc:v1:"))

            prefs.migrateLegacySecrets()
            val rawAutoDev = dataStore.data.first()[PreferencesManager.KEY_AUTO_DEV_API_KEY]!!
            assertTrue(rawAutoDev.startsWith("enc:v1:"))
            assertEquals("at_legacy_plaintext", prefs.getAutoDevApiKey())
        }

    @Test
    fun `corrupted or invalidated key ciphertext fails safely without crashing`() =
        withTestDataStore("corrupted_recovery") { dataStore ->
            val oldCipher = AesGcmSecretCipher.createInMemory()
            val newCipher = AesGcmSecretCipher.createInMemory()

            val prefsWithOldKey = PreferencesManager(dataStore, oldCipher)
            prefsWithOldKey.setGeminiApiKey("AIzaSecretBeforeKeyInvalidation")

            dataStore.edit {
                it[PreferencesManager.KEY_AUTO_DEV_API_KEY] = "enc:v1:corrupted_payload!!"
            }

            val prefsWithNewKey = PreferencesManager(dataStore, newCipher)
            assertNull(prefsWithNewKey.geminiApiKeyFlow.first())
            assertNull(prefsWithNewKey.getGeminiApiKey())
            assertNull(prefsWithNewKey.autoDevApiKeyFlow.first())
            assertNull(prefsWithNewKey.getAutoDevApiKey())

            prefsWithNewKey.setGeminiApiKey("AIzaRecoveredKey")
            prefsWithNewKey.setAutoDevApiKey("at_recovered")
            assertEquals("AIzaRecoveredKey", prefsWithNewKey.getGeminiApiKey())
            assertEquals("at_recovered", prefsWithNewKey.getAutoDevApiKey())
        }

    @Test
    fun `AutoDevService and GeminiAiService work end-to-end with encrypted and corrupted keys`() =
        withTestDataStore("service_e2e") { dataStore ->
            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())
            prefs.setAutoDevApiKey("at_encrypted_e2e_key")

            var seenAuthHeader: String? = null
            var seenApiKeyHeader: String? = null
            val mockClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val req = chain.request()
                    seenAuthHeader = req.header("Authorization")
                    seenApiKeyHeader = req.header("X-API-Key")
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"make":"Mazda","model":"MX-5 Miata","year":1994}""".toResponseBody("application/json".toMediaType()))
                        .build()
                })
                .build()

            val autoDev = AutoDevService(prefs, mockClient)
            val vinInfo = autoDev.decodeVin("JM1NA3535R0501234")
            assertTrue(vinInfo.vinValid)
            assertEquals("Mazda", vinInfo.make)
            assertEquals("Bearer at_encrypted_e2e_key", seenAuthHeader)
            assertEquals("at_encrypted_e2e_key", seenApiKeyHeader)

            dataStore.edit { it[PreferencesManager.KEY_GEMINI_API_KEY] = "enc:v1:invalid" }
            val gemini = GeminiAiService(prefs, mockClient)
            val parsed = gemini.parseReceipt("2024-01-20_Oil_Change_45000mi_\$65.00.pdf", "application/pdf", byteArrayOf(1, 2, 3))
            assertEquals("filename", parsed.source)
            assertEquals("Oil & Filter Change", parsed.title)
        }

    @Test
    fun `OilPriceAPI key is encrypted, migrated from legacy plaintext, and cleared safely`() =
        withTestDataStore("oil_price_key") { dataStore ->
            val cipher = AesGcmSecretCipher.createInMemory()
            val prefs = PreferencesManager(dataStore, cipher)

            prefs.setOilPriceApiKey("  oil_live_secret_789  ")

            val rawPrefs = dataStore.data.first()
            val rawOil = rawPrefs[PreferencesManager.KEY_OIL_PRICE_API_KEY]!!
            assertTrue(rawOil.startsWith("enc:v1:"))
            assertFalse(rawOil.contains("oil_live_secret_789"))
            assertEquals("oil_live_secret_789", prefs.oilPriceApiKeyFlow.first())
            assertEquals("oil_live_secret_789", prefs.getOilPriceApiKey())

            prefs.setOilPriceApiKey("   ")
            assertNull(prefs.getOilPriceApiKey())
            assertNull(dataStore.data.first()[PreferencesManager.KEY_OIL_PRICE_API_KEY])

            dataStore.edit {
                it[PreferencesManager.KEY_OIL_PRICE_API_KEY] = "oil_legacy_plaintext"
            }
            assertEquals("oil_legacy_plaintext", prefs.oilPriceApiKeyFlow.first())
            prefs.migrateLegacySecrets()
            val migratedRaw = dataStore.data.first()[PreferencesManager.KEY_OIL_PRICE_API_KEY]!!
            assertTrue(migratedRaw.startsWith("enc:v1:"))
            assertEquals("oil_legacy_plaintext", prefs.getOilPriceApiKey())
        }

    @Test
    fun `pricing gas price preferences round-trip state code, custom mode, and sync metadata`() =
        withTestDataStore("gas_price_prefs") { dataStore ->
            val prefs = PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory())

            assertNull(prefs.getGasPriceStateCode())
            assertFalse(prefs.getUseCustomGasPrice())
            assertEquals(0L, prefs.getLastGasPriceSyncTimeMs())
            assertNull(prefs.getLastGasPriceSyncStatus())

            prefs.setGasPriceStateCode(" oh ")
            prefs.setUseCustomGasPrice(true)
            prefs.setLastGasPriceSyncTimeMs(1_732_000_000_000L)
            prefs.setLastGasPriceSyncStatus("Synced OH ($3.15/gal)")

            assertEquals("OH", prefs.gasPriceStateCodeFlow.first())
            assertEquals("OH", prefs.getGasPriceStateCode())
            assertTrue(prefs.useCustomGasPriceFlow.first())
            assertTrue(prefs.getUseCustomGasPrice())
            assertEquals(1_732_000_000_000L, prefs.lastGasPriceSyncTimeMsFlow.first())
            assertEquals(1_732_000_000_000L, prefs.getLastGasPriceSyncTimeMs())
            assertEquals("Synced OH ($3.15/gal)", prefs.lastGasPriceSyncStatusFlow.first())
            assertEquals("Synced OH ($3.15/gal)", prefs.getLastGasPriceSyncStatus())

            prefs.setGasPriceStateCode("  ")
            assertNull(prefs.getGasPriceStateCode())
        }
}
