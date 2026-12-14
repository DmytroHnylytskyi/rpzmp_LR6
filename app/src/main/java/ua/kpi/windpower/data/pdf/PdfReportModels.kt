package ua.kpi.windpower.data.pdf

import ua.kpi.windpower.data.WindParkModel
import ua.kpi.windpower.data.WindPowerCalculator
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Користувацька конфігурація багатосторінкового PDF-звіту ВЕС (ПЗ №24).
 */
data class PdfReportConfig(
    val reportTitle: String = "Аналітичний звіт роботи ВЕС",
    val stationName: String = "Приморська ВЕС",
    val operatorName: String = "Гнилицький Д. Д. (ТВ-33)",
    val pointsCount: Int = 12,
    val maxPowerMw: Double = 16.2,
    val minTemperatureC: Double = 36.0,
    val includeTable: Boolean = true,
    val includeChart: Boolean = true,
    val includeAlerts: Boolean = true,
    val includeConclusions: Boolean = true,
    val confidentialWatermark: Boolean = true
)

/**
 * Рядок динамічної таблиці телеметрії у PDF-звіті.
 */
data class PdfTelemetryRow(
    val index: Int,
    val timeLabel: String,
    val windSpeedMps: Double,
    val powerMw: Double,
    val generatorTempC: Double,
    val busVoltageKv: Double,
    val status: String
)

/**
 * Повний структурований набір даних для побудови багатосторінкового PDF-документа.
 */
data class PdfReportDataset(
    val config: PdfReportConfig,
    val generatedAtLabel: String,
    val rows: List<PdfTelemetryRow>,
    val turbineOutputMw: List<Pair<String, Double>>,
    val avgWindMps: Double,
    val avgPowerMw: Double,
    val peakPowerMw: Double,
    val totalEnergyMwh: Double,
    val capacityFactorPct: Double,
    val alertsLines: List<String>,
    val conclusions: List<String>,
    val plannedPageCount: Int
)

/**
 * Метадані збереженого на пристрої PDF-звіту.
 */
data class GeneratedPdfInfo(
    val fileName: String,
    val filePath: String,
    val stationName: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val createdAtMs: Long,
    val createdAtLabel: String
) {
    fun formattedSize(): String = when {
        sizeBytes >= 1_048_576L -> String.format(Locale.US, "%.2f МБ", sizeBytes / 1_048_576.0)
        sizeBytes >= 1024L -> String.format(Locale.US, "%.1f КБ", sizeBytes / 1024.0)
        else -> "$sizeBytes Б"
    }
}

/**
 * Детермінований конструктор аналітичного набору даних для PDF-звіту ВЕС (ПЗ №24).
 *
 * Виділений у чистий Kotlin без Android SDK, щоб точно перевіряти у юніт-тестах
 * валідацію користувацьких параметрів, формування рядків, розрахунок KPI,
 * висновків та кількості сторінок документа.
 */
object PdfReportDataBuilder {

    const val MIN_POINTS = 4
    const val MAX_POINTS = 24

