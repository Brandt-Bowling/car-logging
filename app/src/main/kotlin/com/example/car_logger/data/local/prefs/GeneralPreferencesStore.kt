package com.example.car_logger.data.local.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.car_logger.data.local.PreferencesManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal class GeneralPreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val secretStorage: SecretPreferenceStorage
) {

    private val secretKeys = listOf(
        PreferencesManager.KEY_GEMINI_API_KEY,
        PreferencesManager.KEY_AUTO_DEV_API_KEY,
        PreferencesManager.KEY_OIL_PRICE_API_KEY
    )

    val garageNameFlow: Flow<String> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_GARAGE_NAME] ?: PreferencesManager.DEFAULT_GARAGE_NAME
    }

    val syncFolderIdFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_SYNC_FOLDER_ID]
    }

    val syncFolderNameFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_SYNC_FOLDER_NAME]
    }

    val driveAccountEmailFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_DRIVE_ACCOUNT_EMAIL]
    }

    val geminiApiKeyFlow: Flow<String?> = dataStore.data.map { prefs ->
        secretStorage.decodeSecret(prefs[PreferencesManager.KEY_GEMINI_API_KEY], PreferencesManager.KEY_GEMINI_API_KEY)
    }

    val autoDevApiKeyFlow: Flow<String?> = dataStore.data.map { prefs ->
        secretStorage.decodeSecret(prefs[PreferencesManager.KEY_AUTO_DEV_API_KEY], PreferencesManager.KEY_AUTO_DEV_API_KEY)
    }

    val oilPriceApiKeyFlow: Flow<String?> = dataStore.data.map { prefs ->
        secretStorage.decodeSecret(prefs[PreferencesManager.KEY_OIL_PRICE_API_KEY], PreferencesManager.KEY_OIL_PRICE_API_KEY)
    }

    val importedFileIdsFlow: Flow<Set<String>> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_IMPORTED_FILE_IDS] ?: emptySet()
    }

    val isMigrationCompleteFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_MIGRATION_V1_COMPLETE] ?: false
    }

    val isMigrationV2CompleteFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_MIGRATION_V2_COMPLETE] ?: false
    }

    val isMigrationV3CompleteFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_MIGRATION_V3_COMPLETE] ?: false
    }

    val isMockSeedInitializedFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesManager.KEY_MOCK_SEED_INITIALIZED] ?: false
    }

    suspend fun getGarageName(): String = garageNameFlow.first()
    suspend fun getSyncFolderId(): String? = syncFolderIdFlow.first()
    suspend fun getSyncFolderName(): String? = syncFolderNameFlow.first()
    suspend fun getDriveAccountEmail(): String? = driveAccountEmailFlow.first()
    suspend fun getDriveAccountName(): String? = dataStore.data.map { it[PreferencesManager.KEY_DRIVE_ACCOUNT_NAME] }.first()
    suspend fun getGeminiApiKey(): String? = secretStorage.readSecretWithMigration(PreferencesManager.KEY_GEMINI_API_KEY)
    suspend fun getAutoDevApiKey(): String? = secretStorage.readSecretWithMigration(PreferencesManager.KEY_AUTO_DEV_API_KEY)
    suspend fun getOilPriceApiKey(): String? = secretStorage.readSecretWithMigration(PreferencesManager.KEY_OIL_PRICE_API_KEY)
    suspend fun migrateLegacySecrets() = secretStorage.migrateKeys(secretKeys)

    suspend fun setDriveAccount(email: String?, displayName: String?) {
        dataStore.edit { prefs ->
            val trimmedEmail = email?.trim().orEmpty()
            if (trimmedEmail.isEmpty()) {
                prefs.remove(PreferencesManager.KEY_DRIVE_ACCOUNT_EMAIL)
                prefs.remove(PreferencesManager.KEY_DRIVE_ACCOUNT_NAME)
            } else {
                prefs[PreferencesManager.KEY_DRIVE_ACCOUNT_EMAIL] = trimmedEmail
                val trimmedName = displayName?.trim().orEmpty()
                if (trimmedName.isEmpty()) {
                    prefs.remove(PreferencesManager.KEY_DRIVE_ACCOUNT_NAME)
                } else {
                    prefs[PreferencesManager.KEY_DRIVE_ACCOUNT_NAME] = trimmedName
                }
            }
        }
    }

    suspend fun clearDriveAccount() {
        dataStore.edit { prefs ->
            prefs.remove(PreferencesManager.KEY_DRIVE_ACCOUNT_EMAIL)
            prefs.remove(PreferencesManager.KEY_DRIVE_ACCOUNT_NAME)
        }
    }
    suspend fun getImportedFileIds(): Set<String> = importedFileIdsFlow.first()
    suspend fun isMigrationComplete(): Boolean = isMigrationCompleteFlow.first()
    suspend fun isMigrationV2Complete(): Boolean = isMigrationV2CompleteFlow.first()
    suspend fun isMigrationV3Complete(): Boolean = isMigrationV3CompleteFlow.first()
    suspend fun isMockSeedInitialized(): Boolean = isMockSeedInitializedFlow.first()

    suspend fun setGarageName(name: String) {
        val trimmed = name.trim()
        dataStore.edit { prefs ->
            if (trimmed.isEmpty() || trimmed == PreferencesManager.DEFAULT_GARAGE_NAME) {
                prefs.remove(PreferencesManager.KEY_GARAGE_NAME)
            } else {
                prefs[PreferencesManager.KEY_GARAGE_NAME] = trimmed
            }
        }
    }

    suspend fun setSyncFolder(folderId: String?, folderName: String?) {
        dataStore.edit { prefs ->
            if (folderId == null) {
                prefs.remove(PreferencesManager.KEY_SYNC_FOLDER_ID)
                prefs.remove(PreferencesManager.KEY_SYNC_FOLDER_NAME)
            } else {
                prefs[PreferencesManager.KEY_SYNC_FOLDER_ID] = folderId
                folderName?.let { prefs[PreferencesManager.KEY_SYNC_FOLDER_NAME] = it }
            }
        }
    }

    suspend fun setGeminiApiKey(key: String?) {
        dataStore.edit { prefs ->
            secretStorage.setEncryptedSecret(prefs, PreferencesManager.KEY_GEMINI_API_KEY, key)
        }
    }

    suspend fun setAutoDevApiKey(key: String?) {
        dataStore.edit { prefs ->
            secretStorage.setEncryptedSecret(prefs, PreferencesManager.KEY_AUTO_DEV_API_KEY, key)
        }
    }

    suspend fun setOilPriceApiKey(key: String?) {
        dataStore.edit { prefs ->
            secretStorage.setEncryptedSecret(prefs, PreferencesManager.KEY_OIL_PRICE_API_KEY, key)
        }
    }

    suspend fun markFileAsImported(fileId: String) {
        dataStore.edit { prefs ->
            val current = prefs[PreferencesManager.KEY_IMPORTED_FILE_IDS]?.toMutableSet() ?: mutableSetOf()
            current.add(fileId)
            prefs[PreferencesManager.KEY_IMPORTED_FILE_IDS] = current
        }
    }

    suspend fun unmarkFileAsImported(fileId: String) {
        dataStore.edit { prefs ->
            val current = prefs[PreferencesManager.KEY_IMPORTED_FILE_IDS]?.toMutableSet() ?: mutableSetOf()
            if (current.remove(fileId)) {
                prefs[PreferencesManager.KEY_IMPORTED_FILE_IDS] = current
            }
        }
    }

    suspend fun setImportedFileIds(fileIds: Set<String>) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_IMPORTED_FILE_IDS] = fileIds
        }
    }

    suspend fun setMigrationComplete(complete: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_MIGRATION_V1_COMPLETE] = complete
        }
    }

    suspend fun setMigrationV2Complete(complete: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_MIGRATION_V2_COMPLETE] = complete
        }
    }

    suspend fun setMigrationV3Complete(complete: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_MIGRATION_V3_COMPLETE] = complete
        }
    }

    suspend fun setMockSeedInitialized(initialized: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[PreferencesManager.KEY_MOCK_SEED_INITIALIZED] = initialized
        }
    }
}
