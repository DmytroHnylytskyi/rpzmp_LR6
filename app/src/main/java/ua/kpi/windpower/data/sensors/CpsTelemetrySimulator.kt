package ua.kpi.windpower.data.sensors

import ua.kpi.windpower.data.WindParkModel
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Кадр телеметрії кіберфізичного об'єкта — вітрової електростанції.
 *
 * @param windSpeed Швидкість вітру на висоті ступиці, м/с.
 * @param windDirectionDeg Напрямок вітру за годинниковою стрілкою від півночі.
 * @param powerMw Сумарна активна потужність парку, МВт.
 * @param generatorTemperatureC Температура обмотки генератора, °C.
 * @param currentA Струм колекторних шин, А.
 * @param voltageV Напруга колекторних шин, В.
 * @param timestampMs Мітка часу кадру.
 */
data class CpsTelemetryFrame(
    val windSpeed: Double,
    val windDirectionDeg: Double,
    val powerMw: Double,
    val generatorTemperatureC: Double,
    val currentA: Double,
    val voltageV: Double,
    val timestampMs: Long
)

/**
 * Імітаційна модель телеметрії вітрової електростанції.
 *
 * Модель відтворює взаємопов'язані фізичні величини, які на реальному об'єкті
 * знімаються окремими давачами:
 * - швидкість вітру формується суперпозицією повільної та швидкої гармонік і
 *   детермінованого пориву;
 * - потужність парку визначається аеродинамічною моделлю [WindParkModel] із
 *   зонами Cut-in, MPPT, Pitch-стабілізації та Cut-out;
 * - температура генератора залежить від коефіцієнта завантаження;
 * - струм розраховується за співвідношенням трифазної мережі
 *   `I = P / (√3 · U · cos φ)`;
 * - напруга шин коливається навколо номіналу 35 кВ.
 *
 * Генерація є детермінованою: для однакового моменту часу та прапорця
 * [stressMode] модель повертає однаковий кадр, що забезпечує відтворюваність
 * під час модульного тестування.
 */
class CpsTelemetrySimulator(private val seed: Long = DEFAULT_SEED) {

    /** Номінальна напруга колекторних шин, В. */
    private val nominalVoltageV = 35_000.0

    /** Коефіцієнт потужності промислового вітропарку. */
    private val powerFactor = 0.95

    /**
     * Формує кадр телеметрії для заданого моменту спостереження.
     *
     * @param elapsedSeconds Час від початку сеансу моніторингу, с.
     * @param stressMode Ознака стресового сценарію, який підвищує температуру,
     * струм і зниження напруги для перевірки підсистеми сповіщень.
     * @param nowMs Поточна мітка часу для запису у кадр.
     */
    fun frameAt(
        elapsedSeconds: Double,
        stressMode: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): CpsTelemetryFrame {
        val slowOscillation = 2.1 * sin(2.0 * PI * elapsedSeconds / 240.0)
        val fastOscillation = 0.7 * sin(2.0 * PI * elapsedSeconds / 37.0)
        val gust = 0.9 * deterministicNoise(floor(elapsedSeconds / 7.0).toLong())
        val baseWind = NOMINAL_WIND_SPEED + slowOscillation + fastOscillation + gust
        val windSpeed = (baseWind + if (stressMode) 5.5 else 0.0).coerceIn(0.0, 32.0)

        val powerMw = WindParkModel
            .resolveTelemetry(windSpeed)
            .powerMw

        val loadFactor = (powerMw / WindParkModel.RATED_PARK_POWER_MW).coerceIn(0.0, 1.0)
        val ambientTemperature = 21.0 + 1.5 * sin(2.0 * PI * elapsedSeconds / 600.0)
        val generatorTemperature = ambientTemperature +
            loadFactor * 58.0 +
            2.0 * sin(2.0 * PI * elapsedSeconds / 95.0) +
            if (stressMode) 22.0 else 0.0

        val voltage = nominalVoltageV +
            380.0 * sin(2.0 * PI * elapsedSeconds / 53.0) +
            120.0 * deterministicNoise(floor(elapsedSeconds / 3.0).toLong()) -
            if (stressMode) 3_300.0 else 0.0

        val current = if (voltage > 0.0) {
            powerMw * 1_000_000.0 / (sqrt(3.0) * voltage * powerFactor) +
                if (stressMode) 90.0 else 0.0
        } else {
            0.0
        }

        val windDirection = (elapsedSeconds * 6.0 + 210.0) % 360.0

        return CpsTelemetryFrame(
            windSpeed = round(windSpeed, 1),
            windDirectionDeg = round(windDirection, 1),
            powerMw = round(powerMw, 2),
            generatorTemperatureC = round(generatorTemperature, 1),
            currentA = round(current, 0),
            voltageV = round(voltage, 0),
            timestampMs = nowMs
        )
    }

    /**
     * Детермінований псевдовипадковий шум у діапазоні [-1; 1].
     *
     * Замість генератора випадкових чисел використовується лінійний
     * конгруентний перетворювач, завдяки чому послідовність відтворюється під
     * час повторних запусків і тестів.
     */
    private fun deterministicNoise(index: Long): Double {
        val mixed = (index * 1_103_515_245L + 12_345L + seed) and 0x7FFFFFFFL
        return (mixed % 1_000L) / 1_000.0 * 2.0 - 1.0
    }

    private fun round(value: Double, decimals: Int): Double {
        val factor = when (decimals) {
            0 -> 1.0
            1 -> 10.0
            2 -> 100.0
            else -> 1_000.0
        }
        return kotlin.math.round(value * factor) / factor
    }

    companion object {
        /** Базова швидкість вітру для середнього режиму генерації, м/с. */
        const val NOMINAL_WIND_SPEED = 9.2

        /** Фіксоване зерно моделі для відтворюваності результатів. */
        const val DEFAULT_SEED = 2026L
    }
}
