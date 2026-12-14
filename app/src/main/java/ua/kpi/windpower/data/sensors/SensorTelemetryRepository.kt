package ua.kpi.windpower.data.sensors

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ua.kpi.windpower.data.notifications.AlertEvent
import ua.kpi.windpower.data.notifications.AlertPolicy
import ua.kpi.windpower.data.notifications.AlertSeverity
import ua.kpi.windpower.data.notifications.AlertStatus
import ua.kpi.windpower.data.notifications.AlertSettingsStore
import ua.kpi.windpower.data.notifications.SensorTelemetryPublisher
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Репозиторій телеметрії сенсорів кіберфізичної системи.
 *
 * Об'єднує два незалежні джерела даних:
 * 1. апаратні сенсори мобільного пристрою, що надходять через [PhoneSensorSource];
 * 2. імітаційну модель вітрової електростанції [CpsTelemetrySimulator], яка
 *    відтворює температуру генератора, струм і напругу колекторних шин.
 *
 * Для кожного відліку обчислюється якісна оцінка відносно налаштованих порогів,
 * після чого формується подія журналу сповіщень. Репозиторій є єдиним джерелом
 * істини для панелі сенсорів, екрана сповіщень і фонового працівника
 * WorkManager, завдяки чому стан інтерфейсу та системних повідомлень
 * залишається узгодженим.
 *
 * Оновлення стану виконується у власній області корутин із життєвим циклом
 * застосунку; колекції [readings], [history] і [alerts] є реактивними та
 * придатними для безпосереднього підписання з ViewModel.
 */
