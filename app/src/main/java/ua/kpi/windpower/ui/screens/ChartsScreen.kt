package ua.kpi.windpower.ui.screens

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.CombinedChart
import com.github.mikephil.charting.components.AxisBase
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.CombinedData
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import ua.kpi.windpower.data.charts.ChartTimeRange
import ua.kpi.windpower.data.charts.EnergyChartSeries
import ua.kpi.windpower.ui.components.StatusChip
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.viewmodels.ChartsUiState
import ua.kpi.windpower.ui.viewmodels.ChartsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Екран графіків і діаграм виробітку електроенергії (ПЗ №19).
 *
 * Основою екрана є суміщений графік MPAndroidChart: лінія показує потужність
 * вітропарку, стовпчики — швидкість вітру на тій самій часовій осі. Користувач
 * може змінювати інтервал, приховувати окремі шари, масштабувати графік
 * жестами та переглядати значення обраної точки. Додаткова стовпчикова
 * діаграма порівнює середню генерацію окремих вітроустановок.
 */
@Composable
fun ChartsScreen(viewModel: ChartsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var combinedChart by remember { mutableStateOf<CombinedChart?>(null) }

    LaunchedEffect(state.range, state.showPowerLine, state.showWindBars) {
        selectedIndex = null
        combinedChart?.highlightValues(null)
        combinedChart?.fitScreen()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SummaryGrid(state.series)

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Суміщений графік",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    StatusChip(text = state.range.title, color = CyanAccent)
                }
                Text(
                    text = "Потужність (МВт) і швидкість вітру (м/с) на одній часовій осі",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChartTimeRange.entries.forEach { range ->
                        FilterChip(
                            selected = state.range == range,
                            onClick = { viewModel.selectRange(range) },
                            label = {
                                Text(range.title, style = MaterialTheme.typography.labelSmall)
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                LegendRow()
                Spacer(modifier = Modifier.height(6.dp))

                if (state.showPowerLine || state.showWindBars) {
                    AndroidView(
                        factory = { context ->
                            CombinedChart(context).apply {
                                configureChartBase()
                                setOnChartValueSelectedListener(
                                    object : OnChartValueSelectedListener {
                                        override fun onValueSelected(e: Entry?, h: Highlight?) {
                                            selectedIndex = e?.x?.toInt()
                                        }

                                        override fun onNothingSelected() {
                                            selectedIndex = null
                                        }
                                    }
                                )
                                combinedChart = this
                            }
                        },
                        update = { chart ->
                            chart.renderCombinedChart(state)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                    )
                } else {
                    Text(
                        text = "Увімкніть хоча б один шар графіка.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }

                selectedIndex?.let { index ->
                    SelectedPointCard(state.series, index)
                }

                Spacer(modifier = Modifier.height(8.dp))
                SwitchRow(
                    title = "Лінія: потужність парку",
                    checked = state.showPowerLine,
                    onCheckedChange = viewModel::setPowerLineVisible,
                    color = EmeraldLight
                )
                SwitchRow(
                    title = "Стовпці: швидкість вітру",
                    checked = state.showWindBars,
                    onCheckedChange = viewModel::setWindBarsVisible,
                    color = CyanAccent
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            combinedChart?.fitScreen()
                            combinedChart?.highlightValues(null)
                            selectedIndex = null
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Скинути масштаб")
                    }
                    Button(
                        onClick = viewModel::refresh,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Оновити дані")
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Жести: перетягування — прокручування, зведення пальців — масштабування, дотик — значення точки.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        StationBarCard(state.series)
    }
}

/**
 * Сітка зведених показників за вибраний інтервал.
 */
@Composable
private fun SummaryGrid(series: EnergyChartSeries) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                title = "Середня",
                value = String.format(Locale.US, "%.2f", series.averagePowerMw),
                unit = "МВт",
                accent = EmeraldLight,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                title = "Пікова",
                value = String.format(Locale.US, "%.2f", series.peakPowerMw),
                unit = "МВт",
                accent = CyanAccent,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                title = "Вироблено",
                value = String.format(Locale.US, "%.1f", series.totalEnergyMwh),
                unit = "МВт·год",
                accent = AmberWarning,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                title = "КВВП",
                value = String.format(Locale.US, "%.1f", series.capacityFactor * 100.0),
                unit = "%",
                accent = if (series.capacityFactor > 0.75) EmeraldLight else CyanAccent,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Плитка одного агрегованого показника.
 */
@Composable
private fun MetricTile(
    title: String,
    value: String,
    unit: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}

/**
 * Легенда суміщеного графіка.
 */
@Composable
private fun LegendRow() {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LegendItem("Потужність", EmeraldLight)
        LegendItem("Швидкість вітру", CyanAccent)
    }
}

@Composable
private fun LegendItem(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Рядок із підписом і перемикачем видимості шару.
 */
@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    color: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = color
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Картка з деталями обраної на графіку точки.
 */
@Composable
private fun SelectedPointCard(series: EnergyChartSeries, index: Int) {
    val point = series.points.getOrNull(index) ?: return
    Card(
        colors = CardDefaults.cardColors(containerColor = EmeraldLight.copy(alpha = 0.10f)),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = formatTimestamp(point.timestampMs, series.range),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = String.format(
                    Locale.US,
                    "P = %.2f МВт • v = %.1f м/с • E = %.2f МВт·год",
                    point.powerMw,
                    point.windSpeed,
                    point.energyMwh
                ),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * Стовпчикова діаграма порівняння середньої генерації вітроустановок.
 */
@Composable
private fun StationBarCard(series: EnergyChartSeries) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Середня генерація за ВЕУ",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Порівняння установок за вибраний інтервал, МВт",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            AndroidView(
                factory = { context ->
                    BarChart(context).apply {
                        configureChartBase()
                        legend.isEnabled = false
                    }
                },
                update = { chart ->
                    chart.renderStationChart(series)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
            )
        }
    }
}

/**
 * Базова конфігурація стилю MPAndroidChart для темної теми застосунку.
 */
private fun CombinedChart.configureChartBase() {
    description.isEnabled = false
    setDrawGridBackground(false)
    setDrawBarShadow(false)
    setDrawValueAboveBar(true)
    setTouchEnabled(true)
    isDragEnabled = true
    setScaleEnabled(true)
    setPinchZoom(true)
    setHighlightPerDragEnabled(true)
    setNoDataText("Немає даних для відображення")
    extraBottomOffset = 10f
    legend.isEnabled = false
    xAxis.apply {
        position = XAxis.XAxisPosition.BOTTOM
        textColor = AndroidColor.parseColor("#94A3B8")
        textSize = 10f
        setDrawGridLines(false)
        setAvoidFirstLastClipping(true)
        granularity = 1f
    }
    axisLeft.apply {
        textColor = AndroidColor.parseColor("#94A3B8")
        textSize = 10f
        gridColor = AndroidColor.parseColor("#27323D")
        axisMinimum = 0f
        valueFormatter = object : ValueFormatter() {
            override fun getFormattedValue(value: Float): String =
                String.format(Locale.US, "%.1f", value)
        }
    }
    axisRight.apply {
        textColor = AndroidColor.parseColor("#94A3B8")
        textSize = 10f
        gridColor = AndroidColor.parseColor("#27323D")
        axisMinimum = 0f
        isEnabled = true
        valueFormatter = object : ValueFormatter() {
            override fun getFormattedValue(value: Float): String =
                String.format(Locale.US, "%.0f", value)
        }
    }
}

/**
 * Заповнює суміщений графік даними поточного стану.
 */
private fun CombinedChart.renderCombinedChart(state: ChartsUiState) {
    val series = state.series
    val labels = series.points.map { formatTimestamp(it.timestampMs, series.range) }
    val combined = CombinedData()

    if (state.showPowerLine) {
        val entries = series.points.mapIndexed { index, point ->
            Entry(index.toFloat(), point.powerMw.toFloat())
        }
        val dataSet = LineDataSet(entries, "Потужність, МВт").apply {
            color = EmeraldLight.toArgb()
            lineWidth = 2.4f
            setDrawCircles(false)
            setDrawValues(false)
            setDrawFilled(true)
            fillColor = EmeraldLight.toArgb()
            fillAlpha = 38
            mode = LineDataSet.Mode.CUBIC_BEZIER
            axisDependency = com.github.mikephil.charting.components.YAxis.AxisDependency.LEFT
            setDrawHorizontalHighlightIndicator(false)
            setDrawVerticalHighlightIndicator(true)
            setHighLightColor(AndroidColor.argb(120, 103, 232, 249))
            highlightLineWidth = 1.4f
        }
        combined.setData(LineData(dataSet))
    }

    if (state.showWindBars) {
        val entries = series.points.mapIndexed { index, point ->
            BarEntry(index.toFloat(), point.windSpeed.toFloat())
        }
        val dataSet = BarDataSet(entries, "Вітер, м/с").apply {
            color = CyanAccent.toArgb()
            setDrawValues(false)
            axisDependency = com.github.mikephil.charting.components.YAxis.AxisDependency.RIGHT
            // Стовпці не беруть участі у виборі точки: підсвічування вимкнено,
            // щоб індикатор не перекривав лінію потужності.
            setHighlightEnabled(false)
        }
        combined.setData(BarData(dataSet))
    }

    xAxis.valueFormatter = IndexAxisValueFormatter(labels)
    xAxis.setLabelCount(minOf(labels.size, 6), false)
    setData(combined)
    invalidate()
}

/**
 * Базова конфігурація стилю стовпчикової діаграми.
 */
private fun BarChart.configureChartBase() {
    description.isEnabled = false
    setDrawGridBackground(false)
    setDrawBarShadow(false)
    setDrawValueAboveBar(true)
    setTouchEnabled(true)
    isDragEnabled = true
    setScaleEnabled(true)
    setPinchZoom(true)
    setHighlightPerDragEnabled(true)
    setNoDataText("Немає даних для відображення")
    extraBottomOffset = 10f
    legend.isEnabled = false
    setHighlightPerTapEnabled(false)
    xAxis.apply {
        position = XAxis.XAxisPosition.BOTTOM
        textColor = AndroidColor.parseColor("#94A3B8")
        textSize = 10f
        setDrawGridLines(false)
        setAvoidFirstLastClipping(true)
        granularity = 1f
    }
    axisLeft.apply {
        textColor = AndroidColor.parseColor("#94A3B8")
        textSize = 10f
        gridColor = AndroidColor.parseColor("#27323D")
        axisMinimum = 0f
        valueFormatter = object : ValueFormatter() {
            override fun getFormattedValue(value: Float): String =
                String.format(Locale.US, "%.1f", value)
        }
    }
    axisRight.isEnabled = false
}

/**
 * Заповнює стовпчикову діаграму даними про генерацію установок.
 */
private fun BarChart.renderStationChart(series: EnergyChartSeries) {
    val entries = series.stationShares.mapIndexed { index, share ->
        BarEntry(index.toFloat(), share.averagePowerMw.toFloat())
    }
    val labels = series.stationShares.map { it.name }
    val dataSet = BarDataSet(entries, "Середня потужність").apply {
        color = EmeraldLight.toArgb()
        setDrawValues(true)
        valueTextSize = 9f
        valueTextColor = AndroidColor.parseColor("#F1F5F9")
        valueFormatter = object : ValueFormatter() {
            override fun getFormattedValue(value: Float): String =
                String.format(Locale.US, "%.2f", value)
        }
    }
    xAxis.valueFormatter = IndexAxisValueFormatter(labels)
    xAxis.setLabelCount(labels.size, false)
    setData(BarData(dataSet).apply { barWidth = 0.55f })
    invalidate()
}

/**
 * Підпис часу для осі X залежно від тривалості інтервалу.
 */
private fun formatTimestamp(timestampMs: Long, range: ChartTimeRange): String {
    val pattern = when (range) {
        ChartTimeRange.SIX_HOURS, ChartTimeRange.DAY -> "HH:mm"
        ChartTimeRange.WEEK, ChartTimeRange.MONTH -> "dd.MM"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestampMs))
}
