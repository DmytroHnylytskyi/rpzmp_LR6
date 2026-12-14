package ua.kpi.windpower.ui.screens

import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import ua.kpi.windpower.data.analytics.AnalyticsFormat
import ua.kpi.windpower.data.analytics.AnalyticsPeriodFilter
import ua.kpi.windpower.data.analytics.AnalyticsSortOption
import ua.kpi.windpower.data.analytics.AnalyticsStatus
import ua.kpi.windpower.data.analytics.WindAnalyticsRecord
import ua.kpi.windpower.di.AppContainer
import ua.kpi.windpower.ui.components.StatusChip
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.MaintenanceSlate
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.viewmodels.AnalyticsFilesViewModel
import java.util.Locale

/**
 * Екран роботи з аналітичними файлами CSV та JSON (ПЗ №22).
 *
 * Функціональність екрана:
 * - введення записів через форму з валідацією та збереженням у CSV/JSON;
 * - серіалізація та десеріалізація з обробкою пошкоджених рядків і помилок синтаксису;
 * - фільтрація за періодом (24 год, 7 днів, 30 днів, усі) і статусом, сортування;
 * - відображення відфільтрованої вибірки на графіку MPAndroidChart;
 * - експорт/імпорт файлів через Storage Access Framework та перегляд вмісту файлу.
 */
@Composable
fun AnalyticsFilesScreen() {
    val context = LocalContext.current
    val container = AppContainer.get(context)
    val viewModel: AnalyticsFilesViewModel = viewModel(
        factory = AnalyticsFilesViewModel.Factory(container.analyticsRepository)
    )
    val state by viewModel.uiState.collectAsState()

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let { viewModel.exportToUri(it) } }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportToUri(it) } }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importFromUri(it) } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("analytics_files_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "АНАЛІТИКА ФАЙЛІВ CSV / JSON",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // 1. Вибір формату файлу та метадані локального сховища
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnalyticsFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = state.activeFormat == fmt,
                            onClick = { viewModel.switchFormat(fmt) },
                            label = { Text("Формат ${fmt.label}") },
                            modifier = Modifier.testTag("format_chip_${fmt.name}")
                        )
                    }
                }
                Text(
                    text = "Файл: files/analytics/${state.activeFileName} • ${state.activeFileSizeBytes} байт • Усього записів: ${state.allRecordsCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.statusMessage?.let { msg ->
                    Text(
                        text = "✓ $msg",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldLight
                    )
                }
                state.errorMessage?.let { err ->
                    Text(
                        text = "⚠ $err",
                        style = MaterialTheme.typography.labelSmall,
                        color = StormAlert
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { viewModel.reloadFile() },
                        modifier = Modifier.weight(1f)
                    ) { Text("Перечитати", maxLines = 1) }
                    OutlinedButton(
                        onClick = {
                            if (state.activeFormat == AnalyticsFormat.CSV) {
                                exportCsvLauncher.launch("aerogrid_analytics.csv")
                            } else {
                                exportJsonLauncher.launch("aerogrid_analytics.json")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Експорт", maxLines = 1) }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Імпорт", maxLines = 1) }
                }
            }
        }

        // 2. Форма додавання нового аналітичного запису
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Новий аналітичний запис ВЕС",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    value = state.stationInput,
                    onValueChange = viewModel::updateStationInput,
                    label = { Text("Назва ВЕС") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_analytics_station")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.windInput,
                        onValueChange = viewModel::updateWindInput,
                        label = { Text("Вітер (м/с)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_analytics_wind")
                    )
                    OutlinedTextField(
                        value = state.powerInput,
                        onValueChange = viewModel::updatePowerInput,
                        label = { Text("Потужн. (МВт)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_analytics_power")
                    )
                    OutlinedTextField(
                        value = state.tempInput,
                        onValueChange = viewModel::updateTempInput,
                        label = { Text("t (°C)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_analytics_temp")
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnalyticsStatus.entries.forEach { st ->
                        FilterChip(
                            selected = state.statusInput == st,
                            onClick = { viewModel.updateStatusInput(st) },
                            label = { Text(st.title) }
                        )
                    }
                }
                OutlinedTextField(
                    value = state.notesInput,
                    onValueChange = viewModel::updateNotesInput,
                    label = { Text("Коментар диспетчера (необов'язково)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                state.formError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = StormAlert
                    )
                }
                Button(
                    onClick = viewModel::saveNewRecord,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_save_analytics")
                ) {
                    Text("Зберегти запис у ${state.activeFormat.label}")
                }
            }
        }

        // 3. Фільтрація за періодом і сортування + зведені KPI
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Фільтр періоду та сортування",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnalyticsPeriodFilter.entries.forEach { period ->
                        FilterChip(
                            selected = state.periodFilter == period,
                            onClick = { viewModel.setPeriodFilter(period) },
                            label = { Text(period.label) },
                            modifier = Modifier.testTag("period_chip_${period.name}")
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnalyticsSortOption.entries.forEach { sort ->
                        FilterChip(
                            selected = state.sortOption == sort,
                            onClick = { viewModel.setSortOption(sort) },
                            label = { Text(sort.label) }
                        )
                    }
                }

                // Зведена аналітика за відфільтрованою вибіркою
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MiniKpi("Записів", "${state.summary.recordCount}", EmeraldLight)
                    MiniKpi("Сер. вітер", String.format(Locale.US, "%.1f м/с", state.summary.avgWindMps), CyanAccent)
                    MiniKpi("Сер. потужн.", String.format(Locale.US, "%.1f МВт", state.summary.avgPowerMw), EmeraldLight)
                    MiniKpi("Пік", String.format(Locale.US, "%.1f МВт", state.summary.peakPowerMw), AmberWarning)
                }
            }
        }

        // 4. Графік MPAndroidChart за відфільтрованою вибіркою
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Графік потужності та вітру з ${state.activeFormat.label} (${state.periodFilter.label})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (state.filteredRecords.isEmpty()) {
                    Text(
                        text = "Немає записів за обраним фільтром періоду.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    AnalyticsTrendChart(
                        records = state.filteredRecords.sortedBy { it.timestampMs },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                    )
                }
            }
        }

        // 5. Перегляд «сирого» вмісту CSV/JSON-файлу
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = viewModel::toggleRawPreview) {
                Text(
                    if (state.showRawPreview) "Сховати вміст ${state.activeFormat.label} ▲"
                    else "Показати сирий вміст ${state.activeFormat.label} ▼"
                )
            }
            TextButton(onClick = viewModel::resetSample) {
                Text("Скинути шаблон")
            }
        }
        if (state.showRawPreview) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = state.rawFilePreview.ifBlank { "(файл порожній)" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // 6. Таблиця/список зчитаних записів
        Text(
            text = "Зчитані записи (${state.filteredRecords.size})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        state.filteredRecords.forEach { rec ->
            AnalyticsRecordCard(
                record = rec,
                onDelete = { viewModel.deleteRecord(rec.id) }
            )
        }
    }
}

