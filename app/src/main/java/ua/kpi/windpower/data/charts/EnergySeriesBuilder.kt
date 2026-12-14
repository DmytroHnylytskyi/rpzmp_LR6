package ua.kpi.windpower.data.charts

import ua.kpi.windpower.data.WindParkModel
import kotlin.math.PI
import kotlin.math.sin

/**
 * Доступний часовий інтервал візуалізації виробітку електроенергії.
 *
 * @param title Підпис для селектора інтервалу.
 * @param hours Тривалість інтервалу в годинах.
 * @param stepMinutes Дискретність формування точок ряду.
 */
enum class ChartTimeRange(
    val title: String,
    val hours: Int,
    val stepMinutes: Int
) {
    SIX_HOURS("6 год", 6, 15),
    DAY("24 год", 24, 60),
    WEEK("7 днів", 168, 360),
    MONTH("30 днів", 720, 1440)
}

/**
 * Точка часового ряду потужності та вітру.
 *
 * @param timestampMs Мітка часу точки.
 * @param powerMw Сумарна потужність парку, МВт.
 * @param windSpeed Швидкість вітру, м/с.
 * @param energyMwh Вироблена енергія за дискрет інтервалу, МВт·год.
 */
data class EnergyPoint(
    val timestampMs: Long,
    val powerMw: Double,
    val windSpeed: Double,
    val energyMwh: Double
)

/**
 * Внесок окремої вітроустановки у середню генерацію парку.
 *
 * @param name Назва установки.
 * @param averagePowerMw Середня потужність за вибраний інтервал, МВт.
 */
data class StationEnergyShare(
    val name: String,
    val averagePowerMw: Double
)

/**
 * Підготовлений набір даних для суміщеного графіка.
 *
 * @param range Вибраний часовий інтервал.
 * @param points Точки ряду в хронологічному порядку.
 * @param averagePowerMw Середня потужність за інтервал, МВт.
 * @param peakPowerMw Пікова потужність, МВт.
 * @param totalEnergyMwh Сумарно вироблена енергія, МВт·год.
 * @param capacityFactor Коефіцієнт використання встановленої потужності.
 * @param stationShares Розподіл середньої потужності за установками.
 */
data class EnergyChartSeries(
    val range: ChartTimeRange,
    val points: List<EnergyPoint>,
    val averagePowerMw: Double,
    val peakPowerMw: Double,
    val totalEnergyMwh: Double,
    val capacityFactor: Double,
    val stationShares: List<StationEnergyShare>
)

/**
 * Побудова часового ряду потужності вітропарку для екрана графіків.
 *
 * Ряд формується детерміновано на основі аеродинамічної моделі
 * [WindParkModel] і добового та тижневого циклів швидкості вітру. Завдяки
 * фіксованому зерну псевдовипадкового шуму той самий інтервал завжди дає той
 * самий ряд, що важливо для відтворюваності демонстрації та модульних тестів.
 *
 * Одночасно з рядом обчислюються агрегати, потрібні для карток зведення:
 * середня та пікова потужність, сумарно вироблена енергія і коефіцієнт використання
 * встановленої потужності.
 */
object EnergySeriesBuilder {

    /** Фіксоване зерно генератора шуму. */
    const val DEFAULT_SEED = 2026L

    /** Кількість вітроустановок у парку. */
    private val STATION_NAMES = List(WindParkModel.TURBINE_COUNT) { index ->
        "ВЕС-0${index + 1}"
    }

    /**
     * Відносні коефіцієнти нерівномірності завантаження установок.
     * Відображають відмінність вітрових умов у межах промислового майданчика.
     */
    private val STATION_FACTORS = listOf(1.02, 0.97, 1.00, 0.94, 0.99)

    /**
     * Формує ряд і агрегати для заданого інтервалу.
     *
     * @param range Часовий інтервал відображення.
     * @param nowMs Поточний момент, відносно якого будується ретроспектива.
     * @param seed Зерно шуму для відтворюваності.
     */
    fun build(
        range: ChartTimeRange,
        nowMs: Long = System.currentTimeMillis(),
        seed: Long = DEFAULT_SEED
    ): EnergyChartSeries {
        val stepMs = range.stepMinutes * 60_000L
        val pointsCount = (range.hours * 60 / range.stepMinutes) + 1
        val stepHours = range.stepMinutes / 60.0

        val points = (0 until pointsCount).map { index ->
            val timestamp = nowMs - (pointsCount - 1 - index) * stepMs
            val windSpeed = windAt(timestamp, seed)
            val powerMw = WindParkModel.resolveTelemetry(windSpeed).powerMw
            EnergyPoint(
                timestampMs = timestamp,
                powerMw = powerMw,
                windSpeed = windSpeed,
                energyMwh = powerMw * stepHours
            )
        }

        val averagePower = points.map { it.powerMw }.average()
        val peakPower = points.maxOf { it.powerMw }
        val totalEnergy = points.sumOf { it.energyMwh }
        val capacityFactor = (averagePower / WindParkModel.RATED_PARK_POWER_MW)
            .coerceIn(0.0, 1.0)

        val totalFactor = STATION_FACTORS.sum()
        val shares = STATION_NAMES.mapIndexed { index, name ->
            StationEnergyShare(
                name = name,
                averagePowerMw = averagePower * STATION_FACTORS[index] /
                    (totalFactor / STATION_FACTORS.size)
            )
        }

        return EnergyChartSeries(
            range = range,
            points = points,
            averagePowerMw = averagePower,
            peakPowerMw = peakPower,
            totalEnergyMwh = totalEnergy,
            capacityFactor = capacityFactor,
            stationShares = shares
        )
    }

    /**
     * Обчислює швидкість вітру для довільної мітки часу.
     *
     * Добова гармоніка описує посилення вітру в денні години, тижнева —
     * повільну зміну синоптичної ситуації, шум — короткочасні пориви.
     */
    fun windAt(timestampMs: Long, seed: Long = DEFAULT_SEED): Double {
        val hours = timestampMs / 3_600_000.0
        val hourOfDay = ((hours % 24.0) + 24.0) % 24.0
        val daily = 2.4 * sin(2.0 * PI * (hourOfDay - 6.0) / 24.0)
        val weekly = 1.0 * sin(2.0 * PI * hours / 168.0)
        val gust = 0.8 * noise(timestampMs / 60_000L, seed)
        return (8.6 + daily + weekly + gust).coerceIn(0.0, 30.0)
    }

    /**
     * Детермінований шум у діапазоні [-1; 1], незалежний від платформи.
     */
    private fun noise(index: Long, seed: Long): Double {
        val mixed = (index * 1_103_515_245L + 12_345L + seed) and 0x7FFFFFFFL
        return (mixed % 1_000L) / 1_000.0 * 2.0 - 1.0
    }
}
