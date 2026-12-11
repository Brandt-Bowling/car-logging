package com.example.car_logger.ui.screens.home.tabs.settings

import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.WakeProtectionPolicy
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.entity.GasPriceSnapshotEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.DriveAuthState
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.OdometerSyncService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private data class SettingsSyncSectionsSnapshot(
    val vehicleSync: VehicleSyncSettingsState,
    val homeCharging: HomeChargingSettingsState,
    val workCharging: WorkChargingSettingsState,
    val publicCharging: PublicChargingSettingsState,
    val localGasPrice: LocalGasPriceSettingsState
)

private data class LocalGasPriceConfigSnapshot(
    val oilPriceApiKey: String,
    val stateCode: String?,
    val fallbackBaselineMpg: Float,
    val useCustomGasPrice: Boolean,
    val isSyncing: Boolean
)

private data class LocalGasPriceSyncSnapshot(
    val latestSnapshot: GasPriceSnapshotEntity?,
    val lastSyncTimeMs: Long,
    val lastSyncStatus: String?,
    val winterMpgAdjustmentEnabled: Boolean
)

private data class GeneralBackupPrimarySnapshot(
    val garageName: String,
    val isDriveConnected: Boolean,
    val driveEmail: String,
    val isDriveReauthRequired: Boolean,
    val driveStatusMessage: String,
    val driveSubtitle: String,
    val geminiKey: String
)

private data class GeneralBackupProviderSnapshot(
    val autoDevKey: String,
    val smartcarConnected: Boolean,
    val teslaConnected: Boolean
)

private data class VehicleSyncPolicySnapshot(
    val cars: List<Car>,
    val wakePolicy: WakeProtectionPolicy,
    val cooldownHours: Int,
    val smartcarConnected: Boolean
)

private data class VehicleSyncPollSnapshot(
    val teslaConnected: Boolean,
    val dailyPollEnabled: Boolean,
    val lastDailyPollTime: Long,
    val lastDailyPollStatus: String?
)

private data class HomeChargingConfigSnapshot(
    val cars: List<Car>,
    val teslaConnected: Boolean,
    val wallConnectorGen3CarId: String?,
    val wallConnectorUniversalCarId: String?
)

private data class HomeChargingScheduleSnapshot(
    val chargerSyncEnabled: Boolean,
    val chargerSyncHour: Int,
    val chargerSyncMinute: Int,
    val lastChargerSyncTime: Long,
    val lastChargerSyncStatus: String?
)

private data class WorkChargingFlagsSnapshot(
    val cars: List<Car>,
    val teslaConnected: Boolean,
    val teslaAccessToken: String?,
    val workChargingSyncEnabled: Boolean,
    val workChargingWeekdaysOnly: Boolean
)

private data class WorkChargingWindowSnapshot(
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
)

private data class WorkLocationSnapshot(
    val address: String?,
    val lat: Double?,
    val lng: Double?,
    val radiusMeters: Int
)

private data class WorkChargingGeoSnapshot(
    val lastSyncTime: Long,
    val lastSyncStatus: String?,
    val location: WorkLocationSnapshot
)

private data class PublicChargingAuthSnapshot(
    val cars: List<Car>,
    val teslaConnected: Boolean,
    val smartcarConnected: Boolean,
    val teslaAccessToken: String?
)

private data class PublicChargingSuperchargerSnapshot(
    val enabled: Boolean,
    val lastSyncTime: Long,
    val lastSyncStatus: String?
)

private data class PublicChargingSmartcarDcSnapshot(
    val enabled: Boolean,
    val capability: String,
    val lastSyncTime: Long,
    val lastSyncStatus: String?
)

