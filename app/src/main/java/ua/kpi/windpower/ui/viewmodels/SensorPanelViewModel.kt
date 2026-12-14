package ua.kpi.windpower.ui.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ua.kpi.windpower.data.notifications.AlertEvent
import ua.kpi.windpower.data.notifications.AlertSeverity
import ua.kpi.windpower.data.notifications.ScadaWorkScheduler
import ua.kpi.windpower.data.sensors.CpsTelemetryFrame
import ua.kpi.windpower.data.sensors.ReadingQuality
import ua.kpi.windpower.data.sensors.SensorCategory
import ua.kpi.windpower.data.sensors.SensorPanelFilter
import ua.kpi.windpower.data.sensors.SensorReading
import ua.kpi.windpower.data.sensors.SensorSortOption
import ua.kpi.windpower.data.sensors.SensorThreshold
import ua.kpi.windpower.data.sensors.SensorType
import ua.kpi.windpower.di.AppContainer

/**
 * Стан панелі моніторингу сенсорів.
 *
 * @param readings Відфільтрований і впорядкований перелік відліків.
 * @param selectedTypes Давачі, вибрані користувачем.
 * @param availableTypes Давачі, фізично доступні на пристрої або в моделі.
 * @param category Активний фільтр категорії.
 * @param onlyAbnormal Ознака показу лише відхилень.
 * @param sort Режим сортування.
 * @param thresholds Поточні порогові значення.
 * @param history Історія відліків для мініатюрних трендів.
 * @param windDirectionDeg Напрямок вітру для стрілки компонента.
 * @param stressMode Стан стресового сценарію.
 * @param alerts Останні події журналу.
 * @param lastFrame Останній кадр модельованої телеметрії.
 * @param abnormalCount Кількість показників поза нормою серед вибраних.
 */
data class SensorPanelUiState(
    val readings: List<SensorReading> = emptyList(),
    val selectedTypes: Set<SensorType> = emptySet(),
    val availableTypes: Set<SensorType> = emptySet(),
    val category: SensorCategory? = null,
    val onlyAbnormal: Boolean = false,
    val sort: SensorSortOption = SensorSortOption.NAME,
    val thresholds: Map<SensorType, SensorThreshold> = emptyMap(),
    val history: Map<SensorType, List<SensorReading>> = emptyMap(),
    val windDirectionDeg: Float = 0f,
    val stressMode: Boolean = false,
    val alerts: List<AlertEvent> = emptyList(),
    val lastFrame: CpsTelemetryFrame? = null,
    val abnormalCount: Int = 0
)

/**
 * ViewModel панелі сенсорів (ПЗ №17).
 *
 * Поєднує реактивні потоки репозиторію телеметрії з локальним станом
 * інтерфейсу (категорія, сортування, режим показу відхилень) і формує єдиний
 * незмінний стан для Compose. Завдяки цьому зміна порогів, вибір давачів або
 * перехід у стресовий режим автоматично перераховують таблицю та графічний
 * компонент без ручного оновлення екрана.
 */
class SensorPanelViewModel(application: Application) : AndroidViewModel(application) {

    private val container = AppContainer.get(application)
    private val repository = container.sensorRepository

    private val category = MutableStateFlow<SensorCategory?>(null)
    private val onlyAbnormal = MutableStateFlow(false)
    private val sort = MutableStateFlow(SensorSortOption.NAME)

    private val sensorFlow = combine(
        repository.readings,
        repository.selectedTypes,
        repository.availableTypes,
        repository.thresholds,
        repository.history
    ) { readings, selected, available, thresholds, history ->
        SensorBaseState(readings, selected, available, thresholds, history)
    }

    private val preferenceFlow = combine(
        category,
        onlyAbnormal,
        sort
    ) { currentCategory, abnormalOnly, currentSort ->
        PreferenceState(currentCategory, abnormalOnly, currentSort)
    }

    private val systemFlow = combine(
        repository.alerts,
        repository.windDirectionDeg,
        repository.stressMode,
        repository.lastFrame
    ) { alerts, windDirection, stressMode, frame ->
        SystemState(alerts, windDirection, stressMode, frame)
    }

    val uiState: StateFlow<SensorPanelUiState> = combine(
        sensorFlow,
        preferenceFlow,
        systemFlow
    ) { sensors, preferences, system ->
        val visible = SensorPanelFilter.apply(
            readings = sensors.readings,
            selectedTypes = sensors.selectedTypes,
            category = preferences.category,
            onlyAbnormal = preferences.onlyAbnormal,
            sort = preferences.sort
        )
        SensorPanelUiState(
            readings = visible,
            selectedTypes = sensors.selectedTypes,
            availableTypes = sensors.availableTypes,
            category = preferences.category,
            onlyAbnormal = preferences.onlyAbnormal,
            sort = preferences.sort,
            thresholds = sensors.thresholds,
            history = sensors.history,
            windDirectionDeg = system.windDirection,
            stressMode = system.stressMode,
            alerts = system.alerts,
            lastFrame = system.frame,
            abnormalCount = visible.count {
                it.quality == ReadingQuality.WARNING || it.quality == ReadingQuality.CRITICAL
            }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SensorPanelUiState()
    )

    fun setCategory(value: SensorCategory?) {
        category.value = value
    }

    fun setOnlyAbnormal(value: Boolean) {
        onlyAbnormal.value = value
    }

    fun setSort(value: SensorSortOption) {
        sort.value = value
    }

    fun toggleType(type: SensorType) {
        repository.toggleSelection(type)
    }

    fun setStressMode(enabled: Boolean) {
        repository.setStressMode(enabled)
    }

    /**
     * Зберігає нові межі попередження та аварії для вибраного давача.
     */
    fun updateThreshold(type: SensorType, warningHigh: Double, criticalHigh: Double) {
        val current = repository.thresholds.value[type] ?: SensorThreshold(type)
        repository.updateThreshold(
            current.copy(
                warningHigh = warningHigh,
                criticalHigh = criticalHigh,
                enabled = true
            )
        )
    }

    fun resetThresholds() {
        repository.resetThresholds()
    }

    fun postTestAlert(severity: AlertSeverity) {
        repository.createTestAlert(severity)
    }

    /**
     * Ставить одноразову перевірку телеметрії через WorkManager.
     */
    fun scheduleHealthCheck(delayMinutes: Long) {
        ScadaWorkScheduler.scheduleHealthCheck(getApplication(), delayMinutes)
    }

    private data class SensorBaseState(
        val readings: Map<SensorType, SensorReading>,
        val selectedTypes: Set<SensorType>,
        val availableTypes: Set<SensorType>,
        val thresholds: Map<SensorType, SensorThreshold>,
        val history: Map<SensorType, List<SensorReading>>
    )

    private data class PreferenceState(
        val category: SensorCategory?,
        val onlyAbnormal: Boolean,
        val sort: SensorSortOption
    )

    private data class SystemState(
        val alerts: List<AlertEvent>,
        val windDirection: Float,
        val stressMode: Boolean,
        val frame: CpsTelemetryFrame?
    )
}
