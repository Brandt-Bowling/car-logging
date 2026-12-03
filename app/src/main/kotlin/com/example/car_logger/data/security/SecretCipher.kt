package com.example.car_logger.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Result of decrypting a stored secret value. */
sealed interface DecryptResult {
    data class Success(val plaintext: String) : DecryptResult
    data object LegacyPlaintext : DecryptResult
    data class Corrupted(val reason: String, val cause: Throwable? = null) : DecryptResult
}

/** Seam for encrypting and decrypting secrets stored at rest. */
interface SecretCipher {
    fun isEncrypted(storedValue: String): Boolean
    fun encrypt(plaintext: String, associatedData: String = ""): String
    fun decrypt(storedValue: String, associatedData: String = ""): DecryptResult
}

/** Provides the symmetric key used by [AesGcmSecretCipher]. */
interface SecretKeyProvider {
    fun getOrCreateKey(): SecretKey
    fun resetKey(): SecretKey = getOrCreateKey()
}

/**
 * AES-GCM AEAD cipher with a versioned ciphertext format (`enc:v1:<base64(iv || ciphertext+tag)>`).
 *
 * Initializes encryption without a caller-provided IV so Android Keystore can enforce
 * randomized encryption (`setRandomizedEncryptionRequired(true)`).
 */
class AesGcmSecretCipher(
    private val keyProvider: SecretKeyProvider
) : SecretCipher {

    companion object {
        const val VERSION_PREFIX = "enc:v1:"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
        private const val MIN_PAYLOAD_BYTES = IV_LENGTH_BYTES + GCM_TAG_BYTES
        private val VERSION_HEADER_REGEX = Regex("^enc:v\\d+:")

        fun generateAes256Key(): SecretKey =
            KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

        fun createInMemory(secretKey: SecretKey = generateAes256Key()): AesGcmSecretCipher {
            val provider = object : SecretKeyProvider {
                override fun getOrCreateKey(): SecretKey = secretKey
            }
            return AesGcmSecretCipher(provider)
        }
    }

    override fun isEncrypted(storedValue: String): Boolean =
        VERSION_HEADER_REGEX.containsMatchIn(storedValue)

    override fun encrypt(plaintext: String, associatedData: String): String {
        return try {
            encryptWithKey(keyProvider.getOrCreateKey(), plaintext, associatedData)
        } catch (_: GeneralSecurityException) {
            encryptWithKey(keyProvider.resetKey(), plaintext, associatedData)
        }
    }

    private fun encryptWithKey(
        key: SecretKey,
        plaintext: String,
        associatedData: String
    ): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        require(iv != null && iv.size == IV_LENGTH_BYTES) {
            "Expected ${IV_LENGTH_BYTES}-byte GCM IV, got ${iv?.size}"
        }
        if (associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData.toByteArray(Charsets.UTF_8))
        }
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val payload = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, payload, 0, iv.size)
        System.arraycopy(ciphertext, 0, payload, iv.size, ciphertext.size)
        return VERSION_PREFIX + Base64.getEncoder().withoutPadding().encodeToString(payload)
    }

    override fun decrypt(storedValue: String, associatedData: String): DecryptResult {
        if (!isEncrypted(storedValue)) {
            return DecryptResult.LegacyPlaintext
        }
        if (!storedValue.startsWith(VERSION_PREFIX)) {
            return DecryptResult.Corrupted("Unsupported ciphertext version")
        }
        val encoded = storedValue.removePrefix(VERSION_PREFIX)
        val payload = try {
            Base64.getDecoder().decode(encoded)
        } catch (e: IllegalArgumentException) {
            return DecryptResult.Corrupted("Malformed base64 ciphertext", e)
        }
        if (payload.size < MIN_PAYLOAD_BYTES) {
            return DecryptResult.Corrupted("Truncated ciphertext payload (${payload.size} bytes)")
        }

        val iv = payload.copyOfRange(0, IV_LENGTH_BYTES)
        val cipherBytes = payload.copyOfRange(IV_LENGTH_BYTES, payload.size)

        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                keyProvider.getOrCreateKey(),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            if (associatedData.isNotEmpty()) {
                cipher.updateAAD(associatedData.toByteArray(Charsets.UTF_8))
            }
            val plainBytes = cipher.doFinal(cipherBytes)
            DecryptResult.Success(String(plainBytes, Charsets.UTF_8))
        } catch (e: GeneralSecurityException) {
            DecryptResult.Corrupted(e.message ?: e.javaClass.simpleName, e)
        } catch (e: RuntimeException) {
            DecryptResult.Corrupted(e.message ?: e.javaClass.simpleName, e)
        }
    }
}

/**
 * Android Keystore-backed AES-256-GCM key provider.
 */
class AndroidKeystoreSecretKeyProvider(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : SecretKeyProvider {

    companion object {
        const val DEFAULT_KEY_ALIAS = "car_logger_secrets_aes_gcm_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }

    @Synchronized
    override fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = try {
            keyStore.getKey(keyAlias, null) as? SecretKey
        } catch (_: GeneralSecurityException) {
            return resetKey()
        }
        return existing ?: generateKey()
    }

    @Synchronized
    override fun resetKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
        return generateKey()
    }

    private fun generateKey(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
