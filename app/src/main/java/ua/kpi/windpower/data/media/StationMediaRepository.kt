package ua.kpi.windpower.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipFile
import kotlin.math.cos
import kotlin.math.sin

/**
 * Реактивний стан медіа-архіву фотографій та документів ВЕС (ПЗ №23).
 */
data class MediaVaultRepositoryState(
    val items: List<StationMediaItem> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val isBusy: Boolean = false
)

/**
 * Репозиторій зберігання, оптимізації, кешування та перегляду фотографій і
 * документів (JPEG/PNG/WEBP, PDF, DOCX) для енергетичних об'єктів (ПЗ №23).
 *
 * Особливості реалізації:
 * - приватне внутрішнє сховище `filesDir/station_media/` для безпечного збереження;
 * - автоматичне зменшення та стиснення фотографій (`inSampleSize` + JPEG 85% до 1280px);
 * - оперативний кеш мініатюр [LruCache] для плавного прокручування галереї;
 * - попередній перегляд сторінок PDF через `PdfRenderer` та тексту DOCX через `ZipFile`.
 */
class StationMediaRepository(private val context: Context) {

    private val mediaDir: File
        get() = File(context.filesDir, "station_media").apply { mkdirs() }

    private val indexFile: File
        get() = File(mediaDir, "media_index.json")

    private val cameraCacheDir: File
        get() = File(context.cacheDir, "camera").apply { mkdirs() }

    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    // Кеш мініатюр у пам'яті (до 8 МБ) для зменшення повторного декодування під час прокручування
    private val thumbnailCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val _state = MutableStateFlow(MediaVaultRepositoryState())
    val state: StateFlow<MediaVaultRepositoryState> = _state.asStateFlow()

    suspend fun ensureInitialized() = withContext(Dispatchers.IO) {
        val loaded = readIndex()
        if (loaded.isEmpty()) {
            val seeded = createInitialSeedMedia()
            writeIndex(seeded)
            _state.update {
                it.copy(
                    items = seeded,
                    statusMessage = "Ініціалізовано медіа-архів ВЕС (${seeded.size} об'єкти)",
                    errorMessage = null
                )
            }
        } else {
            val existing = loaded.filter { File(mediaDir, it.fileName).exists() }
            if (existing.size != loaded.size) writeIndex(existing)
            _state.update { it.copy(items = existing, errorMessage = null) }
        }
    }

    /**
     * Створює тимчасовий файл і захищений `FileProvider` URI для зйомки фото камерою.
     */
    fun createCameraCaptureTarget(): Pair<File, Uri> {
        val tempFile = File(cameraCacheDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            tempFile
        )
        return tempFile to uri
    }

    /**
     * Оптимізує фото, зняте камерою, і зберігає у внутрішній архів станції.
     */
    suspend fun commitCameraPhoto(tempFile: File, stationName: String) = withContext(Dispatchers.IO) {
        if (!tempFile.exists() || tempFile.length() == 0L) {
            _state.update { it.copy(errorMessage = "Фото з камери не збережено") }
            return@withContext
        }
        _state.update { it.copy(isBusy = true, errorMessage = null) }
        try {
            val id = "MED-${UUID.randomUUID().toString().take(6).uppercase(Locale.US)}"
            val destName = "${id.lowercase(Locale.US)}.jpg"
            val destFile = File(mediaDir, destName)
            val (w, h) = optimizeAndSaveImageFile(tempFile, destFile, maxDimension = 1280)
            tempFile.delete()

            val item = StationMediaItem(
                id = id,
                stationName = stationName,
                displayName = "Фотоогляд $stationName",
                fileName = destName,
                mediaType = StationMediaType.PHOTO,
                mimeType = "image/jpeg",
                sizeBytes = destFile.length(),
                addedAtMs = System.currentTimeMillis(),
                widthPx = w,
                heightPx = h,
                note = "Знято камерою пристрою (оптимізовано ${w}×${h})"
            )
            appendItem(item, "Фото з камери додано й оптимізовано (${item.formattedSize()})")
        } catch (ex: Exception) {
            _state.update { it.copy(isBusy = false, errorMessage = "Помилка обробки фото: ${ex.message}") }
        }
    }

