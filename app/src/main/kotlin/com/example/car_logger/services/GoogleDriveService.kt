package com.example.car_logger.services

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.util.Log
import com.example.car_logger.data.local.PreferencesManager
import com.google.api.services.drive.DriveScopes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long? = null,
    val webViewLink: String? = null,
    val createdTime: String? = null,
    val isFolder: Boolean = false
)

open class GoogleDriveService internal constructor(
    private val authClient: DriveAuthorizationClient,
    private val apiClient: DriveApiClient,
    private val preferencesManager: PreferencesManager? = null,
    private val tokenRevoker: DriveTokenRevoker = NoOpDriveTokenRevoker,
    initialUser: DriveAccount? = null
) {

    internal constructor(
        initialUser: DriveAccount? = null
    ) : this(
        authClient = NoOpDriveAuthorizationClient,
        apiClient = NoOpDriveApiClient,
        preferencesManager = null,
        tokenRevoker = NoOpDriveTokenRevoker,
        initialUser = initialUser
    )

    constructor(
        context: Context,
        preferencesManager: PreferencesManager? = null,
        httpClient: OkHttpClient
    ) : this(
        authClient = PlayServicesDriveAuthorizationClient(context.applicationContext ?: context),
        apiClient = GoogleDriveApiClient(),
        preferencesManager = preferencesManager,
        tokenRevoker = GoogleOAuthTokenRevoker(httpClient)
    )

    companion object {
        private const val TAG = "GoogleDriveService"
        private const val FALLBACK_ACCOUNT_EMAIL = "Connected Google account"
        val SCOPES = listOf(DriveScopes.DRIVE_READONLY)
    }

    private val _currentUser = MutableStateFlow<DriveAccount?>(initialUser)
    open val currentUser: StateFlow<DriveAccount?> = _currentUser.asStateFlow()

    private val _authState = MutableStateFlow<DriveAuthState>(
        initialUser?.let { DriveAuthState.Connected(it) } ?: DriveAuthState.Disconnected
    )
    open val authState: StateFlow<DriveAuthState> = _authState.asStateFlow()

    @Volatile
    private var activeAccessToken: String? = null

    open suspend fun restoreAuthorizationSilently(): DriveAuthState {
        val savedEmail = preferencesManager?.getDriveAccountEmail()?.trim()?.takeIf { it.isNotEmpty() }
        if (savedEmail == null) {
            activeAccessToken = null
            _currentUser.value = null
            _authState.value = DriveAuthState.Disconnected
            return DriveAuthState.Disconnected
        }

        val savedAccount = DriveAccount(
            email = savedEmail,
            displayName = preferencesManager?.getDriveAccountName()
        )
        return when (val result = authClient.authorize(accountEmail = savedEmail)) {
            is PlatformDriveAuthResult.Authorized -> {
                try {
                    completeSignIn(result.accessToken, throwOnUnauthorized = true)
                    _authState.value
                } catch (_: DriveUnauthorizedException) {
                    recoverAndRetry(
                        staleToken = result.accessToken,
                        operationName = "restoreAuthorizationSilently",
                        fallback = _authState.value
                    ) { refreshedToken ->
                        completeSignIn(refreshedToken, throwOnUnauthorized = true)
                        _authState.value
                    }
                    _authState.value
                }
            }
            else -> transitionFromAuthFailure(savedAccount, result)
        }
    }

    open suspend fun requestAuthorization(): DriveAuthorizationRequestResult {
        val savedEmail = preferencesManager?.getDriveAccountEmail()
        return processPlatformAuthResult(authClient.authorize(accountEmail = savedEmail))
    }

    open suspend fun handleAuthorizationActivityResult(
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

    private suspend fun completeSignIn(
        accessToken: String,
        throwOnUnauthorized: Boolean = false
    ): DriveAccount {
        activeAccessToken = accessToken
        val savedEmail = preferencesManager?.getDriveAccountEmail()
        val savedName = preferencesManager?.getDriveAccountName()
        val fetchedProfile = try {
            apiClient.fetchUserProfile(accessToken)
        } catch (e: DriveUnauthorizedException) {
            if (throwOnUnauthorized) throw e
            Log.w(TAG, "Drive profile fetch unauthorized: ${e.message}")
            null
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

    private fun transitionFromAuthFailure(
        account: DriveAccount?,
        result: PlatformDriveAuthResult
    ): DriveAuthState.ReauthorizationRequired {
        return when (result) {
            is PlatformDriveAuthResult.NeedsResolution ->
                transitionToReauthorization(account, result.intentSender)
            PlatformDriveAuthResult.Cancelled ->
                transitionToReauthorization(account, intentSender = null)
            is PlatformDriveAuthResult.Failed -> {
                Log.w(TAG, "Drive authorization failure: ${result.message}")
                transitionToReauthorization(account, intentSender = null, message = result.message)
            }
            is PlatformDriveAuthResult.Authorized ->
                transitionToReauthorization(account, intentSender = null)
        }
    }

    private fun transitionToReauthorization(
        account: DriveAccount?,
        intentSender: IntentSender?,
        message: String = "Google Drive access expired. Sign in again to continue."
    ): DriveAuthState.ReauthorizationRequired {
        activeAccessToken = null
        _currentUser.value = null
        val state = DriveAuthState.ReauthorizationRequired(
            account = account,
            intentSender = intentSender,
            message = message
        )
        _authState.value = state
        return state
    }

    private suspend inline fun runBestEffort(actionName: String, crossinline block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$actionName failed: ${e.message}")
        }
    }

    open suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        val tokenToRevoke = activeAccessToken
        activeAccessToken = null
        _currentUser.value = null
        _authState.value = DriveAuthState.Disconnected
        preferencesManager?.clearDriveAccount()

        if (!tokenToRevoke.isNullOrBlank()) {
            runBestEffort("Drive token revocation") { tokenRevoker.revoke(tokenToRevoke) }
            runBestEffort("Drive cached token clear") { authClient.clearCachedToken(tokenToRevoke) }
        }
    }

    private suspend fun <T> executeAuthenticated(
        operationName: String,
        fallback: T,
        block: suspend (String) -> T
    ): T = withContext(Dispatchers.IO) {
        var token = activeAccessToken
        if (token.isNullOrBlank()) {
            if (_authState.value is DriveAuthState.Disconnected &&
                !preferencesManager?.getDriveAccountEmail().isNullOrBlank()
            ) {
                restoreAuthorizationSilently()
                token = activeAccessToken
            }
        }
        val currentToken = token ?: return@withContext fallback

        try {
            block(currentToken)
        } catch (e: DriveUnauthorizedException) {
            Log.w(TAG, "$operationName unauthorized, attempting silent re-authorization: ${e.message}")
            recoverAndRetry(currentToken, operationName, fallback, block)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$operationName error: ${e.message}", e)
            fallback
        }
    }

    private suspend fun <T> recoverAndRetry(
        staleToken: String,
        operationName: String,
        fallback: T,
        block: suspend (String) -> T
    ): T {
        val lastAccount = _currentUser.value ?: preferencesManager?.getDriveAccountEmail()?.let {
            DriveAccount(it, preferencesManager.getDriveAccountName())
        }
        activeAccessToken = null
        runBestEffort("Clear stale Drive token") { authClient.clearCachedToken(staleToken) }

        return when (val refresh = authClient.authorize(accountEmail = lastAccount?.email)) {
            is PlatformDriveAuthResult.Authorized -> {
                try {
                    completeSignIn(refresh.accessToken, throwOnUnauthorized = true)
                    block(refresh.accessToken)
                } catch (_: DriveUnauthorizedException) {
                    transitionToReauthorization(lastAccount, intentSender = null)
                    fallback
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "$operationName retry error: ${e.message}", e)
                    fallback
                }
            }
            else -> {
                transitionFromAuthFailure(lastAccount, refresh)
                fallback
            }
        }
    }

    open suspend fun listFolders(parentId: String = "root", searchName: String? = null): List<DriveFileItem> =
        executeAuthenticated("listFolders", emptyList()) { token ->
            apiClient.listFolders(token, parentId = parentId, searchName = searchName)
        }

    open suspend fun listFiles(folderId: String): List<DriveFileItem> =
        executeAuthenticated("listFiles", emptyList()) { token ->
            apiClient.listFiles(token, folderId = folderId)
        }

    open suspend fun downloadFileBytes(fileId: String): ByteArray? =
        executeAuthenticated("downloadFileBytes", null) { token ->
            apiClient.downloadFileBytes(token, fileId = fileId)
        }
}
