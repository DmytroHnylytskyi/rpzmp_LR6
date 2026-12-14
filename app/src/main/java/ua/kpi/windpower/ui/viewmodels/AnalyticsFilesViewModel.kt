package ua.kpi.windpower.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ua.kpi.windpower.data.analytics.AnalyticsFileRepository
import ua.kpi.windpower.data.analytics.AnalyticsFormat
import ua.kpi.windpower.data.analytics.AnalyticsPeriodFilter
import ua.kpi.windpower.data.analytics.AnalyticsQueryEngine
import ua.kpi.windpower.data.analytics.AnalyticsSortOption
import ua.kpi.windpower.data.analytics.AnalyticsStatus
import ua.kpi.windpower.data.analytics.AnalyticsSummary
import ua.kpi.windpower.data.analytics.WindAnalyticsRecord

/**
 * Стан екрана роботи з аналітичними файлами CSV та JSON (ПЗ №22).
 */
data class AnalyticsFilesUiState(
    val activeFormat: AnalyticsFormat = AnalyticsFormat.CSV,
    val activeFileName: String = "wind_analytics.csv",
    val activeFileSizeBytes: Long = 0L,
    val rawFilePreview: String = "",
    val allRecordsCount: Int = 0,
    val filteredRecords: List<WindAnalyticsRecord> = emptyList(),
    val summary: AnalyticsSummary = AnalyticsSummary(),
    val periodFilter: AnalyticsPeriodFilter = AnalyticsPeriodFilter.ALL,
    val statusFilter: AnalyticsStatus? = null,
    val sortOption: AnalyticsSortOption = AnalyticsSortOption.DATE_DESC,
    val stationInput: String = "Приморська ВЕС",
    val windInput: String = "11.5",
    val powerInput: String = "14.2",
    val tempInput: String = "69.0",
    val statusInput: AnalyticsStatus = AnalyticsStatus.OPTIMAL,
    val notesInput: String = "",
    val formError: String? = null,
    val showRawPreview: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val warnings: List<String> = emptyList(),
    val isLoading: Boolean = false
)

private data class AnalyticsFormAndFilterState(
    val periodFilter: AnalyticsPeriodFilter = AnalyticsPeriodFilter.ALL,
    val statusFilter: AnalyticsStatus? = null,
    val sortOption: AnalyticsSortOption = AnalyticsSortOption.DATE_DESC,
    val stationInput: String = "Приморська ВЕС",
    val windInput: String = "11.5",
    val powerInput: String = "14.2",
    val tempInput: String = "69.0",
    val statusInput: AnalyticsStatus = AnalyticsStatus.OPTIMAL,
    val notesInput: String = "",
    val formError: String? = null,
    val showRawPreview: Boolean = false
)

/**
 * ViewModel екрана аналітики CSV та JSON (ПЗ №22).
 *
 * Поєднує реактивний потік сховища [AnalyticsFileRepository] із локальними
 * параметрами фільтрації, сортування та форми додавання запису.
 */
