package com.example.car_logger

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.security.AesGcmSecretCipher
import com.example.car_logger.services.DriveAccount
import com.example.car_logger.services.DriveApiClient
import com.example.car_logger.services.DriveAuthState
import com.example.car_logger.services.DriveAuthorizationClient
import com.example.car_logger.services.DriveAuthorizationRequestResult
import com.example.car_logger.services.DriveFileItem
import com.example.car_logger.services.DriveTokenRevoker
import com.example.car_logger.services.DriveUnauthorizedException
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.GoogleOAuthTokenRevoker
import com.example.car_logger.services.PlatformDriveAuthResult
import com.example.car_logger.ui.screens.home.tabs.settings.formatGoogleDriveSettingsSubtitle
import com.example.car_logger.ui.screens.vehicledetails.tabs.formatGloveboxDriveAccountLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GoogleDriveLifecycleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun withTestPreferences(
        folderName: String,
        block: suspend (PreferencesManager) -> Unit
    ) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder(folderName), "drive_lifecycle_prefs.preferences_pb") }
            )
            block(PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory()))
        } finally {
            scope.cancel()
        }
    }

    private fun newTestIntentSender(): IntentSender =
        IntentSender::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()

    @Test
    fun `restoreAuthorizationSilently skips Play Services when no persisted account exists`() =
        withTestPreferences("restore_none") { prefs ->
            val authClient = RecordingAuthClient()
            val service = GoogleDriveService(authClient, RecordingApiClient(), prefs, RecordingTokenRevoker())

            val state = service.restoreAuthorizationSilently()

            assertEquals(DriveAuthState.Disconnected, state)
            assertEquals(0, authClient.authorizeCalls.size)
            assertNull(service.currentUser.value)
        }

    @Test
    fun `restoreAuthorizationSilently restores Connected state across restarts without consent UI`() =
        withTestPreferences("restore_connected") { prefs ->
            prefs.setDriveAccount("restored@example.com", "Restored User")
            val authClient = RecordingAuthClient(
                authorizeResponses = ArrayDeque(
                    listOf(PlatformDriveAuthResult.Authorized("ya29.silent_restored"))
                )
            )
            val apiClient = RecordingApiClient(
                profile = DriveAccount("restored@example.com", "Restored User")
            )
            val service = GoogleDriveService(authClient, apiClient, prefs, RecordingTokenRevoker())

            val state = service.restoreAuthorizationSilently()

            assertEquals(listOf("restored@example.com"), authClient.authorizeCalls)
            assertEquals(DriveAuthState.Connected(DriveAccount("restored@example.com", "Restored User")), state)
            assertEquals("restored@example.com", service.currentUser.value?.email)
        }

    @Test
    fun `restoreAuthorizationSilently surfaces ReauthorizationRequired when consent is needed`() =
        withTestPreferences("restore_needs_consent") { prefs ->
            prefs.setDriveAccount("expired@example.com", "Expired User")
            val sender = newTestIntentSender()
            val authClient = RecordingAuthClient(
                authorizeResponses = ArrayDeque(
                    listOf(PlatformDriveAuthResult.NeedsResolution(sender))
                )
            )
            val service = GoogleDriveService(authClient, RecordingApiClient(), prefs, RecordingTokenRevoker())

            val state = service.restoreAuthorizationSilently()

            assertTrue(state is DriveAuthState.ReauthorizationRequired)
            val reauth = state as DriveAuthState.ReauthorizationRequired
            assertEquals("expired@example.com", reauth.account?.email)
            assertSame(sender, reauth.intentSender)
            assertNull(service.currentUser.value)
            assertEquals("expired@example.com • Reconnect required", formatGoogleDriveSettingsSubtitle(state, null))
            assertEquals("Reconnect required (expired@example.com)", formatGloveboxDriveAccountLabel(state, null))
        }

    @Test
    fun `restoreAuthorizationSilently recovers when Play Services returns server-revoked cached token`() =
        withTestPreferences("restore_server_revoked") { prefs ->
            prefs.setDriveAccount("revoked_cached@example.com", "Revoked Cached")
            val sender = newTestIntentSender()
            val authClient = RecordingAuthClient(
                authorizeResponses = ArrayDeque(
                    listOf(
                        PlatformDriveAuthResult.Authorized("ya29.revoked_cached"),
                        PlatformDriveAuthResult.NeedsResolution(sender)
                    )
                )
            )
            val apiClient = RecordingApiClient(
                failUnauthorizedOnToken = "ya29.revoked_cached"
            )
            val service = GoogleDriveService(authClient, apiClient, prefs, RecordingTokenRevoker())

            val state = service.restoreAuthorizationSilently()

            assertEquals(listOf("ya29.revoked_cached"), authClient.clearedTokens)
            assertTrue(state is DriveAuthState.ReauthorizationRequired)
            assertSame(sender, (state as DriveAuthState.ReauthorizationRequired).intentSender)
            assertNull(service.currentUser.value)
        }

    @Test
    fun `expired token clears cache, silently refreshes, and retries Drive operation once`() =
        withTestPreferences("refresh_retry") { prefs ->
            val authClient = RecordingAuthClient(
                authorizeResponses = ArrayDeque(
                    listOf(
                        PlatformDriveAuthResult.Authorized("ya29.stale"),
                        PlatformDriveAuthResult.Authorized("ya29.fresh")
                    )
                )
            )
            val expectedFolders = listOf(
                DriveFileItem("f1", "Receipts", "application/vnd.google-apps.folder", isFolder = true)
            )
            val apiClient = RecordingApiClient(
                profile = DriveAccount("driver@example.com"),
                failUnauthorizedOnToken = "ya29.stale",
                folders = expectedFolders
            )
            val service = GoogleDriveService(authClient, apiClient, prefs, RecordingTokenRevoker())

            assertTrue(service.requestAuthorization() is DriveAuthorizationRequestResult.Authorized)
            val folders = service.listFolders()

            assertEquals(expectedFolders, folders)
            assertEquals(listOf("ya29.stale"), authClient.clearedTokens)
            assertEquals(listOf("ya29.stale", "ya29.fresh"), apiClient.foldersTokensSeen)
            assertTrue(service.authState.value is DriveAuthState.Connected)
        }

    @Test
    fun `revoked authorization on Drive API call triggers clean ReauthorizationRequired recovery`() =
        withTestPreferences("revoked_reconsent") { prefs ->
            val sender = newTestIntentSender()
            val authClient = RecordingAuthClient(
                authorizeResponses = ArrayDeque(
                    listOf(
                        PlatformDriveAuthResult.Authorized("ya29.revoked"),
                        PlatformDriveAuthResult.NeedsResolution(sender)
                    )
                ),
                activityResult = PlatformDriveAuthResult.Authorized("ya29.reconsented")
            )
            val expectedBytes = byteArrayOf(1, 2, 3, 4)
            val apiClient = RecordingApiClient(
                profile = DriveAccount("revoked@example.com"),
                failUnauthorizedOnToken = "ya29.revoked",
                downloadedBytes = expectedBytes
            )
            val service = GoogleDriveService(authClient, apiClient, prefs, RecordingTokenRevoker())

            service.requestAuthorization()
            val bytesWhileRevoked = service.downloadFileBytes("file_123")

            assertNull(bytesWhileRevoked)
            assertEquals(listOf("ya29.revoked"), authClient.clearedTokens)
            assertTrue(service.authState.value is DriveAuthState.ReauthorizationRequired)
            val reauth = service.authState.value as DriveAuthState.ReauthorizationRequired
            assertSame(sender, reauth.intentSender)
            assertNull(service.currentUser.value)

            // User completes re-consent via IntentSender -> Drive calls work again
            val reconsented = service.handleAuthorizationActivityResult(Activity.RESULT_OK, Intent())
            assertTrue(reconsented is DriveAuthorizationRequestResult.Authorized)
            assertArrayEquals(expectedBytes, service.downloadFileBytes("file_123"))
        }

    @Test
    fun `disconnect revokes token, clears cache, and resets state even when revocation fails`() =
        withTestPreferences("disconnect_revoke") { prefs ->
            val authClient = RecordingAuthClient(
                authorizeResponses = ArrayDeque(
                    listOf(PlatformDriveAuthResult.Authorized("ya29.active_to_revoke"))
                )
            )
            val revoker = RecordingTokenRevoker(shouldThrow = true)
            val service = GoogleDriveService(
                authClient,
                RecordingApiClient(profile = DriveAccount("user@example.com", "User")),
                prefs,
                revoker
            )

            service.requestAuthorization()
            assertEquals("user@example.com", prefs.getDriveAccountEmail())

            service.disconnect()

            assertEquals(listOf("ya29.active_to_revoke"), revoker.revokedTokens)
            assertEquals(listOf("ya29.active_to_revoke"), authClient.clearedTokens)
            assertNull(service.currentUser.value)
            assertEquals(DriveAuthState.Disconnected, service.authState.value)
            assertNull(prefs.getDriveAccountEmail())
            assertNull(prefs.getDriveAccountName())
        }

    @Test
    fun `GoogleOAuthTokenRevoker posts token to revoke endpoint and handles failures safely`() = runBlocking {
        var seenUrl: String? = null
        var seenBody: String? = null
        val okClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                seenUrl = req.url.toString()
                seenBody = req.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val revoker = GoogleOAuthTokenRevoker(okClient)
        assertTrue(revoker.revoke("ya29.revoke_me"))
        assertEquals("https://oauth2.googleapis.com/revoke", seenUrl)
        assertEquals("token=ya29.revoke_me", seenBody)
        assertFalse(revoker.revoke("   "))
    }

    private class RecordingAuthClient(
        private val authorizeResponses: ArrayDeque<PlatformDriveAuthResult> = ArrayDeque(),
        private val activityResult: PlatformDriveAuthResult = PlatformDriveAuthResult.Cancelled
    ) : DriveAuthorizationClient {
        val authorizeCalls = mutableListOf<String?>()
        val clearedTokens = mutableListOf<String>()

        override suspend fun authorize(accountEmail: String?): PlatformDriveAuthResult {
            authorizeCalls.add(accountEmail)
            return if (authorizeResponses.isNotEmpty()) authorizeResponses.removeFirst()
            else PlatformDriveAuthResult.Cancelled
        }

        override fun parseActivityResult(resultCode: Int, data: Intent?): PlatformDriveAuthResult =
            activityResult

        override suspend fun clearCachedToken(accessToken: String) {
            clearedTokens.add(accessToken)
        }
    }

    private class RecordingApiClient(
        private val profile: DriveAccount? = null,
        private val failUnauthorizedOnToken: String? = null,
        private val folders: List<DriveFileItem> = emptyList(),
        private val files: List<DriveFileItem> = emptyList(),
        private val downloadedBytes: ByteArray? = null
    ) : DriveApiClient {
        val foldersTokensSeen = mutableListOf<String>()

        override suspend fun fetchUserProfile(accessToken: String): DriveAccount? {
            if (accessToken == failUnauthorizedOnToken) {
                throw DriveUnauthorizedException("401 Unauthorized")
            }
            return profile
        }

        override suspend fun listFolders(
            accessToken: String,
            parentId: String,
            searchName: String?
        ): List<DriveFileItem> {
            foldersTokensSeen.add(accessToken)
            if (accessToken == failUnauthorizedOnToken) {
                throw DriveUnauthorizedException("401 Unauthorized")
            }
            return folders
        }

        override suspend fun listFiles(accessToken: String, folderId: String): List<DriveFileItem> {
            if (accessToken == failUnauthorizedOnToken) {
                throw DriveUnauthorizedException("401 Unauthorized")
            }
            return files
        }

        override suspend fun downloadFileBytes(accessToken: String, fileId: String): ByteArray? {
            if (accessToken == failUnauthorizedOnToken) {
                throw DriveUnauthorizedException("401 Unauthorized")
            }
            return downloadedBytes
        }
    }

    private class RecordingTokenRevoker(
        private val shouldThrow: Boolean = false
    ) : DriveTokenRevoker {
        val revokedTokens = mutableListOf<String>()

        override suspend fun revoke(accessToken: String): Boolean {
            revokedTokens.add(accessToken)
            if (shouldThrow) throw IllegalStateException("Offline")
            return true
        }
    }
}
