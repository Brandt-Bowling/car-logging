package com.example.car_logger.services

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.HttpResponseException
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.auth.http.HttpCredentialsAdapter
import com.google.auth.oauth2.AccessToken
import com.google.auth.oauth2.GoogleCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class DriveAccount(
    val email: String,
    val displayName: String? = null
)

sealed interface DriveAuthState {
    data object Disconnected : DriveAuthState
    data class Connected(val account: DriveAccount) : DriveAuthState
    data class ReauthorizationRequired(
        val account: DriveAccount? = null,
        val intentSender: IntentSender? = null,
        val message: String = "Google Drive access expired. Sign in again to continue."
    ) : DriveAuthState
}

sealed interface DriveAuthorizationRequestResult {
    data class Authorized(val account: DriveAccount) : DriveAuthorizationRequestResult
    data class ResolutionRequired(val intentSender: IntentSender) : DriveAuthorizationRequestResult
    data object Cancelled : DriveAuthorizationRequestResult
    data class Failed(val message: String, val cause: Throwable? = null) : DriveAuthorizationRequestResult
}

sealed interface PlatformDriveAuthResult {
    data class Authorized(val accessToken: String) : PlatformDriveAuthResult
    data class NeedsResolution(val intentSender: IntentSender?) : PlatformDriveAuthResult
    data object Cancelled : PlatformDriveAuthResult
    data class Failed(val message: String, val cause: Throwable? = null) : PlatformDriveAuthResult
}

class DriveUnauthorizedException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

interface DriveAuthorizationClient {
    suspend fun authorize(accountEmail: String? = null): PlatformDriveAuthResult
    fun parseActivityResult(resultCode: Int, data: Intent?): PlatformDriveAuthResult
    suspend fun clearCachedToken(accessToken: String) {}
}

interface DriveApiClient {
    suspend fun fetchUserProfile(accessToken: String): DriveAccount?
    suspend fun listFolders(accessToken: String, parentId: String = "root", searchName: String? = null): List<DriveFileItem>
    suspend fun listFiles(accessToken: String, folderId: String): List<DriveFileItem>
    suspend fun downloadFileBytes(accessToken: String, fileId: String): ByteArray?
}

class PlayServicesDriveAuthorizationClient(
    private val context: Context
) : DriveAuthorizationClient {

    private val client by lazy { Identity.getAuthorizationClient(context) }

    override suspend fun authorize(accountEmail: String?): PlatformDriveAuthResult = withContext(Dispatchers.IO) {
        try {
            val requestBuilder = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DriveScopes.DRIVE_READONLY)))
            val trimmedEmail = accountEmail?.trim().orEmpty()
            if (trimmedEmail.isNotEmpty() && !trimmedEmail.contains(" ")) {
                requestBuilder.setAccount(Account(trimmedEmail, GOOGLE_ACCOUNT_TYPE))
            }
            val result = client.authorize(requestBuilder.build()).await()
            if (result.hasResolution()) {
                PlatformDriveAuthResult.NeedsResolution(result.pendingIntent?.intentSender)
            } else {
                toAuthorizedOrFailed(result)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformDriveAuthResult.Failed(e.message ?: "Google Drive authorization failed", e)
        }
    }

    override fun parseActivityResult(resultCode: Int, data: Intent?): PlatformDriveAuthResult {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return PlatformDriveAuthResult.Cancelled
        }
        return try {
            toAuthorizedOrFailed(client.getAuthorizationResultFromIntent(data))
        } catch (e: ApiException) {
            PlatformDriveAuthResult.Failed(e.message ?: "Google Drive authorization failed (${e.statusCode})", e)
        } catch (e: Exception) {
            PlatformDriveAuthResult.Failed(e.message ?: "Google Drive authorization failed", e)
        }
    }

    private fun toAuthorizedOrFailed(result: AuthorizationResult): PlatformDriveAuthResult {
        val token = result.accessToken
        return if (token.isNullOrBlank()) {
            PlatformDriveAuthResult.Failed("Google Drive authorization returned no access token")
        } else {
            PlatformDriveAuthResult.Authorized(accessToken = token)
        }
    }

    companion object {
        private const val GOOGLE_ACCOUNT_TYPE = "com.google"
    }
}