internal fun buildSettingsUiStateFlow(
    carsFlow: Flow<List<Car>>,
    preferencesManager: PreferencesManager,
    googleDriveService: GoogleDriveService,
    gasPriceSnapshotDao: GasPriceSnapshotDao?,
    isGasPriceSyncing: StateFlow<Boolean>,
    dialogState: StateFlow<SettingsDialogState>
): Flow<SettingsUiState> {
    val generalBackupFlow = buildGeneralBackupFlow(preferencesManager, googleDriveService)
    val vehicleSyncFlow = buildVehicleSyncFlow(carsFlow, preferencesManager)
    val homeChargingFlow = buildHomeChargingFlow(carsFlow, preferencesManager)
    val workChargingFlow = buildWorkChargingFlow(carsFlow, preferencesManager)
    val publicChargingFlow = buildPublicChargingFlow(carsFlow, preferencesManager)
    val localGasPriceFlow = buildLocalGasPriceFlow(preferencesManager, gasPriceSnapshotDao, isGasPriceSyncing)

    return combine(
        generalBackupFlow,
        combine(vehicleSyncFlow, homeChargingFlow, workChargingFlow, publicChargingFlow, localGasPriceFlow) {
            vehicleSync, homeCharging, workCharging, publicCharging, localGasPrice ->
            SettingsSyncSectionsSnapshot(
                vehicleSync = vehicleSync,
                homeCharging = homeCharging,
                workCharging = workCharging,
                publicCharging = publicCharging,
                localGasPrice = localGasPrice
            )
        },
        dialogState
    ) { general, sections, dialog ->
        SettingsUiState(
            generalBackup = general,
            vehicleSync = sections.vehicleSync,
            homeCharging = sections.homeCharging,
            workCharging = sections.workCharging,
            publicCharging = sections.publicCharging,
            localGasPrice = sections.localGasPrice,
            dialog = dialog
        )
    }
}

private fun buildLocalGasPriceFlow(
    preferencesManager: PreferencesManager,
    gasPriceSnapshotDao: GasPriceSnapshotDao?,
    isGasPriceSyncing: StateFlow<Boolean>
): Flow<LocalGasPriceSettingsState> {
    val latestSnapshotFlow: Flow<GasPriceSnapshotEntity?> =
        gasPriceSnapshotDao?.getRecentSnapshots(1)?.map { it.firstOrNull() } ?: flowOf(null)
    return combine(
        combine(
            preferencesManager.oilPriceApiKeyFlow,
            preferencesManager.gasPriceStateCodeFlow,
            preferencesManager.baselineMpgFlow,
            preferencesManager.useCustomGasPriceFlow,
            isGasPriceSyncing
        ) { apiKey, stateCode, baselineMpg, useCustom, isSyncing ->
            LocalGasPriceConfigSnapshot(
                oilPriceApiKey = apiKey.orEmpty(),
                stateCode = stateCode,
                fallbackBaselineMpg = baselineMpg,
                useCustomGasPrice = useCustom,
                isSyncing = isSyncing
            )
        },
        combine(
            latestSnapshotFlow,
            preferencesManager.lastGasPriceSyncTimeMsFlow,
            preferencesManager.lastGasPriceSyncStatusFlow,
            preferencesManager.winterMpgAdjustmentEnabledFlow
        ) { latestSnapshot, lastSyncTimeMs, lastSyncStatus, winterEnabled ->
            LocalGasPriceSyncSnapshot(
                latestSnapshot = latestSnapshot,
                lastSyncTimeMs = lastSyncTimeMs,
                lastSyncStatus = lastSyncStatus,
                winterMpgAdjustmentEnabled = winterEnabled
            )
        }
    ) { config, sync ->
        LocalGasPriceSettingsState(
            oilPriceApiKey = config.oilPriceApiKey,
            stateCode = config.stateCode,
            fallbackBaselineMpg = config.fallbackBaselineMpg,
            latestPricePerGallon = sync.latestSnapshot?.pricePerGallon,
            latestSnapshotDateIso = sync.latestSnapshot?.dateIso,
            lastSyncTimeMs = sync.lastSyncTimeMs,
            lastSyncStatus = sync.lastSyncStatus,
            useCustomGasPrice = config.useCustomGasPrice,
            isSyncing = config.isSyncing,
            winterMpgAdjustmentEnabled = sync.winterMpgAdjustmentEnabled
        )
    }
}

