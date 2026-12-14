package ua.kpi.windpower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.kpi.windpower.data.notifications.AlertSeverity
import ua.kpi.windpower.data.sensors.ReadingQuality
import ua.kpi.windpower.data.sensors.SensorCategory
import ua.kpi.windpower.data.sensors.SensorReading
import ua.kpi.windpower.data.sensors.SensorSortOption
import ua.kpi.windpower.data.sensors.SensorThreshold
import ua.kpi.windpower.data.sensors.SensorType
import ua.kpi.windpower.ui.components.QualityChip
import ua.kpi.windpower.ui.components.SensorVectorDial
import ua.kpi.windpower.ui.components.Sparkline
import ua.kpi.windpower.ui.components.StatusChip
import ua.kpi.windpower.ui.components.qualityColor
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.CyanLight
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.viewmodels.SensorPanelUiState
import ua.kpi.windpower.ui.viewmodels.SensorPanelViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Панель моніторингу сенсорів кіберфізичної системи (ПЗ №17, ПЗ №20).
 *
 * Екран поєднує інтерактивний графічний компонент [SensorVectorDial], таблицю
 * відліків із фільтрацією та сортуванням, редактор порогових значень і
 * елементи керування стресовим сценарієм. Усі дані надходять із
 * [SensorPanelViewModel] у вигляді єдиного реактивного стану.
 *
 * @param onNavigateToAlerts Перехід до журналу локальних сповіщень.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SensorPanelScreen(
    onNavigateToAlerts: () -> Unit,
    viewModel: SensorPanelViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SensorSummaryCard(state)
        VectorDialCard(state, viewModel)
        ScenarioCard(state, viewModel, onNavigateToAlerts)
        SelectionCard(state, viewModel)
        ReadingsCard(state)
        ThresholdCard(state, viewModel)
        AlertsPreviewCard(state, onNavigateToAlerts)
    }
}

/**
 * Зведена картка стану панелі: кількість активних давачів і відхилень.
 */
@Composable
private fun SensorSummaryCard(state: SensorPanelUiState) {
    val latestReadings = state.history.values.mapNotNull { it.lastOrNull() }
    val hasCritical = latestReadings.any { it.quality == ReadingQuality.CRITICAL }
    val hasWarning = latestReadings.any { it.quality == ReadingQuality.WARNING }
    val statusColor = when {
        hasCritical -> StormAlert
        hasWarning -> AmberWarning
        else -> EmeraldLight
    }
    val statusText = when {
        hasCritical -> "АВАРІЯ"
        hasWarning -> "УВАГА"
        else -> "НОРМА"
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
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
                    text = "ПАНЕЛЬ СЕНСОРІВ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusChip(text = statusText, color = statusColor)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "${state.selectedTypes.size} з ${state.availableTypes.size} давачів",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Поза нормою: ${state.abnormalCount} • " +
                    "напрямок вітру ${state.windDirectionDeg.roundToInt()}°",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Картка користувацького компонента та його налаштувань (ПЗ №20).
 */
@Composable
private fun VectorDialCard(state: SensorPanelUiState, viewModel: SensorPanelViewModel) {
    var accent by remember { mutableStateOf(EmeraldLight) }
    var scale by remember { mutableFloatStateOf(1f) }
    var showAccelerometer by remember { mutableStateOf(true) }
    var showGyroscope by remember { mutableStateOf(true) }
    var showWindNeedle by remember { mutableStateOf(true) }

    val secondary = if (accent == EmeraldLight) CyanLight else EmeraldLight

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
                    text = "Векторний індикатор сенсорів",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusChip(text = "CANVAS", color = CyanAccent)
            }
            Spacer(modifier = Modifier.height(8.dp))
            SensorVectorDial(
                accelerometer = state.history[SensorType.ACCELEROMETER]?.lastOrNull(),
                gyroscope = state.history[SensorType.GYROSCOPE]?.lastOrNull(),
                windDirectionDeg = state.windDirectionDeg,
                windSpeed = state.lastFrame?.windSpeed ?: 0.0,
                accent = accent,
                secondary = secondary,
                scale = scale,
                showAccelerometer = showAccelerometer,
                showGyroscope = showGyroscope,
                showWindNeedle = showWindNeedle,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.05f)
            )
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Колір індикатора",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 6.dp)
            ) {
                PaletteSwatch(EmeraldLight, accent == EmeraldLight) { accent = EmeraldLight }
                PaletteSwatch(CyanLight, accent == CyanLight) { accent = CyanLight }
                PaletteSwatch(AmberWarning, accent == AmberWarning) { accent = AmberWarning }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Масштаб вектора",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(120.dp)
                )
                Slider(
                    value = scale,
                    onValueChange = { scale = it },
                    valueRange = 0.5f..2f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = String.format(Locale.US, "%.1f×", scale),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    modifier = Modifier.width(44.dp)
                )
            }

            SwitchRow("Вектор акселерометра", showAccelerometer) { showAccelerometer = it }
            SwitchRow("Дуга гіроскопа", showGyroscope) { showGyroscope = it }
            SwitchRow("Стрілка напрямку вітру", showWindNeedle) { showWindNeedle = it }
        }
    }
}

