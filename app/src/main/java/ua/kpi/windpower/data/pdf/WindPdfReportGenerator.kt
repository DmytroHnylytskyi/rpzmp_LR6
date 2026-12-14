package ua.kpi.windpower.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Асинхронний генератор багатосторінкових аналітичних PDF-звітів ВЕС (ПЗ №24).
 *
 * Використовує системний Android [PdfDocument] із нативною підтримкою кирилиці,
 * векторних таблиць, вбудованих графіків генерації, діагностичних блоків,
 * нумерації сторінок і водяного знака конфіденційності.
 *
 * Усі операції формування та рендерингу прев'ю ([PdfRenderer]) виконуються у
 * фоновому потоці [Dispatchers.IO] без блокування UI.
 */
class WindPdfReportGenerator(private val context: Context) {

    private val reportsDir: File
        get() = File(context.filesDir, "reports").apply { mkdirs() }

    private val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val displayDateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US)

    companion object {
        private const val PAGE_WIDTH = 595 // A4 (72 dpi)
        private const val PAGE_HEIGHT = 842
        private const val MARGIN = 36f
    }

    /**
     * Генерує багатосторінковий PDF-документ у внутрішньому сховищі `files/reports/`.
     */
    suspend fun generateReport(
        config: PdfReportConfig,
        activeAlerts: List<String> = emptyList()
    ): GeneratedPdfInfo = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val displayTime = synchronized(displayDateFormat) { displayDateFormat.format(Date(now)) }
        val fileStamp = synchronized(fileDateFormat) { fileDateFormat.format(Date(now)) }

        val dataset = PdfReportDataBuilder.build(
            rawConfig = config,
            generatedAtLabel = displayTime,
            activeAlerts = activeAlerts
        )

        val document = PdfDocument()
        var currentPageNum = 1
        val totalPages = dataset.plannedPageCount

        // Сторінка 1: Шапка, KPI та динамічна таблиця телеметрії
        val page1 = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, currentPageNum).create()
        )
        drawPageOne(page1.canvas, dataset, currentPageNum, totalPages)
        document.finishPage(page1)
        currentPageNum++

        // Сторінка 2: Векторний графік потужності/вітру + діаграма ВЕУ-01..05
        if (dataset.config.includeChart) {
            val page2 = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, currentPageNum).create()
            )
            drawChartsPage(page2.canvas, dataset, currentPageNum, totalPages)
            document.finishPage(page2)
            currentPageNum++
        }

        // Сторінка 3: Діагностика сповіщень, інженерні висновки та підпис
        if (dataset.config.includeAlerts || dataset.config.includeConclusions) {
            val page3 = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, currentPageNum).create()
            )
            drawConclusionsPage(page3.canvas, dataset, currentPageNum, totalPages)
            document.finishPage(page3)
        }

        val safeStationSlug = dataset.config.stationName
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-zа-яіїєґ0-9]+"), "_")
            .trim('_')
            .take(18)
            .ifBlank { "ves" }
        val fileName = "AeroGrid_Report_${safeStationSlug}_$fileStamp.pdf"
        val outFile = File(reportsDir, fileName)

        FileOutputStream(outFile).use { stream ->
            document.writeTo(stream)
        }
        document.close()

        GeneratedPdfInfo(
            fileName = fileName,
            filePath = outFile.absolutePath,
            stationName = dataset.config.stationName,
            pageCount = totalPages,
            sizeBytes = outFile.length(),
            createdAtMs = now,
            createdAtLabel = displayTime
        )
    }

    /**
     * Повертає перелік усіх раніше згенерованих PDF-звітів у внутрішньому сховищі.
     */
    suspend fun listSavedReports(): List<GeneratedPdfInfo> = withContext(Dispatchers.IO) {
        val files = reportsDir.listFiles { f -> f.isFile && f.extension.equals("pdf", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
        files.map { file ->
            val pages = countPdfPages(file)
            val stamp = synchronized(displayDateFormat) { displayDateFormat.format(Date(file.lastModified())) }
            GeneratedPdfInfo(
                fileName = file.name,
                filePath = file.absolutePath,
                stationName = "ВЕС (локальний звіт)",
                pageCount = pages,
                sizeBytes = file.length(),
                createdAtMs = file.lastModified(),
                createdAtLabel = stamp
            )
        }
    }

    suspend fun deleteReport(filePath: String) = withContext(Dispatchers.IO) {
        File(filePath).delete()
    }

    /**
     * Рендерить вибрану сторінку PDF-звіту у [Bitmap] через [PdfRenderer]
     * для попереднього перегляду всередині застосунку.
     */
    suspend fun renderPreviewPage(
        filePath: String,
        pageIndex: Int,
        targetWidth: Int = 920
    ): Pair<Bitmap?, Int> = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) return@withContext null to 0
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val total = renderer.pageCount
                    if (total <= 0) return@withContext null to 0
                    val safeIdx = pageIndex.coerceIn(0, total - 1)
                    renderer.openPage(safeIdx).use { page ->
                        val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val h = (targetWidth * ratio).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(targetWidth, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp to total
                    }
                }
            }
        } catch (_: Exception) {
            null to 0
        }
    }

    fun getShareUri(filePath: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(filePath))

    private fun countPdfPages(file: File): Int = try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { it.pageCount }
        }
    } catch (_: Exception) {
        1
    }

    // --- Рендеринг сторінок PDF ---------------------------------------------

    private fun drawPageOne(
        canvas: Canvas,
        data: PdfReportDataset,
        pageNum: Int,
        totalPages: Int
    ) {
        drawHeaderBanner(canvas, data.config.reportTitle, "AeroGrid 6.0 SCADA • Варіант №2 (ВЕС)")
        if (data.config.confidentialWatermark) drawWatermark(canvas)

        var y = 104f
        val metaPaint = textPaint(10f, Color.rgb(51, 65, 85))
        val boldPaint = textPaint(11f, Color.rgb(15, 23, 42), bold = true)

        canvas.drawText("Об'єкт: ${data.config.stationName}", MARGIN, y, boldPaint)
        canvas.drawText("Сформовано: ${data.generatedAtLabel}", 360f, y, metaPaint)
        y += 16f
        canvas.drawText("Відповідальний диспетчер: ${data.config.operatorName}", MARGIN, y, metaPaint)
        canvas.drawText(
            "Параметри: ${data.config.pointsCount} точок • Pmax=${data.config.maxPowerMw} МВт • Tmin=${data.config.minTemperatureC}°C",
            MARGIN,
            y + 15f,
            metaPaint
        )
        y += 32f

        // 4 картки ключових KPI
        val cardW = (PAGE_WIDTH - MARGIN * 2 - 24f) / 4f
        val kpis = listOf(
            Triple("Сер. потужність", "${data.avgPowerMw} МВт", Color.rgb(16, 185, 129)),
            Triple("Пікова віддача", "${data.peakPowerMw} МВт", Color.rgb(6, 182, 212)),
            Triple("Сер. вітер", "${data.avgWindMps} м/с", Color.rgb(14, 116, 144)),
            Triple("Виробіток / КВВП", "${data.totalEnergyMwh} МВт·год (${data.capacityFactorPct}%)", Color.rgb(217, 119, 6))
        )
        kpis.forEachIndexed { idx, (label, value, color) ->
            val left = MARGIN + idx * (cardW + 8f)
            val rect = RectF(left, y, left + cardW, y + 52f)
            canvas.drawRoundRect(rect, 6f, 6f, Paint().apply { this.color = Color.rgb(241, 245, 249) })
            canvas.drawRect(left, y, left + 4f, y + 52f, Paint().apply { this.color = color })
            canvas.drawText(label, left + 10f, y + 18f, textPaint(8.5f, Color.rgb(100, 116, 139)))
            canvas.drawText(value, left + 10f, y + 38f, textPaint(10f, Color.rgb(15, 23, 42), bold = true))
        }
        y += 72f

        // Динамічна таблиця телеметрії
        if (data.config.includeTable) {
            canvas.drawText("1. Таблиця показників телеметрії вітроелектростанції", MARGIN, y, textPaint(12f, Color.rgb(15, 23, 42), bold = true))
            y += 12f

            val colX = floatArrayOf(MARGIN, MARGIN + 34f, MARGIN + 92f, MARGIN + 178f, MARGIN + 264f, MARGIN + 350f, MARGIN + 436f)
            val headers = listOf("№", "Час", "Вітер (м/с)", "Потужн. (МВт)", "t ген. (°C)", "U шин (кВ)", "Статус")

            // Шапка таблиці
            canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 22f, Paint().apply { color = Color.rgb(15, 23, 42) })
            val headerText = textPaint(9f, Color.WHITE, bold = true)
            headers.forEachIndexed { i, h -> canvas.drawText(h, colX[i] + 5f, y + 14f, headerText) }
            y += 22f

            val rowH = if (data.rows.size > 16) 20f else 23f
            val stripePaint = Paint().apply { color = Color.rgb(248, 250, 252) }
            val borderPaint = Paint().apply { color = Color.rgb(203, 213, 225); strokeWidth = 0.7f }
            val cellPaint = textPaint(9f, Color.rgb(30, 41, 59))

            data.rows.forEachIndexed { idx, row ->
                if (y + rowH > PAGE_HEIGHT - 55f) return@forEachIndexed
                if (idx % 2 == 1) {
                    canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowH, stripePaint)
                }
                canvas.drawLine(MARGIN, y + rowH, PAGE_WIDTH - MARGIN, y + rowH, borderPaint)

                val baseline = y + rowH * 0.68f
                canvas.drawText("${row.index}", colX[0] + 5f, baseline, cellPaint)
                canvas.drawText(row.timeLabel, colX[1] + 5f, baseline, cellPaint)
                canvas.drawText(String.format(Locale.US, "%.1f", row.windSpeedMps), colX[2] + 5f, baseline, cellPaint)
                canvas.drawText(String.format(Locale.US, "%.2f", row.powerMw), colX[3] + 5f, baseline, textPaint(9f, Color.rgb(4, 120, 87), bold = true))
                canvas.drawText(String.format(Locale.US, "%.1f", row.generatorTempC), colX[4] + 5f, baseline, cellPaint)
                canvas.drawText(String.format(Locale.US, "%.2f", row.busVoltageKv), colX[5] + 5f, baseline, cellPaint)

                val statusColor = when (row.status) {
                    "Шторм" -> Color.rgb(220, 38, 38)
                    "Попередж.", "Штиль" -> Color.rgb(217, 119, 6)
                    else -> Color.rgb(5, 150, 105)
                }
                canvas.drawText(row.status, colX[6] + 5f, baseline, textPaint(9f, statusColor, bold = true))
                y += rowH
            }
        }

        drawFooter(canvas, data.config.stationName, pageNum, totalPages)
    }

    private fun drawChartsPage(
        canvas: Canvas,
        data: PdfReportDataset,
        pageNum: Int,
        totalPages: Int
    ) {
        drawHeaderBanner(canvas, "2. Графічна візуалізація генерації ВЕС", data.config.stationName)
        if (data.config.confidentialWatermark) drawWatermark(canvas)

        // Графік 1: Лінія потужності (МВт) + стовпчики швидкості вітру (м/с)
        val chartLeft = MARGIN + 34f
        val chartRight = PAGE_WIDTH - MARGIN - 10f
        val chartTop = 128f
        val chartBottom = 380f
        val chartW = chartRight - chartLeft
        val chartH = chartBottom - chartTop

        canvas.drawText(
            "Динаміка потужності (зелена лінія, МВт) та швидкості вітру (блакитні стовпці, м/с)",
            MARGIN,
            112f,
            textPaint(10.5f, Color.rgb(15, 23, 42), bold = true)
        )

        // Сітка та осі
        val gridPaint = Paint().apply { color = Color.rgb(226, 232, 240); strokeWidth = 1f }
        val axisPaint = Paint().apply { color = Color.rgb(71, 85, 105); strokeWidth = 1.5f }
        val labelPaint = textPaint(8.5f, Color.rgb(100, 116, 139))

        val maxScale = maxOf(data.config.maxPowerMw, 28.0)
        for (step in 0..4) {
            val gy = chartBottom - (chartH * step / 4f)
            canvas.drawLine(chartLeft, gy, chartRight, gy, gridPaint)
            val tickVal = maxScale * step / 4.0
            canvas.drawText(String.format(Locale.US, "%.0f", tickVal), MARGIN, gy + 3f, labelPaint)
        }
        canvas.drawLine(chartLeft, chartTop, chartLeft, chartBottom, axisPaint)
        canvas.drawLine(chartLeft, chartBottom, chartRight, chartBottom, axisPaint)

        val rows = data.rows
        if (rows.isNotEmpty()) {
            val slotW = chartW / rows.size.coerceAtLeast(1)
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 6, 182, 212) }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(4, 120, 87)
                strokeWidth = 3f
                style = Paint.Style.STROKE
            }
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(16, 185, 129) }
            val path = Path()

            rows.forEachIndexed { idx, row ->
                val cx = chartLeft + slotW * (idx + 0.5f)
                // Стовпець швидкості вітру
                val windH = ((row.windSpeedMps / maxScale) * chartH).toFloat().coerceIn(0f, chartH)
                val barHalf = (slotW * 0.28f).coerceAtMost(14f)
                canvas.drawRect(cx - barHalf, chartBottom - windH, cx + barHalf, chartBottom, barPaint)

                // Точка потужності
                val py = chartBottom - ((row.powerMw / maxScale) * chartH).toFloat().coerceIn(0f, chartH)
                if (idx == 0) path.moveTo(cx, py) else path.lineTo(cx, py)

                if (idx % maxOf(1, rows.size / 8) == 0) {
                    canvas.drawText(row.timeLabel, cx - 12f, chartBottom + 14f, labelPaint)
                }
            }
            canvas.drawPath(path, linePaint)
            rows.forEachIndexed { idx, row ->
                val cx = chartLeft + slotW * (idx + 0.5f)
                val py = chartBottom - ((row.powerMw / maxScale) * chartH).toFloat().coerceIn(0f, chartH)
                canvas.drawCircle(cx, py, 3.5f, dotPaint)
            }
        }

        // Графік 2: Порівняння середньої генерації 5 вітроустановок парку
        val barTop = 468f
        val barBottom = 710f
        val barH = barBottom - barTop
        canvas.drawText(
            "Порівняння середньої генерації агрегатів парку ВЕУ-01..ВЕУ-05 (МВт)",
            MARGIN,
            446f,
            textPaint(10.5f, Color.rgb(15, 23, 42), bold = true)
        )
        canvas.drawLine(chartLeft, barTop, chartLeft, barBottom, axisPaint)
        canvas.drawLine(chartLeft, barBottom, chartRight, barBottom, axisPaint)

        val maxTurbine = (data.turbineOutputMw.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0) * 1.2
        val tSlot = chartW / data.turbineOutputMw.size.coerceAtLeast(1)
        val tBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(16, 185, 129) }
        val valPaint = textPaint(9.5f, Color.rgb(15, 23, 42), bold = true)

        data.turbineOutputMw.forEachIndexed { idx, (name, mw) ->
            val cx = chartLeft + tSlot * (idx + 0.5f)
            val bh = ((mw / maxTurbine) * barH).toFloat().coerceIn(2f, barH)
            val rect = RectF(cx - 24f, barBottom - bh, cx + 24f, barBottom)
            canvas.drawRoundRect(rect, 5f, 5f, tBarPaint)
            canvas.drawText(String.format(Locale.US, "%.2f", mw), cx - 14f, barBottom - bh - 6f, valPaint)
            canvas.drawText(name, cx - 18f, barBottom + 16f, labelPaint)
        }

        drawFooter(canvas, data.config.stationName, pageNum, totalPages)
    }

    private fun drawConclusionsPage(
        canvas: Canvas,
        data: PdfReportDataset,
        pageNum: Int,
        totalPages: Int
    ) {
        drawHeaderBanner(canvas, "3. Діагностика мережі та інженерні висновки", data.config.stationName)
        if (data.config.confidentialWatermark) drawWatermark(canvas)

        var y = 114f
        val sectionTitle = textPaint(12f, Color.rgb(15, 23, 42), bold = true)
        val bodyPaint = textPaint(10.5f, Color.rgb(30, 41, 59))

        if (data.config.includeAlerts) {
            canvas.drawText("Журнал відхилень і тривожних подій SCADA", MARGIN, y, sectionTitle)
            y += 18f
            data.alertsLines.forEach { alert ->
                y = drawWrappedText(canvas, "• $alert", MARGIN + 6f, y, PAGE_WIDTH - MARGIN * 2 - 12f, bodyPaint)
                y += 8f
            }
            y += 16f
        }

        if (data.config.includeConclusions) {
            canvas.drawText("Аналітичні висновки та рекомендації диспетчеру", MARGIN, y, sectionTitle)
            y += 18f
            data.conclusions.forEachIndexed { idx, text ->
                y = drawWrappedText(canvas, "${idx + 1}. $text", MARGIN + 6f, y, PAGE_WIDTH - MARGIN * 2 - 12f, bodyPaint)
                y += 10f
            }
        }

        // Офіційний блок підпису внизу сторінки
        val signTop = 670f
        canvas.drawRoundRect(
            RectF(MARGIN, signTop, PAGE_WIDTH - MARGIN, signTop + 92f),
            8f,
            8f,
            Paint().apply { color = Color.rgb(241, 245, 249) }
        )
        canvas.drawText("Верифікація документа AeroGrid 6.0", MARGIN + 16f, signTop + 24f, textPaint(11f, Color.rgb(4, 120, 87), bold = true))
        canvas.drawText("Відповідальна особа: ${data.config.operatorName}", MARGIN + 16f, signTop + 46f, bodyPaint)
        canvas.drawText("Дата та час формування: ${data.generatedAtLabel}", MARGIN + 16f, signTop + 64f, bodyPaint)
        canvas.drawText("НТУУ «КПІ ім. Ігоря Сікорського» • Кафедра ІПЗЕ • Варіант №2", MARGIN + 16f, signTop + 82f, textPaint(9f, Color.rgb(100, 116, 139)))

        drawFooter(canvas, data.config.stationName, pageNum, totalPages)
    }

    private fun drawHeaderBanner(canvas: Canvas, title: String, subtitle: String) {
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 76f, Paint().apply { color = Color.rgb(12, 24, 34) })
        canvas.drawRect(0f, 72f, PAGE_WIDTH.toFloat(), 76f, Paint().apply { color = Color.rgb(16, 185, 129) })
        canvas.drawText(title, MARGIN, 36f, textPaint(16f, Color.WHITE, bold = true))
        canvas.drawText(subtitle, MARGIN, 56f, textPaint(10f, Color.rgb(148, 163, 184)))
    }

    private fun drawFooter(canvas: Canvas, stationName: String, pageNum: Int, totalPages: Int) {
        val lineY = PAGE_HEIGHT - 36f
        canvas.drawLine(MARGIN, lineY, PAGE_WIDTH - MARGIN, lineY, Paint().apply { color = Color.rgb(203, 213, 225) })
        val footerPaint = textPaint(8.5f, Color.rgb(100, 116, 139))
        canvas.drawText("AeroGrid 6.0 SCADA • $stationName", MARGIN, PAGE_HEIGHT - 20f, footerPaint)
        canvas.drawText("Сторінка $pageNum / $totalPages", PAGE_WIDTH - MARGIN - 68f, PAGE_HEIGHT - 20f, footerPaint)
    }

    private fun drawWatermark(canvas: Canvas) {
        canvas.save()
        canvas.rotate(-32f, PAGE_WIDTH / 2f, PAGE_HEIGHT / 2f)
        val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(18, 15, 23, 42)
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("AEROGRID SCADA • INTERNAL", PAGE_WIDTH / 2f, PAGE_HEIGHT / 2f, wmPaint)
        canvas.restore()
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint
    ): Float {
        val words = text.split(" ")
        var line = StringBuilder()
        var y = startY
        val lineHeight = paint.textSize + 5f
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                canvas.drawText(line.toString(), x, y, paint)
                y += lineHeight
                line = StringBuilder(word)
            } else {
                line = StringBuilder(candidate)
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line.toString(), x, y, paint)
            y += lineHeight
        }
        return y
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }
}