class AnalyticsFilesViewModel(
    private val repository: AnalyticsFileRepository
) : ViewModel() {

    private val localState = MutableStateFlow(AnalyticsFormAndFilterState())

    val uiState: StateFlow<AnalyticsFilesUiState> = combine(
        repository.state,
        localState
    ) { repo, local ->
        val filtered = AnalyticsQueryEngine.filterAndSort(
            records = repo.records,
            period = local.periodFilter,
            statusFilter = local.statusFilter,
            stationQuery = "",
            sortOption = local.sortOption,
            nowMs = System.currentTimeMillis()
        )
        AnalyticsFilesUiState(
            activeFormat = repo.activeFormat,
            activeFileName = repo.activeFileName,
            activeFileSizeBytes = repo.activeFileSizeBytes,
            rawFilePreview = repo.rawFilePreview,
            allRecordsCount = repo.records.size,
            filteredRecords = filtered,
            summary = AnalyticsQueryEngine.summarize(filtered),
            periodFilter = local.periodFilter,
            statusFilter = local.statusFilter,
            sortOption = local.sortOption,
            stationInput = local.stationInput,
            windInput = local.windInput,
            powerInput = local.powerInput,
            tempInput = local.tempInput,
            statusInput = local.statusInput,
            notesInput = local.notesInput,
            formError = local.formError,
            showRawPreview = local.showRawPreview,
            statusMessage = repo.statusMessage,
            errorMessage = repo.errorMessage,
            warnings = repo.warnings,
            isLoading = repo.isLoading
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnalyticsFilesUiState(isLoading = true)
    )

    init {
        viewModelScope.launch {
            repository.ensureInitialized()
        }
    }

    fun switchFormat(format: AnalyticsFormat) {
        viewModelScope.launch { repository.switchFormat(format) }
    }

    fun reloadFile() {
        viewModelScope.launch { repository.reloadActiveFormat() }
    }

    fun setPeriodFilter(period: AnalyticsPeriodFilter) {
        localState.update { it.copy(periodFilter = period) }
    }

    fun setStatusFilter(status: AnalyticsStatus?) {
        localState.update { it.copy(statusFilter = status) }
    }

    fun setSortOption(sort: AnalyticsSortOption) {
        localState.update { it.copy(sortOption = sort) }
    }

    fun updateStationInput(value: String) {
        localState.update { it.copy(stationInput = value, formError = null) }
    }

    fun updateWindInput(value: String) {
        localState.update { it.copy(windInput = value, formError = null) }
    }

    fun updatePowerInput(value: String) {
        localState.update { it.copy(powerInput = value, formError = null) }
    }

    fun updateTempInput(value: String) {
        localState.update { it.copy(tempInput = value, formError = null) }
    }

    fun updateStatusInput(status: AnalyticsStatus) {
        localState.update { it.copy(statusInput = status) }
    }

    fun updateNotesInput(value: String) {
        localState.update { it.copy(notesInput = value) }
    }

    fun toggleRawPreview() {
        localState.update { it.copy(showRawPreview = !it.showRawPreview) }
    }

    fun saveNewRecord() {
        val current = localState.value
        val station = current.stationInput.trim()
        val wind = current.windInput.trim().replace(',', '.').toDoubleOrNull()
        val power = current.powerInput.trim().replace(',', '.').toDoubleOrNull()
        val temp = current.tempInput.trim().replace(',', '.').toDoubleOrNull()

        val error = when {
            station.length < 3 -> "Вкажіть назву ВЕС (мінімум 3 символи)"
            wind == null || wind < 0.0 || wind > 45.0 -> "Швидкість вітру має бути в межах 0..45 м/с"
            power == null || power < 0.0 || power > 200.0 -> "Потужність має бути в межах 0..200 МВт"
            temp == null || temp < -30.0 || temp > 130.0 -> "Температура генератора поза межами -30..130 °C"
            else -> null
        }
        if (error != null) {
            localState.update { it.copy(formError = error) }
            return
        }

        val eff = if (wind!! >= 3.0 && power!! > 0.0) {
            (46.0 - kotlin.math.abs(wind - 10.0) * 0.7).coerceIn(22.0, 50.0)
        } else {
            0.0
        }

        localState.update { it.copy(formError = null, notesInput = "") }
        viewModelScope.launch {
            repository.addRecord(
                stationName = station,
                windSpeedMps = wind,
                powerMw = power!!,
                temperatureC = temp!!,
                efficiencyPct = eff,
                status = current.statusInput,
                notes = current.notesInput.ifBlank { "Додано оператором (${uiState.value.activeFormat.label})" }
            )
        }
    }

    fun deleteRecord(recordId: String) {
        viewModelScope.launch { repository.deleteRecord(recordId) }
    }

    fun resetSample() {
        viewModelScope.launch { repository.resetToSampleDataset() }
    }

    fun exportToUri(uri: Uri) {
        viewModelScope.launch { repository.exportActiveToUri(uri) }
    }

    fun importFromUri(uri: Uri) {
        viewModelScope.launch { repository.importFromUri(uri) }
    }

    class Factory(
        private val repository: AnalyticsFileRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AnalyticsFilesViewModel(repository) as T
        }
    }
}
