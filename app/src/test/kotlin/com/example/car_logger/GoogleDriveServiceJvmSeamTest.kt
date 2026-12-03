package com.example.car_logger

import android.app.Activity
import android.content.Intent
import com.example.car_logger.services.DriveAccount
import com.example.car_logger.services.DriveAuthState
import com.example.car_logger.services.DriveAuthorizationRequestResult
import com.example.car_logger.services.DriveFileItem
import com.example.car_logger.services.GoogleDriveService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleDriveServiceJvmSeamTest {

    @Test
    fun internalConstructorInstantiatesOnPureJvmWithoutPlayServices() {
        val service = GoogleDriveService()
        assertNull(service.currentUser.value)
        assertEquals(DriveAuthState.Disconnected, service.authState.value)

        val account = DriveAccount(email = "driver@example.com", displayName = "Driver")
        val connected = GoogleDriveService(initialUser = account)
        assertEquals(account, connected.currentUser.value)
        assertEquals(DriveAuthState.Connected(account), connected.authState.value)
    }

    @Test
    fun authorizationAndDisconnectReturnSafeDefaultsWithoutPlatformClient() = runTest {
        val service = GoogleDriveService()
        val authRes = service.requestAuthorization()
        assertTrue(authRes is DriveAuthorizationRequestResult.Failed)
        assertEquals(
            DriveAuthorizationRequestResult.Cancelled,
            service.handleAuthorizationActivityResult(Activity.RESULT_CANCELED, null)
        )
        assertEquals(DriveAuthState.Disconnected, service.restoreAuthorizationSilently())

        service.disconnect()
        assertNull(service.currentUser.value)
        assertEquals(DriveAuthState.Disconnected, service.authState.value)
    }

    @Test
    fun listFoldersListFilesAndDownloadFileBytesReturnSafeDefaultsWithoutToken() = runTest {
        val service = GoogleDriveService()
        assertTrue(service.listFolders().isEmpty())
        assertTrue(service.listFolders(parentId = "folder-1", searchName = "Receipts").isEmpty())
        assertTrue(service.listFiles("folder-1").isEmpty())
        assertNull(service.downloadFileBytes("file-1"))
    }

    @Test
    fun openClassSeamSupportsPureJvmFakeSubclass() = runTest {
        val expectedFolder = DriveFileItem(
            id = "folder-42",
            name = "Blazer EV Receipts",
            mimeType = "application/vnd.google-apps.folder",
            isFolder = true
        )
        val expectedFile = DriveFileItem(
            id = "file-99",
            name = "2026-03-10_Tire_Rotation.pdf",
            mimeType = "application/pdf",
            size = 1024L,
            isFolder = false
        )
        val expectedBytes = byteArrayOf(1, 2, 3, 4)

        var disconnectCalled = false
        val fakeService: GoogleDriveService = object : GoogleDriveService() {
            override suspend fun disconnect() {
                disconnectCalled = true
                super.disconnect()
            }

            override suspend fun listFolders(parentId: String, searchName: String?): List<DriveFileItem> =
                listOf(expectedFolder)

            override suspend fun listFiles(folderId: String): List<DriveFileItem> =
                if (folderId == expectedFolder.id) listOf(expectedFile) else emptyList()

            override suspend fun downloadFileBytes(fileId: String): ByteArray? =
                if (fileId == expectedFile.id) expectedBytes else null
        }

        assertEquals(listOf(expectedFolder), fakeService.listFolders())
        assertEquals(listOf(expectedFile), fakeService.listFiles("folder-42"))
        assertArrayEquals(expectedBytes, fakeService.downloadFileBytes("file-99"))
        fakeService.disconnect()
        assertTrue(disconnectCalled)
    }
}