private fun buildGeneralBackupFlow(
    preferencesManager: PreferencesManager,
    googleDriveService: GoogleDriveService
): Flow<GeneralBackupSettingsState> = combine(
    combine(
        preferencesManager.garageNameFlow,
        googleDriveService.currentUser,
        googleDriveService.authState,
        preferencesManager.geminiApiKeyFlow
    ) { garageName, user, driveAuthState, geminiKey ->
        val reauthState = driveAuthState as? DriveAuthState.ReauthorizationRequired
        val email = when (driveAuthState) {
            is DriveAuthState.Connected -> driveAuthState.account.email
            is DriveAuthState.ReauthorizationRequired -> driveAuthState.account?.email ?: user?.email.orEmpty()
            DriveAuthState.Disconnected -> user?.email.orEmpty()
        }
        GeneralBackupPrimarySnapshot(
            garageName = garageName,
            isDriveConnected = driveAuthState is DriveAuthState.Connected || user != null,
            driveEmail = email,
            isDriveReauthRequired = reauthState != null,
            driveStatusMessage = reauthState?.message.orEmpty(),
            driveSubtitle = formatGoogleDriveSettingsSubtitle(driveAuthState, user),
            geminiKey = geminiKey.orEmpty()
        )
    },
    combine(
        preferencesManager.autoDevApiKeyFlow,
        preferencesManager.smartcarConnectedFlow,
        preferencesManager.teslaConnectedFlow
    ) { autoDevKey, smartcarConnected, teslaConnected ->
        GeneralBackupProviderSnapshot(
            autoDevKey = autoDevKey.orEmpty(),
            smartcarConnected = smartcarConnected,
            teslaConnected = teslaConnected
        )
    }
) { primary, providers ->
    GeneralBackupSettingsState(
        garageName = primary.garageName,
        isDriveConnected = primary.isDriveConnected,
        driveEmail = primary.driveEmail,
        isDriveReauthRequired = primary.isDriveReauthRequired,
        driveStatusMessage = primary.driveStatusMessage,
        driveSubtitle = primary.driveSubtitle,
        geminiKey = primary.geminiKey,
        autoDevKey = providers.autoDevKey,
        smartcarConnected = providers.smartcarConnected,
        teslaConnected = providers.teslaConnected
    )
}

private fun buildVehicleSyncFlow(
    carsFlow: Flow<List<Car>>,
    preferencesManager: PreferencesManager
): Flow<VehicleSyncSettingsState> = combine(
    combine(
        carsFlow,
        preferencesManager.wakePolicyFlow,
        preferencesManager.syncCooldownHoursFlow,
        preferencesManager.smartcarConnectedFlow
    ) { cars, wakePolicy, cooldownHours, smartcarConnected ->
        VehicleSyncPolicySnapshot(
            cars = cars,
            wakePolicy = wakePolicy,
            cooldownHours = cooldownHours,
            smartcarConnected = smartcarConnected
        )
    },
    combine(
        preferencesManager.teslaConnectedFlow,
        preferencesManager.dailyPollEnabledFlow,
        preferencesManager.lastDailyPollTimeFlow,
        preferencesManager.lastDailyPollStatusFlow
    ) { teslaConnected, dailyPollEnabled, lastPollTime, lastPollStatus ->
        VehicleSyncPollSnapshot(
            teslaConnected = teslaConnected,
            dailyPollEnabled = dailyPollEnabled,
            lastDailyPollTime = lastPollTime,
            lastDailyPollStatus = lastPollStatus
        )
    }
) { policy, poll ->
    VehicleSyncSettingsState(
        cars = policy.cars,
        wakePolicy = policy.wakePolicy,
        cooldownHours = policy.cooldownHours,
        smartcarConnected = policy.smartcarConnected,
        teslaConnected = poll.teslaConnected,
        dailyPollEnabled = poll.dailyPollEnabled,
        lastDailyPollTime = poll.lastDailyPollTime,
        lastDailyPollStatus = poll.lastDailyPollStatus
    )
}

