package com.example.car_logger.data.local.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.car_logger.data.local.PreferencesManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Locale

internal class PricingPreferencesStore(private val dataStore: DataStore<Preferences>) {

    val gasPriceFlow: Flow<Float> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_GAS_PRICE] ?: PreferencesManager.DEFAULT_GAS_PRICE
    }

    val baselineMpgFlow: Flow<Float> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_BASELINE_MPG] ?: PreferencesManager.DEFAULT_BASELINE_MPG
    }

    val defaultElectricityRateFlow: Flow<Float> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_DEFAULT_ELECTRICITY_RATE] ?: PreferencesManager.DEFAULT_ELECTRICITY_RATE
    }

    val useCustomElectricityRateFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_USE_CUSTOM_ELECTRICITY_RATE] ?: false
    }

    val gasPriceStateCodeFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_GAS_PRICE_STATE_CODE]?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }
    }

    val useCustomGasPriceFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_USE_CUSTOM_GAS_PRICE] ?: false
    }

    val lastGasPriceSyncTimeMsFlow: Flow<Long> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_LAST_GAS_PRICE_SYNC_TIME] ?: 0L
    }

    val lastGasPriceSyncStatusFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_LAST_GAS_PRICE_SYNC_STATUS]
    }

    val winterMpgAdjustmentEnabledFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_WINTER_MPG_ADJUSTMENT_ENABLED]
            ?: PreferencesManager.DEFAULT_WINTER_MPG_ADJUSTMENT_ENABLED
    }

    suspend fun getGasPrice(): Float = gasPriceFlow.first()
    suspend fun getBaselineMpg(): Float = baselineMpgFlow.first()
    suspend fun getDefaultElectricityRate(): Float = defaultElectricityRateFlow.first()
    suspend fun getUseCustomElectricityRate(): Boolean = useCustomElectricityRateFlow.first()
    suspend fun getGasPriceStateCode(): String? = gasPriceStateCodeFlow.first()
    suspend fun getUseCustomGasPrice(): Boolean = useCustomGasPriceFlow.first()
    suspend fun getLastGasPriceSyncTimeMs(): Long = lastGasPriceSyncTimeMsFlow.first()
    suspend fun getLastGasPriceSyncStatus(): String? = lastGasPriceSyncStatusFlow.first()
    suspend fun isGasPriceTrialBackfillCompleted(): Boolean = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_GAS_PRICE_TRIAL_BACKFILL_COMPLETED] ?: false
    }.first()
    suspend fun getWinterMpgAdjustmentEnabled(): Boolean = winterMpgAdjustmentEnabledFlow.first()

    suspend fun setGasPrice(price: Float) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_GAS_PRICE] = price
        }
    }

    suspend fun setBaselineMpg(mpg: Float) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_BASELINE_MPG] = mpg
        }
    }

    suspend fun setDefaultElectricityRate(rate: Float) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_DEFAULT_ELECTRICITY_RATE] = rate
        }
    }

    suspend fun setCustomElectricityRate(rate: Float) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_DEFAULT_ELECTRICITY_RATE] = rate
            prefs[PreferencesManager.KEY_USE_CUSTOM_ELECTRICITY_RATE] = true
        }
    }

    suspend fun setUseCustomElectricityRate(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_USE_CUSTOM_ELECTRICITY_RATE] = enabled
        }
    }

    suspend fun setGasPriceStateCode(stateCode: String?) {
        val normalized = stateCode?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (normalized == null) {
                prefs.remove(PreferencesManager.KEY_GAS_PRICE_STATE_CODE)
            } else {
                prefs[PreferencesManager.KEY_GAS_PRICE_STATE_CODE] = normalized
            }
        }
    }

    suspend fun setUseCustomGasPrice(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_USE_CUSTOM_GAS_PRICE] = enabled
        }
    }

    suspend fun setLastGasPriceSyncTimeMs(timestampMs: Long) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_LAST_GAS_PRICE_SYNC_TIME] = timestampMs
        }
    }

    suspend fun setLastGasPriceSyncStatus(status: String?) {
        val normalized = status?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (normalized == null) {
                prefs.remove(PreferencesManager.KEY_LAST_GAS_PRICE_SYNC_STATUS)
            } else {
                prefs[PreferencesManager.KEY_LAST_GAS_PRICE_SYNC_STATUS] = normalized
            }
        }
    }

    suspend fun setGasPriceTrialBackfillCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_GAS_PRICE_TRIAL_BACKFILL_COMPLETED] = completed
        }
    }

    suspend fun setWinterMpgAdjustmentEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_WINTER_MPG_ADJUSTMENT_ENABLED] = enabled
        }
    }
}