class GoogleDriveApiClient : DriveApiClient {

    private fun buildDrive(accessToken: String): Drive {
        val credentials = GoogleCredentials.create(AccessToken(accessToken, null))
        return Drive.Builder(
            NetHttpTransport(),
            GsonFactory.getDefaultInstance(),
            HttpCredentialsAdapter(credentials)
        )
            .setApplicationName("Garage Journal")
            .build()
    }

    private fun rethrowIfUnauthorized(e: Exception) {
        val statusCode = when (e) {
            is GoogleJsonResponseException -> e.statusCode
            is HttpResponseException -> e.statusCode
            else -> null
        }
        val isAuth403 = statusCode == 403 && when (e) {
            is GoogleJsonResponseException -> {
                val reasons = e.details?.errors?.mapNotNull { it.reason }.orEmpty()
                reasons.any {
                    it.equals("insufficientPermissions", ignoreCase = true) ||
                        it.equals("authError", ignoreCase = true)
                }
            }
            else -> false
        }
        if (statusCode == 401 || isAuth403) {
            throw DriveUnauthorizedException("Google Drive authorization error ($statusCode)", e)
        }
    }

    private suspend fun <T> runDriveCall(
        accessToken: String,
        fallback: T,
        block: (Drive) -> T
    ): T = withContext(Dispatchers.IO) {
        try {
            block(buildDrive(accessToken))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rethrowIfUnauthorized(e)
            fallback
        }
    }

    override suspend fun fetchUserProfile(accessToken: String): DriveAccount? =
        runDriveCall(accessToken, fallback = null) { drive ->
            val about = drive.about().get()
                .setFields("user(emailAddress,displayName)")
                .execute()
            val email = about.user?.emailAddress?.trim()?.takeIf { it.isNotEmpty() } ?: return@runDriveCall null
            val displayName = about.user?.displayName?.trim()?.takeIf { it.isNotEmpty() }
            DriveAccount(email = email, displayName = displayName)
        }

    override suspend fun listFolders(
        accessToken: String,
        parentId: String,
        searchName: String?
    ): List<DriveFileItem> = runDriveCall(accessToken, fallback = emptyList()) { drive ->
        val query = if (!searchName.isNullOrBlank()) {
            val escaped = searchName.replace("'", "\\'")
            "mimeType = 'application/vnd.google-apps.folder' and name contains '$escaped' and trashed = false"
        } else {
            "mimeType = 'application/vnd.google-apps.folder' and '$parentId' in parents and trashed = false"
        }
        val result = drive.files().list()
            .setQ(query)
            .setSpaces("drive")
            .setPageSize(100)
            .setFields("files(id, name, mimeType)")
            .execute()

        result.files?.map { file ->
            DriveFileItem(
                id = file.id,
                name = file.name,
                mimeType = file.mimeType,
                isFolder = true
            )
        } ?: emptyList()
    }

    override suspend fun listFiles(accessToken: String, folderId: String): List<DriveFileItem> =
        runDriveCall(accessToken, fallback = emptyList()) { drive ->
            val query = "'$folderId' in parents and mimeType != 'application/vnd.google-apps.folder' and trashed = false"
            val result = drive.files().list()
                .setQ(query)
                .setSpaces("drive")
                .setPageSize(200)
                .setFields("files(id, name, mimeType, size, webViewLink, createdTime)")
                .execute()

            result.files?.map { file ->
                DriveFileItem(
                    id = file.id,
                    name = file.name,
                    mimeType = file.mimeType,
                    size = file.getSize(),
                    webViewLink = file.webViewLink,
                    createdTime = file.createdTime?.toStringRfc3339(),
                    isFolder = false
                )
            } ?: emptyList()
        }

    override suspend fun downloadFileBytes(accessToken: String, fileId: String): ByteArray? =
        runDriveCall(accessToken, fallback = null) { drive ->
            val outputStream = ByteArrayOutputStream()
            drive.files().get(fileId).executeMediaAndDownloadTo(outputStream)
            outputStream.toByteArray()
        }
}
