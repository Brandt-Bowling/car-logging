package com.example.car_logger.ui.components

import android.content.IntentSender
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.car_logger.services.DriveAuthorizationRequestResult
import com.example.car_logger.services.GoogleDriveService
import kotlinx.coroutines.launch

/**
 * Creates a reusable Drive consent launcher that handles `AuthorizationClient` IntentSender flows
 * and surfaces failure toasts consistently across Settings and Glovebox.
 */
@Composable
fun rememberDriveConsentLauncher(
    googleDriveService: GoogleDriveService
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val intentSenderLauncher: ManagedActivityResultLauncher<IntentSenderRequest, ActivityResult> =
        rememberLauncherForActivityResult(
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

    return {
        val pendingSender: IntentSender? =
            (googleDriveService.authState.value as? com.example.car_logger.services.DriveAuthState.ReauthorizationRequired)?.intentSender
        if (pendingSender != null) {
            intentSenderLauncher.launch(IntentSenderRequest.Builder(pendingSender).build())
        } else {
            coroutineScope.launch {
                when (val authResult = googleDriveService.requestAuthorization()) {
                    is DriveAuthorizationRequestResult.ResolutionRequired -> {
                        intentSenderLauncher.launch(IntentSenderRequest.Builder(authResult.intentSender).build())
                    }
                    is DriveAuthorizationRequestResult.Failed -> {
                        Toast.makeText(context, authResult.message, Toast.LENGTH_LONG).show()
                    }
                    else -> Unit
                }
            }
        }
    }
}
