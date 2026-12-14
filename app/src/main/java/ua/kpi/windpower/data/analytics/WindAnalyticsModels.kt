package ua.kpi.windpower.data.analytics

/**
 * Експлуатаційний статус запису аналітики вітрової електростанції (ПЗ №22).
 */
enum class AnalyticsStatus(val title: String) {
    OPTIMAL("Оптимально"),
    LIMITED("Обмеження"),
    MAINTENANCE("ТО"),
    STORM_STOP("Шторм-стоп");

    companion object {
        fun fromWire(value: String?): AnalyticsStatus =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: OPTIMAL
    }
}

/**
 * Активний формат локального аналітичного файлу (ПЗ №22).
 */
enum class AnalyticsFormat(val label: String, val extension: String, val mimeType: String) {
    CSV("CSV", "csv", "text/csv"),
    JSON("JSON", "json", "application/json")
}

/**
 * Період фільтрації аналітичних записів для таблиці та графіка (ПЗ №22).
 */
enum class AnalyticsPeriodFilter(val label: String, val windowMs: Long?) {
    ALL("Усі", null),
    LAST_24H("24 год", 24L * 60L * 60L * 1000L),
    LAST_7D("7 днів", 7L * 24L * 60L * 60L * 1000L),
    LAST_30D("30 днів", 30L * 24L * 60L * 60L * 1000L)
}

/**
 * Параметр сортування таблиці аналітичних записів.
 */
enum class AnalyticsSortOption(val label: String) {
    DATE_DESC("Дата ↓"),
    DATE_ASC("Дата ↑"),
    POWER_DESC("Потужність ↓"),
    WIND_DESC("Вітер ↓"),
    STATION_ASC("Станція А–Я")
}

/**
 * Структурований запис генерації ВЕС для серіалізації в CSV і JSON (ПЗ №22).
 */
data class WindAnalyticsRecord(
    val id: String,
    val timestampMs: Long,
    val dateIso: String,
    val stationName: String,
    val windSpeedMps: Double,
    val powerMw: Double,
    val temperatureC: Double,
    val efficiencyPct: Double,
    val status: AnalyticsStatus,
    val notes: String = ""
)

/**
 * Агреговані зведені показники за відфільтрованою вибіркою записів.
 */
data class AnalyticsSummary(
    val recordCount: Int = 0,
    val avgWindMps: Double = 0.0,
    val avgPowerMw: Double = 0.0,
    val peakPowerMw: Double = 0.0,
    val estimatedEnergyMwh: Double = 0.0
)

/**
 * Версіонована обгортка JSON-файлу для експорту/імпорту складних структур (ПЗ №22).
 */
data class WindAnalyticsExportEnvelope(
    val schemaVersion: Int = 2,
    val plantVariant: String = "Варіант №2: Вітрова електростанція з моніторингом швидкості вітру",
    val exportedAtIso: String = "",
    val summary: AnalyticsSummary = AnalyticsSummary(),
    val records: List<WindAnalyticsRecord> = emptyList()
)

/**
 * Результат розбору CSV-файлу з обліком пошкоджених або пропущених рядків.
 */
data class CsvParseResult(
    val records: List<WindAnalyticsRecord>,
    val skippedRows: Int,
    val warnings: List<String>
)

/**
 * Результат десеріалізації JSON-файлу з діагностикою валідності.
 */
data class JsonParseResult(
    val records: List<WindAnalyticsRecord>,
    val schemaVersion: Int,
    val warnings: List<String>
)
