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
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.PlatformDriveAuthResult
import com.example.car_logger.ui.screens.home.tabs.settings.formatGoogleDriveSettingsSubtitle
import com.example.car_logger.ui.screens.vehicledetails.tabs.formatGloveboxDriveAccountLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GoogleDriveAuthorizationTest {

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
                produceFile = { File(tempFolder.newFolder(folderName), "drive_prefs.preferences_pb") }
            )
            block(PreferencesManager(dataStore, AesGcmSecretCipher.createInMemory()))
        } finally {
            scope.cancel()
        }
    }

    private fun newTestIntentSender(): IntentSender =
        IntentSender::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()

    @Test
    fun `direct authorization fetches profile, persists account email, and updates connected state`() =
        withTestPreferences("drive_direct_auth") { prefs ->
            val authClient = FakeDriveAuthClient(
                authorizeResult = PlatformDriveAuthResult.Authorized(accessToken = "ya29.direct_token")
            )
            val apiClient = FakeDriveApiClient(
                profile = DriveAccount(email = "driver@example.com", displayName = "Test Driver")
            )
            val service = GoogleDriveService(authClient, apiClient, prefs)

            val result = service.requestAuthorization()

            assertTrue(result is DriveAuthorizationRequestResult.Authorized)
            val account = (result as DriveAuthorizationRequestResult.Authorized).account
            assertEquals("driver@example.com", account.email)
            assertEquals("Test Driver", account.displayName)
            assertEquals(account, service.currentUser.value)
            assertEquals(DriveAuthState.Connected(account), service.authState.value)
            assertEquals("driver@example.com", prefs.getDriveAccountEmail())
            assertEquals("Test Driver", prefs.getDriveAccountName())
            assertEquals("ya29.direct_token", apiClient.lastProfileToken)
        }

    @Test
    fun `interactive consent flow returns IntentSender and completes on activity result`() =
        withTestPreferences("drive_consent_flow") { prefs ->
            val sender = newTestIntentSender()
            val authClient = FakeDriveAuthClient(
                authorizeResult = PlatformDriveAuthResult.NeedsResolution(sender),
                activityResult = PlatformDriveAuthResult.Authorized(accessToken = "ya29.consented_token")
            )
            val apiClient = FakeDriveApiClient(
                profile = DriveAccount(email = "consent@example.com", displayName = "Consented User")
            )
            val service = GoogleDriveService(authClient, apiClient, prefs)

            val initial = service.requestAuthorization()
            assertTrue(initial is DriveAuthorizationRequestResult.ResolutionRequired)
            assertSame(sender, (initial as DriveAuthorizationRequestResult.ResolutionRequired).intentSender)
            assertNull(service.currentUser.value)
            assertEquals(DriveAuthState.Disconnected, service.authState.value)

            val completed = service.handleAuthorizationActivityResult(Activity.RESULT_OK, Intent())
            assertTrue(completed is DriveAuthorizationRequestResult.Authorized)
            val account = (completed as DriveAuthorizationRequestResult.Authorized).account
            assertEquals("consent@example.com", account.email)
            assertEquals(account, service.currentUser.value)
            assertEquals(DriveAuthState.Connected(account), service.authState.value)
            assertEquals("consent@example.com", prefs.getDriveAccountEmail())
        }

    @Test
    fun `cancelled and failed authorization leave state disconnected without crashing`() =
        withTestPreferences("drive_cancel_fail") { prefs ->
            val authClient = FakeDriveAuthClient(
                authorizeResult = PlatformDriveAuthResult.Failed("Play Services unavailable"),
                activityResult = PlatformDriveAuthResult.Cancelled
            )
            val service = GoogleDriveService(authClient, FakeDriveApiClient(), prefs)

            val failed = service.requestAuthorization()
            assertTrue(failed is DriveAuthorizationRequestResult.Failed)
            assertNull(service.currentUser.value)
            assertEquals(DriveAuthState.Disconnected, service.authState.value)

            val cancelled = service.handleAuthorizationActivityResult(Activity.RESULT_CANCELED, null)
            assertEquals(DriveAuthorizationRequestResult.Cancelled, cancelled)
            assertNull(service.currentUser.value)
            assertEquals(DriveAuthState.Disconnected, service.authState.value)
        }

    @Test
    fun `profile fetch failure still connects with fallback account email`() =
        withTestPreferences("drive_profile_fallback") { prefs ->
            prefs.setDriveAccount("saved@example.com", "Saved User")
            val authClient = FakeDriveAuthClient(
                authorizeResult = PlatformDriveAuthResult.Authorized(accessToken = "ya29.token")
            )
            val apiClient = FakeDriveApiClient(profile = null)
            val service = GoogleDriveService(authClient, apiClient, prefs)

            val result = service.requestAuthorization()
            assertTrue(result is DriveAuthorizationRequestResult.Authorized)
            val account = (result as DriveAuthorizationRequestResult.Authorized).account
            assertEquals("saved@example.com", account.email)
            assertEquals(account, service.currentUser.value)
        }

    @Test
    fun `Drive folder browsing, file listing, and attachment downloads use authorized OAuth token`() =
        withTestPreferences("drive_operations") { prefs ->
            val authClient = FakeDriveAuthClient(
                authorizeResult = PlatformDriveAuthResult.Authorized(accessToken = "ya29.drive_ops_token")
            )
            val expectedFolders = listOf(
                DriveFileItem(id = "fld_1", name = "Miata Receipts", mimeType = "application/vnd.google-apps.folder", isFolder = true)
            )
            val expectedFiles = listOf(
                DriveFileItem(id = "file_1", name = "2025-02-01_Oil_Change.pdf", mimeType = "application/pdf", size = 1024L, isFolder = false)
            )
            val expectedBytes = byteArrayOf(0x25, 0x50, 0x44, 0x46)
            val apiClient = FakeDriveApiClient(
                profile = DriveAccount("owner@example.com"),
                folders = expectedFolders,
                files = expectedFiles,
                downloadedBytes = expectedBytes
            )
            val service = GoogleDriveService(authClient, apiClient, prefs)

            // Disconnected returns empty / null safely
            assertTrue(service.listFolders().isEmpty())
            assertTrue(service.listFiles("fld_1").isEmpty())
            assertNull(service.downloadFileBytes("file_1"))

            // Authorize and verify Drive operations receive the OAuth access token
            service.requestAuthorization()
            val folders = service.listFolders(parentId = "root", searchName = "Miata")
            val files = service.listFiles("fld_1")
            val bytes = service.downloadFileBytes("file_1")

            assertEquals(expectedFolders, folders)
            assertEquals(expectedFiles, files)
            assertArrayEquals(expectedBytes, bytes)
            assertEquals("ya29.drive_ops_token", apiClient.lastFoldersToken)
            assertEquals("ya29.drive_ops_token", apiClient.lastFilesToken)
            assertEquals("ya29.drive_ops_token", apiClient.lastDownloadToken)
        }

    @Test
    fun `Settings and Glovebox connected state helpers display account email and status`() {
        val account = DriveAccount(email = "garage@example.com", displayName = "Garage Owner")

        assertEquals(
            "Back up and import service receipts",
            formatGoogleDriveSettingsSubtitle(DriveAuthState.Disconnected, null)
        )
        assertEquals(
            "garage@example.com",
            formatGoogleDriveSettingsSubtitle(DriveAuthState.Connected(account), account)
        )

        assertNull(formatGloveboxDriveAccountLabel(DriveAuthState.Disconnected, null))
        assertEquals(
            "Connected as garage@example.com",
            formatGloveboxDriveAccountLabel(DriveAuthState.Connected(account), account)
        )
    }

    private class FakeDriveAuthClient(
        var authorizeResult: PlatformDriveAuthResult = PlatformDriveAuthResult.Cancelled,
        var activityResult: PlatformDriveAuthResult = PlatformDriveAuthResult.Cancelled
    ) : DriveAuthorizationClient {
        override suspend fun authorize(accountEmail: String?): PlatformDriveAuthResult = authorizeResult
        override fun parseActivityResult(resultCode: Int, data: Intent?): PlatformDriveAuthResult = activityResult
    }

    private class FakeDriveApiClient(
        private val profile: DriveAccount? = null,
        private val folders: List<DriveFileItem> = emptyList(),
        private val files: List<DriveFileItem> = emptyList(),
        private val downloadedBytes: ByteArray? = null
    ) : DriveApiClient {
        var lastProfileToken: String? = null
        var lastFoldersToken: String? = null
        var lastFilesToken: String? = null
        var lastDownloadToken: String? = null

        override suspend fun fetchUserProfile(accessToken: String): DriveAccount? {
            lastProfileToken = accessToken
            return profile
        }

        override suspend fun listFolders(
            accessToken: String,
            parentId: String,
            searchName: String?
        ): List<DriveFileItem> {
            lastFoldersToken = accessToken
            return folders
        }

        override suspend fun listFiles(accessToken: String, folderId: String): List<DriveFileItem> {
            lastFilesToken = accessToken
            return files
        }

        override suspend fun downloadFileBytes(accessToken: String, fileId: String): ByteArray? {
            lastDownloadToken = accessToken
            return downloadedBytes
        }
    }
}
