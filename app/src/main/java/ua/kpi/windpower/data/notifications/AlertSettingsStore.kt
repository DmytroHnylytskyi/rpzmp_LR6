package ua.kpi.windpower.data.notifications

import android.content.Context
import ua.kpi.windpower.data.sensors.SensorThreshold
import ua.kpi.windpower.data.sensors.SensorThresholdCodec
import ua.kpi.windpower.data.sensors.SensorThresholds
import ua.kpi.windpower.data.sensors.SensorType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Налаштування каналів локальних сповіщень.
 *
 * @param masterEnabled Головний перемикач сповіщень.
 * @param criticalEnabled Показ аварійних подій.
 * @param warningEnabled Показ попереджень.
 * @param systemEnabled Показ службових повідомлень і результатів планових
 * перевірок.
 */
data class AlertNotificationSettings(
    val masterEnabled: Boolean = true,
    val criticalEnabled: Boolean = true,
    val warningEnabled: Boolean = true,
    val systemEnabled: Boolean = true
) {
    /** Перевіряє, чи дозволено показ події заданої важливості. */
    fun allows(severity: AlertSeverity): Boolean {
        if (!masterEnabled) return false
        return when (severity) {
            AlertSeverity.CRITICAL -> criticalEnabled
            AlertSeverity.WARNING -> warningEnabled
            AlertSeverity.INFO -> systemEnabled
        }
    }
}

/**
 * Локальне сховище налаштувань сповіщень і порогових значень.
 *
 * Використовується SharedPreferences, оскільки обсяг даних невеликий, а доступ
 * потрібен синхронно під час старту фонового працівника WorkManager. Поточний
 * стан налаштувань експонується як [StateFlow], що забезпечує реактивне
 * оновлення екранів після зміни перемикачів.
 */
class AlertSettingsStore(context: Context) {

    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AlertNotificationSettings> = _settings.asStateFlow()

    private val _thresholds = MutableStateFlow(readThresholds())
    val thresholds: StateFlow<Map<SensorType, SensorThreshold>> = _thresholds.asStateFlow()

    fun setMasterEnabled(enabled: Boolean) {
        update { copy(masterEnabled = enabled) }
    }

    fun setSeverityEnabled(severity: AlertSeverity, enabled: Boolean) {
        update {
            when (severity) {
                AlertSeverity.CRITICAL -> copy(criticalEnabled = enabled)
                AlertSeverity.WARNING -> copy(warningEnabled = enabled)
                AlertSeverity.INFO -> copy(systemEnabled = enabled)
            }
        }
    }

    /**
     * Зберігає конфігурацію порогів для одного давача та оновлює поточний стан.
     */
    fun saveThreshold(threshold: SensorThreshold) {
        val updated = _thresholds.value + (threshold.type to threshold)
        preferences.edit()
            .putString(KEY_THRESHOLDS, SensorThresholdCodec.encode(updated))
            .apply()
        _thresholds.value = updated
    }

    /** Відновлює типові пороги, передбачені для обладнання вітропарку. */
    fun resetThresholds() {
        preferences.edit()
            .putString(KEY_THRESHOLDS, SensorThresholdCodec.encode(SensorThresholds.DEFAULT))
            .apply()
        _thresholds.value = SensorThresholds.DEFAULT
    }

    private fun update(transform: AlertNotificationSettings.() -> AlertNotificationSettings) {
        val updated = _settings.value.transform()
        preferences.edit()
            .putBoolean(KEY_MASTER, updated.masterEnabled)
            .putBoolean(KEY_CRITICAL, updated.criticalEnabled)
            .putBoolean(KEY_WARNING, updated.warningEnabled)
            .putBoolean(KEY_SYSTEM, updated.systemEnabled)
            .apply()
        _settings.value = updated
    }

    private fun readSettings(): AlertNotificationSettings = AlertNotificationSettings(
        masterEnabled = preferences.getBoolean(KEY_MASTER, true),
        criticalEnabled = preferences.getBoolean(KEY_CRITICAL, true),
        warningEnabled = preferences.getBoolean(KEY_WARNING, true),
        systemEnabled = preferences.getBoolean(KEY_SYSTEM, true)
    )

    private fun readThresholds(): Map<SensorType, SensorThreshold> =
        SensorThresholdCodec.decode(
            raw = preferences.getString(KEY_THRESHOLDS, null),
            defaults = SensorThresholds.DEFAULT
        )

    private companion object {
        const val PREFERENCES_NAME = "scada_alert_settings"
        const val KEY_MASTER = "master_enabled"
        const val KEY_CRITICAL = "critical_enabled"
        const val KEY_WARNING = "warning_enabled"
        const val KEY_SYSTEM = "system_enabled"
        const val KEY_THRESHOLDS = "sensor_thresholds"
    }
}
