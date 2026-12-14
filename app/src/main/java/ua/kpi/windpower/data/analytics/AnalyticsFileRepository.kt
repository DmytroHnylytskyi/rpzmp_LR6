package ua.kpi.windpower.data.analytics

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Реактивний стан файлового сховища аналітики CSV/JSON (ПЗ №22).
 */
data class AnalyticsRepositoryState(
    val activeFormat: AnalyticsFormat = AnalyticsFormat.CSV,
    val records: List<WindAnalyticsRecord> = emptyList(),
    val activeFileName: String = "wind_analytics.csv",
    val activeFileSizeBytes: Long = 0L,
    val rawFilePreview: String = "",
    val warnings: List<String> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val isLoading: Boolean = false
)

/**
 * Асинхронний репозиторій збереження, зчитування, експорту й імпорту
 * аналітичних файлів CSV та JSON у внутрішньому сховищі Android (ПЗ №22).
 *
 * Усі дискові операції виконуються у фоновому диспетчері [Dispatchers.IO],
 * а оновлення автоматично надходять у UI через [StateFlow].
 */
class AnalyticsFileRepository(private val context: Context) {

    private val analyticsDir: File
        get() = File(context.filesDir, "analytics").apply { mkdirs() }

    private val csvFile: File get() = File(analyticsDir, "wind_analytics.csv")
    private val jsonFile: File get() = File(analyticsDir, "wind_analytics.json")

    private val _state = MutableStateFlow(AnalyticsRepositoryState())
    val state: StateFlow<AnalyticsRepositoryState> = _state.asStateFlow()

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    /**
     * Ініціалізує внутрішні файли початковим набором записів українських ВЕС
     * за відсутності збережених файлів і завантажує активний формат.
     */
    suspend fun ensureInitialized() = withContext(Dispatchers.IO) {
        if (!csvFile.exists() || !jsonFile.exists()) {
            val seed = buildSeedRecords(System.currentTimeMillis())
            persistBothFormats(seed)
        }
        reloadActiveFormatInternal("Завантажено аналітику з локального сховища")
    }

    suspend fun switchFormat(format: AnalyticsFormat) = withContext(Dispatchers.IO) {
        _state.update { it.copy(activeFormat = format, isLoading = true, errorMessage = null) }
        reloadActiveFormatInternal("Перемкнуто джерело на ${format.label}")
    }

    suspend fun reloadActiveFormat() = withContext(Dispatchers.IO) {
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        reloadActiveFormatInternal("Файл перечитано з внутрішнього сховища")
    }

    suspend fun addRecord(
        stationName: String,
        windSpeedMps: Double,
        powerMw: Double,
        temperatureC: Double,
        efficiencyPct: Double,
        status: AnalyticsStatus,
        notes: String
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val record = WindAnalyticsRecord(
            id = "VES-${UUID.randomUUID().toString().take(6).uppercase(Locale.US)}",
            timestampMs = now,
            dateIso = formatIso(now),
            stationName = stationName.trim(),
            windSpeedMps = windSpeedMps,
            powerMw = powerMw,
            temperatureC = temperatureC,
            efficiencyPct = efficiencyPct.coerceIn(0.0, 100.0),
            status = status,
            notes = notes.trim()
        )
        val updated = listOf(record) + _state.value.records
        try {
            persistBothFormats(updated)
            reloadActiveFormatInternal("Запис ${record.id} збережено у CSV та JSON")
        } catch (ex: IOException) {
            _state.update {
                it.copy(isLoading = false, errorMessage = "Помилка запису файлу: ${ex.message}")
            }
        }
    }

    suspend fun deleteRecord(recordId: String) = withContext(Dispatchers.IO) {
        val updated = _state.value.records.filterNot { it.id == recordId }
        try {
            persistBothFormats(updated)
            reloadActiveFormatInternal("Запис $recordId видалено з файлів")
        } catch (ex: IOException) {
            _state.update {
                it.copy(isLoading = false, errorMessage = "Помилка оновлення файлу: ${ex.message}")
            }
        }
    }

