package ua.kpi.windpower.data.analytics

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Кодек серіалізації та десеріалізації аналітичних даних ВЕС у форматах
 * CSV (RFC-4180) та JSON (Gson) для ПЗ №22.
 *
 * Реалізований у чистому Kotlin без залежності від Android SDK, щоб
 * гарантувати детерміновану перевірку всіх форматів, екранування та
 * обробки некоректних даних у модульних тестах.
 */
object AnalyticsCodec {

    private const val CSV_HEADER =
        "id,timestamp_ms,date_iso,station_name,wind_speed_mps,power_mw,temperature_c,efficiency_pct,status,notes"

    private val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create()

    // --- CSV ----------------------------------------------------------------

    /**
     * Формує CSV-текст із заголовком і коректним RFC-4180 екрануванням полів.
     */
    fun toCsv(records: List<WindAnalyticsRecord>): String {
        val sb = StringBuilder()
        sb.append(CSV_HEADER).append('\n')
        records.forEach { rec ->
            sb.append(escapeCsv(rec.id)).append(',')
                .append(rec.timestampMs).append(',')
                .append(escapeCsv(rec.dateIso)).append(',')
                .append(escapeCsv(rec.stationName)).append(',')
                .append(String.format(Locale.US, "%.2f", rec.windSpeedMps)).append(',')
                .append(String.format(Locale.US, "%.2f", rec.powerMw)).append(',')
                .append(String.format(Locale.US, "%.1f", rec.temperatureC)).append(',')
                .append(String.format(Locale.US, "%.1f", rec.efficiencyPct)).append(',')
                .append(rec.status.name).append(',')
                .append(escapeCsv(rec.notes))
                .append('\n')
        }
        return sb.toString()
    }

    /**
     * Зчитує записи з CSV-тексту. Пропускає порожні або пошкоджені рядки,
     * повертаючи діагностичні попередження замість аварійного завершення.
     */
    fun fromCsv(raw: String): CsvParseResult {
        val lines = raw.lineSequence()
            .map { it.trimEnd('\r') }
            .filter { it.isNotBlank() }
            .toList()

        if (lines.isEmpty()) {
            return CsvParseResult(emptyList(), 0, listOf("CSV-файл порожній"))
        }

        val warnings = mutableListOf<String>()
        val result = mutableListOf<WindAnalyticsRecord>()
        var skipped = 0

        val startIdx = if (lines.first().lowercase(Locale.US).startsWith("id,")) 1 else 0
        for (i in startIdx until lines.size) {
            val cols = parseCsvLine(lines[i])
            if (cols.size < 9) {
                skipped++
                warnings.add("Рядок ${i + 1}: недостатньо стовпців (${cols.size} з 9)")
                continue
            }
            val timestamp = cols[1].trim().toLongOrNull()
            val wind = cols[4].trim().replace(',', '.').toDoubleOrNull()
            val power = cols[5].trim().replace(',', '.').toDoubleOrNull()
            val temp = cols[6].trim().replace(',', '.').toDoubleOrNull()
            val eff = cols[7].trim().replace(',', '.').toDoubleOrNull()

            if (timestamp == null || wind == null || power == null || temp == null || eff == null) {
                skipped++
                warnings.add("Рядок ${i + 1}: некоректні числові поля")
                continue
            }
            if (wind < 0.0 || power < 0.0) {
                skipped++
                warnings.add("Рядок ${i + 1}: від'ємні фізичні показники")
                continue
            }
            val station = cols[3].trim()
            if (station.isBlank()) {
                skipped++
                warnings.add("Рядок ${i + 1}: відсутня назва станції")
                continue
            }

            result.add(
                WindAnalyticsRecord(
                    id = cols[0].trim().ifBlank { "rec_$i" },
                    timestampMs = timestamp,
                    dateIso = cols[2].trim(),
                    stationName = station,
                    windSpeedMps = wind,
                    powerMw = power,
                    temperatureC = temp,
                    efficiencyPct = eff.coerceIn(0.0, 100.0),
                    status = AnalyticsStatus.fromWire(cols[8]),
                    notes = cols.getOrNull(9)?.trim().orEmpty()
                )
            )
        }
        return CsvParseResult(result, skipped, warnings)
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(',') || clean.contains('"')) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }

    /**
     * Парсер одного рядка CSV із підтримкою значень у лапках та екранованих `""`.
     */
    internal fun parseCsvLine(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' -> {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                }
                !inQuotes && c == '"' -> inQuotes = true
                !inQuotes && c == ',' -> {
                    fields.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        fields.add(current.toString())
        return fields
    }

    // --- JSON ---------------------------------------------------------------

    /**
     * Серіалізує записи у структурований JSON-документ із метаданими та зведеною статистикою.
     */
    fun toJson(records: List<WindAnalyticsRecord>, exportedAtIso: String): String {
        val envelope = WindAnalyticsExportEnvelope(
            schemaVersion = 2,
            exportedAtIso = exportedAtIso,
            summary = AnalyticsQueryEngine.summarize(records),
            records = records
        )
        return gson.toJson(envelope)
    }

    /**
     * Десеріалізує JSON-документ (підтримує як версіоновану обгортку
     * [WindAnalyticsExportEnvelope], так і «сирий» масив записів).
     *
     * @throws IllegalArgumentException якщо JSON пошкоджений або має невалідну структуру.
     */
    fun fromJson(raw: String): JsonParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return JsonParseResult(emptyList(), 2, listOf("JSON-файл порожній"))
        }
        val warnings = mutableListOf<String>()
        return try {
            if (trimmed.startsWith("[")) {
                val listType = object : TypeToken<List<WindAnalyticsRecord>>() {}.type
                val parsed: List<WindAnalyticsRecord> = gson.fromJson(trimmed, listType) ?: emptyList()
                val valid = sanitizeJsonRecords(parsed, warnings)
                JsonParseResult(valid, schemaVersion = 1, warnings = warnings)
            } else {
                val envelope = gson.fromJson(trimmed, WindAnalyticsExportEnvelope::class.java)
                    ?: throw IllegalArgumentException("Некоректна коренева структура JSON")
                val rawList = envelope.records ?: emptyList()
                val valid = sanitizeJsonRecords(rawList, warnings)
                JsonParseResult(valid, schemaVersion = envelope.schemaVersion, warnings = warnings)
            }
        } catch (ex: JsonParseException) {
            throw IllegalArgumentException("Помилка синтаксису JSON: ${ex.message}", ex)
        }
    }

    private fun sanitizeJsonRecords(
        rawRecords: List<WindAnalyticsRecord>,
        warnings: MutableList<String>
    ): List<WindAnalyticsRecord> {
        val valid = mutableListOf<WindAnalyticsRecord>()
        rawRecords.forEachIndexed { idx, rec ->
            @Suppress("SENSELESS_COMPARISON")
            if (rec == null || rec.stationName.isNullOrBlank() || rec.windSpeedMps < 0.0 || rec.powerMw < 0.0) {
                warnings.add("Запис #${idx + 1}: пропущено через невалідні поля")
            } else {
                val safeStatus = rec.status ?: AnalyticsStatus.OPTIMAL
                valid.add(
                    rec.copy(
                        id = rec.id.ifBlank { "json_$idx" },
                        efficiencyPct = rec.efficiencyPct.coerceIn(0.0, 100.0),
                        status = safeStatus,
                        notes = rec.notes.orEmpty()
                    )
                )
            }
        }
        return valid
    }
}