private fun buildHomeChargingFlow(
    carsFlow: Flow<List<Car>>,
    preferencesManager: PreferencesManager
): Flow<HomeChargingSettingsState> = combine(
    combine(
        carsFlow,
        preferencesManager.teslaConnectedFlow,
        preferencesManager.wallConnectorGen3CarIdFlow,
        preferencesManager.wallConnectorUniversalCarIdFlow
    ) { cars, teslaConnected, gen3Id, universalId ->
        HomeChargingConfigSnapshot(
            cars = cars,
            teslaConnected = teslaConnected,
            wallConnectorGen3CarId = gen3Id,
            wallConnectorUniversalCarId = universalId
        )
    },
    combine(
        preferencesManager.chargerSyncEnabledFlow,
        preferencesManager.chargerSyncHourFlow,
        preferencesManager.chargerSyncMinuteFlow,
        preferencesManager.lastChargerSyncTimeFlow,
        preferencesManager.lastChargerSyncStatusFlow
    ) { enabled, hour, minute, lastTime, lastStatus ->
        HomeChargingScheduleSnapshot(
            chargerSyncEnabled = enabled,
            chargerSyncHour = hour,
            chargerSyncMinute = minute,
            lastChargerSyncTime = lastTime,
            lastChargerSyncStatus = lastStatus
        )
    }
) { config, schedule ->
    HomeChargingSettingsState(
        cars = config.cars,
        teslaConnected = config.teslaConnected,
        wallConnectorGen3CarId = config.wallConnectorGen3CarId,
        wallConnectorUniversalCarId = config.wallConnectorUniversalCarId,
        chargerSyncEnabled = schedule.chargerSyncEnabled,
        chargerSyncHour = schedule.chargerSyncHour,
        chargerSyncMinute = schedule.chargerSyncMinute,
        lastChargerSyncTime = schedule.lastChargerSyncTime,
        lastChargerSyncStatus = schedule.lastChargerSyncStatus
    )
}

private fun buildWorkChargingFlow(
    carsFlow: Flow<List<Car>>,
    preferencesManager: PreferencesManager
): Flow<WorkChargingSettingsState> = combine(
    combine(
        carsFlow,
        preferencesManager.teslaConnectedFlow,
        preferencesManager.teslaAccessTokenFlow,
        preferencesManager.workChargingSyncEnabledFlow,
        preferencesManager.workChargingWeekdaysOnlyFlow
    ) { cars, teslaConnected, token, enabled, weekdaysOnly ->
        WorkChargingFlagsSnapshot(
            cars = cars,
            teslaConnected = teslaConnected,
            teslaAccessToken = token,
            workChargingSyncEnabled = enabled,
            workChargingWeekdaysOnly = weekdaysOnly
        )
    },
    combine(
        preferencesManager.workChargingWindowStartHourFlow,
        preferencesManager.workChargingWindowStartMinuteFlow,
        preferencesManager.workChargingWindowEndHourFlow,
        preferencesManager.workChargingWindowEndMinuteFlow
    ) { startH, startM, endH, endM ->
        WorkChargingWindowSnapshot(
            startHour = startH,
            startMinute = startM,
            endHour = endH,
            endMinute = endM
        )
    },
    combine(
        preferencesManager.lastWorkChargingSyncTimeFlow,
        preferencesManager.lastWorkChargingSyncStatusFlow,
        combine(
            preferencesManager.workLocationAddressFlow,
            preferencesManager.workLocationLatFlow,
            preferencesManager.workLocationLngFlow,
            preferencesManager.workLocationRadiusMetersFlow
        ) { address, lat, lng, radius ->
            WorkLocationSnapshot(
                address = address,
                lat = lat,
                lng = lng,
                radiusMeters = radius
            )
        }
    ) { lastTime, lastStatus, location ->
        WorkChargingGeoSnapshot(
            lastSyncTime = lastTime,
            lastSyncStatus = lastStatus,
            location = location
        )
    }
) { flags, window, geo ->
    val token = flags.teslaAccessToken
    WorkChargingSettingsState(
        cars = flags.cars,
        teslaConnected = flags.teslaConnected,
        hasTeslaLocationScope = OdometerSyncService.hasTeslaLocationScope(token),
        hasTeslaChargingHistoryScope = OdometerSyncService.hasTeslaChargingHistoryScope(token),
        workChargingSyncEnabled = flags.workChargingSyncEnabled,
        workChargingWeekdaysOnly = flags.workChargingWeekdaysOnly,
        workWindowStartHour = window.startHour,
        workWindowStartMinute = window.startMinute,
        workWindowEndHour = window.endHour,
        workWindowEndMinute = window.endMinute,
        lastWorkChargingSyncTime = geo.lastSyncTime,
        lastWorkChargingSyncStatus = geo.lastSyncStatus,
        workLocationAddress = geo.location.address,
        workLocationLat = geo.location.lat,
        workLocationLng = geo.location.lng,
        workLocationRadiusMeters = geo.location.radiusMeters
    )
}

