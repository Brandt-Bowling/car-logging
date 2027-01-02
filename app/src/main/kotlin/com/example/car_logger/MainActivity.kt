package com.example.car_logger

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.di.AppViewModelFactories
import com.example.car_logger.ui.components.DriveAttachmentViewerSheet
import com.example.car_logger.ui.components.VehicleContainerTransformHost
import com.example.car_logger.ui.components.rememberAppModalSheetState
import com.example.car_logger.ui.screens.addcar.AddCarModalSheet
import com.example.car_logger.ui.screens.addcar.AddCarViewModel
import com.example.car_logger.ui.screens.dialogs.FuelFillUpSheet
import com.example.car_logger.ui.screens.dialogs.MaintenanceRecordDialog
import com.example.car_logger.ui.screens.home.HomeScreen
import com.example.car_logger.ui.screens.home.HomeViewModel
import com.example.car_logger.ui.screens.home.tabs.SettingsTab
import com.example.car_logger.ui.screens.home.tabs.VehicleCard
import com.example.car_logger.ui.screens.home.tabs.settings.SettingsViewModel
import com.example.car_logger.ui.screens.vehicledetails.VehicleDetailsScreen
import com.example.car_logger.ui.screens.vehicledetails.VehicleDetailsViewModel
import com.example.car_logger.ui.theme.CarLoggerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val appContainer get() = (application as CarLoggerApplication).container

    private val homeViewModel: HomeViewModel by viewModels {
        AppViewModelFactories.home(appContainer)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { uri ->
            if (uri.scheme == "carlogger" && uri.host == "oauth") {
                homeViewModel.handleOAuthCallback(uri)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        intent?.data?.let { uri ->
            if (uri.scheme == "carlogger" && uri.host == "oauth") {
                homeViewModel.handleOAuthCallback(uri)
            }
        }

        setContent {
            CarLoggerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground
                ) {
                    val coroutineScope = rememberCoroutineScope()
                    val cars by homeViewModel.cars.collectAsStateWithLifecycle()
                    val settingsViewModel: SettingsViewModel = viewModel(
                        factory = AppViewModelFactories.settings(appContainer)
                    )

                    val pendingToasts by homeViewModel.pendingToasts.collectAsStateWithLifecycle()
                    val nextToast = pendingToasts.firstOrNull()
                    LaunchedEffect(homeViewModel, nextToast?.id) {
                        val toast = nextToast ?: return@LaunchedEffect
                        try {
                            Toast.makeText(this@MainActivity, toast.message, Toast.LENGTH_LONG).show()
                        } finally {
                            homeViewModel.consumeToast(toast.id)
                        }
                    }

                    // Modal state holders
                    var showAddCarSheet by remember { mutableStateOf(false) }
                    val addCarSheetState = rememberAppModalSheetState(skipPartiallyExpanded = true)

                    var activeRecordForDialog by remember { mutableStateOf<MaintenanceRecord?>(null) }
                    var showRecordDialog by remember { mutableStateOf(false) }
                    var targetCarIdForRecord by remember { mutableStateOf<String?>(null) }
                    val pendingScannedServiceDraft by homeViewModel.pendingScannedServiceDraft.collectAsStateWithLifecycle()
                    val fuelFillUpSheetState by homeViewModel.fuelFillUpSheetState.collectAsStateWithLifecycle()

                    var activeAttachment by remember { mutableStateOf<AttachmentPreviewTarget?>(null) }
                    val attachmentSheetState = rememberAppModalSheetState(skipPartiallyExpanded = true)

                    VehicleContainerTransformHost(
                        cars = cars,
                        isPredictiveBackEnabled = !showRecordDialog &&
                            pendingScannedServiceDraft == null &&
                            fuelFillUpSheetState == null &&
                            activeAttachment == null &&
                            !showAddCarSheet,
                        modifier = Modifier.fillMaxSize(),
                        homeContent = { boundsRegistry, onOpenCar ->
                            HomeScreen(
                                viewModel = homeViewModel,
                                onNavigateToCarDetails = onOpenCar,
                                onOpenAddCarSheet = { showAddCarSheet = true },
                                onOpenAddRecordDialog = { carId ->
                                    targetCarIdForRecord = carId
                                    activeRecordForDialog = null
                                    showRecordDialog = true
                                },
                                onOpenRecordDialog = { record ->
                                    targetCarIdForRecord = record.carId
                                    activeRecordForDialog = record
                                    showRecordDialog = true
                                },
                                onOpenAttachmentViewer = { record ->
                                    activeAttachment = AttachmentPreviewTarget.fromRecord(record)
                                },
                                settingsContent = {
                                    SettingsTab(viewModel = settingsViewModel)
                                },
                                cardBoundsRegistry = boundsRegistry,
                                onOpenFuelAttachmentViewer = { fillUp ->
                                    activeAttachment = AttachmentPreviewTarget.fromFuelFillUp(fillUp)
                                },
                                onOpenTireAttachmentViewer = { tire ->
                                    activeAttachment = AttachmentPreviewTarget.fromTire(tire)
                                }
                            )
                        },
                        cardPreviewContent = { previewCar ->
                            VehicleCard(
                                car = previewCar,
                                onClick = {},
                                onToggleArchive = {},
                                onDelete = {},
                                modifier = Modifier.fillMaxSize()
                            )
                        },
                        detailContent = { carId, initialCar, onNavigateBack ->
                            val detailsViewModel: VehicleDetailsViewModel = viewModel(
                                factory = AppViewModelFactories.vehicleDetails(appContainer, carId, initialCar)
                            )

                            VehicleDetailsScreen(
                                viewModel = detailsViewModel,
                                onNavigateBack = onNavigateBack,
                                onOpenAddRecordDialog = { targetId ->
                                    targetCarIdForRecord = targetId
                                    activeRecordForDialog = null
                                    showRecordDialog = true
                                },
                                onOpenRecordDialog = { record ->
                                    targetCarIdForRecord = record.carId
                                    activeRecordForDialog = record
                                    showRecordDialog = true
                                },
                                onOpenAttachmentViewer = { record ->
                                    activeAttachment = AttachmentPreviewTarget.fromRecord(record)
                                },
                                onOpenLogFuelDialog = { targetId ->
                                    homeViewModel.openManualFuelFillUpSheet(targetId)
                                },
                                onOpenFuelFillUpSheet = homeViewModel::openEditFuelFillUpSheet,
                                onOpenFuelAttachmentViewer = { fillUp ->
                                    activeAttachment = AttachmentPreviewTarget.fromFuelFillUp(fillUp)
                                },
                                onOpenTireAttachmentViewer = { tire ->
                                    activeAttachment = AttachmentPreviewTarget.fromTire(tire)
                                }
                            )
                        }
                    )

                    // Add Car Modal Sheet
                    if (showAddCarSheet) {
                        val addCarViewModel: AddCarViewModel = viewModel(
                            factory = AppViewModelFactories.addCar(appContainer)
                        )
                        AddCarModalSheet(
                            sheetState = addCarSheetState,
                            viewModel = addCarViewModel,
                            onDismissRequest = {
                                coroutineScope.launch {
                                    addCarSheetState.hide()
                                    showAddCarSheet = false
                                }
                            },
                            onCarAdded = { newCar ->
                                homeViewModel.addCar(newCar)
                                coroutineScope.launch {
                                    addCarSheetState.hide()
                                    showAddCarSheet = false
                                }
                            }
                        )
                    }

                    // Add / Edit Service Record Dialog (manual or Smart Document Scan draft)
                    val scannedDraft = pendingScannedServiceDraft?.draft
                    if (showRecordDialog || scannedDraft != null) {
                        val isFromScan = scannedDraft != null && !showRecordDialog
                        MaintenanceRecordDialog(
                            cars = cars,
                            initialCarId = scannedDraft?.carId ?: targetCarIdForRecord,
                            record = if (isFromScan) null else activeRecordForDialog,
                            initialDraft = if (isFromScan) scannedDraft else null,
                            onDismissRequest = {
                                if (isFromScan) {
                                    homeViewModel.dismissPendingServiceDraft()
                                } else {
                                    showRecordDialog = false
                                    activeRecordForDialog = null
                                }
                            },
                            onSave = { record ->
                                if (isFromScan) {
                                    homeViewModel.saveScannedServiceRecord(record)
                                } else {
                                    homeViewModel.addMaintenanceRecord(record)
                                    showRecordDialog = false
                                    activeRecordForDialog = null
                                }
                            },
                            onDelete = if (isFromScan) {
                                null
                            } else {
                                { recordId ->
                                    homeViewModel.deleteMaintenanceRecord(recordId)
                                    showRecordDialog = false
                                    activeRecordForDialog = null
                                }
                            }
                        )
                    }

                    // Add / Edit Fuel Fill-Up Sheet (manual or Smart Document Scan draft)
                    fuelFillUpSheetState?.let { sheet ->
                        FuelFillUpSheet(
                            cars = cars,
                            onDismiss = homeViewModel::dismissFuelFillUpSheet,
                            onSave = homeViewModel::saveFuelFillUp,
                            editingFillUp = sheet.editingFillUp,
                            initialDraft = sheet.draft,
                            initialCarId = sheet.initialCarId,
                            attachmentPath = sheet.attachmentPath,
                            onAttachReceiptUri = homeViewModel::attachReceiptToOpenFuelSheet,
                            onRemoveAttachment = homeViewModel::removeAttachmentFromOpenFuelSheet,
                            onDelete = if (sheet.editingFillUp != null) homeViewModel::deleteFuelFillUp else null,
                            onPreviewAttachment = { path ->
                                activeAttachment = AttachmentPreviewTarget(
                                    title = "Fuel receipt",
                                    localReceiptPath = path
                                )
                            }
                        )
                    }

                    // Attachment Viewer Sheet (local receipts, Drive files, and URLs)
                    if (activeAttachment != null) {
                        val target = activeAttachment!!
                        DriveAttachmentViewerSheet(
                            sheetState = attachmentSheetState,
                            recordTitle = target.title,
                            driveFileId = target.driveFileId,
                            receiptUrl = target.receiptUrl,
                            googleDriveService = appContainer.googleDriveService,
                            onDismissRequest = {
                                coroutineScope.launch {
                                    attachmentSheetState.hide()
                                    activeAttachment = null
                                }
                            },
                            localReceiptPath = target.localReceiptPath
                        )
                    }
                }
            }
        }
    }
}

@Immutable
private data class AttachmentPreviewTarget(
    val title: String,
    val localReceiptPath: String? = null,
    val driveFileId: String? = null,
    val receiptUrl: String? = null
) {
    companion object {
        fun fromRecord(record: MaintenanceRecord): AttachmentPreviewTarget = AttachmentPreviewTarget(
            title = record.title,
            localReceiptPath = record.localReceiptPath,
            driveFileId = record.driveFileId,
            receiptUrl = record.receiptUrl
        )

        fun fromFuelFillUp(fillUp: FuelFillUp): AttachmentPreviewTarget = AttachmentPreviewTarget(
            title = fillUp.stationName?.takeIf { it.isNotBlank() }?.let { "$it receipt" } ?: "Fuel receipt",
            localReceiptPath = fillUp.localReceiptPath
        )

        fun fromTire(tire: Tire): AttachmentPreviewTarget = AttachmentPreviewTarget(
            title = "${tire.manufacturer} ${tire.model} receipt",
            receiptUrl = tire.receiptUrl
        )
    }
}
