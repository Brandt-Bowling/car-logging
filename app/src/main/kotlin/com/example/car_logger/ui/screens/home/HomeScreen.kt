package com.example.car_logger.ui.screens.home

import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.car_logger.data.insights.InsightsCalculationEngine
import com.example.car_logger.data.insights.InsightsUiState
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.services.ElectricityImportParser
import com.example.car_logger.ui.components.EnvelopedBodyCanvas
import com.example.car_logger.ui.components.GarageNavigationBar
import com.example.car_logger.ui.components.GarageNavigationTab
import com.example.car_logger.ui.components.SpeedDialFab
import com.example.car_logger.ui.components.VehicleCardBoundsRegistry
import com.example.car_logger.ui.screens.home.tabs.ActivityTab
import com.example.car_logger.ui.screens.home.tabs.GarageTab
import com.example.car_logger.ui.screens.home.tabs.InsightsTab
import com.example.car_logger.ui.screens.home.tabs.insights.ChargerUsageReviewSheet
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerUiState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsActions
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsElectricityImportState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsObservationWindowStripState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsOuterShellScopeStrip
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeHeaderResolver
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeHeaderState
import com.example.car_logger.ui.screens.home.tabs.insights.InsightsScopeStripCallbacks
import com.example.car_logger.ui.screens.home.tabs.insights.UtilityBillReviewSheet
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.ExpressiveThemeTokens
import kotlinx.coroutines.CancellationException
import java.io.File

@Immutable
private data class HomeTabFuelActions(
    val fuelFillUps: List<FuelFillUp>,
    val onOpenFuelFillUpSheet: (FuelFillUp) -> Unit,
    val onOpenFuelAttachmentViewer: (FuelFillUp) -> Unit
)

