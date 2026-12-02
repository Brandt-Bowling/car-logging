package com.example.car_logger.services

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.car_logger.data.local.PreferencesManager
import com.google.api.services.drive.DriveScopes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long? = null,
    val webViewLink: String? = null,
    val createdTime: String? = null,
    val isFolder: Boolean = false
)

class GoogleDriveService internal constructor(
    private val authClient: DriveAuthorizationClient,
    private val apiClient: DriveApiClient,
    private val preferencesManager: PreferencesManager? = null
) {

    constructor(
        context: Context,
        preferencesManager: PreferencesManager? = null
    ) : this(
        authClient = PlayServicesDriveAuthorizationClient(context.applicationContext),
        apiClient = GoogleDriveApiClient(),
        preferencesManager = preferencesManager
    )

    companion object {
        private const val TAG = "GoogleDriveService"
        private const val FALLBACK_ACCOUNT_EMAIL = "Connected Google account"
        val SCOPES = listOf(DriveScopes.DRIVE_READONLY)
    }

    private val _currentUser = MutableStateFlow<DriveAccount?>(null)
    val currentUser: StateFlow<DriveAccount?> = _currentUser.asStateFlow()

    private val _authState = MutableStateFlow<DriveAuthState>(DriveAuthState.Disconnected)
    val authState: StateFlow<DriveAuthState> = _authState.asStateFlow()

    @Volatile
    private var activeAccessToken: String? = null

    suspend fun requestAuthorization(): DriveAuthorizationRequestResult {
        val savedEmail = preferencesManager?.getDriveAccountEmail()
        return processPlatformAuthResult(authClient.authorize(accountEmail = savedEmail))
    }

    suspend fun handleAuthorizationActivityResult(
        resultCode: Int,
        data: Intent?
    ): DriveAuthorizationRequestResult =
        processPlatformAuthResult(authClient.parseActivityResult(resultCode, data))

    private suspend fun processPlatformAuthResult(
        result: PlatformDriveAuthResult
    ): DriveAuthorizationRequestResult {
        return when (result) {
            is PlatformDriveAuthResult.Authorized -> {
                val account = completeSignIn(result.accessToken)
                DriveAuthorizationRequestResult.Authorized(account)
            }
            is PlatformDriveAuthResult.NeedsResolution -> {
                val sender = result.intentSender
                if (sender != null) {
                    DriveAuthorizationRequestResult.ResolutionRequired(sender)
                } else {
                    DriveAuthorizationRequestResult.Failed("Google Drive consent prompt unavailable")
                }
            }
            PlatformDriveAuthResult.Cancelled -> DriveAuthorizationRequestResult.Cancelled
            is PlatformDriveAuthResult.Failed -> {
                Log.w(TAG, "Drive authorization failed: ${result.message}")
                DriveAuthorizationRequestResult.Failed(result.message, result.cause)
            }
        }
    }

    private suspend fun completeSignIn(accessToken: String): DriveAccount {
        activeAccessToken = accessToken
        val savedEmail = preferencesManager?.getDriveAccountEmail()
        val savedName = preferencesManager?.getDriveAccountName()
        val fetchedProfile = try {
            apiClient.fetchUserProfile(accessToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to fetch Drive profile: ${e.message}")
            null
        }
        val account = fetchedProfile ?: DriveAccount(
            email = savedEmail ?: FALLBACK_ACCOUNT_EMAIL,
            displayName = savedName
        )
        if (fetchedProfile != null) {
            preferencesManager?.setDriveAccount(account.email, account.displayName)
        }
        _currentUser.value = account
        _authState.value = DriveAuthState.Connected(account)
        return account
    }

    suspend fun signOut(): Unit = withContext(Dispatchers.IO) {
        activeAccessToken = null
        _currentUser.value = null
        _authState.value = DriveAuthState.Disconnected
        preferencesManager?.clearDriveAccount()
    }

    private suspend fun <T> runAuthenticatedCall(
        operationName: String,
        fallback: T,
        block: suspend (String) -> T
    ): T = withContext(Dispatchers.IO) {
        val token = activeAccessToken ?: return@withContext fallback
        try {
            block(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$operationName error: ${e.message}", e)
            fallback
        }
    }

    suspend fun listFolders(parentId: String = "root", searchName: String? = null): List<DriveFileItem> =
        runAuthenticatedCall("listFolders", emptyList()) { token ->
            apiClient.listFolders(token, parentId = parentId, searchName = searchName)
        }

    suspend fun listFiles(folderId: String): List<DriveFileItem> =
        runAuthenticatedCall("listFiles", emptyList()) { token ->
            apiClient.listFiles(token, folderId = folderId)
        }

    suspend fun downloadFileBytes(fileId: String): ByteArray? =
        runAuthenticatedCall("downloadFileBytes", null) { token ->
            apiClient.downloadFileBytes(token, fileId = fileId)
        }
}
