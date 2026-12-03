package com.example.car_logger.data.local.prefs

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.car_logger.data.security.DecryptResult
import com.example.car_logger.data.security.SecretCipher
import kotlinx.coroutines.flow.first

internal class SecretPreferenceStorage(
    private val dataStore: DataStore<Preferences>,
    private val secretCipher: SecretCipher
) {
    companion object {
        private const val TAG = "SecretPreferenceStorage"
    }

    fun isEncrypted(raw: String): Boolean = secretCipher.isEncrypted(raw)

    fun decodeSecret(
        raw: String?,
        key: Preferences.Key<String>,
        onLegacyPlaintext: (String) -> Unit = {}
    ): String? {
        if (raw.isNullOrBlank()) return null
        return when (val result = secretCipher.decrypt(raw, associatedData = key.name)) {
            is DecryptResult.Success -> result.plaintext.takeIf { it.isNotBlank() }
            DecryptResult.LegacyPlaintext -> {
                onLegacyPlaintext(raw)
                raw.trim().takeIf { it.isNotEmpty() }
            }
            is DecryptResult.Corrupted -> {
                Log.w(TAG, "Failed to decrypt ${key.name}: ${result.reason}")
                null
            }
        }
    }

    fun setEncryptedSecret(prefs: MutablePreferences, key: Preferences.Key<String>, value: String?) {
        if (value.isNullOrBlank()) {
            prefs.remove(key)
        } else {
            prefs[key] = secretCipher.encrypt(value.trim(), associatedData = key.name)
        }
    }

    private fun computeLegacyTransition(raw: String, key: Preferences.Key<String>): String? {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty()) null else secretCipher.encrypt(trimmed, associatedData = key.name)
    }

    private fun MutablePreferences.applyLegacyUpgrade(
        key: Preferences.Key<String>,
        expectedRaw: String,
        encryptedValue: String?
    ) {
        if (this[key] == expectedRaw) {
            if (encryptedValue == null) remove(key) else this[key] = encryptedValue
        }
    }

    private suspend fun persistLegacyUpgrades(legacyRaws: Map<Preferences.Key<String>, String>) {
        if (legacyRaws.isEmpty()) return
        val upgrades = legacyRaws.mapValues { (key, legacyRaw) ->
            legacyRaw to computeLegacyTransition(legacyRaw, key)
        }
        dataStore.edit { prefs ->
            for ((key, transition) in upgrades) {
                prefs.applyLegacyUpgrade(key, transition.first, transition.second)
            }
        }
    }

    suspend fun readSecretsWithMigration(
        vararg keys: Preferences.Key<String>
    ): Pair<Preferences, Map<Preferences.Key<String>, String?>> {
        val snapshot = dataStore.data.first()
        val decoded = HashMap<Preferences.Key<String>, String?>(keys.size)
        val legacyRaws = mutableMapOf<Preferences.Key<String>, String>()
        for (key in keys) {
            val raw = snapshot[key]
            var legacyRaw: String? = null
            decoded[key] = decodeSecret(raw, key) { legacyRaw = it }
            if (legacyRaw != null) {
                legacyRaws[key] = legacyRaw!!
            }
        }
        try {
            persistLegacyUpgrades(legacyRaws)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to migrate legacy secrets: ${e.message}")
        }
        return snapshot to decoded
    }

    suspend fun readSecretWithMigration(key: Preferences.Key<String>): String? =
        readSecretsWithMigration(key).second[key]

    suspend fun migrateKeys(keys: List<Preferences.Key<String>>) {
        val snapshot = dataStore.data.first()
        val legacyRaws = mutableMapOf<Preferences.Key<String>, String>()
        for (key in keys) {
            val raw = snapshot[key] ?: continue
            if (!isEncrypted(raw)) {
                legacyRaws[key] = raw
            }
        }
        persistLegacyUpgrades(legacyRaws)
    }
}
