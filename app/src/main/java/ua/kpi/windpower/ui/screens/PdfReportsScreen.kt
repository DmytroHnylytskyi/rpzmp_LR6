package ua.kpi.windpower.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.kpi.windpower.di.AppContainer
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.viewmodels.PdfReportsViewModel

private val pdfStations = listOf(
    "Приморська ВЕС",
    "Ботієвська ВЕС",
    "Тилігульська ВЕС",
    "Старий Самбір ВЕС"
)

/**
 * Екран генерації та перегляду багатосторінкових PDF-звітів ВЕС (ПЗ №24).
 *
 * Функціональність екрана:
 * - введення параметрів користувачем (кількість точок, максимальна потужність,
 *   мінімальна температура, вибір станції та секцій документа);
 * - асинхронна генерація багатосторінкового PDF із KPI, динамічною таблицею,
 *   векторними графіками, журналом сповіщень, висновками і нумерацією сторінок;
 * - багатосторінковий попередній перегляд у застосунку через `PdfRenderer`;
 * - експорт/поширення через `FileProvider` та збереження в Медіа-архів ВЕС.
 */
@Composable
fun PdfReportsScreen() {
    val context = LocalContext.current
    val container = AppContainer.get(context)
    val viewModel: PdfReportsViewModel = viewModel(
        factory = PdfReportsViewModel.Factory(
            generator = container.pdfReportGenerator,
            sensorRepository = container.sensorRepository,
            mediaRepository = container.mediaRepository
        )
    )
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("pdf_reports_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "ГЕНЕРАТОР PDF-ЗВІТІВ ВЕС",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // 1. Форма параметрів майбутнього PDF-документа
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Параметри аналітичного звіту",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    value = state.reportTitle,
                    onValueChange = viewModel::updateTitle,
                    label = { Text("Заголовок звіту") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_pdf_title")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pdfStations.forEach { st ->
                        FilterChip(
                            selected = state.stationName == st,
                            onClick = { viewModel.updateStation(st) },
                            label = { Text(st) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.pointsInput,
                        onValueChange = viewModel::updatePoints,
                        label = { Text("Точок (4–24)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_pdf_points")
                    )
                    OutlinedTextField(
                        value = state.maxPowerInput,
                        onValueChange = viewModel::updateMaxPower,
                        label = { Text("Pmax (МВт)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_pdf_max_power")
                    )
                    OutlinedTextField(
                        value = state.minTempInput,
                        onValueChange = viewModel::updateMinTemp,
                        label = { Text("Tmin (°C)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_pdf_min_temp")
                    )
                }

                // Секції документа
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SectionCheck("Таблиця", state.includeTable, viewModel::toggleTable)
                    SectionCheck("Графіки", state.includeChart, viewModel::toggleChart)
                    SectionCheck("Висновки", state.includeConclusions, viewModel::toggleConclusions)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SectionCheck("Журнал тривог", state.includeAlerts, viewModel::toggleAlerts)
                    SectionCheck("Водяний знак", state.confidentialWatermark, viewModel::toggleWatermark)
                }

                state.errorMessage?.let { err ->
                    Text("⚠ $err", style = MaterialTheme.typography.labelSmall, color = StormAlert)
                }
                state.statusMessage?.let { msg ->
                    Text(
                        text = "✓ $msg",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldLight,
                        modifier = Modifier.testTag("pdf_status_message")
                    )
                }

                Button(
                    onClick = viewModel::generatePdfReport,
                    enabled = !state.isGenerating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_generate_pdf")
                ) {
                    if (state.isGenerating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Генерація PDF у фоновому потоці...")
                    } else {
                        Text("📄 Згенерувати багатосторінковий PDF")
                    }
                }
            }
        }

        // 2. Внутрішній багатосторінковий перегляд згенерованого PDF (PdfRenderer)
        state.activeReport?.let { active ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, EmeraldLight.copy(alpha = 0.45f)),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_preview_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Попередній перегляд PDF",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${active.fileName} • ${active.formattedSize()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Стор. ${state.previewPageIndex + 1} / ${state.previewTotalPages.coerceAtLeast(1)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldLight,
                            modifier = Modifier.testTag("pdf_page_indicator")
                        )
                    }

                    state.previewBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Сторінка PDF-звіту",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(390.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.changePreviewPage(-1) },
                            enabled = state.previewPageIndex > 0,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_pdf_prev_page")
                        ) { Text("← Попередня") }
                        OutlinedButton(
                            onClick = { viewModel.changePreviewPage(1) },
                            enabled = state.previewPageIndex < state.previewTotalPages - 1,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_pdf_next_page")
                        ) { Text("Наступна →") }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = viewModel::attachActiveToMediaVault,
                            modifier = Modifier.weight(1f)
                        ) { Text("У Медіа-архів", maxLines = 1, fontSize = 12.sp) }
                        FilledTonalButton(
                            onClick = {
                                val uri = viewModel.getShareUri(active.filePath)
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, "Поділитися PDF-звітом"))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Поділитися PDF", maxLines = 1, fontSize = 12.sp) }
                    }
                }
            }
        }

        // 3. Історія збережених PDF-звітів у внутрішньому сховищі
        Text(
            text = "Збережені PDF-звіти (${state.savedReports.size})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (state.savedReports.isEmpty()) {
            Text(
                text = "Ще немає згенерованих PDF-звітів. Натисніть кнопку вище для створення першого документа.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            state.savedReports.forEach { report ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = report.fileName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${report.pageCount} стор. • ${report.formattedSize()} • ${report.createdAtLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { viewModel.selectSavedReport(report) }) {
                            Text("Перегляд")
                        }
                        TextButton(onClick = { viewModel.deleteReport(report) }) {
                            Text("✕", color = StormAlert)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCheck(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}
