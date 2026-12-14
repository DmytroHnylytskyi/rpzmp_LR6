package ua.kpi.windpower.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ua.kpi.windpower.data.resources.AccentPalette
import ua.kpi.windpower.data.resources.DeviceResourceMonitor
import ua.kpi.windpower.data.resources.DeviceResourceSnapshot
import ua.kpi.windpower.data.resources.ResourceHistoryPoint
import ua.kpi.windpower.data.resources.ResourceStatusEvaluator
import ua.kpi.windpower.data.resources.ThemePreferencesStore
import ua.kpi.windpower.data.resources.UiThemeSettings

/**
 * Стан екрана моніторингу ресурсів пристрою та налаштування теми (ПЗ №26).
 */
data class DeviceResourcesUiState(
    val snapshot: DeviceResourceSnapshot = DeviceResourceSnapshot(),
    val history: List<ResourceHistoryPoint> = emptyList(),
    val isMonitoringActive: Boolean = true,
    val themeSettings: UiThemeSettings = UiThemeSettings(),
    val avgCpuPct: Float = 0f,
    val peakRamPct: Float = 0f
)

/**
 * ViewModel моніторингу системних ресурсів Android у реальному часі та
 * динамічного керування темою інтерфейсу (ПЗ №26).
 */
class DeviceResourcesViewModel(
    private val monitor: DeviceResourceMonitor,
    private val themeStore: ThemePreferencesStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DeviceResourcesUiState(themeSettings = themeStore.settings.value)
    )
    val uiState: StateFlow<DeviceResourcesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            themeStore.settings.collect { settings ->
                _uiState.update { it.copy(themeSettings = settings) }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                if (_uiState.value.isMonitoringActive) {
                    val sample = monitor.sampleNow()
                    _uiState.update { current ->
                        val nextHistory = ResourceStatusEvaluator.appendHistory(current.history, sample)
                        current.copy(
                            snapshot = sample,
                            history = nextHistory,
                            avgCpuPct = ResourceStatusEvaluator.averageCpu(nextHistory),
                            peakRamPct = ResourceStatusEvaluator.peakRam(nextHistory)
                        )
                    }
                }
                delay(_uiState.value.themeSettings.pollingIntervalMs.coerceIn(500L, 5000L))
            }
        }
    }

    fun toggleMonitoring() {
        _uiState.update { it.copy(isMonitoringActive = !it.isMonitoringActive) }
    }

    fun clearHistory() {
        _uiState.update { it.copy(history = emptyList(), avgCpuPct = 0f, peakRamPct = 0f) }
    }

    fun setDarkTheme(enabled: Boolean) = themeStore.setDarkTheme(enabled)
    fun setAccentPalette(palette: AccentPalette) = themeStore.setAccentPalette(palette)
    fun setCompactMode(enabled: Boolean) = themeStore.setCompactMode(enabled)
    fun setPollingIntervalMs(intervalMs: Long) = themeStore.setPollingIntervalMs(intervalMs)

    class Factory(
        private val monitor: DeviceResourceMonitor,
        private val themeStore: ThemePreferencesStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DeviceResourcesViewModel(monitor, themeStore) as T
        }
    }
}