/**
 * Кнопка вибору акцентного кольору індикатора.
 */
@Composable
private fun PaletteSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 2.dp else 0.dp,
                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}

/**
 * Рядок із підписом і перемикачем.
 */
@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Картка стресового сценарію та тестових дій.
 */
@Composable
private fun ScenarioCard(
    state: SensorPanelUiState,
    viewModel: SensorPanelViewModel,
    onNavigateToAlerts: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (state.stressMode) {
                StormAlert.copy(alpha = 0.12f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Стресовий сценарій",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Підвищує температуру й струм, знижує напругу",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.stressMode,
                    onCheckedChange = viewModel::setStressMode
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.postTestAlert(AlertSeverity.WARNING) },
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Тест: попередження", style = MaterialTheme.typography.labelSmall)
                }
                Button(
                    onClick = { viewModel.postTestAlert(AlertSeverity.CRITICAL) },
                    colors = ButtonDefaults.buttonColors(containerColor = StormAlert),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Тест: аварія", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { viewModel.scheduleHealthCheck(delayMinutes = 1) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Перевірка через 1 хв", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = onNavigateToAlerts) {
                    Text("Журнал →")
                }
            }
        }
    }
}

/**
 * Картка вибору давачів, категорій і режиму сортування.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionCard(state: SensorPanelUiState, viewModel: SensorPanelViewModel) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Давачі та фільтри",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.availableTypes.forEach { type ->
                    FilterChip(
                        selected = type in state.selectedTypes,
                        onClick = { viewModel.toggleType(type) },
                        label = {
                            Text(
                                text = type.title,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CategoryChip("Усі", state.category == null) { viewModel.setCategory(null) }
                SensorCategory.entries.forEach { category ->
                    CategoryChip(category.title, state.category == category) {
                        viewModel.setCategory(category)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Лише відхилення",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = state.onlyAbnormal,
                    onCheckedChange = viewModel::setOnlyAbnormal
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SensorSortOption.entries.forEach { option ->
                    FilterChip(
                        selected = state.sort == option,
                        onClick = { viewModel.setSort(option) },
                        label = {
                            Text(option.title, style = MaterialTheme.typography.labelSmall)
                        }
                    )
                }
            }
        }
    }
}

/**
 * Компактний чіп вибору категорії.
 */
@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
    )
}

/**
 * Таблиця відліків давачів із мініатюрними трендами.
 */
