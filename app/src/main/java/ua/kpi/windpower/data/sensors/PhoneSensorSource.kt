package ua.kpi.windpower.data.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.sqrt

/**
 * Джерело відліків апаратних сенсорів мобільного пристрою.
 *
 * Клас інкапсулює роботу з системним [SensorManager]: перевіряє наявність
 * давача, реєструє [SensorEventListener] і транслює події у холодний потік
 * [Flow]. Підписка на потік автоматично реєструє слухача, а скасування
 * колекції — знімає його, що унеможливлює витік ресурсів під час переходу між
 * екранами.
 *
 * Векторні давачі (акселерометр, гіроскоп, магнітометр) передаються як модуль
 * вектора та три компоненти окремо, що дає змогу використовувати їх і в
 * табличному поданні, і в графічному компоненті.
 */
class PhoneSensorSource(private val context: Context) {

    private val sensorManager: SensorManager? by lazy {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }

    /**
     * Повертає перелік типів, для яких на пристрої фізично присутній давач.
     */
    fun availableTypes(): Set<SensorType> =
        SensorType.entries
            .filter { it.phoneSensor && resolveSensor(it) != null }
            .toSet()

    /** Перевіряє доступність конкретного давача на пристрої. */
    fun isAvailable(type: SensorType): Boolean = resolveSensor(type) != null

    /**
     * Створює холодний потік відліків заданого давача.
     *
     * Частота опитування [SensorManager.SENSOR_DELAY_UI] є компромісом між
     * плавністю оновлення інтерфейсу та енергоспоживанням. Якщо давач
     * відсутній, потік завершується без емісії значень, а панель моніторингу
     * позначає такий показник як недоступний.
     */
    fun stream(type: SensorType): Flow<SensorReading> = callbackFlow {
        val manager = sensorManager
        val sensor = resolveSensor(type)
        if (manager == null || sensor == null) {
            close()
            return@callbackFlow
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val values = event.values
                if (values.isEmpty()) return

                val axes = if (values.size >= 3) {
                    listOf(values[0].toDouble(), values[1].toDouble(), values[2].toDouble())
                } else {
                    listOf(values[0].toDouble())
                }
                val magnitude = when {
                    values.size >= 3 -> sqrt(
                        values[0].toDouble() * values[0] +
                            values[1].toDouble() * values[1] +
                            values[2].toDouble() * values[2]
                    )
                    else -> values[0].toDouble().let { kotlin.math.abs(it) }
                }

                trySend(
                    SensorReading(
                        type = type,
                        value = magnitude,
                        timestampMs = event.timestamp / 1_000_000L,
                        axes = axes
                    )
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        awaitClose { manager.unregisterListener(listener) }
    }

    /**
     * Зіставляє внутрішній тип давача з константою платформи Android.
     */
    private fun androidSensorType(type: SensorType): Int = when (type) {
        SensorType.ACCELEROMETER -> Sensor.TYPE_ACCELEROMETER
        SensorType.GYROSCOPE -> Sensor.TYPE_GYROSCOPE
        SensorType.LIGHT -> Sensor.TYPE_LIGHT
        SensorType.MAGNETIC_FIELD -> Sensor.TYPE_MAGNETIC_FIELD
        SensorType.PROXIMITY -> Sensor.TYPE_PROXIMITY
        SensorType.AMBIENT_TEMPERATURE -> Sensor.TYPE_AMBIENT_TEMPERATURE
        else -> -1
    }

    private fun resolveSensor(type: SensorType): Sensor? {
        val androidType = androidSensorType(type)
        if (androidType < 0) return null
        return sensorManager?.getDefaultSensor(androidType)
    }
}
