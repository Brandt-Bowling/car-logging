package com.example.car_logger.data.local

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

class LocalReceiptAttachmentRepository internal constructor(
    private val receiptsDir: File,
    private val uriContentReader: UriContentReader
) {
    constructor(
        context: Context,
        uriContentReader: UriContentReader = AndroidUriContentReader(context.applicationContext ?: context)
    ) : this(
        receiptsDir = File((context.applicationContext ?: context).filesDir, DIR_NAME),
        uriContentReader = uriContentReader
    )

    companion object {
        internal const val DIR_NAME = "receipt_attachments"

        private fun sanitizePrefix(prefix: String): String =
            prefix.replace(Regex("[^a-zA-Z0-9_-]+"), "_")
                .trim('_')
                .ifEmpty { "receipt" }

        private fun inferExtension(fileName: String?, mimeType: String?): String {
            val normalizedMime = mimeType?.trim()?.lowercase(Locale.US)
            when (normalizedMime) {
                "application/pdf" -> return "pdf"
                "image/png" -> return "png"
                "image/webp" -> return "webp"
                "image/jpeg", "image/jpg" -> return "jpg"
            }
            val cleanedName = fileName?.trim()
                ?.substringBefore('?')
                ?.substringBefore('#')
                ?.lowercase(Locale.US)
                ?: ""
            return when {
                cleanedName.endsWith(".pdf") -> "pdf"
                cleanedName.endsWith(".png") -> "png"
                cleanedName.endsWith(".webp") -> "webp"
                cleanedName.endsWith(".jpg") || cleanedName.endsWith(".jpeg") -> "jpg"
                else -> "bin"
            }
        }
    }

    private fun ensureReceiptsDir(): File {
        if (!receiptsDir.exists()) {
            receiptsDir.mkdirs()
        }
        return receiptsDir
    }

    suspend fun saveReceiptFromUri(prefix: String, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val fileName = uriContentReader.resolveFileName(uri) ?: "receipt"
            val mimeType = uriContentReader.resolveMimeType(uri, fileName)
            val bytes = uriContentReader.readBytes(uri)
                ?.takeIf { it.isNotEmpty() }
                ?: return@withContext Result.failure(
                    IllegalStateException("Could not open or read attachment from URI")
                )
            saveReceiptBytes(prefix = prefix, bytes = bytes, fileName = fileName, mimeType = mimeType)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveReceiptBytes(
        prefix: String,
        bytes: ByteArray,
        fileName: String?,
        mimeType: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Attachment bytes are empty"))
            }
            val dir = ensureReceiptsDir()
            val safePrefix = sanitizePrefix(prefix)
            val ext = inferExtension(fileName, mimeType)
            val outFile = File(dir, "${safePrefix}_${UUID.randomUUID()}.$ext")
            outFile.writeBytes(bytes)
            Result.success(outFile.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteReceipt(path: String?): Boolean = withContext(Dispatchers.IO) {
        val trimmed = path?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext false
        try {
            val dirCanonical = receiptsDir.canonicalFile
            val targetCanonical = File(trimmed).canonicalFile
            if (!targetCanonical.toPath().startsWith(dirCanonical.toPath()) ||
                targetCanonical == dirCanonical ||
                !targetCanonical.isFile
            ) {
                return@withContext false
            }
            targetCanonical.delete()
        } catch (_: Exception) {
            false
        }
    }
}