@Composable
private fun ReadingsCard(state: SensorPanelUiState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Показники (${state.readings.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (state.readings.isEmpty()) {
                Text(
                    text = "Немає даних для вибраних фільтрів. Увімкніть давачі або змініть категорію.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.readings.forEach { reading ->
                    SensorReadingRow(
                        reading = reading,
                        trend = state.history[reading.type]
                            .orEmpty()
                            .map { it.value }
                            .takeLast(40)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }
}

/**
 * Рядок таблиці показників одного давача.
 */
@Composable
private fun SensorReadingRow(reading: SensorReading, trend: List<Double>) {
    val tint = qualityColor(reading.quality)
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (reading.quality == ReadingQuality.NORMAL) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                tint.copy(alpha = 0.12f)
            }
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = reading.type.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = reading.type.category.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (trend.size >= 2) {
                Sparkline(
                    values = trend,
                    color = tint,
                    modifier = Modifier
                        .width(68.dp)
                        .height(26.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${reading.formattedValue()} ${reading.type.unit}",
                    style = MaterialTheme.typography.titleMedium,
                    color = tint
                )
                QualityChip(reading.quality)
            }
        }
    }
}

/**
 * Редактор порогових значень вибраного давача.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThresholdCard(state: SensorPanelUiState, viewModel: SensorPanelViewModel) {
    var expanded by remember { mutableStateOf(false) }
    var selectedType by remember { mutableStateOf(SensorType.GENERATOR_TEMPERATURE) }
    val threshold = state.thresholds[selectedType] ?: SensorThreshold(selectedType)

    var warningHigh by remember(selectedType, threshold) {
        mutableFloatStateOf(
            (threshold.warningHigh ?: (selectedType.configurableMin + selectedType.configurableMax) * 0.6)
                .toFloat()
        )
    }
    var criticalHigh by remember(selectedType, threshold) {
        mutableFloatStateOf(
            (threshold.criticalHigh ?: (selectedType.configurableMin + selectedType.configurableMax) * 0.8)
                .toFloat()
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Порогові значення",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Межі попередження та аварії для вибраного давача",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it }
            ) {
                OutlinedButton(
                    onClick = { expanded = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                ) {
                    Text(
                        text = selectedType.title,
                        modifier = Modifier.weight(1f)
                    )
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    SensorType.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.title) },
                            onClick = {
                                selectedType = type
                                expanded = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            ThresholdSlider(
                label = "Попередження",
                value = warningHigh,
                range = selectedType.configurableMin.toFloat()..selectedType.configurableMax.toFloat(),
                unit = selectedType.unit,
                decimals = selectedType.decimals,
                color = AmberWarning
            ) { warningHigh = it }
            ThresholdSlider(
                label = "Аварія",
                value = criticalHigh,
                range = selectedType.configurableMin.toFloat()..selectedType.configurableMax.toFloat(),
                unit = selectedType.unit,
                decimals = selectedType.decimals,
                color = StormAlert
            ) { criticalHigh = it }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.updateThreshold(
                            type = selectedType,
                            warningHigh = warningHigh.toDouble(),
                            criticalHigh = maxOf(criticalHigh, warningHigh).toDouble()
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Зберегти")
                }
                OutlinedButton(
                    onClick = viewModel::resetThresholds,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Скинути")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = threshold.describe(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Слайдер однієї межі з підписом і поточним значенням.
 */
@Composable
private fun ThresholdSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    decimals: Int,
    color: Color,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp)
        )
        Slider(
            value = value.coerceIn(range),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "%.${decimals}f %s".format(Locale.US, value, unit),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.width(88.dp)
        )
    }
}

/**
 * Короткий перелік активних подій із переходом до повного журналу.
 */
@Composable
private fun AlertsPreviewCard(
    state: SensorPanelUiState,
    onNavigateToAlerts: () -> Unit
) {
    val unresolved = state.alerts.filter { it.isUnresolved }.take(3)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Активні події",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = onNavigateToAlerts) {
                    Text("Усі →")
                }
            }
            if (unresolved.isEmpty()) {
                Text(
                    text = "Відхилень немає. Система працює у штатному режимі.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                unresolved.forEach { alert ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (alert.severity == AlertSeverity.CRITICAL) StormAlert
                                    else AmberWarning
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = alert.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${alert.status.title} • ${formatAlertTime(alert.timestampMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatAlertTime(timestampMs: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