class SensorTelemetryRepository(
    context: Context,
    private val phoneSensors: PhoneSensorSource,
    private val settingsStore: AlertSettingsStore,
    private val simulator: CpsTelemetrySimulator = CpsTelemetrySimulator()
) : SensorTelemetryPublisher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val alertLock = Any()
    private val started = AtomicBoolean(false)
    private val sessionStartMs = System.currentTimeMillis()

    private val _readings = MutableStateFlow<Map<SensorType, SensorReading>>(emptyMap())
    val readings: StateFlow<Map<SensorType, SensorReading>> = _readings.asStateFlow()

    private val _history = MutableStateFlow<Map<SensorType, List<SensorReading>>>(emptyMap())
    val history: StateFlow<Map<SensorType, List<SensorReading>>> = _history.asStateFlow()

    private val _alerts = MutableStateFlow<List<AlertEvent>>(emptyList())
    override val alerts: StateFlow<List<AlertEvent>> = _alerts.asStateFlow()

    private val _newAlerts = MutableSharedFlow<AlertEvent>(extraBufferCapacity = 64)
    override val newAlerts: SharedFlow<AlertEvent> = _newAlerts.asSharedFlow()

    private val _availableTypes = MutableStateFlow(
        phoneSensors.availableTypes() + CPS_TYPES
    )
    val availableTypes: StateFlow<Set<SensorType>> = _availableTypes.asStateFlow()

    private val _selectedTypes = MutableStateFlow(
        CPS_TYPES + phoneSensors.availableTypes()
            .intersect(setOf(SensorType.ACCELEROMETER, SensorType.GYROSCOPE, SensorType.LIGHT))
    )
    val selectedTypes: StateFlow<Set<SensorType>> = _selectedTypes.asStateFlow()

    private val _stressMode = MutableStateFlow(false)
    val stressMode: StateFlow<Boolean> = _stressMode.asStateFlow()

    private val _windDirectionDeg = MutableStateFlow(0f)
    val windDirectionDeg: StateFlow<Float> = _windDirectionDeg.asStateFlow()

    private val _lastFrame = MutableStateFlow<CpsTelemetryFrame?>(null)
    val lastFrame: StateFlow<CpsTelemetryFrame?> = _lastFrame.asStateFlow()

    val thresholds: StateFlow<Map<SensorType, SensorThreshold>> = settingsStore.thresholds

    /**
     * Запускає збирання даних із двох джерел. Повторний виклик не створює
     * дублювальних підписок завдяки атомарному прапорцю [started].
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        startCpsStream()
        startPhoneSensorStreams()
    }

    /** Вмикає або вимикає стресовий сценарій модельованої телеметрії. */
    fun setStressMode(enabled: Boolean) {
        _stressMode.value = enabled
    }

    /** Додає або вилучає давач із переліку відображуваних на панелі. */
    fun toggleSelection(type: SensorType) {
        _selectedTypes.update { current ->
            if (type in current) current - type else current + type
        }
    }

    /** Зберігає нову конфігурацію порогів і повторно перевіряє поточний відлік. */
    fun updateThreshold(threshold: SensorThreshold) {
        settingsStore.saveThreshold(threshold)
        revalidate(threshold.type)
    }

    /** Відновлює типові пороги та повторно перевіряє всі доступні давачі. */
    fun resetThresholds() {
        settingsStore.resetThresholds()
        _readings.value.keys.forEach(::revalidate)
    }

    /** Підтверджує подію оператором. */
    fun acknowledge(alertId: String) = updateAlertStatus(alertId, AlertStatus.ACKNOWLEDGED)

    /**
     * Відкладає подію на заданий інтервал. Показ сповіщення повторюється
     * фоновим працівником після завершення інтервалу.
     */
    fun postpone(alertId: String, minutes: Long) = updateAlertStatus(
        alertId = alertId,
        status = AlertStatus.POSTPONED,
        postponedUntilMs = System.currentTimeMillis() + minutes * 60_000L
    )

    /** Позначає подію вирішеною вручну. */
    fun resolve(alertId: String) = updateAlertStatus(alertId, AlertStatus.RESOLVED)

    /** Позначає всі активні події вирішеними. */
    fun resolveAll() {
        synchronized(alertLock) {
            _alerts.update { list ->
                list.map { if (it.isUnresolved) it.copy(status = AlertStatus.RESOLVED) else it }
            }
        }
    }

    /**
     * Повторно активує відкладену подію. Викликається працівником
     * [AlertReminderWorker] після завершення інтервалу відкладання.
     */
    fun reactivate(alertId: String) {
        val alert = synchronized(alertLock) {
            _alerts.value.firstOrNull { it.id == alertId }
        } ?: return
        if (alert.status != AlertStatus.POSTPONED) return

        val updated = alert.copy(status = AlertStatus.ACTIVE, postponedUntilMs = null)
        synchronized(alertLock) {
            _alerts.update { list -> list.map { if (it.id == updated.id) updated else it } }
        }
        _newAlerts.tryEmit(updated)
    }

    /**
     * Формує тестову подію заданої важливості. Використовується для перевірки
     * каналів сповіщень без очікування реального відхилення телеметрії.
     */
    fun createTestAlert(severity: AlertSeverity) {
        val type = SensorType.GENERATOR_TEMPERATURE
        val threshold = thresholds.value[type] ?: SensorThreshold(type)
        val limit = when (severity) {
            AlertSeverity.CRITICAL -> threshold.criticalHigh ?: 95.0
            AlertSeverity.WARNING -> threshold.warningHigh ?: 80.0
            AlertSeverity.INFO -> 0.0
        }
        val value = if (severity == AlertSeverity.INFO) limit else limit + 2.4
        val quality = when (severity) {
            AlertSeverity.CRITICAL -> ReadingQuality.CRITICAL
            AlertSeverity.WARNING -> ReadingQuality.WARNING
            AlertSeverity.INFO -> ReadingQuality.NORMAL
        }
        val reading = SensorReading(
            type = type,
            value = value,
            timestampMs = System.currentTimeMillis(),
            quality = quality
        )
        publishAlert(buildAlert(reading, threshold, severity))
    }

    /**
     * Виконує планове опитування за запитом WorkManager: знімає кадр
     * телеметрії, перевіряє пороги та додає службовий запис до журналу.
     */
    fun performScheduledCheck() {
        val now = System.currentTimeMillis()
        val frame = simulator.frameAt(currentElapsedSeconds(), _stressMode.value, now)
        publishFrame(frame)

        val violated = synchronized(alertLock) {
            _alerts.value.count { it.isUnresolved }
        }
        val summary = buildString {
            append("Планове опитування: вітер ")
            append(String.format(Locale.US, "%.1f", frame.windSpeed))
            append(" м/с, температура генератора ")
            append(String.format(Locale.US, "%.1f", frame.generatorTemperatureC))
            append(" °C, струм ")
            append(String.format(Locale.US, "%.0f", frame.currentA))
            append(" А, напруга ")
            append(String.format(Locale.US, "%.1f", frame.voltageV / 1000.0))
            append(" кВ. ")
            if (violated == 0) {
                append("Відхилень не виявлено.")
            } else {
                append("Активних відхилень: ")
                append(violated)
                append(".")
            }
        }
        val event = AlertEvent(
            id = UUID.randomUUID().toString(),
            sensorType = SensorType.GENERATOR_TEMPERATURE,
            severity = AlertSeverity.INFO,
            title = "Планова перевірка SCADA",
            message = summary,
            valueText = String.format(Locale.US, "%.1f °C", frame.generatorTemperatureC),
            thresholdText = "регламентне опитування",
            timestampMs = now,
            status = AlertStatus.RESOLVED
        )
        publishAlert(event)
    }

    /**
     * Потокове опитування модельованої телеметрії з періодом один дискрет.
     */
    private fun startCpsStream() {
        scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val frame = simulator.frameAt(currentElapsedSeconds(), _stressMode.value, now)
                publishFrame(frame)
                delay(SAMPLE_INTERVAL_MS)
            }
        }
    }

    private fun startPhoneSensorStreams() {
        _availableTypes.value
            .filter { it.phoneSensor }
            .forEach { type ->
                scope.launch {
                    phoneSensors.stream(type).collect(::applyReading)
                }
            }
    }

    private fun publishFrame(frame: CpsTelemetryFrame) {
        _lastFrame.value = frame
        _windDirectionDeg.value = frame.windDirectionDeg.toFloat()
        val now = frame.timestampMs
        applyReading(
            SensorReading(SensorType.WIND_SPEED, frame.windSpeed, now)
        )
        applyReading(
            SensorReading(SensorType.GENERATOR_TEMPERATURE, frame.generatorTemperatureC, now)
        )
        applyReading(
            SensorReading(SensorType.CURRENT, frame.currentA, now)
        )
        applyReading(
            SensorReading(SensorType.VOLTAGE, frame.voltageV, now)
        )
    }

    /**
     * Зберігає відлік, оцінює його якість і запускає перевірку переходів стану.
     */
    private fun applyReading(raw: SensorReading) {
        val threshold = thresholds.value[raw.type] ?: SensorThreshold(raw.type)
        val quality = SensorThresholdEvaluator.evaluate(raw.value, threshold)
        val evaluated = raw.copy(quality = quality)

        _readings.update { it + (raw.type to evaluated) }
        _history.update { current ->
            val updated = (current[raw.type].orEmpty() + evaluated).takeLast(HISTORY_LIMIT)
            current + (raw.type to updated)
        }
        processQualityTransition(evaluated, threshold)
    }

    /**
     * Повторно оцінює останній відлік після зміни порогів.
     */
    private fun revalidate(type: SensorType) {
        val reading = _readings.value[type] ?: return
        applyReading(reading)
    }

    /**
     * Реалізує автомат станів журналу сповіщень.
     *
     * Новий запис створюється лише за відсутності незакритої події для цього
     * давача або під час підвищення важливості (попередження → аварія).
     * Повернення показника до норми автоматично закриває всі незакриті події
     * давача. Така поведінка виключає дублювання сповіщень під час кожного
     * циклу опитування.
     */
    private fun processQualityTransition(reading: SensorReading, threshold: SensorThreshold) {
        if (reading.quality == ReadingQuality.UNAVAILABLE) return

        val newAlert = synchronized(alertLock) {
            val current = _alerts.value
            val unresolved = current.filter { it.sensorType == reading.type && it.isUnresolved }

            if (AlertPolicy.shouldResolve(reading.quality)) {
                if (unresolved.isNotEmpty()) {
                    _alerts.value = current.map {
                        if (it.sensorType == reading.type && it.isUnresolved) {
                            it.copy(status = AlertStatus.RESOLVED)
                        } else {
                            it
                        }
                    }
                }
                return@synchronized null
            }

            if (!AlertPolicy.shouldRaise(reading.quality, unresolved)) {
                return@synchronized null
            }

            val severity = AlertSeverity.fromQuality(reading.quality)
            val resolved = current.map {
                if (it.sensorType == reading.type && it.isUnresolved) {
                    it.copy(status = AlertStatus.RESOLVED)
                } else {
                    it
                }
            }
            val alert = buildAlert(reading, threshold, severity)
            _alerts.value = listOf(alert) + resolved
            alert
        }
        newAlert?.let { _newAlerts.tryEmit(it) }
    }

    private fun buildAlert(
        reading: SensorReading,
        threshold: SensorThreshold,
        severity: AlertSeverity
    ): AlertEvent {
        val title = when (severity) {
            AlertSeverity.CRITICAL -> "Аварійне відхилення: ${reading.type.title}"
            AlertSeverity.WARNING -> "Попередження: ${reading.type.title}"
            AlertSeverity.INFO -> "Інформація: ${reading.type.title}"
        }
        val valueText = "${reading.formattedValue()} ${reading.type.unit}"
        val message = "${reading.type.title}: $valueText. Межі: ${threshold.describe()}."
        return AlertEvent(
            id = UUID.randomUUID().toString(),
            sensorType = reading.type,
            severity = severity,
            title = title,
            message = message,
            valueText = valueText,
            thresholdText = threshold.describe(),
            timestampMs = reading.timestampMs,
            status = AlertStatus.ACTIVE
        )
    }

    private fun publishAlert(event: AlertEvent) {
        synchronized(alertLock) {
            _alerts.update { (listOf(event) + it).take(ALERT_HISTORY_LIMIT) }
        }
        _newAlerts.tryEmit(event)
    }

    private fun updateAlertStatus(
        alertId: String,
        status: AlertStatus,
        postponedUntilMs: Long? = null
    ) {
        synchronized(alertLock) {
            _alerts.update { list ->
                list.map { alert ->
                    if (alert.id == alertId) {
                        alert.copy(status = status, postponedUntilMs = postponedUntilMs)
                    } else {
                        alert
                    }
                }
            }
        }
    }

    private fun currentElapsedSeconds(): Double =
        (System.currentTimeMillis() - sessionStartMs) / 1_000.0

    companion object {
        /** Давачі, значення яких формує імітаційна модель об'єкта. */
        val CPS_TYPES: Set<SensorType> = setOf(
            SensorType.WIND_SPEED,
            SensorType.GENERATOR_TEMPERATURE,
            SensorType.CURRENT,
            SensorType.VOLTAGE
        )

        /** Період опитування модельованої телеметрії, мс. */
        private const val SAMPLE_INTERVAL_MS = 1_000L

        /** Кількість відліків, що зберігаються для побудови мініатюрних трендів. */
        private const val HISTORY_LIMIT = 120

        /** Максимальна кількість записів журналу подій. */
        private const val ALERT_HISTORY_LIMIT = 100
    }
}