/**
 * Рушій фільтрації, сортування та агрегації аналітичних записів ВЕС (ПЗ №22).
 */
object AnalyticsQueryEngine {

    fun filterAndSort(
        records: List<WindAnalyticsRecord>,
        period: AnalyticsPeriodFilter,
        statusFilter: AnalyticsStatus?,
        stationQuery: String,
        sortOption: AnalyticsSortOption,
        nowMs: Long
    ): List<WindAnalyticsRecord> {
        val normalizedQuery = stationQuery.trim().lowercase(Locale.ROOT)
        val filtered = records.filter { rec ->
            val inPeriod = period.windowMs == null || (nowMs - rec.timestampMs) <= period.windowMs
            val matchesStatus = statusFilter == null || rec.status == statusFilter
            val matchesQuery = normalizedQuery.isEmpty() ||
                rec.stationName.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                rec.notes.lowercase(Locale.ROOT).contains(normalizedQuery)
            inPeriod && matchesStatus && matchesQuery
        }

        return when (sortOption) {
            AnalyticsSortOption.DATE_DESC -> filtered.sortedByDescending { it.timestampMs }
            AnalyticsSortOption.DATE_ASC -> filtered.sortedBy { it.timestampMs }
            AnalyticsSortOption.POWER_DESC -> filtered.sortedByDescending { it.powerMw }
            AnalyticsSortOption.WIND_DESC -> filtered.sortedByDescending { it.windSpeedMps }
            AnalyticsSortOption.STATION_ASC -> filtered.sortedBy { it.stationName.lowercase(Locale.ROOT) }
        }
    }

    fun summarize(records: List<WindAnalyticsRecord>): AnalyticsSummary {
        if (records.isEmpty()) return AnalyticsSummary()
        val avgWind = records.map { it.windSpeedMps }.average()
        val avgPower = records.map { it.powerMw }.average()
        val peakPower = records.maxOf { it.powerMw }
        // Оцінка сумарного виробітку при середньому кроці спостереження 6 год
        val energyMwh = records.sumOf { it.powerMw * 6.0 }
        return AnalyticsSummary(
            recordCount = records.size,
            avgWindMps = round2(avgWind),
            avgPowerMw = round2(avgPower),
            peakPowerMw = round2(peakPower),
            estimatedEnergyMwh = round1(energyMwh)
        )
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