@Composable
private fun MiniKpi(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AnalyticsRecordCard(
    record: WindAnalyticsRecord,
    onDelete: () -> Unit
) {
    val badgeColor = when (record.status) {
        AnalyticsStatus.OPTIMAL -> EmeraldLight
        AnalyticsStatus.LIMITED -> AmberWarning
        AnalyticsStatus.MAINTENANCE -> MaintenanceSlate
        AnalyticsStatus.STORM_STOP -> StormAlert
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${record.stationName} (${record.id})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = record.dateIso,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusChip(text = record.status.title, color = badgeColor)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Вітер: ${String.format(Locale.US, "%.1f", record.windSpeedMps)} м/с",
                    style = MaterialTheme.typography.bodySmall,
                    color = CyanAccent
                )
                Text(
                    text = "Потужн.: ${String.format(Locale.US, "%.2f", record.powerMw)} МВт",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = EmeraldLight
                )
                Text(
                    text = "t: ${String.format(Locale.US, "%.1f", record.temperatureC)} °C",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (record.notes.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = record.notes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDelete) {
                        Text("Видалити", color = StormAlert, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/**
 * Лінійний графік MPAndroidChart для динамічної візуалізації даних із CSV/JSON.
 */
@Composable
private fun AnalyticsTrendChart(
    records: List<WindAnalyticsRecord>,
    modifier: Modifier = Modifier
) {
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val gridColor = MaterialTheme.colorScheme.outlineVariant.toArgb()
    val powerColor = EmeraldLight.toArgb()
    val windColor = CyanAccent.toArgb()

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            LineChart(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                description.isEnabled = false
                setTouchEnabled(true)
                isDragEnabled = true
                setScaleEnabled(true)
                setPinchZoom(true)
                setDrawGridBackground(false)
                setBackgroundColor(AndroidColor.TRANSPARENT)
                legend.textColor = labelColor
                xAxis.apply {
                    position = XAxis.XAxisPosition.BOTTOM
                    textColor = labelColor
                    this.gridColor = gridColor
                    granularity = 1f
                }
                axisLeft.apply {
                    textColor = labelColor
                    this.gridColor = gridColor
                    axisMinimum = 0f
                }
                axisRight.isEnabled = false
            }
        },
        update = { chart ->
            val powerEntries = records.mapIndexed { idx, r -> Entry(idx.toFloat(), r.powerMw.toFloat()) }
            val windEntries = records.mapIndexed { idx, r -> Entry(idx.toFloat(), r.windSpeedMps.toFloat()) }
            val labels = records.map { r ->
                r.dateIso.substringAfter('-', r.dateIso).take(11)
            }

            val powerSet = LineDataSet(powerEntries, "Потужність (МВт)").apply {
                color = powerColor
                setCircleColor(powerColor)
                lineWidth = 2.5f
                circleRadius = 3.5f
                setDrawValues(false)
                mode = LineDataSet.Mode.CUBIC_BEZIER
            }
            val windSet = LineDataSet(windEntries, "Вітер (м/с)").apply {
                color = windColor
                setCircleColor(windColor)
                lineWidth = 2f
                circleRadius = 3f
                setDrawValues(false)
                enableDashedLine(10f, 6f, 0f)
            }

            chart.xAxis.valueFormatter = IndexAxisValueFormatter(labels)
            chart.legend.textColor = labelColor
            chart.xAxis.textColor = labelColor
            chart.axisLeft.textColor = labelColor
            chart.data = LineData(powerSet, windSet)
            chart.invalidate()
        }
    )
}