    suspend fun resetToSampleDataset() = withContext(Dispatchers.IO) {
        val seed = buildSeedRecords(System.currentTimeMillis())
        try {
            persistBothFormats(seed)
            reloadActiveFormatInternal("Відновлено базовий набір аналітики (${seed.size} записів)")
        } catch (ex: IOException) {
            _state.update {
                it.copy(isLoading = false, errorMessage = "Помилка відновлення шаблону: ${ex.message}")
            }
        }
    }

    suspend fun exportActiveToUri(uri: Uri) = withContext(Dispatchers.IO) {
        val format = _state.value.activeFormat
        val file = fileFor(format)
        try {
            val content = if (file.exists()) file.readText(Charsets.UTF_8) else ""
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            } ?: throw IOException("Не вдалося відкрити потік запису URI")
            _state.update {
                it.copy(
                    statusMessage = "Експортовано ${format.label} (${content.length} байт)",
                    errorMessage = null
                )
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(errorMessage = "Помилка експорту ${format.label}: ${ex.message}")
            }
        }
    }

    suspend fun importFromUri(uri: Uri) = withContext(Dispatchers.IO) {
        val format = _state.value.activeFormat
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: throw IOException("Не вдалося прочитати обраний файл")

            val importedRecords: List<WindAnalyticsRecord>
            val warnings: List<String>
            if (format == AnalyticsFormat.CSV) {
                val parsed = AnalyticsCodec.fromCsv(raw)
                importedRecords = parsed.records
                warnings = parsed.warnings
            } else {
                val parsed = AnalyticsCodec.fromJson(raw)
                importedRecords = parsed.records
                warnings = parsed.warnings
            }
            if (importedRecords.isEmpty()) {
                throw IllegalArgumentException("У файлі не знайдено валідних записів ${format.label}")
            }
            persistBothFormats(importedRecords)
            reloadActiveFormatInternal(
                message = "Імпортовано ${importedRecords.size} записів із ${format.label}",
                extraWarnings = warnings
            )
        } catch (ex: Exception) {
            _state.update {
                it.copy(errorMessage = "Помилка імпорту ${format.label}: ${ex.message}")
            }
        }
    }

    fun activeFile(): File = fileFor(_state.value.activeFormat)

    private fun fileFor(format: AnalyticsFormat): File =
        if (format == AnalyticsFormat.CSV) csvFile else jsonFile

    private fun persistBothFormats(records: List<WindAnalyticsRecord>) {
        val nowIso = formatIso(System.currentTimeMillis())
        csvFile.writeText(AnalyticsCodec.toCsv(records), Charsets.UTF_8)
        jsonFile.writeText(AnalyticsCodec.toJson(records, nowIso), Charsets.UTF_8)
    }

    private fun reloadActiveFormatInternal(
        message: String,
        extraWarnings: List<String> = emptyList()
    ) {
        val format = _state.value.activeFormat
        val targetFile = fileFor(format)
        try {
            if (!targetFile.exists()) {
                _state.update {
                    it.copy(
                        records = emptyList(),
                        activeFileName = targetFile.name,
                        activeFileSizeBytes = 0L,
                        rawFilePreview = "",
                        warnings = listOf("Файл ${targetFile.name} ще не створено"),
                        statusMessage = message,
                        errorMessage = null,
                        isLoading = false
                    )
                }
                return
            }
            val raw = targetFile.readText(Charsets.UTF_8)
            val records: List<WindAnalyticsRecord>
            val warnings: List<String>
            if (format == AnalyticsFormat.CSV) {
                val parsed = AnalyticsCodec.fromCsv(raw)
                records = parsed.records
                warnings = parsed.warnings + extraWarnings
            } else {
                val parsed = AnalyticsCodec.fromJson(raw)
                records = parsed.records
                warnings = parsed.warnings + extraWarnings
            }
            _state.update {
                it.copy(
                    records = records,
                    activeFileName = targetFile.name,
                    activeFileSizeBytes = targetFile.length(),
                    rawFilePreview = raw.take(1800),
                    warnings = warnings,
                    statusMessage = message,
                    errorMessage = null,
                    isLoading = false
                )
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "Помилка читання ${targetFile.name}: ${ex.message}"
                )
            }
        }
    }

    private fun formatIso(ts: Long): String = synchronized(isoFormat) {
        isoFormat.format(Date(ts))
    }

    private fun buildSeedRecords(nowMs: Long): List<WindAnalyticsRecord> {
        val hour = 3_600_000L
        val day = 24L * hour
        data class Seed(
            val id: String,
            val offsetMs: Long,
            val station: String,
            val wind: Double,
            val power: Double,
            val temp: Double,
            val eff: Double,
            val status: AnalyticsStatus,
            val note: String
        )
        val rawSeeds = listOf(
            Seed("VES-101", 2 * hour, "Приморська ВЕС", 11.4, 13.85, 68.4, 46.2, AnalyticsStatus.OPTIMAL, "Стійкий південно-східний потік"),
            Seed("VES-102", 6 * hour, "Ботієвська ВЕС", 9.6, 10.40, 61.2, 47.8, AnalyticsStatus.OPTIMAL, "Номінальний режим усіх 5 ВЕУ"),
            Seed("VES-103", 12 * hour, "Тилігульська ВЕС", 13.2, 15.60, 76.5, 44.5, AnalyticsStatus.OPTIMAL, "Пікова генерація, pitch 4.5°"),
            Seed("VES-104", 19 * hour, "Старий Самбір ВЕС", 6.8, 4.95, 51.0, 42.1, AnalyticsStatus.OPTIMAL, "Помірний карпатський вітер"),
            Seed("VES-105", 2 * day, "Приморська ВЕС", 14.8, 16.10, 81.2, 43.0, AnalyticsStatus.LIMITED, "Диспетчерське обмеження видачі"),
            Seed("VES-106", 3 * day, "Тилігульська ВЕС", 26.2, 0.00, 49.5, 0.0, AnalyticsStatus.STORM_STOP, "Штормове флюгерування лопатей"),
            Seed("VES-107", 4 * day, "Ботієвська ВЕС", 10.5, 11.90, 64.0, 46.9, AnalyticsStatus.OPTIMAL, "Стабільна робота колекторних шин"),
            Seed("VES-108", 6 * day, "Орлівська ВЕС", 8.2, 7.60, 56.3, 45.4, AnalyticsStatus.OPTIMAL, "Плавна генерація у денній зміні"),
            Seed("VES-109", 10 * day, "Старий Самбір ВЕС", 4.4, 1.85, 42.0, 34.8, AnalyticsStatus.MAINTENANCE, "Плановий огляд ВЕУ-03"),
            Seed("VES-110", 14 * day, "Приморська ВЕС", 12.1, 14.90, 72.1, 45.8, AnalyticsStatus.OPTIMAL, "Повне завантаження при 12.1 м/с"),
            Seed("VES-111", 21 * day, "Тилігульська ВЕС", 9.9, 11.15, 62.7, 47.2, AnalyticsStatus.OPTIMAL, "Рівномірний морський бриз"),
            Seed("VES-112", 27 * day, "Ботієвська ВЕС", 11.0, 13.10, 66.8, 46.5, AnalyticsStatus.OPTIMAL, "Місячний контрольний зріз")
        )
        return rawSeeds.map { s ->
            val ts = nowMs - s.offsetMs
            WindAnalyticsRecord(
                id = s.id,
                timestampMs = ts,
                dateIso = formatIso(ts),
                stationName = s.station,
                windSpeedMps = s.wind,
                powerMw = s.power,
                temperatureC = s.temp,
                efficiencyPct = s.eff,
                status = s.status,
                notes = s.note
            )
        }
    }
}
