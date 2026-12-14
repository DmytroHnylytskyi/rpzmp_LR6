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
import ua.kpi.windpower.data.notifications.AlertNotificationSettings
import ua.kpi.windpower.data.notifications.AlertSeverity
import ua.kpi.windpower.data.notifications.AlertStatus
import ua.kpi.windpower.data.notifications.ScadaWorkScheduler
import ua.kpi.windpower.di.AppContainer

/**
 * Фільтр журналу сповіщень за станом обробки події.
 */
enum class AlertFilter(val title: String) {
    ALL("Усі"),
    ACTIVE("Активні"),
    ACKNOWLEDGED("Підтверджені"),
    POSTPONED("Відкладені"),
    RESOLVED("Вирішені");

    /** Перевіряє належність події до вибраної групи. */
    fun matches(alert: AlertEvent): Boolean = when (this) {
        ALL -> true
        ACTIVE -> alert.status == AlertStatus.ACTIVE
        ACKNOWLEDGED -> alert.status == AlertStatus.ACKNOWLEDGED
        POSTPONED -> alert.status == AlertStatus.POSTPONED
        RESOLVED -> alert.status == AlertStatus.RESOLVED
    }
}

/**
 * Стан центру сповіщень.
 *
 * @param alerts Події, що відповідають вибраному фільтру.
 * @param settings Поточні налаштування каналів.
 * @param filter Активний фільтр.
 * @param canPostNotifications Ознака наявності системного дозволу.
 * @param activeCount Кількість активних подій.
 * @param criticalCount Кількість невирішених аварій.
 * @param warningCount Кількість невирішених попереджень.
 */
data class NotificationCenterUiState(
    val alerts: List<AlertEvent> = emptyList(),
    val settings: AlertNotificationSettings = AlertNotificationSettings(),
    val filter: AlertFilter = AlertFilter.ALL,
    val canPostNotifications: Boolean = false,
    val activeCount: Int = 0,
    val criticalCount: Int = 0,
    val warningCount: Int = 0
)

/**
 * ViewModel центру локальних сповіщень (ПЗ №18).
 *
 * Забезпечує єдиний стан журналу подій для списку, лічильників і перемикачів
 * каналів. Дії оператора (підтвердження, відкладання, закриття) змінюють стан
 * у репозиторії, тому інтерфейс і системні сповіщення залишаються
 * синхронізованими.
 */
class NotificationCenterViewModel(application: Application) : AndroidViewModel(application) {

    private val container = AppContainer.get(application)
    private val repository = container.sensorRepository
    private val settingsStore = container.alertSettingsStore
    private val notifier = container.alertNotifier

    private val filter = MutableStateFlow(AlertFilter.ALL)
    private val permissionRefresh = MutableStateFlow(0)

    val uiState: StateFlow<NotificationCenterUiState> = combine(
        repository.alerts,
        settingsStore.settings,
        filter,
        permissionRefresh
    ) { alerts, settings, currentFilter, _ ->
        val unresolved = alerts.filter { it.isUnresolved }
        NotificationCenterUiState(
            alerts = alerts.filter { currentFilter.matches(it) },
            settings = settings,
            filter = currentFilter,
            canPostNotifications = notifier.canPostNotifications(),
            activeCount = alerts.count { it.status == AlertStatus.ACTIVE },
            criticalCount = unresolved.count { it.severity == AlertSeverity.CRITICAL },
            warningCount = unresolved.count { it.severity == AlertSeverity.WARNING }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NotificationCenterUiState()
    )

    fun setFilter(value: AlertFilter) {
        filter.value = value
    }

    fun acknowledge(alertId: String) {
        repository.acknowledge(alertId)
    }

    fun postpone(alertId: String) {
        repository.postpone(alertId, POSTPONE_MINUTES)
        ScadaWorkScheduler.scheduleReminder(getApplication(), alertId, POSTPONE_MINUTES)
    }

    fun resolve(alertId: String) {
        repository.resolve(alertId)
    }

    fun resolveAll() {
        repository.resolveAll()
    }

    fun setMasterEnabled(enabled: Boolean) {
        settingsStore.setMasterEnabled(enabled)
    }

    fun setSeverityEnabled(severity: AlertSeverity, enabled: Boolean) {
        settingsStore.setSeverityEnabled(severity, enabled)
    }

    /**
     * Публікує тестове сповіщення заданої важливості для перевірки каналу.
     */
    fun postTestAlert(severity: AlertSeverity) {
        repository.createTestAlert(severity)
    }

    /**
     * Ставить планову перевірку телеметрії через WorkManager.
     */
    fun scheduleHealthCheck(delayMinutes: Long) {
        ScadaWorkScheduler.scheduleHealthCheck(getApplication(), delayMinutes)
    }

    /**
     * Повторно зчитує стан системного дозволу після повернення з діалогу.
     */
    fun refreshPermission() {
        permissionRefresh.value += 1
    }

    private companion object {
        const val POSTPONE_MINUTES = 5L
    }
}
