package com.example.car_logger.ui.screens.home

import com.example.car_logger.data.vehicle.ComparisonVehicleCatalog
import com.example.car_logger.services.FuelEconomyMenuOption
import com.example.car_logger.ui.screens.home.tabs.insights.ComparisonVehiclePickerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns offline EPA catalog search and cascading FuelEconomy.gov lookup state for the comparison picker.
 */
internal class ComparisonCatalogController(
    private val scope: CoroutineScope,
    private val comparisonVehicleCatalog: ComparisonVehicleCatalog
) {
    private val _comparisonPickerState = MutableStateFlow(ComparisonVehiclePickerUiState())
    val comparisonPickerState: StateFlow<ComparisonVehiclePickerUiState> = _comparisonPickerState.asStateFlow()

    private var catalogSearchJob: Job? = null
    private var liveLookupJob: Job? = null

    fun openComparisonVehiclePicker() {
        _comparisonPickerState.update { it.copy(liveErrorMessage = null) }
        searchComparisonCatalog("")
    }

    fun searchComparisonCatalog(query: String) {
        _comparisonPickerState.update { it.copy(searchQuery = query) }
        catalogSearchJob?.cancel()
        catalogSearchJob = scope.launch {
            val results = withContext(Dispatchers.IO) {
                comparisonVehicleCatalog.searchBundled(query)
            }
            _comparisonPickerState.update { state ->
                if (state.searchQuery == query) state.copy(searchResults = results) else state
            }
        }
    }

    fun openLiveComparisonLookup() {
        val current = _comparisonPickerState.value
        if (current.availableYears.isEmpty() && !current.isLoadingYears) {
            loadLiveYears()
        }
    }

    fun selectLiveComparisonYear(year: Int) {
        runLiveLookup(
            onStart = {
                it.copy(
                    selectedYear = year,
                    availableMakes = emptyList(),
                    selectedMake = null,
                    availableModels = emptyList(),
                    selectedModel = null,
                    availableOptions = emptyList(),
                    selectedOption = null,
                    resolvedVehicle = null,
                    isLoadingYears = false,
                    isLoadingMakes = true,
                    isLoadingModels = false,
                    isLoadingOptions = false,
                    isLoadingVehicleDetail = false,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveMakes(year) },
            onSuccess = { state, makes ->
                state.copy(
                    availableMakes = makes,
                    isLoadingMakes = false,
                    liveErrorMessage = if (makes.isEmpty()) "No makes found for $year." else null
                )
            },
            onError = { state, message -> state.copy(isLoadingMakes = false, liveErrorMessage = message) }
        )
    }

    fun selectLiveComparisonMake(make: String) {
        val year = _comparisonPickerState.value.selectedYear ?: return
        runLiveLookup(
            onStart = {
                it.copy(
                    selectedMake = make,
                    availableModels = emptyList(),
                    selectedModel = null,
                    availableOptions = emptyList(),
                    selectedOption = null,
                    resolvedVehicle = null,
                    isLoadingModels = true,
                    isLoadingOptions = false,
                    isLoadingVehicleDetail = false,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveModels(year, make) },
            onSuccess = { state, models ->
                state.copy(
                    availableModels = models,
                    isLoadingModels = false,
                    liveErrorMessage = if (models.isEmpty()) "No models found for $year $make." else null
                )
            },
            onError = { state, message -> state.copy(isLoadingModels = false, liveErrorMessage = message) }
        )
    }

    fun selectLiveComparisonModel(model: String) {
        val year = _comparisonPickerState.value.selectedYear ?: return
        val make = _comparisonPickerState.value.selectedMake ?: return
        runLiveLookup(
            onStart = {
                it.copy(
                    selectedModel = model,
                    availableOptions = emptyList(),
                    selectedOption = null,
                    resolvedVehicle = null,
                    isLoadingOptions = true,
                    isLoadingVehicleDetail = false,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveOptions(year, make, model) },
            onSuccess = { state, options ->
                state.copy(
                    availableOptions = options,
                    isLoadingOptions = false,
                    liveErrorMessage = if (options.isEmpty()) "No EPA trims found for $year $make $model." else null
                )
            },
            onError = { state, message -> state.copy(isLoadingOptions = false, liveErrorMessage = message) },
            onAfterSuccess = { options ->
                if (options.size == 1) {
                    selectLiveComparisonOption(options.first())
                }
            }
        )
    }

    fun selectLiveComparisonOption(option: FuelEconomyMenuOption) {
        runLiveLookup(
            onStart = {
                it.copy(
                    selectedOption = option,
                    resolvedVehicle = null,
                    isLoadingVehicleDetail = true,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveVehicleDetail(option.value) },
            onSuccess = { state, detail ->
                if (detail != null && detail.combinedMpg > 0f) {
                    state.copy(
                        resolvedVehicle = detail,
                        isLoadingVehicleDetail = false,
                        liveErrorMessage = null
                    )
                } else {
                    state.copy(
                        resolvedVehicle = null,
                        isLoadingVehicleDetail = false,
                        liveErrorMessage = "EPA combined MPG is unavailable for this configuration."
                    )
                }
            },
            onError = { state, message ->
                state.copy(isLoadingVehicleDetail = false, liveErrorMessage = message)
            }
        )
    }

    fun retryLiveComparisonLookup() {
        val state = _comparisonPickerState.value
        val option = state.selectedOption
        val model = state.selectedModel
        val make = state.selectedMake
        val year = state.selectedYear
        when {
            option != null && state.resolvedVehicle == null -> selectLiveComparisonOption(option)
            model != null && state.availableOptions.isEmpty() -> selectLiveComparisonModel(model)
            make != null && state.availableModels.isEmpty() -> selectLiveComparisonMake(make)
            year != null && state.availableMakes.isEmpty() -> selectLiveComparisonYear(year)
            else -> loadLiveYears()
        }
    }

    private fun loadLiveYears() {
        runLiveLookup(
            onStart = {
                it.copy(
                    isLoadingYears = true,
                    liveErrorMessage = null
                )
            },
            fetch = { comparisonVehicleCatalog.fetchLiveYears() },
            onSuccess = { state, years ->
                state.copy(
                    availableYears = years,
                    isLoadingYears = false,
                    liveErrorMessage = if (years.isEmpty()) "No EPA model years returned." else null
                )
            },
            onError = { state, message -> state.copy(isLoadingYears = false, liveErrorMessage = message) }
        )
    }

    private fun <T> runLiveLookup(
        onStart: (ComparisonVehiclePickerUiState) -> ComparisonVehiclePickerUiState,
        fetch: suspend () -> Result<T>,
        onSuccess: (ComparisonVehiclePickerUiState, T) -> ComparisonVehiclePickerUiState,
        onError: (ComparisonVehiclePickerUiState, String) -> ComparisonVehiclePickerUiState,
        onAfterSuccess: ((T) -> Unit)? = null
    ) {
        liveLookupJob?.cancel()
        _comparisonPickerState.update(onStart)
        liveLookupJob = scope.launch {
            val result = fetch()
            _comparisonPickerState.update { state ->
                result.fold(
                    onSuccess = { value -> onSuccess(state, value) },
                    onFailure = { error ->
                        onError(state, error.message?.takeIf { it.isNotBlank() } ?: "Unable to reach FuelEconomy.gov.")
                    }
                )
            }
            result.onSuccess { value -> onAfterSuccess?.invoke(value) }
        }
    }
}