@Immutable
private data class HomeGarageActions(
    val onToggleArchive: (String) -> Unit,
    val onDeleteCar: (String) -> Unit,
    val onUpdateCar: (Car) -> Unit,
    val onGenerateAiImage: suspend (Car, String, String?, String?) -> Result<ByteArray>,
    val onSaveCustomImage: (Car, ByteArray) -> Unit,
    val onSaveImageFromUri: (Car, android.net.Uri) -> Unit,
    val onResetVehicleImage: (Car) -> Unit
)

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToCarDetails: (Car) -> Unit,
    onOpenAddCarSheet: () -> Unit,
    onOpenAddRecordDialog: (String?) -> Unit,
    onOpenRecordDialog: (MaintenanceRecord) -> Unit,
    onOpenAttachmentViewer: (MaintenanceRecord) -> Unit,
    settingsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    cardBoundsRegistry: VehicleCardBoundsRegistry? = null,
    onOpenFuelAttachmentViewer: (FuelFillUp) -> Unit = {}
) {
    val context = LocalContext.current
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val isSpeedDialOpen by viewModel.isSpeedDialOpen.collectAsStateWithLifecycle()
    val homeFabState by viewModel.homeFabState.collectAsStateWithLifecycle()
    val garageName by viewModel.garageName.collectAsStateWithLifecycle()
    val cars by viewModel.cars.collectAsStateWithLifecycle()
    val allRecords by viewModel.allRecords.collectAsStateWithLifecycle()
    val allFuelFillUps by viewModel.allFuelFillUps.collectAsStateWithLifecycle()
    val hasUrgentService by viewModel.hasUrgentService.collectAsStateWithLifecycle()
    val insightsUiState by viewModel.insightsUiState.collectAsStateWithLifecycle()
    val comparisonPickerState by viewModel.comparisonPickerState.collectAsStateWithLifecycle()
    val isScanningDocument by viewModel.isScanningDocument.collectAsStateWithLifecycle()
    val smartScanFallbackState by viewModel.smartScanFallbackState.collectAsStateWithLifecycle()
    val insightsImportState = InsightsElectricityImportState(
        selectedVenue = viewModel.insightsChargingVenue.collectAsStateWithLifecycle().value,
        isParsingElectricityFile = viewModel.isParsingElectricityFile.collectAsStateWithLifecycle().value,
        pendingUtilityBillDraft = viewModel.pendingUtilityBillDraft.collectAsStateWithLifecycle().value,
        showUtilityBillSheet = viewModel.showUtilityBillSheet.collectAsStateWithLifecycle().value,
        pendingChargerImport = viewModel.pendingChargerImport.collectAsStateWithLifecycle().value,
        showChargerUsageSheet = viewModel.showChargerUsageSheet.collectAsStateWithLifecycle().value
    )

    val billFilePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.parseUtilityBillUri(uri)
    }
    val chargerFilePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.parseChargerUsageUri(uri)
    }
    val scanFilePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.scanDocumentUri(uri)
    }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraCaptureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (captured && uri != null) {
            viewModel.scanDocumentUri(uri)
        }
    }

    val launchBillPicker = { billFilePickerLauncher.launch(arrayOf("application/pdf", "image/*")) }
    val launchChargerPicker = {
        chargerFilePickerLauncher.launch(
            arrayOf("text/csv", "text/comma-separated-values", "application/csv", "text/plain", "application/pdf", "image/*")
        )
    }
    val launchScanFilePicker = {
        scanFilePickerLauncher.launch(
            arrayOf("image/*", "application/pdf", "text/csv", "text/comma-separated-values", "application/csv", "text/plain")
        )
    }
    val launchScanCamera = {
        val dir = File(context.cacheDir, "camera_scans").apply { mkdirs() }
        val photoFile = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
        pendingCameraUri = uri
        cameraCaptureLauncher.launch(uri)
    }

    val insightsActions = remember(viewModel, launchChargerPicker) {
        buildInsightsActions(viewModel, onLaunchChargerPicker = launchChargerPicker)
    }
    val garageActions = remember(viewModel) { buildGarageActions(viewModel) }
    val scopeStripCallbacks = remember(viewModel) { buildScopeStripCallbacks(viewModel) }
    val outerStripState = rememberInsightsOuterStripState(
        currentTab = currentTab,
        cars = cars,
        insightsUiState = insightsUiState,
        callbacks = scopeStripCallbacks
    )

    var showRenameDialog by remember { mutableStateOf(false) }
    var showArchivedOnly by remember { mutableStateOf(false) }
    var showScanSourceChooser by remember { mutableStateOf(false) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }

    if (isSpeedDialOpen) {
        PredictiveBackHandler(enabled = true) { progressFlow ->
            try {
                progressFlow.collect { predictiveBackProgress = it.progress }
                viewModel.closeSpeedDial()
            } catch (_: CancellationException) {
                predictiveBackProgress = 0f
            } finally {
                predictiveBackProgress = 0f
            }
        }
    }

    if (showRenameDialog) {
        RenameGarageDialog(
            initialName = garageName,
            onSave = { viewModel.updateGarageName(it); showRenameDialog = false },
            onDismiss = { showRenameDialog = false }
        )
    }

    HomeScaffoldWithSpeedDial(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                HomeTopBar(
                    garageName = garageName,
                    currentTab = currentTab,
                    cars = cars,
                    showArchivedOnly = showArchivedOnly,
                    onRenameClick = { showRenameDialog = true },
                    onToggleShowArchived = { showArchivedOnly = !showArchivedOnly }
                )
                AnimatedVisibility(
                    visible = outerStripState.isVisible,
                    enter = expandVertically(animationSpec = ExpressiveMotionTokens.SpatialSizeSpring) +
                        fadeIn(animationSpec = ExpressiveMotionTokens.SpatialSpring),
                    exit = shrinkVertically(animationSpec = ExpressiveMotionTokens.SnappySizeSpring) +
                        fadeOut(animationSpec = ExpressiveMotionTokens.SnappySpring),
                    label = "insights_outer_scope_strip"
                ) {
                    InsightsOuterShellScopeStrip(
                        headerState = outerStripState.headerState,
                        activeCars = outerStripState.activeCars,
                        selectedCarId = insightsUiState.selectedCarId,
                        observationWindowState = outerStripState.observationWindowState,
                        callbacks = outerStripState.callbacks
                    )
                }
            }
        },
        bottomBar = {
            GarageNavigationBar(
                currentTab = currentTab,
                onTabSelected = viewModel::setTab,
                hasUrgentService = hasUrgentService
            )
        },
        scrim = {
            SpeedDialScrim(
                visible = isSpeedDialOpen,
                predictiveBackProgress = predictiveBackProgress,
                onDismiss = viewModel::closeSpeedDial
            )
        },
        floatingActionButton = {
            if (homeFabState.isVisible) {
                SpeedDialFab(
                    isOpen = isSpeedDialOpen,
                    actions = homeFabState.actions,
                    directPrimaryAction = homeFabState.directAddVehicleOnTap,
                    onPrimaryClick = {
                        if (homeFabState.directAddVehicleOnTap) {
                            onOpenAddCarSheet()
                        } else {
                            viewModel.toggleSpeedDial()
                        }
                    },
                    onActionClick = { action ->
                        viewModel.closeSpeedDial()
                        when (action) {
                            HomeFabAction.ADD_VEHICLE -> onOpenAddCarSheet()
                            HomeFabAction.LOG_CHARGING -> viewModel.openManualChargerUsageSheet()
                            HomeFabAction.LOG_SERVICE -> {
                                onOpenAddRecordDialog(cars.firstOrNull { !it.isArchived }?.id ?: cars.firstOrNull()?.id)
                            }
                            HomeFabAction.SCAN_DOCUMENT -> {
                                showScanSourceChooser = true
                            }
                            HomeFabAction.LOG_FUEL -> viewModel.openManualFuelFillUpSheet()
                        }
                    },
                    predictiveBackProgress = predictiveBackProgress
                )
            }
        }
    ) {
        EnvelopedBodyCanvas(modifier = Modifier.fillMaxSize()) {
            HomeTabContent(
                currentTab = currentTab,
                cars = cars,
                allRecords = allRecords,
                showArchivedOnly = showArchivedOnly,
                showMileageSplitCard = outerStripState.headerState.showMileageSplitCard,
                insightsUiState = insightsUiState,
                insightsImportState = insightsImportState,
                comparisonPickerState = comparisonPickerState,
                insightsActions = insightsActions,
                garageActions = garageActions,
                fuelActions = HomeTabFuelActions(
                    fuelFillUps = allFuelFillUps,
                    onOpenFuelFillUpSheet = viewModel::openEditFuelFillUpSheet,
                    onOpenFuelAttachmentViewer = onOpenFuelAttachmentViewer
                ),
                cardBoundsRegistry = cardBoundsRegistry,
                onNavigateToCarDetails = onNavigateToCarDetails,
                onOpenAddCarSheet = onOpenAddCarSheet,
                onOpenRecordDialog = onOpenRecordDialog,
                onOpenAttachmentViewer = onOpenAttachmentViewer,
                settingsContent = settingsContent
            )
        }
    }

    if (showScanSourceChooser) {
        SmartScanSourceChooserSheet(
            onTakePhoto = {
                showScanSourceChooser = false
                launchScanCamera()
            },
            onChooseFile = {
                showScanSourceChooser = false
                launchScanFilePicker()
            },
            onDismiss = { showScanSourceChooser = false }
        )
    }

    SmartScanProgressDialog(
        isScanning = isScanningDocument || insightsImportState.isParsingElectricityFile
    )

    smartScanFallbackState?.let { fallback ->
        SmartScanFallbackDialog(
            state = fallback,
            onSelectServiceRecord = viewModel::selectFallbackServiceRecord,
            onSelectFuelFillUp = viewModel::selectFallbackFuelFillUp,
            onSelectUtilityBill = viewModel::selectFallbackUtilityBill,
            onSelectChargingSession = viewModel::selectFallbackChargingSession,
            onOpenSettings = viewModel::openSettingsFromSmartScanFallback,
            onDismiss = viewModel::dismissSmartScanFallback
        )
    }

    if (insightsImportState.showUtilityBillSheet) {
        UtilityBillReviewSheet(
            initialDraft = insightsImportState.pendingUtilityBillDraft,
            existingBills = insightsUiState.utilityBills,
            onUploadDifferentFile = launchBillPicker,
            onDismiss = insightsActions.onDismissUtilityBillSheet,
            onSave = insightsActions.onSaveUtilityBill
        )
    }

    if (insightsImportState.showChargerUsageSheet) {
        val activeEvCars = remember(cars) {
            cars.filter { !it.isArchived && it.isEv }
                .ifEmpty { cars.filter { it.isEv } }
                .ifEmpty { cars.filter { !it.isArchived }.ifEmpty { cars } }
        }
        val fingerprints = remember(insightsUiState.chargingSessions) {
            insightsUiState.chargingSessions.map { it.fingerprint }.toSet()
        }
        val lastUploadBatch = remember(insightsUiState.chargingSessions) {
            ElectricityImportParser.resolveLastUploadBatch(insightsUiState.chargingSessions)
        }
        ChargerUsageReviewSheet(
            initialImport = insightsImportState.pendingChargerImport,
            cars = activeEvCars,
            existingFingerprints = fingerprints,
            onUploadFile = launchChargerPicker,
            onDismiss = insightsActions.onDismissChargerUsageSheet,
            onSaveSessions = insightsActions.onSaveChargingSessions,
            initialSelectedCarId = insightsUiState.selectedCarId,
            initialVenue = insightsImportState.selectedVenue,
            lastUploadBatch = lastUploadBatch,
            onUndoLastUpload = insightsActions.onUndoLastChargingUpload,
            onUndoAndRetagLastUpload = insightsActions.onUndoAndRetagChargingUpload
        )
    }
}

