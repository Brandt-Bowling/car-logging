package com.example.car_logger.data.local.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.WakeProtectionPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal class TelemetryPreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val secretStorage: SecretPreferenceStorage
) {

    private data class OAuthProviderKeys(
        val clientId: Preferences.Key<String>,
        val clientSecret: Preferences.Key<String>,
        val accessToken: Preferences.Key<String>,
        val refreshToken: Preferences.Key<String>,
        val tokenExpiry: Preferences.Key<Long>,
        val clearRefreshOnTokenChange: Boolean
    )

    private val smartcarProviderKeys = OAuthProviderKeys(
        clientId = PreferencesManager.KEY_SMARTCAR_CLIENT_ID,
        clientSecret = PreferencesManager.KEY_SMARTCAR_CLIENT_SECRET,
        accessToken = PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN,
        refreshToken = PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN,
        tokenExpiry = PreferencesManager.KEY_SMARTCAR_TOKEN_EXPIRY,
        clearRefreshOnTokenChange = false
    )

    private val teslaProviderKeys = OAuthProviderKeys(
        clientId = PreferencesManager.KEY_TESLA_CLIENT_ID,
        clientSecret = PreferencesManager.KEY_TESLA_CLIENT_SECRET,
        accessToken = PreferencesManager.KEY_TESLA_ACCESS_TOKEN,
        refreshToken = PreferencesManager.KEY_TESLA_REFRESH_TOKEN,
        tokenExpiry = PreferencesManager.KEY_TESLA_TOKEN_EXPIRY,
        clearRefreshOnTokenChange = true
    )

    private val secretKeys = listOf(
        PreferencesManager.KEY_SMARTCAR_CLIENT_SECRET,
        PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN,
        PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN,
        PreferencesManager.KEY_TESLA_CLIENT_SECRET,
        PreferencesManager.KEY_TESLA_ACCESS_TOKEN,
        PreferencesManager.KEY_TESLA_REFRESH_TOKEN
    )

    suspend fun migrateLegacySecrets() = secretStorage.migrateKeys(secretKeys)

    val wakePolicyFlow: Flow<WakeProtectionPolicy> = dataStore.data.map { prefs ->
        WakeProtectionPolicy.fromKey(prefs[PreferencesManager.KEY_WAKE_POLICY])
    }

    val syncCooldownHoursFlow: Flow<Int> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_SYNC_COOLDOWN_HOURS] ?: PreferencesManager.DEFAULT_COOLDOWN_HOURS
    }

    val dailyPollEnabledFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_DAILY_POLL_ENABLED] ?: true
    }

    val lastDailyPollTimeFlow: Flow<Long> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_LAST_DAILY_POLL_TIME] ?: 0L
    }

    val lastDailyPollStatusFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_LAST_DAILY_POLL_STATUS]
    }

    val smartcarClientIdFlow: Flow<String?> = dataStore.data.map { it[PreferencesManager.KEY_SMARTCAR_CLIENT_ID] }

    val smartcarConnectedFlow: Flow<Boolean> = dataStore.data.map {
        !it[PreferencesManager.KEY_SMARTCAR_VEHICLE_ID].isNullOrBlank() ||
            !it[PreferencesManager.KEY_SMARTCAR_USER_ID].isNullOrBlank() ||
            !secretStorage.decodeSecret(
                it[PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN],
                PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN
            ).isNullOrBlank()
    }

    val teslaClientIdFlow: Flow<String?> = dataStore.data.map { it[PreferencesManager.KEY_TESLA_CLIENT_ID] }

    val teslaAccessTokenFlow: Flow<String?> = dataStore.data.map {
        secretStorage.decodeSecret(it[PreferencesManager.KEY_TESLA_ACCESS_TOKEN], PreferencesManager.KEY_TESLA_ACCESS_TOKEN)
    }

    val teslaConnectedFlow: Flow<Boolean> = teslaAccessTokenFlow.map { !it.isNullOrBlank() }

    suspend fun getWakePolicy(): WakeProtectionPolicy = wakePolicyFlow.first()
    suspend fun getSyncCooldownHours(): Int = syncCooldownHoursFlow.first()

    suspend fun setWakePolicy(policy: WakeProtectionPolicy) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_WAKE_POLICY] = policy.key
        }
    }

    suspend fun setSyncCooldownHours(hours: Int) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_SYNC_COOLDOWN_HOURS] = hours
        }
    }

    suspend fun getDailyPollEnabled(): Boolean = dailyPollEnabledFlow.first()

    suspend fun setDailyPollEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_DAILY_POLL_ENABLED] = enabled
        }
    }

    suspend fun recordDailyPollResult(timestampMs: Long, status: String) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_LAST_DAILY_POLL_TIME] = timestampMs
            prefs[PreferencesManager.KEY_LAST_DAILY_POLL_STATUS] = status
        }
    }

    private suspend fun getProviderCredentials(provider: OAuthProviderKeys): Pair<String?, String?> {
        val (snapshot, decoded) = secretStorage.readSecretsWithMigration(provider.clientSecret)
        return Pair(snapshot[provider.clientId], decoded[provider.clientSecret])
    }

    private suspend fun getProviderTokens(provider: OAuthProviderKeys): Triple<String?, String?, Long> {
        val (snapshot, decoded) = secretStorage.readSecretsWithMigration(provider.accessToken, provider.refreshToken)
        return Triple(
            decoded[provider.accessToken],
            decoded[provider.refreshToken],
            snapshot[provider.tokenExpiry] ?: 0L
        )
    }

    private suspend fun saveProviderTokens(
        provider: OAuthProviderKeys,
        accessToken: String,
        refreshToken: String?,
        expiresInSeconds: Long,
        extraUpdates: MutablePreferences.() -> Unit = {}
    ) {
        val expiryMs = System.currentTimeMillis() + (expiresInSeconds * 1000L)
        dataStore.edit { prefs ->
            secretStorage.setEncryptedSecret(prefs, provider.accessToken, accessToken)
            if (!refreshToken.isNullOrBlank()) {
                secretStorage.setEncryptedSecret(prefs, provider.refreshToken, refreshToken)
            }
            prefs[provider.tokenExpiry] = expiryMs
            prefs.extraUpdates()
        }
    }

    private fun MutablePreferences.updateProviderCredentials(
        provider: OAuthProviderKeys,
        clientId: String?,
        clientSecret: String?,
        accessToken: String?
    ) {
        if (clientId.isNullOrBlank()) {
            remove(provider.clientId)
        } else {
            this[provider.clientId] = clientId.trim()
        }

        secretStorage.setEncryptedSecret(this, provider.clientSecret, clientSecret)

        if (accessToken != null) {
            val trimmedToken = accessToken.trim()
            val existingRaw = this[provider.accessToken]
            val existingPlain = secretStorage.decodeSecret(existingRaw, provider.accessToken)
            if (trimmedToken.isEmpty()) {
                remove(provider.accessToken)
                if (provider.clearRefreshOnTokenChange) remove(provider.refreshToken)
                remove(provider.tokenExpiry)
            } else if (trimmedToken != existingPlain) {
                secretStorage.setEncryptedSecret(this, provider.accessToken, trimmedToken)
                if (provider.clearRefreshOnTokenChange) remove(provider.refreshToken)
                remove(provider.tokenExpiry)
            } else if (existingRaw != null && !secretStorage.isEncrypted(existingRaw)) {
                secretStorage.setEncryptedSecret(this, provider.accessToken, trimmedToken)
            }
        }
    }

    suspend fun getSmartcarCredentials(): Pair<String?, String?> = getProviderCredentials(smartcarProviderKeys)

    suspend fun setSmartcarCredentials(clientId: String?, clientSecret: String?, accessToken: String? = null) {
        dataStore.edit { prefs ->
            prefs.updateProviderCredentials(smartcarProviderKeys, clientId, clientSecret, accessToken)
        }
    }

    suspend fun saveSmartcarTokens(accessToken: String, refreshToken: String?, expiresInSeconds: Long, vehicleId: String? = null) {
        saveProviderTokens(smartcarProviderKeys, accessToken, refreshToken, expiresInSeconds) {
            if (!vehicleId.isNullOrBlank()) this[PreferencesManager.KEY_SMARTCAR_VEHICLE_ID] = vehicleId
        }
    }

    suspend fun getSmartcarTokens(): Triple<String?, String?, Long> = getProviderTokens(smartcarProviderKeys)

    suspend fun getSmartcarVehicleId(): String? = dataStore.data.map { it[PreferencesManager.KEY_SMARTCAR_VEHICLE_ID] }.first()

    suspend fun setSmartcarVehicleId(vehicleId: String, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_SMARTCAR_VEHICLE_ID] = vehicleId
            if (!userId.isNullOrBlank()) {
                prefs[PreferencesManager.KEY_SMARTCAR_USER_ID] = userId
            }
        }
    }

    suspend fun getSmartcarUserId(): String? = dataStore.data.map { it[PreferencesManager.KEY_SMARTCAR_USER_ID] }.first()

    suspend fun setSmartcarUserId(userId: String) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_SMARTCAR_USER_ID] = userId
        }
    }

    suspend fun getSmartcarApplicationId(): String? = dataStore.data.map { it[PreferencesManager.KEY_SMARTCAR_APPLICATION_ID] }.first()

    suspend fun setSmartcarApplicationId(appId: String) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_SMARTCAR_APPLICATION_ID] = appId
        }
    }

    suspend fun clearSmartcarVehicleConnection() {
        dataStore.edit { prefs ->
            prefs.remove(PreferencesManager.KEY_SMARTCAR_VEHICLE_ID)
            prefs.remove(PreferencesManager.KEY_SMARTCAR_USER_ID)
            prefs.remove(PreferencesManager.KEY_SMARTCAR_DC_CAPABILITY)
        }
    }

    suspend fun disconnectSmartcar() {
        dataStore.edit { prefs ->
            prefs.remove(PreferencesManager.KEY_SMARTCAR_ACCESS_TOKEN)
            prefs.remove(PreferencesManager.KEY_SMARTCAR_REFRESH_TOKEN)
            prefs.remove(PreferencesManager.KEY_SMARTCAR_TOKEN_EXPIRY)
            prefs.remove(PreferencesManager.KEY_SMARTCAR_VEHICLE_ID)
            prefs.remove(PreferencesManager.KEY_SMARTCAR_USER_ID)
            prefs.remove(PreferencesManager.KEY_SMARTCAR_DC_CAPABILITY)
            prefs.remove(PreferencesManager.KEY_LAST_SMARTCAR_DC_SYNC_STATUS)
        }
    }

    suspend fun getTeslaCredentials(): Pair<String?, String?> = getProviderCredentials(teslaProviderKeys)

    suspend fun setTeslaCredentials(clientId: String?, clientSecret: String?, accessToken: String? = null) {
        dataStore.edit { prefs ->
            prefs.updateProviderCredentials(teslaProviderKeys, clientId, clientSecret, accessToken)
        }
    }

    suspend fun saveTeslaTokens(accessToken: String, refreshToken: String?, expiresInSeconds: Long) {
        saveProviderTokens(teslaProviderKeys, accessToken, refreshToken, expiresInSeconds)
    }

    suspend fun getTeslaTokens(): Triple<String?, String?, Long> = getProviderTokens(teslaProviderKeys)

    suspend fun disconnectTesla() {
        dataStore.edit { prefs ->
            prefs.remove(PreferencesManager.KEY_TESLA_ACCESS_TOKEN)
            prefs.remove(PreferencesManager.KEY_TESLA_REFRESH_TOKEN)
            prefs.remove(PreferencesManager.KEY_TESLA_TOKEN_EXPIRY)
        }
    }
}
