package com.example.car_logger.ui.screens.vehicledetails

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.car_logger.data.activity.ActivityFeedResult
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.insights.VehicleCostHistory
import com.example.car_logger.data.insights.VehicleFuelMetrics
import com.example.car_logger.data.model.Car
import com.example.car_logger.data.model.FuelFillUp
import com.example.car_logger.data.model.Glovebox
import com.example.car_logger.data.model.MaintenanceRecord
import com.example.car_logger.data.model.Tire
import com.example.car_logger.services.DriveFileItem
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.ui.components.EnvelopedBodyCanvas
import com.example.car_logger.ui.components.VehicleFloatingToolbar
import com.example.car_logger.ui.components.VehicleSubView
import com.example.car_logger.ui.components.activity.ActivityFilterCallbacks
import com.example.car_logger.ui.components.activity.ActivityFilterState
import com.example.car_logger.ui.components.activity.ActivityMutationActions
import com.example.car_logger.ui.screens.dialogs.DriveFolderPickerSheet
import com.example.car_logger.ui.screens.vehicledetails.components.VehicleInsightsBentoState
import com.example.car_logger.ui.screens.vehicledetails.tabs.GloveboxTab
import com.example.car_logger.ui.screens.vehicledetails.tabs.VehicleOverviewActions
import com.example.car_logger.ui.screens.vehicledetails.tabs.VehicleOverviewState
import com.example.car_logger.ui.screens.vehicledetails.tabs.VehicleOverviewTab
import com.example.car_logger.ui.theme.ExpressiveMotionTokens
import com.example.car_logger.ui.theme.ExpressiveThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VehicleDetailsTopBar(
    carItem: Car,
    isSyncingOdometer: Boolean,
    cooldownHours: Int,
    onNavigateBack: () -> Unit,
    onEditNameClick: () -> Unit,
    onWakeConfirmRequired: () -> Unit,
    onDirectSyncClick: () -> Unit,
    onToggleArchive: () -> Unit
) {
    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onEditNameClick)
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Text(
                    text = "${carItem.year} ${carItem.make} ${carItem.model}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(Icons.Filled.Edit, contentDescription = "Edit vehicle name", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            }
        },
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        actions = {
            if (OdometerSyncService.resolveProviderForCar(carItem) != null) {
                IconButton(
                    enabled = !isSyncingOdometer,
                    onClick = {
                        val inCooldown = OdometerSyncService.isCooldownActive(carItem.lastOdometerSyncTime, cooldownHours)
                        val isAsleep = carItem.telemetryStatus == "Asleep"
                        val isSmartcar = OdometerSyncService.resolveProviderForCar(carItem) == OdometerSyncService.PROVIDER_SMARTCAR
                        if (isAsleep || inCooldown || isSmartcar) onWakeConfirmRequired() else onDirectSyncClick()
                    }
                ) {
                    if (isSyncingOdometer) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Sync, contentDescription = "Sync odometer")
                    }
                }
            }
            IconButton(onClick = onToggleArchive) {
                Icon(
                    imageVector = if (carItem.isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                    contentDescription = if (carItem.isArchived) "Unarchive" else "Archive"
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = ExpressiveThemeTokens.shellColor,
            scrolledContainerColor = ExpressiveThemeTokens.shellColor
        )
    )
}

@Immutable
internal data class VehicleDetailsBodyState(
    val carItem: Car,
    val currentSubView: VehicleSubView,
    val records: List<MaintenanceRecord>,
    val costHistory: VehicleCostHistory,
    val bentoState: VehicleInsightsBentoState,
    val bentoGranularity: InsightsTimeGranularity,
    val activeTire: Tire?,
    val glovebox: Glovebox?,
    val isDriveSignedIn: Boolean,
    val driveAccountEmail: String? = null,
    val isDriveReauthRequired: Boolean = false,
    val isSyncingDrive: Boolean,
    val fuelFillUps: List<FuelFillUp> = emptyList(),
    val fuelMetrics: VehicleFuelMetrics? = null,
    val allCars: List<Car> = emptyList(),
    val activityFeed: ActivityFeedResult = ActivityFeedResult.EMPTY,
    val activityFilterState: ActivityFilterState
)