@Composable
private fun HomeScaffoldWithSpeedDial(
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    scrim: @Composable () -> Unit,
    floatingActionButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val contentInsets = ScaffoldDefaults.contentWindowInsets
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val fabMarginPx = with(density) { 16.dp.roundToPx() }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = ExpressiveThemeTokens.shellColor,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Layout(
            contents = listOf(
                topBar,
                { Box(modifier = Modifier.fillMaxSize()) { content() } },
                bottomBar,
                { Box(modifier = Modifier.fillMaxSize()) { scrim() } },
                { Box { floatingActionButton() } }
            )
        ) { (topBarMeasurables, bodyMeasurables, bottomBarMeasurables, scrimMeasurables, fabMeasurables), constraints ->
            val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val topBarPlaceables = topBarMeasurables.map { it.measure(looseConstraints) }
            val bottomBarPlaceables = bottomBarMeasurables.map { it.measure(looseConstraints) }

            val topBarHeight = topBarPlaceables.maxOfOrNull { it.height } ?: 0
            val bottomBarHeight = bottomBarPlaceables.maxOfOrNull { it.height } ?: 0

            val leftInset = contentInsets.getLeft(density, layoutDirection)
            val rightInset = contentInsets.getRight(density, layoutDirection)
            val bodyWidth = (constraints.maxWidth - leftInset - rightInset).coerceAtLeast(0)
            val bodyHeight = (constraints.maxHeight - topBarHeight - bottomBarHeight).coerceAtLeast(0)
            val bodyConstraints = Constraints.fixed(width = bodyWidth, height = bodyHeight)
            val bodyPlaceables = bodyMeasurables.map { it.measure(bodyConstraints) }

            val scrimConstraints = Constraints.fixed(width = constraints.maxWidth, height = constraints.maxHeight)
            val scrimPlaceables = scrimMeasurables.map { it.measure(scrimConstraints) }

            val fabPlaceables = fabMeasurables.map { it.measure(looseConstraints) }

            layout(constraints.maxWidth, constraints.maxHeight) {
                topBarPlaceables.forEach { it.placeRelative(0, 0) }
                bodyPlaceables.forEach { it.place(leftInset, topBarHeight) }
                bottomBarPlaceables.forEach {
                    it.placeRelative(0, constraints.maxHeight - bottomBarHeight)
                }
                scrimPlaceables.forEach { it.place(0, 0) }

                val fabWidth = fabPlaceables.maxOfOrNull { it.width } ?: 0
                val fabHeight = fabPlaceables.maxOfOrNull { it.height } ?: 0
                val fabX = if (layoutDirection == LayoutDirection.Ltr) {
                    constraints.maxWidth - rightInset - fabMarginPx - fabWidth
                } else {
                    leftInset + fabMarginPx
                }
                val fabY = constraints.maxHeight - bottomBarHeight - fabMarginPx - fabHeight
                fabPlaceables.forEach { it.place(fabX, fabY) }
            }
        }
    }
}