    fun build(
        rawConfig: PdfReportConfig,
        generatedAtLabel: String,
        activeAlerts: List<String> = emptyList()
    ): PdfReportDataset {
        val safePoints = rawConfig.pointsCount.coerceIn(MIN_POINTS, MAX_POINTS)
        val safeMaxPower = rawConfig.maxPowerMw.coerceIn(1.0, 200.0)
        val safeMinTemp = rawConfig.minTemperatureC.coerceIn(-20.0, 85.0)
        val config = rawConfig.copy(
            reportTitle = rawConfig.reportTitle.trim().ifBlank { "Аналітичний звіт роботи ВЕС" },
            stationName = rawConfig.stationName.trim().ifBlank { "Приморська ВЕС" },
            operatorName = rawConfig.operatorName.trim().ifBlank { "Диспетчер ВЕС" },
            pointsCount = safePoints,
            maxPowerMw = safeMaxPower,
            minTemperatureC = safeMinTemp
        )

        val stepHours = (24.0 / safePoints).coerceAtLeast(1.0)
        val rows = (0 until safePoints).map { idx ->
            val hour = ((idx * stepHours).roundToInt()) % 24
            val phase = (idx.toDouble() / safePoints.toDouble()) * 2.0 * PI
            val wind = (8.8 + 4.4 * sin(phase - 0.5) + 1.6 * sin(phase * 2.0))
                .coerceIn(2.2, 26.2)
            val modelRatio = (WindParkModel.resolveTelemetry(wind).powerMw / WindParkModel.RATED_PARK_POWER_MW)
                .coerceIn(0.0, 1.0)
            val power = (safeMaxPower * modelRatio).coerceIn(0.0, safeMaxPower)
            val loadFrac = if (safeMaxPower > 0.0) power / safeMaxPower else 0.0
            val temp = (safeMinTemp + loadFrac * 42.0 - (wind * 0.25).coerceAtMost(5.0))
                .coerceAtLeast(safeMinTemp)
            val voltage = 35.0 + (loadFrac - 0.5) * 0.9
            val status = when {
                wind < WindPowerCalculator.CUT_IN_MPS -> "Штиль"
                wind > WindPowerCalculator.CUT_OUT_MPS -> "Шторм"
                temp > 82.0 -> "Попередж."
                else -> "Норма"
            }
            PdfTelemetryRow(
                index = idx + 1,
                timeLabel = String.format(Locale.US, "%02d:00", hour),
                windSpeedMps = round1(wind),
                powerMw = round2(power),
                generatorTempC = round1(temp),
                busVoltageKv = round2(voltage),
                status = status
            )
        }

        val avgWind = rows.map { it.windSpeedMps }.average()
        val avgPower = rows.map { it.powerMw }.average()
        val peakPower = rows.maxOf { it.powerMw }
        val totalEnergy = rows.sumOf { it.powerMw * stepHours }
        val capacityFactor = ((avgPower / safeMaxPower) * 100.0).coerceIn(0.0, 100.0)

        // Розподіл середньої генерації по 5 вітроустановках парку
        val turbineWeights = listOf(0.22, 0.21, 0.19, 0.20, 0.18)
        val turbineOutputs = turbineWeights.mapIndexed { i, w ->
            "ВЕУ-0${i + 1}" to round2(avgPower * w)
        }

        val alerts = if (activeAlerts.isNotEmpty()) {
            activeAlerts
        } else {
            val warnings = rows.filter { it.status != "Норма" }
            if (warnings.isEmpty()) {
                listOf("Критичних аварійних відхилень за звітний період не зафіксовано. Усі 5 ВЕУ працюють у штатному режимі.")
            } else {
                warnings.take(5).map { row ->
                    "${row.timeLabel} — режим «${row.status}»: вітер ${row.windSpeedMps} м/с, потужність ${row.powerMw} МВт, t=${row.generatorTempC} °C"
                }
            }
        }

        val conclusions = listOf(
            "Середня швидкість вітру на станції «${config.stationName}» становила ${round1(avgWind)} м/с при піковій видачі ${round2(peakPower)} МВт.",
            "Сумарно вироблена електроенергія за період спостереження оцінюється у ${round1(totalEnergy)} МВт·год (КВВП ${round1(capacityFactor)}%).",
            if (capacityFactor >= 45.0) {
                "Високе завантаження парку підтверджує ефективність обраного профілю кута атаки лопатей та стабільність колекторної мережі 35 кВ."
            } else {
                "Помірне завантаження парку обумовлене змінним вітровим режимом; рекомендовано оптимізацію диспетчерського графіка резерву."
            },
            "Температурний режим статорів генераторів залишався вище нижньої межі ${round1(safeMinTemp)} °C із запасом по тепловому захисту."
        )

        val pages = calculatePageCount(config)

        return PdfReportDataset(
            config = config,
            generatedAtLabel = generatedAtLabel,
            rows = rows,
            turbineOutputMw = turbineOutputs,
            avgWindMps = round1(avgWind),
            avgPowerMw = round2(avgPower),
            peakPowerMw = round2(peakPower),
            totalEnergyMwh = round1(totalEnergy),
            capacityFactorPct = round1(capacityFactor),
            alertsLines = alerts,
            conclusions = conclusions,
            plannedPageCount = pages
        )
    }

    fun calculatePageCount(config: PdfReportConfig): Int {
        var pages = 1 // Титульна аналітика + KPI + таблиця
        if (config.includeChart) pages++
        if (config.includeAlerts || config.includeConclusions) pages++
        return pages
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