private fun buildPublicChargingFlow(
    carsFlow: Flow<List<Car>>,
    preferencesManager: PreferencesManager
): Flow<PublicChargingSettingsState> = combine(
    combine(
        carsFlow,
        preferencesManager.teslaConnectedFlow,
        preferencesManager.smartcarConnectedFlow,
        preferencesManager.teslaAccessTokenFlow
    ) { cars, teslaConnected, smartcarConnected, token ->
        PublicChargingAuthSnapshot(
            cars = cars,
            teslaConnected = teslaConnected,
            smartcarConnected = smartcarConnected,
            teslaAccessToken = token
        )
    },
    combine(
        preferencesManager.superchargerSyncEnabledFlow,
        preferencesManager.lastSuperchargerSyncTimeFlow,
        preferencesManager.lastSuperchargerSyncStatusFlow
    ) { scEnabled, scLastTime, scLastStatus ->
        PublicChargingSuperchargerSnapshot(
            enabled = scEnabled,
            lastSyncTime = scLastTime,
            lastSyncStatus = scLastStatus
        )
    },
    combine(
        preferencesManager.smartcarDcSyncEnabledFlow,
        preferencesManager.smartcarDcCapabilityFlow,
        preferencesManager.lastSmartcarDcSyncTimeFlow,
        preferencesManager.lastSmartcarDcSyncStatusFlow
    ) { dcEnabled, dcCap, dcLastTime, dcLastStatus ->
        PublicChargingSmartcarDcSnapshot(
            enabled = dcEnabled,
            capability = dcCap,
            lastSyncTime = dcLastTime,
            lastSyncStatus = dcLastStatus
        )
    }
) { auth, supercharger, smartcarDc ->
    val token = auth.teslaAccessToken
    PublicChargingSettingsState(
        cars = auth.cars,
        teslaConnected = auth.teslaConnected,
        smartcarConnected = auth.smartcarConnected,
        hasTeslaLocationScope = OdometerSyncService.hasTeslaLocationScope(token),
        hasTeslaChargingHistoryScope = OdometerSyncService.hasTeslaChargingHistoryScope(token),
        superchargerSyncEnabled = supercharger.enabled,
        lastSuperchargerSyncTime = supercharger.lastSyncTime,
        lastSuperchargerSyncStatus = supercharger.lastSyncStatus,
        smartcarDcSyncEnabled = smartcarDc.enabled,
        smartcarDcCapability = smartcarDc.capability,
        lastSmartcarDcSyncTime = smartcarDc.lastSyncTime,
        lastSmartcarDcSyncStatus = smartcarDc.lastSyncStatus
    )
}