@Composable
private fun RenameGarageDialog(
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var tempName by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename garage") },
        text = {
            OutlinedTextField(
                value = tempName,
                onValueChange = { tempName = it },
                label = { Text("Garage name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onSave(tempName) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(
    garageName: String,
    currentTab: GarageNavigationTab,
    cars: List<Car>,
    showArchivedOnly: Boolean,
    onRenameClick: () -> Unit,
    onToggleShowArchived: () -> Unit
) {
    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(onClick = onRenameClick)
            ) {
                Text(text = garageName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Rename",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        },
        actions = {
            if (currentTab == GarageNavigationTab.GARAGE && (cars.any { it.isArchived } || showArchivedOnly)) {
                IconButton(onClick = onToggleShowArchived) {
                    Icon(
                        imageVector = if (showArchivedOnly) Icons.Filled.Unarchive else Icons.Filled.Archive,
                        contentDescription = if (showArchivedOnly) "Show all vehicles" else "Show archived only",
                        tint = if (showArchivedOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = ExpressiveThemeTokens.shellColor,
            scrolledContainerColor = ExpressiveThemeTokens.shellColor
        )
    )
}

@Composable
private fun HomeTabContent(
    currentTab: GarageNavigationTab,
    cars: List<Car>,
    allRecords: List<MaintenanceRecord>,
    showArchivedOnly: Boolean,
    showMileageSplitCard: Boolean,
    insightsUiState: InsightsUiState,
    insightsImportState: InsightsElectricityImportState,
    comparisonPickerState: ComparisonVehiclePickerUiState,
    insightsActions: InsightsActions,
    garageActions: HomeGarageActions,
    fuelActions: HomeTabFuelActions,
    cardBoundsRegistry: VehicleCardBoundsRegistry?,
    onNavigateToCarDetails: (Car) -> Unit,
    onOpenAddCarSheet: () -> Unit,
    onOpenRecordDialog: (MaintenanceRecord) -> Unit,
    onOpenAttachmentViewer: (MaintenanceRecord) -> Unit,
    settingsContent: @Composable () -> Unit
) {
    AnimatedContent(
        targetState = currentTab,
        transitionSpec = {
            val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
            (slideInHorizontally(
                initialOffsetX = { fullWidth -> direction * fullWidth / 4 },
                animationSpec = ExpressiveMotionTokens.SpatialOffsetSpring
            ) + fadeIn(animationSpec = ExpressiveMotionTokens.SpatialSpring)).togetherWith(
                slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -direction * fullWidth / 4 },
                    animationSpec = ExpressiveMotionTokens.SpatialOffsetSpring
                ) + fadeOut(animationSpec = ExpressiveMotionTokens.SpatialSpring)
            )
        },
        label = "home_tab_transition",
        modifier = Modifier.fillMaxSize()
    ) { tab ->
        when (tab) {
            GarageNavigationTab.GARAGE -> GarageTab(
                cars = if (showArchivedOnly) cars.filter { it.isArchived } else cars,
                onCarClick = onNavigateToCarDetails,
                onToggleArchive = garageActions.onToggleArchive,
                onDeleteCar = garageActions.onDeleteCar,
                onAddCarClick = onOpenAddCarSheet,
                onUpdateCar = garageActions.onUpdateCar,
                onGenerateAiImage = garageActions.onGenerateAiImage,
                onSaveCustomImage = garageActions.onSaveCustomImage,
                onSaveImageFromUri = garageActions.onSaveImageFromUri,
                onResetVehicleImage = garageActions.onResetVehicleImage,
                cardBoundsRegistry = cardBoundsRegistry
            )
            GarageNavigationTab.ACTIVITY -> ActivityTab(
                records = allRecords,
                cars = cars,
                onRecordClick = onOpenRecordDialog,
                onAttachmentClick = onOpenAttachmentViewer,
                fuelFillUps = fuelActions.fuelFillUps,
                onFuelFillUpClick = fuelActions.onOpenFuelFillUpSheet,
                onFuelAttachmentClick = fuelActions.onOpenFuelAttachmentViewer
            )
            GarageNavigationTab.INSIGHTS -> InsightsTab(
                state = insightsUiState,
                cars = cars,
                actions = insightsActions,
                showMileageSplitCard = showMileageSplitCard,
                importState = insightsImportState,
                comparisonPickerState = comparisonPickerState
            )
            GarageNavigationTab.SETTINGS -> settingsContent()
        }
    }
}

@Composable
private fun SpeedDialScrim(
    visible: Boolean,
    predictiveBackProgress: Float,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = ExpressiveMotionTokens.SnappySpring),
        exit = fadeOut(animationSpec = ExpressiveMotionTokens.SnappySpring)
    ) {
        val scrimAlpha = (0.42f * (1f - predictiveBackProgress)).coerceIn(0f, 0.42f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )
    }
}

private fun buildGarageActions(viewModel: HomeViewModel) = HomeGarageActions(
    onToggleArchive = viewModel::toggleArchiveCar,
    onDeleteCar = viewModel::deleteCar,
    onUpdateCar = viewModel::updateCar,
    onGenerateAiImage = { car, color, trim, env ->
        viewModel.generateVehicleAiImage(
            year = car.year,
            make = car.make,
            model = car.model,
            color = color,
            trim = trim,
            environment = env
        )
    },
    onSaveCustomImage = { car, bytes -> viewModel.saveCustomVehicleImage(car, bytes) },
    onSaveImageFromUri = { car, uri -> viewModel.saveVehicleImageFromUri(car, uri) },
    onResetVehicleImage = { car -> viewModel.resetVehicleImage(car) }
)

private fun buildInsightsActions(
    viewModel: HomeViewModel,
    onLaunchChargerPicker: () -> Unit
) = InsightsActions(
    onPreviousPeriod = viewModel::navigateInsightsPreviousPeriod,
    onNextPeriod = viewModel::navigateInsightsNextPeriod,
    onUpdateGasPrice = viewModel::updateComparisonGasPrice,
    onSetGasPriceStateCode = viewModel::setGasPriceStateCode,
    onSetUseCustomGasPrice = viewModel::setUseCustomGasPrice,
    onSyncGasPriceNow = viewModel::syncLocalGasPriceNow,
    onUpdateBaselineMpg = viewModel::updateComparisonBaselineMpg,
    onSetWinterMpgAdjustmentEnabled = viewModel::setWinterMpgAdjustmentEnabled,
    onUpdateVehicleComparisonVehicle = { carId, selection ->
        viewModel.updateVehicleComparisonVehicle(carId, selection)
    },
    onUpdateVehicleComparisonWinterSettings = { carId, powertrain, winterLossPct ->
        viewModel.updateVehicleComparisonWinterSettings(carId, powertrain, winterLossPct)
    },
    onClearVehicleComparisonVehicle = viewModel::clearVehicleComparisonVehicle,
    onOpenComparisonPicker = viewModel::openComparisonVehiclePicker,
    onSearchComparisonCatalog = viewModel::searchComparisonCatalog,
    onOpenLiveComparisonLookup = viewModel::openLiveComparisonLookup,
    onSelectLiveComparisonYear = viewModel::selectLiveComparisonYear,
    onSelectLiveComparisonMake = viewModel::selectLiveComparisonMake,
    onSelectLiveComparisonModel = viewModel::selectLiveComparisonModel,
    onSelectLiveComparisonOption = viewModel::selectLiveComparisonOption,
    onRetryLiveComparisonLookup = viewModel::retryLiveComparisonLookup,
    onSelectVenue = viewModel::setInsightsChargingVenue,
    onUploadUtilityBillUri = viewModel::parseUtilityBillUri,
    onUploadChargerUsageUri = viewModel::parseChargerUsageUri,
    onLaunchChargerPicker = onLaunchChargerPicker,
    onOpenManualUtilityBillSheet = viewModel::openManualUtilityBillSheet,
    onDismissUtilityBillSheet = viewModel::dismissUtilityBillSheet,
    onSaveUtilityBill = { provider, startMs, endMs, kwh, amount, fixed, override, replaceId ->
        viewModel.saveUtilityBill(
            providerName = provider,
            startDateMs = startMs,
            endDateMs = endMs,
            totalKwh = kwh,
            totalAmount = amount,
            fixedCharges = fixed,
            overrideRate = override,
            replaceExistingId = replaceId
        )
    },
    onOpenManualChargerUsageSheet = viewModel::openManualChargerUsageSheet,
    onDismissChargerUsageSheet = viewModel::dismissChargerUsageSheet,
    onSaveChargingSessions = viewModel::saveChargingSessions,
    onUndoLastChargingUpload = { viewModel.undoLastChargingUpload(reopenForRetag = false) },
    onUndoAndRetagChargingUpload = { viewModel.undoLastChargingUpload(reopenForRetag = true) },
    onDeleteUtilityBill = viewModel::deleteUtilityBill,
    onDeleteChargingSession = viewModel::deleteChargingSession,
    onReassignChargingSession = viewModel::reassignChargingSessionVenue,
    onUpdateChargingSessionCost = viewModel::updateChargingSessionDirectCost,
    onUpdateDefaultElectricityRate = viewModel::updateDefaultElectricityRate,
    onUseSavedBillRate = viewModel::useSavedBillRate,
    onSyncWallConnectors = viewModel::syncWallConnectorCharging,
    onSyncWorkCharging = viewModel::syncWorkCharging,
    onSyncPublicCharging = viewModel::syncPublicCharging,
    onOpenLogFuel = { viewModel.openManualFuelFillUpSheet(viewModel.insightsVehicleFilter.value) }
)

private fun buildScopeStripCallbacks(viewModel: HomeViewModel) = InsightsScopeStripCallbacks(
    onSelectVehicle = viewModel::setInsightsVehicleFilter,
    onSelectGranularity = viewModel::setInsightsGranularity,
    onPreviousPeriod = viewModel::navigateInsightsPreviousPeriod,
    onNextPeriod = viewModel::navigateInsightsNextPeriod,
    onResetPeriod = viewModel::resetInsightsPeriod
)

@Immutable
private data class HomeInsightsOuterStripUiState(
    val isVisible: Boolean,
    val headerState: InsightsScopeHeaderState,
    val activeCars: List<Car>,
    val observationWindowState: InsightsObservationWindowStripState,
    val callbacks: InsightsScopeStripCallbacks
)

@Composable
private fun rememberInsightsOuterStripState(
    currentTab: GarageNavigationTab,
    cars: List<Car>,
    insightsUiState: InsightsUiState,
    callbacks: InsightsScopeStripCallbacks
): HomeInsightsOuterStripUiState {
    val activeCars = remember(cars) { InsightsCalculationEngine.resolveActiveCars(cars) }
    val insightsStripState = remember(
        cars,
        insightsUiState.hasOdometerData,
        insightsUiState.electricityCost.hasAnyData,
        insightsUiState.fuelInsights.hasAnyData,
        insightsUiState.selectedCarId,
        insightsUiState.canGoNext
    ) {
        InsightsScopeHeaderResolver.resolve(
            currentTab = GarageNavigationTab.INSIGHTS,
            cars = cars,
            hasOdometerData = insightsUiState.hasOdometerData,
            hasChargingData = insightsUiState.electricityCost.hasAnyData,
            selectedCarId = insightsUiState.selectedCarId,
            canGoNext = insightsUiState.canGoNext,
            hasFuelData = insightsUiState.fuelInsights.hasAnyData
        )
    }
    val isOuterStripVisible =
        currentTab == GarageNavigationTab.INSIGHTS && insightsStripState.showOuterStrip
    val observationWindowLabel = remember(
        insightsUiState.hasOdometerData,
        insightsUiState.observationWindowText,
        insightsUiState.gasPricePeriodHistory.windowLabel,
        insightsUiState.granularity,
        insightsUiState.periodOffset
    ) {
        InsightsCalculationEngine.resolveObservationWindowLabel(insightsUiState)
    }
    val observationWindowDisplayLabel = remember(
        insightsUiState.granularity,
        insightsUiState.periodOffset,
        observationWindowLabel
    ) {
        InsightsCalculationEngine.formatCompactObservationWindowLabel(
            granularity = insightsUiState.granularity,
            periodOffset = insightsUiState.periodOffset
        )
    }
    val observationWindowState = remember(
        insightsUiState.granularity,
        observationWindowLabel,
        observationWindowDisplayLabel,
        insightsUiState.canGoPrevious,
        insightsUiState.canGoNext,
        insightsStripState.showResetAffordance
    ) {
        InsightsObservationWindowStripState(
            granularity = insightsUiState.granularity,
            observationWindowLabel = observationWindowLabel,
            displayLabel = observationWindowDisplayLabel,
            canGoPrevious = insightsUiState.canGoPrevious,
            canGoNext = insightsUiState.canGoNext,
            showResetAffordance = insightsStripState.showResetAffordance
        )
    }
    return remember(
        isOuterStripVisible,
        insightsStripState,
        activeCars,
        observationWindowState,
        callbacks
    ) {
        HomeInsightsOuterStripUiState(
            isVisible = isOuterStripVisible,
            headerState = insightsStripState,
            activeCars = activeCars,
            observationWindowState = observationWindowState,
            callbacks = callbacks
        )
    }
}

