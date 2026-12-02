package com.example.car_logger.services

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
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
    data class Authorized(
        val accessToken: String,
        val grantedScopes: List<String> = emptyList()
    ) : PlatformDriveAuthResult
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
                val token = result.accessToken
                if (token.isNullOrBlank()) {
                    PlatformDriveAuthResult.Failed("Google Drive authorization returned no access token")
                } else {
                    PlatformDriveAuthResult.Authorized(
                        accessToken = token,
                        grantedScopes = result.grantedScopes.orEmpty()
                    )
                }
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
            val result = client.getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (token.isNullOrBlank()) {
                PlatformDriveAuthResult.Failed("Google Drive authorization returned no access token")
            } else {
                PlatformDriveAuthResult.Authorized(
                    accessToken = token,
                    grantedScopes = result.grantedScopes.orEmpty()
                )
            }
        } catch (e: ApiException) {
            PlatformDriveAuthResult.Failed(e.message ?: "Google Drive authorization failed (${e.statusCode})", e)
        } catch (e: Exception) {
            PlatformDriveAuthResult.Failed(e.message ?: "Google Drive authorization failed", e)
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
        if (statusCode == 401 || statusCode == 403) {
            throw DriveUnauthorizedException("Google Drive authorization error ($statusCode)", e)
        }
    }

    override suspend fun fetchUserProfile(accessToken: String): DriveAccount? = withContext(Dispatchers.IO) {
        try {
            val about = buildDrive(accessToken).about().get()
                .setFields("user(emailAddress,displayName)")
                .execute()
            val email = about.user?.emailAddress?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext null
            val displayName = about.user?.displayName?.trim()?.takeIf { it.isNotEmpty() }
            DriveAccount(email = email, displayName = displayName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rethrowIfUnauthorized(e)
            null
        }
    }

    override suspend fun listFolders(
        accessToken: String,
        parentId: String,
        searchName: String?
    ): List<DriveFileItem> = withContext(Dispatchers.IO) {
        try {
            val query = if (!searchName.isNullOrBlank()) {
                val escaped = searchName.replace("'", "\\'")
                "mimeType = 'application/vnd.google-apps.folder' and name contains '$escaped' and trashed = false"
            } else {
                "mimeType = 'application/vnd.google-apps.folder' and '$parentId' in parents and trashed = false"
            }
            val result = buildDrive(accessToken).files().list()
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rethrowIfUnauthorized(e)
            emptyList()
        }
    }

    override suspend fun listFiles(accessToken: String, folderId: String): List<DriveFileItem> = withContext(Dispatchers.IO) {
        try {
            val query = "'$folderId' in parents and mimeType != 'application/vnd.google-apps.folder' and trashed = false"
            val result = buildDrive(accessToken).files().list()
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rethrowIfUnauthorized(e)
            emptyList()
        }
    }

    override suspend fun downloadFileBytes(accessToken: String, fileId: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val outputStream = ByteArrayOutputStream()
            buildDrive(accessToken).files().get(fileId).executeMediaAndDownloadTo(outputStream)
            outputStream.toByteArray()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rethrowIfUnauthorized(e)
            null
        }
    }
}