    /**
     * Імпортує фотографію або документ (PDF/DOCX) за системним URI з перевіркою MIME-типу.
     */
    suspend fun importFromUri(uri: Uri, stationName: String) = withContext(Dispatchers.IO) {
        _state.update { it.copy(isBusy = true, errorMessage = null) }
        try {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri)
            val originalName = queryDisplayName(uri) ?: "attachment_${System.currentTimeMillis()}"
            val mediaType = MediaValidationPolicy.classifyMediaType(mime, originalName)
                ?: throw IllegalArgumentException(
                    "Непідтримуваний формат файлу ($originalName). Дозволено: JPEG, PNG, WEBP, PDF, DOCX."
                )

            val id = "MED-${UUID.randomUUID().toString().take(6).uppercase(Locale.US)}"
            val cleanTitle = MediaValidationPolicy.sanitizeDisplayName(
                originalName.substringBeforeLast('.'),
                fallback = "${mediaType.title} $stationName"
            )

            val item = when (mediaType) {
                StationMediaType.PHOTO -> {
                    val tempFile = File(cameraCacheDir, "import_$id.tmp")
                    resolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tempFile).use { output -> input.copyTo(output) }
                    } ?: throw IOException("Не вдалося прочитати зображення")

                    val destName = "${id.lowercase(Locale.US)}.jpg"
                    val destFile = File(mediaDir, destName)
                    val (w, h) = optimizeAndSaveImageFile(tempFile, destFile, maxDimension = 1280)
                    tempFile.delete()

                    StationMediaItem(
                        id = id,
                        stationName = stationName,
                        displayName = cleanTitle,
                        fileName = destName,
                        mediaType = StationMediaType.PHOTO,
                        mimeType = "image/jpeg",
                        sizeBytes = destFile.length(),
                        addedAtMs = System.currentTimeMillis(),
                        widthPx = w,
                        heightPx = h,
                        note = "Оптимізовано для внутрішнього сховища (${w}×${h})"
                    )
                }
                StationMediaType.PDF_DOCUMENT, StationMediaType.DOCX_DOCUMENT -> {
                    val ext = if (mediaType == StationMediaType.PDF_DOCUMENT) "pdf" else "docx"
                    val destName = "${id.lowercase(Locale.US)}.$ext"
                    val destFile = File(mediaDir, destName)
                    resolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(destFile).use { output -> input.copyTo(output) }
                    } ?: throw IOException("Не вдалося прочитати документ")