@Immutable
internal data class VehicleDetailsBodyCallbacks(
    val onSelectBentoGranularity: (InsightsTimeGranularity) -> Unit,
    val onOpenPhotoCustomizer: () -> Unit,
    val onEditVinClick: () -> Unit,
    val onEditLicensePlateClick: () -> Unit,
    val onLogRotationClick: () -> Unit,
    val onEditIntervalClick: () -> Unit,
    val onInstallNewTireClick: () -> Unit,
    val onRecordClick: (MaintenanceRecord) -> Unit,
    val onAttachmentClick: (MaintenanceRecord) -> Unit,
    val onOpenFolderPicker: () -> Unit,
    val onSyncDriveFolder: () -> Unit,
    val onReconnectDrive: () -> Unit = {},
    val onUpdateOdometer: (Int) -> Unit,
    val onUpdateDocument: (String?, String?, String?) -> Unit,
    val onLogFuelClick: () -> Unit = {},
    val onFuelFillUpClick: (FuelFillUp) -> Unit = {},
    val onFuelAttachmentClick: (FuelFillUp) -> Unit = {},
    val activityFilterCallbacks: ActivityFilterCallbacks,
    val activityMutations: ActivityMutationActions = ActivityMutationActions()
)

@Composable
internal fun VehicleDetailsBodyContent(
    state: VehicleDetailsBodyState,
    callbacks: VehicleDetailsBodyCallbacks,
    pagerState: PagerState,
    modifier: Modifier = Modifier
) {
    EnvelopedBodyCanvas(modifier = modifier) {
        HorizontalPager(
            state = pagerState,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapAnimationSpec = ExpressiveMotionTokens.SpatialSpring
            ),
            beyondViewportPageCount = 1,
            key = { page -> VehicleSubView.entries[page] },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (VehicleSubView.entries[page]) {
                VehicleSubView.VEHICLE -> VehicleOverviewTab(
                    state = VehicleOverviewState(
                        car = state.carItem,
                        records = state.records,
                        costHistory = state.costHistory,
                        bentoState = state.bentoState,
                        bentoGranularity = state.bentoGranularity,
                        activeTire = state.activeTire,
                        fuelFillUps = state.fuelFillUps,
                        fuelMetrics = state.fuelMetrics,
                        allCars = state.allCars,
                        activityFeed = state.activityFeed,
                        activityFilterState = state.activityFilterState
                    ),
                    actions = VehicleOverviewActions(
                        onSelectBentoGranularity = callbacks.onSelectBentoGranularity,
                        onOpenPhotoCustomizer = callbacks.onOpenPhotoCustomizer,
                        onEditVinClick = callbacks.onEditVinClick,
                        onEditLicensePlateClick = callbacks.onEditLicensePlateClick,
                        onLogRotationClick = callbacks.onLogRotationClick,
                        onEditIntervalClick = callbacks.onEditIntervalClick,
                        onInstallNewTireClick = callbacks.onInstallNewTireClick,
                        onRecordClick = callbacks.onRecordClick,
                        onAttachmentClick = callbacks.onAttachmentClick,
                        onLogFuelClick = callbacks.onLogFuelClick,
                        onFuelFillUpClick = callbacks.onFuelFillUpClick,
                        onFuelAttachmentClick = callbacks.onFuelAttachmentClick,
                        activityFilterCallbacks = callbacks.activityFilterCallbacks,
                        activityMutations = callbacks.activityMutations
                    )
                )
                VehicleSubView.GLOVEBOX -> GloveboxTab(
                    car = state.carItem,
                    glovebox = state.glovebox,
                    isDriveSignedIn = state.isDriveSignedIn,
                    isSyncingDrive = state.isSyncingDrive,
                    onOpenFolderPicker = callbacks.onOpenFolderPicker,
                    onSyncDriveFolder = callbacks.onSyncDriveFolder,
                    onUpdateOdometer = callbacks.onUpdateOdometer,
                    onUpdateDocument = callbacks.onUpdateDocument,
                    driveAccountEmail = state.driveAccountEmail,
                    isDriveReauthRequired = state.isDriveReauthRequired,
                    onReconnectDrive = callbacks.onReconnectDrive
                )
            }
        }
    }
}

