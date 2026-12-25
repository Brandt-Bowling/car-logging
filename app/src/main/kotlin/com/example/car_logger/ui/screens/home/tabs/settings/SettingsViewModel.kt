package com.example.car_logger.ui.screens.home.tabs.settings

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.car_logger.BuildConfig
import com.example.car_logger.data.backup.GarageBackupController
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.WakeProtectionPolicy
import com.example.car_logger.data.local.dao.CarDao
import com.example.car_logger.data.local.dao.GasPriceSnapshotDao
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.di.AppContainer
import com.example.car_logger.services.AndroidWorkLocationGeocoder
import com.example.car_logger.services.DriveAuthState
import com.example.car_logger.services.DriveAuthorizationRequestResult
import com.example.car_logger.services.GasPriceSyncResult
import com.example.car_logger.services.GasPriceSyncService
import com.example.car_logger.services.GeocodedWorkLocation
import com.example.car_logger.services.GoogleDriveService
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.services.SyncSchedulerController
import com.example.car_logger.services.WallConnectorType
import com.example.car_logger.services.WorkLocationGeocodeResult
import com.example.car_logger.services.WorkLocationGeocoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val carDao: CarDao,
    private val preferencesManager: PreferencesManager,
    private val googleDriveService: GoogleDriveService,
    private val odometerSyncService: OdometerSyncService,
    private val syncSchedulerController: SyncSchedulerController,
    private val garageBackupController: GarageBackupController? = null,
    private val gasPriceSnapshotDao: GasPriceSnapshotDao? = null,
    private val gasPriceSyncService: GasPriceSyncService? = null,
    private val workLocationGeocoder: WorkLocationGeocoder =
        AndroidWorkLocationGeocoder(httpClient = AppContainer.defaultHttpClient)
) : ViewModel() {

    private val _dialogState = MutableStateFlow<SettingsDialogState>(SettingsDialogState.None)
    private val _isGasPriceSyncing = MutableStateFlow(false)
    private val nextEventId = AtomicLong(1L)
    private val _pendingEvents = MutableStateFlow<List<PendingSettingsUiEvent>>(emptyList())
    val pendingEvents: StateFlow<List<PendingSettingsUiEvent>> = _pendingEvents.asStateFlow()

    private var workLocationLookupJob: Job? = null

    val uiState: StateFlow<SettingsUiState> = buildSettingsUiStateFlow(
        carsFlow = carDao.getAllCars().map { list -> list.map(CarEntity::toModel) },
        preferencesManager = preferencesManager,
        googleDriveService = googleDriveService,
        gasPriceSnapshotDao = gasPriceSnapshotDao,
        isGasPriceSyncing = _isGasPriceSyncing,
        dialogState = _dialogState
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    private val chargingActions = SettingsChargingActionsDelegate(
        preferencesManager = preferencesManager,
        odometerSyncService = odometerSyncService,
        syncSchedulerController = syncSchedulerController,
        workLocationGeocoder = workLocationGeocoder,
        emitEvent = { event -> enqueueEvent(event) },
        setDialog = { dialog -> _dialogState.value = dialog },
        currentUiState = { uiState.value },
        currentCars = ::currentCars
    )

    fun consumeEvent(id: Long) {
        _pendingEvents.update { queue -> queue.filterNot { it.id == id } }
    }

    private fun enqueueEvent(event: SettingsUiEvent) {
        val pending = PendingSettingsUiEvent(id = nextEventId.getAndIncrement(), event = event)
        _pendingEvents.update { queue -> queue + pending }
    }

    fun refreshAuthStatus() {
        viewModelScope.launch {
            val isLinked = odometerSyncService.refreshSmartcarConnectionStatus()
            val gmCar = currentCars().firstOrNull {
                OdometerSyncService.resolveProviderForCar(it) == OdometerSyncService.PROVIDER_SMARTCAR
            }
            if (isLinked && gmCar != null && gmCar.lastOdometerSyncTime == null) {
                val result = odometerSyncService.syncVehicle(gmCar, isManual = true, forceWake = true)
                enqueueEvent(
                    SettingsUiEvent.ShowToast(
                        message = OdometerSyncService.formatSyncResultMessage(gmCar, result),
                        longDuration = true
                    )
                )
            }
        }
    }

    fun dismissDialog() {
        workLocationLookupJob?.cancel()
        workLocationLookupJob = null
        _dialogState.value = SettingsDialogState.None
    }

    fun openGarageNameDialog() {
        _dialogState.value = SettingsDialogState.GarageName(uiState.value.generalBackup.garageName)
    }

    fun saveGarageName(name: String) {
        viewModelScope.launch {
            preferencesManager.setGarageName(name)
            _dialogState.value = SettingsDialogState.None
        }
    }

    fun openGeminiKeyDialog() {
        _dialogState.value = SettingsDialogState.GeminiKey(uiState.value.generalBackup.geminiKey)
    }

    fun saveGeminiKey(key: String) {
        viewModelScope.launch {
            preferencesManager.setGeminiApiKey(key)
            _dialogState.value = SettingsDialogState.None
        }
    }

    fun openAutoDevKeyDialog() {
        _dialogState.value = SettingsDialogState.AutoDevKey(uiState.value.generalBackup.autoDevKey)
    }

    fun saveAutoDevKey(key: String) {
        viewModelScope.launch {
            preferencesManager.setAutoDevApiKey(key)
            _dialogState.value = SettingsDialogState.None
        }
    }

    fun openOilPriceApiKeyDialog() {
        _dialogState.value = SettingsDialogState.OilPriceApiKey(uiState.value.localGasPrice.oilPriceApiKey)
    }

    fun saveOilPriceApiKey(key: String) {
        viewModelScope.launch {
            GasPriceSyncService.updateApiKeyAndScheduleSync(
                apiKey = key,
                preferencesManager = preferencesManager,
                syncSchedulerController = syncSchedulerController
            )
            _dialogState.value = SettingsDialogState.None
        }
    }

    fun openGasPriceStatePickerDialog() {
        _dialogState.value = SettingsDialogState.GasPriceStatePicker(uiState.value.localGasPrice.stateCode)
    }

    fun selectGasPriceState(stateCode: String) {
        viewModelScope.launch {
            if (GasPriceSyncService.updateStateCodeAndScheduleSync(
                    stateCode = stateCode,
                    preferencesManager = preferencesManager,
                    syncSchedulerController = syncSchedulerController
                )
            ) {
                _dialogState.value = SettingsDialogState.None
            }
        }
    }

    fun openFallbackBaselineMpgDialog() {
        _dialogState.value = SettingsDialogState.FallbackBaselineMpg(uiState.value.localGasPrice.fallbackBaselineMpg)
    }

    fun saveFallbackBaselineMpg(mpg: Float) {
        val sanitized = mpg.takeIf { it.isFinite() && it > 0f } ?: return
        viewModelScope.launch {
            preferencesManager.setBaselineMpg(sanitized)
            _dialogState.value = SettingsDialogState.None
        }
    }

    fun setWinterMpgAdjustmentEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setWinterMpgAdjustmentEnabled(enabled)
        }
    }

    fun syncLocalGasPriceNow() {
        val syncService = gasPriceSyncService ?: return
        if (_isGasPriceSyncing.value) return
        viewModelScope.launch {
            _isGasPriceSyncing.value = true
            try {
                val result = syncService.syncTodayWithTrialBackfill()
                val longDuration = result is GasPriceSyncResult.AuthError ||
                    result is GasPriceSyncResult.RateLimited ||
                    result is GasPriceSyncResult.TransientError
                enqueueEvent(
                    SettingsUiEvent.ShowToast(
                        message = GasPriceSyncService.formatSyncResultMessage(result),
                        longDuration = longDuration
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isGasPriceSyncing.value = false
            }
        }
    }

    fun requestGoogleSignIn() {
        val pendingSender = (googleDriveService.authState.value as? DriveAuthState.ReauthorizationRequired)?.intentSender
        if (pendingSender != null) {
            enqueueEvent(SettingsUiEvent.LaunchGoogleDriveConsent(pendingSender))
            return
        }
        viewModelScope.launch {
            when (val result = googleDriveService.requestAuthorization()) {
                is DriveAuthorizationRequestResult.ResolutionRequired -> {
                    enqueueEvent(SettingsUiEvent.LaunchGoogleDriveConsent(result.intentSender))
                }
                is DriveAuthorizationRequestResult.Failed -> {
                    enqueueEvent(SettingsUiEvent.ShowToast(result.message, longDuration = true))
                }
                else -> Unit
            }
        }
    }

    fun handleGoogleDriveAuthResult(resultCode: Int, data: Intent?) {
        viewModelScope.launch {
            val result = googleDriveService.handleAuthorizationActivityResult(resultCode, data)
            if (result is DriveAuthorizationRequestResult.Failed) {
                enqueueEvent(SettingsUiEvent.ShowToast(result.message, longDuration = true))
            }
        }
    }

    fun signOutGoogleDrive() {
        viewModelScope.launch { googleDriveService.disconnect() }
    }

    fun setWakePolicy(policy: WakeProtectionPolicy) {
        viewModelScope.launch { preferencesManager.setWakePolicy(policy) }
    }

    fun setCooldownHours(hours: Int) {
        viewModelScope.launch { preferencesManager.setSyncCooldownHours(hours) }
    }

    fun setDailyPollEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setDailyPollEnabled(enabled)
            if (enabled) {
                syncSchedulerController.scheduleDailyOdometerPoll()
            } else {
                syncSchedulerController.cancelDailyOdometerPoll()
            }
        }
    }

    fun connectSmartcarFromSyncRow() {
        viewModelScope.launch {
            val (id, _) = odometerSyncService.getEffectiveSmartcarCredentials()
            if (!id.isNullOrBlank() || OdometerSyncService.DEFAULT_SMARTCAR_APPLICATION_ID.isNotBlank()) {
                enqueueEvent(SettingsUiEvent.OpenExternalUrl(odometerSyncService.resolveSmartcarAuthUrl(id.orEmpty())))
            } else {
                openSmartcarDialog()
            }
        }
    }

    fun connectTeslaFromSyncRow() {
        viewModelScope.launch {
            val (id, _) = odometerSyncService.getEffectiveTeslaCredentials()
            if (!id.isNullOrBlank()) {
                enqueueEvent(SettingsUiEvent.OpenExternalUrl(odometerSyncService.buildTeslaAuthUrl(id)))
            } else {
                openTeslaDialog()
            }
        }
    }

    fun requestForceWakeSync(car: Car) {
        _dialogState.value = SettingsDialogState.ForceWakeVehicle(car)
    }

    fun confirmForceWakeSync(car: Car) {
        _dialogState.value = SettingsDialogState.None
        viewModelScope.launch {
            enqueueEvent(SettingsUiEvent.ShowToast("Syncing ${car.displayName} odometer..."))
            val result = odometerSyncService.syncVehicle(car, isManual = true, forceWake = true)
            enqueueEvent(
                SettingsUiEvent.ShowToast(
                    message = OdometerSyncService.formatSyncResultMessage(car, result),
                    longDuration = true
                )
            )
            odometerSyncService.syncWallConnectorCharging(currentCars())
        }
    }

    fun openSmartcarDialog() {
        viewModelScope.launch {
            val (id, secret) = odometerSyncService.getEffectiveSmartcarCredentials()
            val (token, _, _) = preferencesManager.getSmartcarTokens()
            _dialogState.value = SettingsDialogState.SmartcarCredentials(
                clientId = id.orEmpty(),
                clientSecret = secret.orEmpty(),
                accessToken = token.orEmpty(),
                isConnected = uiState.value.generalBackup.smartcarConnected
            )
        }
    }

    fun saveSmartcarCredentials(clientId: String, clientSecret: String, accessToken: String) {
        viewModelScope.launch {
            preferencesManager.setSmartcarCredentials(clientId, clientSecret, accessToken)
            _dialogState.value = SettingsDialogState.None
        }
    }

    fun signInSmartcarFromDialog(clientId: String, clientSecret: String, accessToken: String) {
        viewModelScope.launch {
            val tokenToSave = if (clientId.trim().startsWith("client_")) "" else accessToken.ifBlank { null }
            preferencesManager.setSmartcarCredentials(clientId, clientSecret, tokenToSave)
            val url = odometerSyncService.resolveSmartcarAuthUrl(clientId)
            _dialogState.value = SettingsDialogState.None
            enqueueEvent(SettingsUiEvent.OpenExternalUrl(url))
        }
    }

    fun disconnectSmartcar() {
        viewModelScope.launch {
            preferencesManager.disconnectSmartcar()
            _dialogState.value = SettingsDialogState.None
            enqueueEvent(SettingsUiEvent.ShowToast("Smartcar disconnected"))
        }
    }

    fun openTeslaDialog() {
        viewModelScope.launch {
            val (id, secret) = odometerSyncService.getEffectiveTeslaCredentials()
            val (token, _, _) = preferencesManager.getTeslaTokens()
            _dialogState.value = SettingsDialogState.TeslaCredentials(
                clientId = id.orEmpty(),
                clientSecret = secret.orEmpty(),
                accessToken = token.orEmpty(),
                isConnected = uiState.value.generalBackup.teslaConnected,
                includeChargingHistoryScope = OdometerSyncService.hasTeslaChargingHistoryScope(token),
                includeLocationScope = OdometerSyncService.hasTeslaLocationScope(token)
            )
        }
    }

    fun saveTeslaCredentials(clientId: String, clientSecret: String, accessToken: String) {
        viewModelScope.launch {
            preferencesManager.setTeslaCredentials(clientId, clientSecret, accessToken)
            _dialogState.value = SettingsDialogState.None
        }
    }

    fun signInTeslaFromDialog(
        clientId: String,
        clientSecret: String,
        includeLocationScope: Boolean,
        includeChargingHistoryScope: Boolean
    ) {
        viewModelScope.launch {
            preferencesManager.setTeslaCredentials(clientId, clientSecret, accessToken = null)
            val url = odometerSyncService.buildTeslaAuthUrl(
                clientId = clientId,
                includeLocationScope = includeLocationScope,
                includeChargingHistoryScope = includeChargingHistoryScope
            )
            _dialogState.value = SettingsDialogState.None
            enqueueEvent(SettingsUiEvent.OpenExternalUrl(url))
        }
    }

    fun disconnectTesla() {
        viewModelScope.launch {
            preferencesManager.disconnectTesla()
            _dialogState.value = SettingsDialogState.None
            enqueueEvent(SettingsUiEvent.ShowToast("Tesla disconnected"))
        }
    }

    fun launchTeslaOAuth(
        includeLocationScope: Boolean = uiState.value.workCharging.hasTeslaLocationScope,
        includeChargingHistoryScope: Boolean = uiState.value.workCharging.hasTeslaChargingHistoryScope
    ) {
        viewModelScope.launch {
            val (id, _) = odometerSyncService.getEffectiveTeslaCredentials()
            if (!id.isNullOrBlank()) {
                val url = odometerSyncService.buildTeslaAuthUrl(
                    clientId = id,
                    includeLocationScope = includeLocationScope,
                    includeChargingHistoryScope = includeChargingHistoryScope
                )
                enqueueEvent(SettingsUiEvent.OpenExternalUrl(url))
            } else {
                openTeslaDialog()
            }
        }
    }

    fun syncWallConnectors() = viewModelScope.launch { chargingActions.syncWallConnectors() }

    fun assignWallConnector(connectorType: WallConnectorType, selected: Car) = viewModelScope.launch { chargingActions.assignWallConnector(connectorType, selected) }

    fun openChargerSyncTimePicker() {
        val home = uiState.value.homeCharging
        _dialogState.value = SettingsDialogState.ChargerSyncTimePicker(home.chargerSyncHour, home.chargerSyncMinute)
    }

    fun setChargerSyncEnabled(enabled: Boolean) = viewModelScope.launch { chargingActions.setChargerSyncEnabled(enabled) }

    fun saveChargerSyncTime(hour: Int, minute: Int) = viewModelScope.launch { chargingActions.saveChargerSyncTime(hour, minute) }

    fun syncWorkCharging(forceWake: Boolean = false) = viewModelScope.launch { chargingActions.syncWorkCharging(forceWake) }

    fun setWorkChargingSyncEnabled(enabled: Boolean) = viewModelScope.launch { chargingActions.setWorkChargingSyncEnabled(enabled) }

    fun openWorkWindowPicker(isStart: Boolean) {
        val work = uiState.value.workCharging
        _dialogState.value = SettingsDialogState.WorkWindowTimePicker(
            isStart = isStart,
            hour = if (isStart) work.workWindowStartHour else work.workWindowEndHour,
            minute = if (isStart) work.workWindowStartMinute else work.workWindowEndMinute
        )
    }

    fun saveWorkChargingWindow(isStart: Boolean, hour: Int, minute: Int) = viewModelScope.launch { chargingActions.saveWorkChargingWindow(isStart, hour, minute) }

    fun toggleWorkChargingWeekdaysOnly() {
        viewModelScope.launch {
            preferencesManager.setWorkChargingWeekdaysOnly(!uiState.value.workCharging.workChargingWeekdaysOnly)
        }
    }

    fun clearWorkLocation() = viewModelScope.launch { chargingActions.clearWorkLocation() }

    fun openWorkLocationDialog() {
        workLocationLookupJob?.cancel()
        workLocationLookupJob = null
        val work = uiState.value.workCharging
        val lat = work.workLocationLat
        val lng = work.workLocationLng
        val savedAddress = work.workLocationAddress?.trim()?.takeIf { it.isNotEmpty() }
        val hasSaved = lat != null && lng != null
        val isLegacyCoordOnly = hasSaved && savedAddress == null
        val existingLocation = if (hasSaved) {
            GeocodedWorkLocation(
                formattedAddress = savedAddress ?: String.format(Locale.US, "%.4f, %.4f", lat, lng),
                latitude = lat!!,
                longitude = lng!!
            )
        } else {
            null
        }
        _dialogState.value = SettingsDialogState.WorkLocation(
            query = savedAddress.orEmpty(),
            radiusMeters = work.workLocationRadiusMeters,
            selectedLocation = existingLocation,
            hasSavedLocation = hasSaved,
            isLegacyCoordinateOnly = isLegacyCoordOnly
        )
    }

    fun updateWorkLocationQuery(query: String) {
        val current = _dialogState.value as? SettingsDialogState.WorkLocation ?: return
        if (current.query == query) return
        workLocationLookupJob?.cancel()
        workLocationLookupJob = null
        _dialogState.value = current.copy(
            query = query,
            isSearching = false,
            errorMessage = null,
            infoMessage = null,
            candidates = emptyList(),
            selectedLocation = null,
            isLegacyCoordinateOnly = false
        )
    }

    fun updateWorkLocationRadius(radiusMeters: Int) {
        val current = _dialogState.value as? SettingsDialogState.WorkLocation ?: return
        _dialogState.value = current.copy(radiusMeters = radiusMeters.coerceIn(100, 2000))
    }

    fun selectWorkLocationCandidate(candidate: GeocodedWorkLocation) {
        val current = _dialogState.value as? SettingsDialogState.WorkLocation ?: return
        _dialogState.value = current.copy(
            selectedLocation = candidate,
            errorMessage = null,
            infoMessage = null,
            isLegacyCoordinateOnly = false
        )
    }

    fun searchWorkLocationAddress() {
        val current = _dialogState.value as? SettingsDialogState.WorkLocation ?: return
        val trimmedQuery = current.query.trim()
        if (trimmedQuery.isEmpty()) {
            _dialogState.value = current.copy(
                errorMessage = "Enter your work address",
                infoMessage = null
            )
            return
        }
        workLocationLookupJob?.cancel()
        _dialogState.value = current.copy(
            isSearching = true,
            errorMessage = null,
            infoMessage = null
        )
        workLocationLookupJob = viewModelScope.launch {
            val result = chargingActions.geocodeWorkLocation(trimmedQuery)
            val latest = _dialogState.value as? SettingsDialogState.WorkLocation ?: return@launch
            if (latest.query.trim() != trimmedQuery) return@launch
            when (result) {
                is WorkLocationGeocodeResult.Matches -> {
                    val locations = result.locations
                    if (locations.isEmpty()) {
                        _dialogState.value = latest.copy(
                            isSearching = false,
                            candidates = emptyList(),
                            selectedLocation = null,
                            errorMessage = "No matching address found. Try adding the city and state.",
                            infoMessage = null
                        )
                    } else {
                        _dialogState.value = latest.copy(
                            isSearching = false,
                            candidates = locations,
                            selectedLocation = locations.first(),
                            errorMessage = null,
                            infoMessage = if (locations.size > 1) {
                                "Multiple matches found — select your workplace"
                            } else {
                                null
                            },
                            isLegacyCoordinateOnly = false
                        )
                    }
                }
                WorkLocationGeocodeResult.NotFound -> {
                    _dialogState.value = latest.copy(
                        isSearching = false,
                        candidates = emptyList(),
                        selectedLocation = null,
                        errorMessage = "No matching address found. Try adding the city and state.",
                        infoMessage = null
                    )
                }
                is WorkLocationGeocodeResult.Error -> {
                    _dialogState.value = latest.copy(
                        isSearching = false,
                        errorMessage = result.message,
                        infoMessage = null
                    )
                }
            }
        }
    }

    fun saveWorkLocation() {
        val current = _dialogState.value as? SettingsDialogState.WorkLocation ?: return
        if (current.isSearching) return

        val selected = current.selectedLocation
        if (selected != null) {
            val addressToSave = if (current.isLegacyCoordinateOnly) null else selected.formattedAddress
            viewModelScope.launch {
                chargingActions.saveWorkLocation(
                    lat = selected.latitude,
                    lng = selected.longitude,
                    radiusMeters = current.radiusMeters,
                    address = addressToSave
                )
            }
            return
        }

        val trimmedQuery = current.query.trim()
        if (trimmedQuery.isEmpty()) {
            _dialogState.value = current.copy(
                errorMessage = "Enter your work address",
                infoMessage = null
            )
            return
        }

        workLocationLookupJob?.cancel()
        _dialogState.value = current.copy(
            isSearching = true,
            errorMessage = null,
            infoMessage = null
        )
        workLocationLookupJob = viewModelScope.launch {
            val result = chargingActions.geocodeWorkLocation(trimmedQuery)
            val latest = _dialogState.value as? SettingsDialogState.WorkLocation ?: return@launch
            if (latest.query.trim() != trimmedQuery) return@launch
            when (result) {
                is WorkLocationGeocodeResult.Matches -> {
                    val locations = result.locations
                    when {
                        locations.isEmpty() -> {
                            _dialogState.value = latest.copy(
                                isSearching = false,
                                candidates = emptyList(),
                                selectedLocation = null,
                                errorMessage = "No matching address found. Try adding the city and state.",
                                infoMessage = null
                            )
                        }
                        locations.size == 1 -> {
                            val match = locations.first()
                            chargingActions.saveWorkLocation(
                                lat = match.latitude,
                                lng = match.longitude,
                                radiusMeters = latest.radiusMeters,
                                address = match.formattedAddress
                            )
                        }
                        else -> {
                            _dialogState.value = latest.copy(
                                isSearching = false,
                                candidates = locations,
                                selectedLocation = locations.first(),
                                errorMessage = null,
                                infoMessage = "Multiple matches found — confirm your workplace and tap Save",
                                isLegacyCoordinateOnly = false
                            )
                        }
                    }
                }
                WorkLocationGeocodeResult.NotFound -> {
                    _dialogState.value = latest.copy(
                        isSearching = false,
                        candidates = emptyList(),
                        selectedLocation = null,
                        errorMessage = "No matching address found. Try adding the city and state.",
                        infoMessage = null
                    )
                }
                is WorkLocationGeocodeResult.Error -> {
                    _dialogState.value = latest.copy(
                        isSearching = false,
                        errorMessage = result.message,
                        infoMessage = null
                    )
                }
            }
        }
    }

    fun syncSuperchargers() = viewModelScope.launch { chargingActions.syncSuperchargers() }

    fun setSuperchargerSyncEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setSuperchargerSyncEnabled(enabled) }
    }

    fun syncSmartcarDc() = viewModelScope.launch { chargingActions.syncSmartcarDc() }

    fun reconnectSmartcarDc() = viewModelScope.launch { chargingActions.reconnectSmartcarDc() }

    fun setSmartcarDcSyncEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setSmartcarDcSyncEnabled(enabled) }
    }

    fun openExternalUrl(url: String) {
        enqueueEvent(SettingsUiEvent.OpenExternalUrl(url))
    }

    fun exportBackup(uri: Uri) {
        val controller = garageBackupController ?: return
        viewModelScope.launch {
            try {
                val summary = controller.exportBackup(uri)
                enqueueEvent(SettingsUiEvent.ShowToast("Exported backup (${summary.formatSummary()})"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                enqueueEvent(SettingsUiEvent.ShowToast(e.message ?: "Couldn't export backup"))
            }
        }
    }

    fun requestImportBackup(uri: Uri) {
        _dialogState.value = SettingsDialogState.ConfirmImportBackup(uri)
    }

    fun confirmImportBackup(uri: Uri) {
        val controller = garageBackupController ?: return
        _dialogState.value = SettingsDialogState.None
        viewModelScope.launch {
            try {
                val summary = controller.importBackup(uri)
                enqueueEvent(SettingsUiEvent.ShowToast("Restored backup (${summary.formatSummary()})"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                enqueueEvent(SettingsUiEvent.ShowToast(e.message ?: "Couldn't import backup"))
            }
        }
    }

    fun openLoadMockDataDialog() {
        if (!BuildConfig.DEBUG) return
        _dialogState.value = SettingsDialogState.ConfirmLoadMockData
    }

    fun confirmLoadMockData() {
        if (!BuildConfig.DEBUG) return
        val controller = garageBackupController ?: return
        _dialogState.value = SettingsDialogState.None
        viewModelScope.launch {
            try {
                val summary = controller.loadMockData()
                enqueueEvent(SettingsUiEvent.ShowToast("Loaded mock garage (${summary.formatSummary()})"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                enqueueEvent(SettingsUiEvent.ShowToast(e.message ?: "Couldn't load mock data"))
            }
        }
    }

    fun openResetDatabaseDialog() {
        if (!BuildConfig.DEBUG) return
        _dialogState.value = SettingsDialogState.ConfirmResetDatabase
    }

    fun confirmResetDatabase() {
        if (!BuildConfig.DEBUG) return
        val controller = garageBackupController ?: return
        _dialogState.value = SettingsDialogState.None
        viewModelScope.launch {
            try {
                controller.resetDatabase()
                enqueueEvent(SettingsUiEvent.ShowToast("Cleared beta database"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                enqueueEvent(SettingsUiEvent.ShowToast(e.message ?: "Couldn't reset database"))
            }
        }
    }

    private suspend fun currentCars(): List<Car> = uiState.value.vehicleSync.cars.ifEmpty { carDao.getAllCarsList().map(CarEntity::toModel) }
}