                    StationMediaItem(
                        id = id,
                        stationName = stationName,
                        displayName = cleanTitle,
                        fileName = destName,
                        mediaType = mediaType,
                        mimeType = mime ?: if (ext == "pdf") "application/pdf"
                        else "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        sizeBytes = destFile.length(),
                        addedAtMs = System.currentTimeMillis(),
                        note = "Збережено у внутрішньому сховищі"
                    )
                }
            }
            appendItem(item, "Додано «${item.displayName}» (${item.formattedSize()})")
        } catch (ex: Exception) {
            _state.update {
                it.copy(isBusy = false, errorMessage = ex.message ?: "Помилка імпорту файлу")
            }
        }
    }

    /**
     * Додає згенерований у ПЗ №24 PDF-звіт безпосередньо в медіа-архів станції.
     */
    suspend fun attachGeneratedPdf(
        sourcePdf: File,
        stationName: String,
        displayName: String
    ) = withContext(Dispatchers.IO) {
        if (!sourcePdf.exists()) return@withContext
        val id = "MED-${UUID.randomUUID().toString().take(6).uppercase(Locale.US)}"
        val destName = "${id.lowercase(Locale.US)}.pdf"
        val destFile = File(mediaDir, destName)
        sourcePdf.copyTo(destFile, overwrite = true)

        val item = StationMediaItem(
            id = id,
            stationName = stationName,
            displayName = MediaValidationPolicy.sanitizeDisplayName(displayName),
            fileName = destName,
            mediaType = StationMediaType.PDF_DOCUMENT,
            mimeType = "application/pdf",
            sizeBytes = destFile.length(),
            addedAtMs = System.currentTimeMillis(),
            note = "Згенерований аналітичний PDF-звіт ВЕС"
        )
        appendItem(item, "PDF-звіт прикріплено до архіву станції")
    }

    /**
     * Оновлює відображувану назву файлу в індексі медіа-архіву.
     */
    suspend fun renameItem(itemId: String, newName: String) = withContext(Dispatchers.IO) {
        val sanitized = MediaValidationPolicy.sanitizeDisplayName(newName)
        val updated = _state.value.items.map { item ->
            if (item.id == itemId) item.copy(displayName = sanitized) else item
        }
        writeIndex(updated)
        _state.update {
            it.copy(
                items = updated,
                statusMessage = "Назву оновлено на «$sanitized»",
                errorMessage = null
            )
        }
    }

    suspend fun deleteItem(itemId: String) = withContext(Dispatchers.IO) {
        val target = _state.value.items.firstOrNull { it.id == itemId } ?: return@withContext
        File(mediaDir, target.fileName).delete()
        thumbnailCache.remove(target.id)
        val updated = _state.value.items.filterNot { it.id == itemId }
        writeIndex(updated)
        _state.update {
            it.copy(
                items = updated,
                statusMessage = "Видалено «${target.displayName}»",
                errorMessage = null
            )
        }
    }

    fun resolveFile(item: StationMediaItem): File = File(mediaDir, item.fileName)

    fun getShareUri(item: StationMediaItem): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", resolveFile(item))

    /**
     * Повертає кешовану мініатюру для фотографії або 1-ї сторінки PDF.
     */
    suspend fun loadThumbnail(item: StationMediaItem): Bitmap? = withContext(Dispatchers.IO) {
        thumbnailCache.get(item.id)?.let { return@withContext it }
        val file = resolveFile(item)
        if (!file.exists()) return@withContext null

        val bmp = when (item.mediaType) {
            StationMediaType.PHOTO -> decodeSampledBitmap(file, reqWidth = 420, reqHeight = 320)
            StationMediaType.PDF_DOCUMENT -> renderPdfPage(file, pageIndex = 0, targetWidth = 420)?.first
            StationMediaType.DOCX_DOCUMENT -> null
        }
        if (bmp != null) thumbnailCache.put(item.id, bmp)
        bmp
    }

    /**
     * Завантажує повнорозмірне прев'ю фото або обраної сторінки PDF для перегляду у застосунку.
     */
    suspend fun loadFullPreview(item: StationMediaItem, pdfPageIndex: Int = 0): Pair<Bitmap?, Int> =
        withContext(Dispatchers.IO) {
            val file = resolveFile(item)
            if (!file.exists()) return@withContext null to 0
            when (item.mediaType) {
                StationMediaType.PHOTO -> decodeSampledBitmap(file, 1080, 1080) to 1
                StationMediaType.PDF_DOCUMENT -> renderPdfPage(file, pdfPageIndex, targetWidth = 960)
                    ?: (null to 0)
                StationMediaType.DOCX_DOCUMENT -> null to 1
            }
        }

    /**
     * Витягує текстовий попередній перегляд із DOCX-файлу (розбір `word/document.xml`).
     */
    suspend fun extractDocxPreviewText(item: StationMediaItem): String = withContext(Dispatchers.IO) {
        val file = resolveFile(item)
        if (!file.exists()) return@withContext "Файл не знайдено."
        try {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry("word/document.xml")
                    ?: return@withContext "Структура word/document.xml не знайдена у файлі."
                val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val text = xml
                    .replace(Regex("</w:p>"), "\n")
                    .replace(Regex("<[^>]+>"), "")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace(Regex("\n{3,}"), "\n\n")
                    .trim()
                text.ifBlank { "(Документ DOCX не містить тексту)" }.take(3500)
            }
        } catch (ex: Exception) {
            "Помилка читання DOCX: ${ex.message}"
        }
    }

    // --- Внутрішні утиліти --------------------------------------------------

    private fun appendItem(item: StationMediaItem, message: String) {
        val updated = listOf(item) + _state.value.items
        writeIndex(updated)
        _state.update {
            it.copy(
                items = updated,
                statusMessage = message,
                errorMessage = null,
                isBusy = false
            )
        }
    }

    private fun optimizeAndSaveImageFile(
        src: File,
        dest: File,
        maxDimension: Int
    ): Pair<Int, Int> {
        val decoded = decodeSampledBitmap(src, maxDimension, maxDimension)
            ?: throw IOException("Не вдалося декодувати зображення")
        val scale = minOf(
            1f,
            maxDimension.toFloat() / decoded.width.coerceAtLeast(1),
            maxDimension.toFloat() / decoded.height.coerceAtLeast(1)
        )
        val finalBitmap = if (scale < 0.99f) {
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
            decoded.recycle()
            scaled
        } else {
            decoded
        }
        FileOutputStream(dest).use { out ->
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        val dims = finalBitmap.width to finalBitmap.height
        finalBitmap.recycle()
        return dims
    }

    private fun decodeSampledBitmap(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = MediaValidationPolicy.computeInSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                reqWidth,
                reqHeight
            )
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun renderPdfPage(file: File, pageIndex: Int, targetWidth: Int): Pair<Bitmap, Int>? {
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    if (count <= 0) return null
                    val safeIndex = pageIndex.coerceIn(0, count - 1)
                    renderer.openPage(safeIndex).use { page ->
                        val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val targetHeight = (targetWidth * ratio).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp to count
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun readIndex(): List<StationMediaItem> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val type = object : TypeToken<List<StationMediaItem>>() {}.type
            gson.fromJson<List<StationMediaItem>>(indexFile.readText(Charsets.UTF_8), type)
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeIndex(items: List<StationMediaItem>) {
        indexFile.writeText(gson.toJson(items), Charsets.UTF_8)
    }

    /**
     * Формує початковий набір матеріалів ВЕС
     * (дві технічні схеми JPEG та технічний паспорт PDF) при першому запуску.
     */
    private fun createInitialSeedMedia(): List<StationMediaItem> {
        val now = System.currentTimeMillis()
        val items = mutableListOf<StationMediaItem>()

        // 1. Технічне фото ВЕУ-01 (Приморська ВЕС)
        val photo1 = File(mediaDir, "seed_turbine_01.jpg")
        renderSeedStationPhoto(
            dest = photo1,
            title = "ПРИМОРСЬКА ВЕС • ВЕУ-01",
            subtitle = "Огляд ротора Vestas V126 / 3.45 МВт • Висота маточини 90 м",
            accentColor = Color.rgb(16, 185, 129),
            drawTurbine = true
        )
        items.add(
            StationMediaItem(
                id = "MED-SEED01",
                stationName = "Приморська ВЕС",
                displayName = "Фотоогляд ВЕУ-01 (ротор і гондола)",
                fileName = photo1.name,
                mediaType = StationMediaType.PHOTO,
                mimeType = "image/jpeg",
                sizeBytes = photo1.length(),
                addedAtMs = now - 3_600_000L * 5,
                widthPx = 960,
                heightPx = 640,
                note = "Плановий візуальний контроль лопатей перед штормовим фронтом"
            )
        )

        // 2. Технічне фото підстанції 35 кВ (Ботієвська ВЕС)
        val photo2 = File(mediaDir, "seed_substation_35kv.jpg")
        renderSeedStationPhoto(
            dest = photo2,
            title = "БОТІЄВСЬКА ВЕС • ПС 35/110 кВ",
            subtitle = "Колекторні шини та трансформатор Т1 • Тепловізійний контроль",
            accentColor = Color.rgb(6, 182, 212),
            drawTurbine = false
        )
        items.add(
            StationMediaItem(
                id = "MED-SEED02",
                stationName = "Ботієвська ВЕС",
                displayName = "Підстанція 35 кВ — шини та Т1",
                fileName = photo2.name,
                mediaType = StationMediaType.PHOTO,
                mimeType = "image/jpeg",
                sizeBytes = photo2.length(),
                addedAtMs = now - 3_600_000L * 28,
                widthPx = 960,
                heightPx = 640,
                note = "Контроль ізоляторів та температури вводів 35 кВ"
            )
        )

        // 3. Технічний паспорт ВЕС у форматі PDF
        val pdfFile = File(mediaDir, "seed_passport_prymorska.pdf")
        renderSeedPassportPdf(pdfFile)
        items.add(
            StationMediaItem(
                id = "MED-SEED03",
                stationName = "Приморська ВЕС",
                displayName = "Технічний паспорт Приморська ВЕС",
                fileName = pdfFile.name,
                mediaType = StationMediaType.PDF_DOCUMENT,
                mimeType = "application/pdf",
                sizeBytes = pdfFile.length(),
                addedAtMs = now - 3_600_000L * 72,
                note = "Офіційний паспорт парку вітроустановок (PDF, 2 стор.)"
            )
        )

        return items
    }

    private fun renderSeedStationPhoto(
        dest: File,
        title: String,
        subtitle: String,
        accentColor: Int,
        drawTurbine: Boolean
    ) {
        val w = 960
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                Color.rgb(12, 24, 34), Color.rgb(24, 42, 56),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Інженерна сітка
        val gridPaint = Paint().apply {
            color = Color.argb(35, 148, 163, 184)
            strokeWidth = 1.5f
        }
        for (x in 0..w step 60) canvas.drawLine(x.toFloat(), 0f, x.toFloat(), h.toFloat(), gridPaint)
        for (y in 0..h step 60) canvas.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), gridPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            strokeWidth = 6f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(60, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            style = Paint.Style.FILL
        }

        if (drawTurbine) {
            // Схематичне зображення вітротурбіни з обрисом ротора
            val cx = 480f
            val cy = 240f
            canvas.drawLine(cx, cy, cx - 18f, 520f, linePaint)
            canvas.drawLine(cx, cy, cx + 18f, 520f, linePaint)
            canvas.drawCircle(cx, cy, 145f, fillPaint)
            canvas.drawCircle(cx, cy, 145f, Paint(linePaint).apply { strokeWidth = 2.5f })
            for (angle in listOf(-30.0, 90.0, 210.0)) {
                val rad = Math.toRadians(angle)
                canvas.drawLine(
                    cx, cy,
                    cx + (135f * cos(rad)).toFloat(),
                    cy + (135f * sin(rad)).toFloat(),
                    Paint(linePaint).apply { strokeWidth = 10f; color = Color.rgb(226, 232, 240) }
                )
            }
            canvas.drawCircle(cx, cy, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
        } else {
            // Схема підстанції 35/110 кВ (трансформатор + шини)
            canvas.drawLine(140f, 200f, 820f, 200f, linePaint)
            canvas.drawLine(140f, 440f, 820f, 440f, linePaint)
            canvas.drawCircle(480f, 290f, 65f, fillPaint)
            canvas.drawCircle(480f, 290f, 65f, linePaint)
            canvas.drawCircle(480f, 355f, 65f, fillPaint)
            canvas.drawCircle(480f, 355f, 65f, linePaint)
            canvas.drawLine(480f, 200f, 480f, 225f, linePaint)
            canvas.drawLine(480f, 420f, 480f, 440f, linePaint)
        }

        // Нижній інформаційний штамп
        canvas.drawRect(0f, 535f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.argb(215, 10, 16, 22) })
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
            isFakeBoldText = true
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(148, 163, 184)
            textSize = 21f
        }
        canvas.drawText(title, 36f, 578f, titlePaint)
        canvas.drawText(subtitle, 36f, 612f, subPaint)

        FileOutputStream(dest).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        bmp.recycle()
    }

    private fun renderSeedPassportPdf(dest: File) {
        val doc = PdfDocument()
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 18f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(51, 65, 85)
            textSize = 12f
        }
        val headerBg = Paint().apply { color = Color.rgb(16, 185, 129) }

        val p1 = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        p1.canvas.drawRect(0f, 0f, 595f, 74f, headerBg)
        p1.canvas.drawText("ТЕХНІЧНИЙ ПАСПОРТ ОБ'ЄКТА ВЕС", 40f, 44f, Paint(titlePaint).apply { color = Color.WHITE })
        p1.canvas.drawText("Об'єкт: Приморська ВЕС (Варіант №2)", 40f, 115f, titlePaint)
        val lines = listOf(
            "Встановлена потужність парку: 16.2 МВт (5 вітроустановок класу 3.0–3.45 МВт)",
            "Номінальна напруга колекторної мережі: 35 кВ, видача потужності: 110 кВ",
            "Діапазон робочих швидкостей вітру: 3.0 – 25.0 м/с (номінал 12.5 м/с)",
            "Висота осі ротора: 90 м • Діаметр ротора: 112–126 м",
            "Система моніторингу: AeroGrid 6.0 SCADA • КПІ ім. Ігоря Сікорського"
        )
        var y = 155f
        lines.forEach { line ->
            p1.canvas.drawText("• $line", 40f, y, bodyPaint)
            y += 24f
        }
        p1.canvas.drawText("Сторінка 1 / 2", 490f, 810f, bodyPaint)
        doc.finishPage(p1)

        val p2 = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 2).create())
        p2.canvas.drawRect(0f, 0f, 595f, 54f, headerBg)
        p2.canvas.drawText("РЕГЛАМЕНТ ТЕХНІЧНОГО ОБСЛУГОВУВАННЯ", 40f, 34f, Paint(titlePaint).apply { color = Color.WHITE; textSize = 15f })
        p2.canvas.drawText("1. Щозмінний контроль телеметрії вітру, температури генератора та шин 35 кВ.", 40f, 100f, bodyPaint)
        p2.canvas.drawText("2. Фотофіксація стану лопатей, гондоли та ізоляторів підстанції у медіа-архіві.", 40f, 128f, bodyPaint)
        p2.canvas.drawText("3. Щотижневе формування аналітичного PDF-звіту та архівація CSV/JSON.", 40f, 156f, bodyPaint)
        p2.canvas.drawText("Сторінка 2 / 2", 490f, 810f, bodyPaint)
        doc.finishPage(p2)

        FileOutputStream(dest).use { doc.writeTo(it) }
        doc.close()
    }
}