@Immutable
internal data class VehicleDetailsScaffoldCallbacks(
    val onToolbarExpandedChange: (Boolean) -> Unit,
    val onNavigateBack: () -> Unit,
    val onEditNameClick: () -> Unit,
    val onWakeConfirmRequired: () -> Unit,
    val onDirectSyncClick: () -> Unit,
    val onToggleArchive: () -> Unit,
    val onListFolders: suspend (parentId: String?, searchName: String?) -> List<DriveFileItem>,
    val onSelectDriveFolder: (folderId: String, folderName: String) -> Unit,
    val onDismissFolderPicker: () -> Unit,
    val onSubViewSelected: (VehicleSubView) -> Unit,
    val onOpenAddRecordDialog: (String) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VehicleDetailsScaffold(
    bodyState: VehicleDetailsBodyState,
    bodyCallbacks: VehicleDetailsBodyCallbacks,
    isSyncingOdometer: Boolean,
    cooldownHours: Int,
    folderPickerOpen: Boolean,
    folderPickerSheetState: SheetState,
    isToolbarExpanded: Boolean,
    scaffoldCallbacks: VehicleDetailsScaffoldCallbacks,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(
        initialPage = bodyState.currentSubView.ordinal,
        pageCount = { VehicleSubView.entries.size }
    )
    val latestOnSubViewSelected by rememberUpdatedState(scaffoldCallbacks.onSubViewSelected)
    val latestCurrentSubView by rememberUpdatedState(bodyState.currentSubView)
    val latestOnToolbarExpandedChange by rememberUpdatedState(scaffoldCallbacks.onToolbarExpandedChange)

    LaunchedEffect(bodyState.currentSubView) {
        val targetPage = bodyState.currentSubView.ordinal
        if (pagerState.currentPage != targetPage || pagerState.currentPageOffsetFraction != 0f) {
            pagerState.animateScrollToPage(
                page = targetPage,
                animationSpec = ExpressiveMotionTokens.SpatialSpring
            )
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }
            .collect { isScrolling ->
                if (isScrolling) {
                    latestOnToolbarExpandedChange(true)
                } else {
                    val settledView = VehicleSubView.entries[pagerState.currentPage]
                    if (settledView != latestCurrentSubView) {
                        latestOnSubViewSelected(settledView)
                    }
                }
            }
    }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -4f) {
                    scaffoldCallbacks.onToolbarExpandedChange(false)
                } else if (available.y > 4f) {
                    scaffoldCallbacks.onToolbarExpandedChange(true)
                }
                return Offset.Zero
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ExpressiveThemeTokens.shellColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = {
            VehicleDetailsTopBar(
                carItem = bodyState.carItem,
                isSyncingOdometer = isSyncingOdometer,
                cooldownHours = cooldownHours,
                onNavigateBack = scaffoldCallbacks.onNavigateBack,
                onEditNameClick = scaffoldCallbacks.onEditNameClick,
                onWakeConfirmRequired = scaffoldCallbacks.onWakeConfirmRequired,
                onDirectSyncClick = scaffoldCallbacks.onDirectSyncClick,
                onToggleArchive = scaffoldCallbacks.onToggleArchive
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize().nestedScroll(nestedScrollConnection)) {
            VehicleDetailsBodyContent(
                state = bodyState,
                callbacks = bodyCallbacks,
                pagerState = pagerState
            )
            if (folderPickerOpen) {
                DriveFolderPickerSheet(
                    sheetState = folderPickerSheetState,
                    onListFolders = scaffoldCallbacks.onListFolders,
                    onFolderSelected = scaffoldCallbacks.onSelectDriveFolder,
                    onDismissRequest = scaffoldCallbacks.onDismissFolderPicker
                )
            }
            VehicleFloatingToolbar(
                currentSubView = bodyState.currentSubView,
                onSubViewSelected = scaffoldCallbacks.onSubViewSelected,
                onFabClick = {
                    val activeSubView = VehicleSubView.entries[pagerState.currentPage]
                    if (activeSubView == VehicleSubView.VEHICLE) {
                        scaffoldCallbacks.onOpenAddRecordDialog(bodyState.carItem.id)
                    } else {
                        scaffoldCallbacks.onSubViewSelected(VehicleSubView.GLOVEBOX)
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
                selectionFraction = {
                    (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(
                        0f,
                        (VehicleSubView.entries.size - 1).toFloat()
                    )
                },
                expanded = isToolbarExpanded
            )
        }
    }
}
