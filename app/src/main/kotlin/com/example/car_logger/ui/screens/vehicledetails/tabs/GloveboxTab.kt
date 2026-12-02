package com.example.car_logger.ui.screens.vehicledetails.tabs

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.Glovebox
import com.example.car_logger.services.DriveAccount
import com.example.car_logger.services.DriveAuthState
import com.example.car_logger.services.DriveAuthorizationRequestResult
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.ui.theme.expressiveBounceClick
import com.example.car_logger.services.OdometerSyncService
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

@Composable
fun GloveboxTab(
    car: Car,
    glovebox: Glovebox?,
    googleDriveService: GoogleDriveService,
    isSyncingDrive: Boolean,
    onOpenFolderPicker: () -> Unit,
    onSyncDriveFolder: () -> Unit,
    onUpdateOdometer: (Int) -> Unit,
    onUpdateDocument: (registration: String?, insurance: String?, manual: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentUser by googleDriveService.currentUser.collectAsState()
    val driveAuthState by googleDriveService.authState.collectAsState()
    var showEditOdometerDialog by remember { mutableStateOf(false) }

    val driveReconnectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        coroutineScope.launch {
            val authResult = googleDriveService.handleAuthorizationActivityResult(
                resultCode = result.resultCode,
                data = result.data
            )
            if (authResult is DriveAuthorizationRequestResult.Failed) {
                Toast.makeText(context, authResult.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    // File pickers
    val regPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { onUpdateDocument(it.toString(), null, null) }
    }
    val insPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { onUpdateDocument(null, it.toString(), null) }
    }
    val manPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { onUpdateDocument(null, null, it.toString()) }
    }

    if (showEditOdometerDialog) {
        var tempOdo by remember { mutableStateOf((car.odometer ?: 0).toString()) }
        AlertDialog(
            onDismissRequest = { showEditOdometerDialog = false },
            title = { Text("Edit odometer") },
            text = {
                OutlinedTextField(
                    value = tempOdo,
                    onValueChange = { tempOdo = it },
                    label = { Text("Odometer (miles)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val num = tempOdo.toIntOrNull()
                        if (num != null && num >= 0) {
                            onUpdateOdometer(num)
                            showEditOdometerDialog = false
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditOdometerDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Vehicle Odometer Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Odometer", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val odoFormatted = if (car.odometer != null) {
                                "${NumberFormat.getNumberInstance(Locale.US).format(car.odometer)} miles"
                            } else {
                                "No mileage"
                            }
                            Text(odoFormatted, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            val syncRel = OdometerSyncService.formatRelativeTime(car.lastOdometerSyncTime)
                            if (syncRel != null) {
                                Text(
                                    text = "Synced $syncRel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    IconButton(onClick = { showEditOdometerDialog = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit odometer")
                    }
                }
            }
        }

        // Google Drive Sync Card (Per-Car)
        item {
            val isDriveConnected = driveAuthState is DriveAuthState.Connected || currentUser != null
            val reauthState = driveAuthState as? DriveAuthState.ReauthorizationRequired
            val accountLabel = formatGloveboxDriveAccountLabel(driveAuthState, currentUser)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isDriveConnected) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = when {
                                isDriveConnected -> MaterialTheme.colorScheme.primary
                                reauthState != null -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.outline
                            }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Google Drive sync", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (isDriveConnected) {
                        if (accountLabel != null) {
                            Text(
                                text = accountLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        val folderLabel = car.driveFolderName ?: "No folder selected"
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Folder: $folderLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = onOpenFolderPicker) {
                                Icon(Icons.Filled.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Choose folder")
                            }
                            if (!car.driveFolderId.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = onSyncDriveFolder,
                                    enabled = !isSyncingDrive
                                ) {
                                    Text(if (isSyncingDrive) "Syncing..." else "Sync now")
                                }
                            }
                        }
                    } else if (reauthState != null) {
                        Text(
                            text = accountLabel ?: reauthState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        FilledTonalButton(
                            onClick = {
                                val sender = reauthState.intentSender
                                if (sender != null) {
                                    driveReconnectLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                } else {
                                    coroutineScope.launch {
                                        when (val authResult = googleDriveService.requestAuthorization()) {
                                            is DriveAuthorizationRequestResult.ResolutionRequired -> {
                                                driveReconnectLauncher.launch(
                                                    IntentSenderRequest.Builder(authResult.intentSender).build()
                                                )
                                            }
                                            is DriveAuthorizationRequestResult.Failed -> {
                                                Toast.makeText(context, authResult.message, Toast.LENGTH_LONG).show()
                                            }
                                            else -> Unit
                                        }
                                    }
                                }
                            }
                        ) {
                            Text("Reconnect Google Drive")
                        }
                    } else {
                        Text(
                            text = "Sign in to Google Drive in Settings to import receipts automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Glovebox Documents Header
        item {
            Text(
                text = "Vehicle documents",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        // Registration Card
        item {
            DocumentCard(
                title = "Vehicle registration",
                icon = Icons.Filled.Description,
                documentUri = glovebox?.registrationUrl,
                onUploadClick = { regPicker.launch(arrayOf("application/pdf", "image/*")) },
                onViewClick = {
                    val uri = Uri.parse(glovebox!!.registrationUrl)
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(intent)
                }
            )
        }

        // Insurance Card
        item {
            DocumentCard(
                title = "Insurance card",
                icon = Icons.Filled.HealthAndSafety,
                documentUri = glovebox?.insuranceUrl,
                onUploadClick = { insPicker.launch(arrayOf("application/pdf", "image/*")) },
                onViewClick = {
                    val uri = Uri.parse(glovebox!!.insuranceUrl)
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(intent)
                }
            )
        }

        // Owner's Manual Card
        item {
            DocumentCard(
                title = "Owner's manual",
                icon = Icons.Filled.MenuBook,
                documentUri = glovebox?.manualUrl,
                onUploadClick = { manPicker.launch(arrayOf("application/pdf")) },
                onViewClick = {
                    val uri = Uri.parse(glovebox!!.manualUrl)
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(intent)
                }
            )
        }

        item {
            Spacer(modifier = Modifier.height(100.dp)) // Space for floating toolbar
        }
    }
}

@Composable
fun DocumentCard(
    title: String,
    icon: ImageVector,
    documentUri: String?,
    onUploadClick: () -> Unit,
    onViewClick: () -> Unit
) {
    val isPresent = !documentUri.isNullOrBlank()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .expressiveBounceClick(pressedScale = 0.98f),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isPresent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (isPresent) "Saved on device" else "Not added",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isPresent) {
                IconButton(onClick = onViewClick) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = "View", tint = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(onClick = onUploadClick) {
                Icon(Icons.Filled.UploadFile, contentDescription = "Upload document")
            }
        }
    }
}

internal fun formatGloveboxDriveAccountLabel(
    authState: DriveAuthState,
    currentUser: DriveAccount?
): String? = when (authState) {
    is DriveAuthState.Connected -> "Connected as ${authState.account.email}"
    is DriveAuthState.ReauthorizationRequired -> {
        val email = authState.account?.email ?: currentUser?.email
        if (!email.isNullOrBlank()) "Reconnect required ($email)" else "Reconnect required"
    }
    DriveAuthState.Disconnected -> currentUser?.email?.let { "Connected as $it" }
}
