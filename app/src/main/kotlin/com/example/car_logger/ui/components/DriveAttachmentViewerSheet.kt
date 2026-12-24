package com.example.car_logger.ui.components

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.car_logger.services.GoogleDriveService
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveAttachmentViewerSheet(
    sheetState: SheetState,
    recordTitle: String,
    driveFileId: String?,
    receiptUrl: String?,
    googleDriveService: GoogleDriveService,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    localReceiptPath: String? = null
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(!localReceiptPath.isNullOrBlank() || !driveFileId.isNullOrBlank()) }
    var fileBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pdfBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(localReceiptPath, driveFileId) {
        fileBytes = null
        pdfBitmap = null
        errorMessage = null

        val bytes: ByteArray? = when {
            !localReceiptPath.isNullOrBlank() -> {
                isLoading = true
                withContext(Dispatchers.IO) {
                    val localFile = File(localReceiptPath)
                    if (localFile.isFile && localFile.canRead()) localFile.readBytes() else null
                }
            }
            !driveFileId.isNullOrBlank() -> {
                isLoading = true
                googleDriveService.downloadFileBytes(driveFileId)
            }
            else -> null
        }

        if (!localReceiptPath.isNullOrBlank() || !driveFileId.isNullOrBlank()) {
            fileBytes = bytes
            if (bytes != null) {
                val isPdf = (
                    bytes.size >= 4 &&
                        bytes[0] == 0x25.toByte() &&
                        bytes[1] == 0x50.toByte() &&
                        bytes[2] == 0x44.toByte() &&
                        bytes[3] == 0x46.toByte()
                    ) ||
                    localReceiptPath?.endsWith(".pdf", ignoreCase = true) == true
                if (isPdf) {
                    withContext(Dispatchers.IO) {
                        var tempFile: File? = null
                        try {
                            val pdfFile = if (!localReceiptPath.isNullOrBlank()) {
                                File(localReceiptPath)
                            } else {
                                File(context.cacheDir, "preview_$driveFileId.pdf").also {
                                    tempFile = it
                                    FileOutputStream(it).use { out -> out.write(bytes) }
                                }
                            }
                            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                                PdfRenderer(pfd).use { renderer ->
                                    if (renderer.pageCount > 0) {
                                        renderer.openPage(0).use { page ->
                                            val bitmap = Bitmap.createBitmap(
                                                page.width * 2,
                                                page.height * 2,
                                                Bitmap.Config.ARGB_8888
                                            )
                                            page.render(
                                                bitmap,
                                                null,
                                                null,
                                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                            )
                                            pdfBitmap = bitmap
                                        }
                                    }
                                }
                            }
                        } catch (_: Exception) {
                            errorMessage = "Couldn't preview PDF"
                        } finally {
                            tempFile?.delete()
                        }
                    }
                }
            } else {
                errorMessage = if (!localReceiptPath.isNullOrBlank()) {
                    "Local receipt file not found"
                } else {
                    "Couldn't load file from Google Drive"
                }
            }
            isLoading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = recordTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                pdfBitmap != null -> {
                    Image(
                        bitmap = pdfBitmap!!.asImageBitmap(),
                        contentDescription = "PDF preview",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = ContentScale.FillWidth
                    )
                }
                !receiptUrl.isNullOrBlank() -> {
                    AsyncImage(
                        model = receiptUrl,
                        contentDescription = "Receipt image",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = ContentScale.FillWidth
                    )
                }
                fileBytes != null -> {
                    // Try decoding image bytes
                    val bmp = remember(fileBytes) {
                        android.graphics.BitmapFactory.decodeByteArray(fileBytes, 0, fileBytes!!.size)
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Attachment image",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.FillWidth
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(48.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Preview unavailable", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                else -> {
                    Text(
                        text = errorMessage ?: "Preview unavailable",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (!driveFileId.isNullOrBlank()) {
                FilledTonalButton(
                    onClick = {
                        val webLink = "https://drive.google.com/file/d/$driveFileId/view"
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(webLink))
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open in Google Drive")
                }
            }
        }
    }
}
