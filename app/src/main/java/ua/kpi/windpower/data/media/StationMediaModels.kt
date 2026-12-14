package ua.kpi.windpower.data.media

import java.util.Locale

/**
 * Підтримувані типи медіафайлів та технічних документів енергетичних об'єктів (ПЗ №23).
 */
enum class StationMediaType(
    val title: String,
    val badge: String,
    val icon: String
) {
    PHOTO("Фотографія", "IMG", "🖼"),
    PDF_DOCUMENT("PDF-документ", "PDF", "📕"),
    DOCX_DOCUMENT("DOCX-документ", "DOCX", "📘")
}

/**
 * Фільтр медіафайлів за типом.
 */
enum class MediaFilterMode(val label: String) {
    ALL("Усі"),
    PHOTOS("Фото"),
    DOCUMENTS("Документи")
}

/**
 * Режим сортування медіаархіву ВЕС.
 */
enum class MediaSortMode(val label: String) {
    DATE_DESC("Новіші"),
    DATE_ASC("Давніші"),
    TYPE("За типом"),
    NAME_ASC("Назва А–Я")
}

/**
 * Режим відображення медіафайлів у UI (галерея або список).
 */
enum class MediaViewMode(val label: String) {
    GALLERY("Галерея"),
    LIST("Список")
}

/**
 * Метадані локально збереженого фото чи документа енергетичного об'єкта (ПЗ №23).
 */
data class StationMediaItem(
    val id: String,
    val stationName: String,
    val displayName: String,
    val fileName: String,
    val mediaType: StationMediaType,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAtMs: Long,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val note: String = ""
) {
    fun formattedSize(): String = when {
        sizeBytes >= 1_048_576L -> String.format(Locale.US, "%.2f МБ", sizeBytes / 1_048_576.0)
        sizeBytes >= 1024L -> String.format(Locale.US, "%.1f КБ", sizeBytes / 1024.0)
        else -> "$sizeBytes Б"
    }
}

/**
 * Чиста політика валідації типів файлів, оптимізації масштабу зображень,
 * фільтрації та сортування медіаархіву ВЕС (ПЗ №23).
 */
object MediaValidationPolicy {

    private val imageMimes = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
    private val imageExts = setOf("jpg", "jpeg", "png", "webp")
    private val pdfMimes = setOf("application/pdf")
    private val docxMimes = setOf(
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/msword"
    )

    /**
     * Визначає тип медіафайлу за MIME-типом та/або розширенням.
     * Повертає `null`, якщо формат не підтримується політикою безпеки.
     */
    fun classifyMediaType(mimeType: String?, fileName: String?): StationMediaType? {
        val mime = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.US).orEmpty()

        return when {
            mime in imageMimes || ext in imageExts -> StationMediaType.PHOTO
            mime in pdfMimes || ext == "pdf" -> StationMediaType.PDF_DOCUMENT
            mime in docxMimes || ext == "docx" -> StationMediaType.DOCX_DOCUMENT
            else -> null
        }
    }

    /**
     * Очищає користувацьку назву файлу від керуючих символів та обмежує довжину.
     */
    fun sanitizeDisplayName(raw: String, fallback: String = "Вкладення ВЕС"): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(64)
        return cleaned.ifBlank { fallback }
    }

    /**
     * Обчислює коефіцієнт масштабування `inSampleSize` (степінь двійки)
     * для економного декодування великих фотографій без OutOfMemoryError.
     */
    fun computeInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        if (srcWidth <= 0 || srcHeight <= 0 || reqWidth <= 0 || reqHeight <= 0) return 1
        var inSampleSize = 1
        if (srcHeight > reqHeight || srcWidth > reqWidth) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    /**
     * Фільтрує та сортує список медіафайлів за типом, назвою станції та порядком сортування.
     */
    fun filterAndSort(
        items: List<StationMediaItem>,
        filterMode: MediaFilterMode,
        stationFilter: String?,
        sortMode: MediaSortMode
    ): List<StationMediaItem> {
        val filtered = items.filter { item ->
            val matchesType = when (filterMode) {
                MediaFilterMode.ALL -> true
                MediaFilterMode.PHOTOS -> item.mediaType == StationMediaType.PHOTO
                MediaFilterMode.DOCUMENTS -> item.mediaType != StationMediaType.PHOTO
            }
            val matchesStation = stationFilter.isNullOrBlank() ||
                item.stationName.equals(stationFilter, ignoreCase = true)
            matchesType && matchesStation
        }

        return when (sortMode) {
            MediaSortMode.DATE_DESC -> filtered.sortedByDescending { it.addedAtMs }
            MediaSortMode.DATE_ASC -> filtered.sortedBy { it.addedAtMs }
            MediaSortMode.TYPE -> filtered.sortedWith(
                compareBy<StationMediaItem> { it.mediaType.ordinal }
                    .thenByDescending { it.addedAtMs }
            )
            MediaSortMode.NAME_ASC -> filtered.sortedBy { it.displayName.lowercase(Locale.ROOT) }
        }
    }
}
