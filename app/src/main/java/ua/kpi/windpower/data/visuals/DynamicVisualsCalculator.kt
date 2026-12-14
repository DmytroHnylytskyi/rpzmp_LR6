package ua.kpi.windpower.data.visuals

import ua.kpi.windpower.data.WindParkModel
import ua.kpi.windpower.data.WindPowerCalculator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Експлуатаційний режим роботи вітрової електростанції для синхронізованої
 * мультипараметричної анімації (`updateTransition`) у ПЗ №21.
 */
enum class OperatingRegime(
    val title: String,
    val description: String
) {
    CALM(
        title = "ШТИЛЬ",
        description = "Швидкість вітру нижче порогу пуску (3.0 м/с) — турбіни в режимі очікування"
    ),
    OPTIMAL(
        title = "НОМІНАЛЬНА ГЕНЕРАЦІЯ",
        description = "Стійкий робочий діапазон генерації з високим аеродинамічним ККД"
    ),
    PEAK(
        title = "ПІКОВЕ НАВАНТАЖЕННЯ",
        description = "Максимальна віддача парку, активне кутове регулювання лопатей (pitch)"
    ),
    STORM(
        title = "ШТОРМОВИЙ ЗАХИСТ",
        description = "Вітер понад 25.0 м/с — автоматичне флюгерування ротора для безпеки"
    )
}

/**
 * Профіль фізики анімації Jetpack Compose, який користувач обирає в реальному часі.
 */
enum class AnimationProfile(val title: String, val subtitle: String) {
    SPRING("Пружинна (Spring)", "Фізична інерція та м'який відскок"),
    SMOOTH_TWEEN("Плавна (Tween)", "Детермінована інтерполяція 650 мс")
}

/**
 * Взаємопов'язаний миттєвий зріз показників ВЕС.
 *
 * Зміна швидкості вітру або кута атаки лопатей автоматично перераховує
 * сумарну потужність парку, тепловий режим генератора, аеродинамічний ККД
 * та коефіцієнт завантаження, оновлюючи стан інтерфейсу через реактивний потік.
 */
data class CoupledWindSnapshot(
    val windSpeedMps: Double,
    val pitchAngleDeg: Double,
    val parkPowerMw: Double,
    val ratedPowerMw: Double,
    val generatorTempC: Double,
    val efficiencyPct: Double,
    val loadFactorPct: Double,
    val regime: OperatingRegime,
    val windDeltaMps: Double,
    val powerDeltaMw: Double,
    val tiltX: Float,
    val tiltY: Float
)

/**
 * Детермінований обчислювач взаємопов'язаних параметрів ВЕС для ПЗ №21.
 *
 * Не залежить від Android SDK, що дозволяє покривати всі граничні режими
 * (штиль, номінал, пік, шторм, корекція кута атаки) модульними тестами.
 */
object DynamicVisualsCalculator {

    const val MIN_WIND_MPS = 0.0
    const val MAX_WIND_MPS = 30.0
    const val MIN_PITCH_DEG = 0.0
    const val MAX_PITCH_DEG = 35.0
    const val DEFAULT_RATED_PARK_MW = WindParkModel.RATED_PARK_POWER_MW

    /**
     * Обчислює узгоджений стан усіх показників вітропарку за швидкістю вітру
     * та ручною корекцією кута атаки лопатей.
     */
    fun compute(
        windSpeedMps: Double,
        pitchAngleDeg: Double,
        previous: CoupledWindSnapshot? = null,
        tiltX: Float = 0f,
        tiltY: Float = 0f
    ): CoupledWindSnapshot {
        val clampedWind = windSpeedMps.coerceIn(MIN_WIND_MPS, MAX_WIND_MPS)
        val clampedPitch = pitchAngleDeg.coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)

        val regime = classifyRegime(clampedWind)

        // Базова потужність вітропарку за фізичною кривою потужності з ЛР №1–5
        val basePowerMw = WindParkModel.resolveTelemetry(clampedWind).powerMw
        // Оптимальний номінальний кут атаки залежно від швидкості вітру
        val optimalPitch = when {
            clampedWind < WindPowerCalculator.CUT_IN_MPS -> 12.0
            clampedWind <= 12.0 -> 2.0
            clampedWind <= WindPowerCalculator.CUT_OUT_MPS -> 2.0 + (clampedWind - 12.0) * 1.4
            else -> 32.0
        }
        // Коефіцієнт втрат через відхилення фактичного кута атаки від оптимального
        val pitchDeviation = abs(clampedPitch - optimalPitch)
        val pitchMultiplier = if (regime == OperatingRegime.STORM || regime == OperatingRegime.CALM) {
            0.0
        } else {
            cos(Math.toRadians((pitchDeviation * 2.1).coerceAtMost(75.0))).coerceIn(0.25, 1.0)
        }

        val effectivePowerMw = (basePowerMw * pitchMultiplier).coerceIn(0.0, DEFAULT_RATED_PARK_MW)
        val loadFactorPct = ((effectivePowerMw / DEFAULT_RATED_PARK_MW) * 100.0).coerceIn(0.0, 100.0)

        // Аеродинамічний ККД (враховує межу Беца 59.3%, оптимальний режим ~44–49%)
        val efficiencyPct = when (regime) {
            OperatingRegime.CALM, OperatingRegime.STORM -> 0.0
            OperatingRegime.OPTIMAL -> (47.5 * pitchMultiplier - abs(clampedWind - 9.5) * 0.6)
                .coerceIn(14.0, 52.0)
            OperatingRegime.PEAK -> (44.0 * pitchMultiplier - (clampedWind - 14.0) * 0.8)
                .coerceIn(18.0, 48.0)
        }

        // Температура статора генератора залежить від навантаження та охолодження вітром
        val coolingEffect = (clampedWind * 0.45).coerceAtMost(9.0)
        val stormFrictionHeat = if (regime == OperatingRegime.STORM) 14.0 else 0.0
        val generatorTempC = (34.0 + loadFactorPct * 0.56 - coolingEffect + stormFrictionHeat)
            .coerceIn(22.0, 105.0)

        val windDelta = previous?.let { round1(clampedWind - it.windSpeedMps) } ?: 0.0
        val powerDelta = previous?.let { round2(effectivePowerMw - it.parkPowerMw) } ?: 0.0

        return CoupledWindSnapshot(
            windSpeedMps = round1(clampedWind),
            pitchAngleDeg = round1(clampedPitch),
            parkPowerMw = round2(effectivePowerMw),
            ratedPowerMw = DEFAULT_RATED_PARK_MW,
            generatorTempC = round1(generatorTempC),
            efficiencyPct = round1(efficiencyPct),
            loadFactorPct = round1(loadFactorPct),
            regime = regime,
            windDeltaMps = windDelta,
            powerDeltaMw = powerDelta,
            tiltX = tiltX.coerceIn(-10f, 10f),
            tiltY = tiltY.coerceIn(-10f, 10f)
        )
    }

    fun classifyRegime(windSpeedMps: Double): OperatingRegime = when {
        windSpeedMps < WindPowerCalculator.CUT_IN_MPS -> OperatingRegime.CALM
        windSpeedMps > WindPowerCalculator.CUT_OUT_MPS -> OperatingRegime.STORM
        windSpeedMps >= 12.5 -> OperatingRegime.PEAK
        else -> OperatingRegime.OPTIMAL
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
