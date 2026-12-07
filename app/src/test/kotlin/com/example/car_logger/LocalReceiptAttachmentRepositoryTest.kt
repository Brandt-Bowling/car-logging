package com.example.car_logger

import android.net.Uri
import android.net.testUri
import com.example.car_logger.data.local.LocalReceiptAttachmentRepository
import com.example.car_logger.data.local.UriContentReader
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class LocalReceiptAttachmentRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun saveReceiptFromUriCreatesDirectoryUsesSafeNamingAndCopiesBytes() = runTest {
        val receiptsDir = File(tempFolder.root, "nested/receipt_attachments")
        val uri = testUri("content://com.example.car_logger/docs/oil_change_invoice.pdf")
        val pdfBytes = "%PDF-1.4 sample receipt".toByteArray()
        val reader = FakeUriContentReader(
            bytesByUri = mapOf(uri.toString() to pdfBytes),
            mimeByUri = mapOf(uri.toString() to "application/pdf"),
            nameByUri = mapOf(uri.toString() to "../weird/invoice #1.pdf")
        )
        val repository = LocalReceiptAttachmentRepository(receiptsDir, reader)

        val result = repository.saveReceiptFromUri(prefix = "service/rec 1", uri = uri)

        assertTrue(result.isSuccess)
        val savedFile = File(result.getOrThrow())
        assertTrue(savedFile.exists())
        assertEquals(receiptsDir.canonicalPath, savedFile.parentFile?.canonicalPath)
        assertTrue(savedFile.name.startsWith("service_rec_1_"))
        assertTrue(savedFile.name.endsWith(".pdf"))
        assertArrayEquals(pdfBytes, savedFile.readBytes())
    }

    @Test
    fun saveReceiptFromUriFailsCleanlyWhenUriIsUnreadableOrEmpty() = runTest {
        val receiptsDir = tempFolder.newFolder("receipts_fail")
        val missingUri = testUri("content://com.example.car_logger/docs/missing.jpg")
        val emptyUri = testUri("content://com.example.car_logger/docs/empty.jpg")
        val throwingUri = testUri("content://com.example.car_logger/docs/broken.jpg")

        val missingRepo = LocalReceiptAttachmentRepository(
            receiptsDir,
            FakeUriContentReader(bytesByUri = emptyMap())
        )
        assertTrue(missingRepo.saveReceiptFromUri("scan", missingUri).isFailure)

        val emptyRepo = LocalReceiptAttachmentRepository(
            receiptsDir,
            FakeUriContentReader(bytesByUri = mapOf(emptyUri.toString() to byteArrayOf()))
        )
        assertTrue(emptyRepo.saveReceiptFromUri("scan", emptyUri).isFailure)

        val throwingRepo = LocalReceiptAttachmentRepository(
            receiptsDir,
            FakeUriContentReader(throwOnRead = IOException("Permission denied"))
        )
        val err = throwingRepo.saveReceiptFromUri("scan", throwingUri)
        assertTrue(err.isFailure)
        assertTrue(err.exceptionOrNull() is IOException)
        assertTrue(receiptsDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun deleteReceiptRemovesOnlyTargetedFileInsideRepositoryDir() = runTest {
        val receiptsDir = tempFolder.newFolder("receipts_delete")
        val outsideFile = File(tempFolder.root, "outside_secret.txt").apply {
            writeText("keep me")
        }
        val repo = LocalReceiptAttachmentRepository(receiptsDir, FakeUriContentReader())

        val firstPath = repo.saveReceiptBytes(
            prefix = "service",
            bytes = byteArrayOf(1, 2, 3),
            fileName = "receipt.png",
            mimeType = "image/png"
        ).getOrThrow()
        val secondPath = repo.saveReceiptBytes(
            prefix = "service",
            bytes = byteArrayOf(4, 5, 6),
            fileName = "receipt.jpg",
            mimeType = "image/jpeg"
        ).getOrThrow()

        assertTrue(File(firstPath).name.endsWith(".png"))
        assertTrue(File(secondPath).name.endsWith(".jpg"))

        assertTrue(repo.deleteReceipt(firstPath))
        assertFalse(File(firstPath).exists())
        assertTrue(File(secondPath).exists())
        assertArrayEquals(byteArrayOf(4, 5, 6), File(secondPath).readBytes())

        // Null/blank/non-existent/outside-directory paths are safe no-ops
        assertFalse(repo.deleteReceipt(null))
        assertFalse(repo.deleteReceipt("   "))
        assertFalse(repo.deleteReceipt(firstPath))
        assertFalse(repo.deleteReceipt(outsideFile.absolutePath))
        assertTrue(outsideFile.exists())
    }

    private class FakeUriContentReader(
        private val bytesByUri: Map<String, ByteArray> = emptyMap(),
        private val mimeByUri: Map<String, String> = emptyMap(),
        private val nameByUri: Map<String, String> = emptyMap(),
        private val throwOnRead: Throwable? = null
    ) : UriContentReader {
        override fun resolveFileName(uri: Uri): String? = nameByUri[uri.toString()] ?: uri.lastPathSegment
        override fun resolveMimeType(uri: Uri, fileName: String): String =
            mimeByUri[uri.toString()] ?: "image/jpeg"
        override fun readBytes(uri: Uri): ByteArray? {
            throwOnRead?.let { throw it }
            return bytesByUri[uri.toString()]
        }
    }
}
