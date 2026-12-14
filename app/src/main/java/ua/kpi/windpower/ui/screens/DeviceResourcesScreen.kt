package ua.kpi.windpower.ui.screens

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.kpi.windpower.BuildConfig
import ua.kpi.windpower.data.resources.AccentPalette
import ua.kpi.windpower.data.resources.ResourceHealthLevel
import ua.kpi.windpower.data.resources.ResourceHistoryPoint
import ua.kpi.windpower.data.resources.ResourceStatusEvaluator
import ua.kpi.windpower.di.AppContainer
import ua.kpi.windpower.ui.components.StatusChip
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.viewmodels.DeviceResourcesViewModel
import java.util.Locale

/**
 * Екран моніторингу ресурсів пристрою, адаптації теми UI у реальному часі (ПЗ №26)
 * та метаданих релізної збірки APK/AAB (ПЗ №27).
 */
@Composable
fun DeviceResourcesScreen() {
    val context = LocalContext.current
    val container = AppContainer.get(context)
    val viewModel: DeviceResourcesViewModel = viewModel(
        factory = DeviceResourcesViewModel.Factory(
            monitor = container.resourceMonitor,
            themeStore = container.themeStore
        )
    )
    val state by viewModel.uiState.collectAsState()
    val snap = state.snapshot
    val theme = state.themeSettings
    val cardPad = if (theme.compactMode) 10.dp else 14.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("device_resources_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "РЕСУРСИ ПРИСТРОЮ ТА ТЕМА UI",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            StatusChip(
                text = if (state.isMonitoringActive) "LIVE" else "ПАУЗА",
                color = if (state.isMonitoringActive) EmeraldLight else AmberWarning
            )
        }

        // 1. Панель налаштування інтерфейсу в реальному часі (темна/світла тема + палітри)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(cardPad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Налаштування інтерфейсу (зберігається локально)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (theme.darkTheme) "Темна тема SCADA" else "Світла денна тема",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("theme_mode_label")
                        )
                        Text(
                            text = "Динамічна адаптація всіх екранів і компонентів",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = theme.darkTheme,
                        onCheckedChange = viewModel::setDarkTheme,
                        modifier = Modifier.testTag("switch_dark_theme")
                    )
                }

                Text(
                    text = "Акцентна кольорова схема:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AccentPalette.entries.forEach { palette ->
                        FilterChip(
                            selected = theme.accentPalette == palette,
                            onClick = { viewModel.setAccentPalette(palette) },
                            label = { Text(palette.title, fontSize = 12.sp) },
                            modifier = Modifier.testTag("accent_chip_${palette.name}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Частота опитування:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(500L to "0.5 с", 1000L to "1 с", 2000L to "2 с").forEach { (ms, label) ->
                            FilterChip(
                                selected = theme.pollingIntervalMs == ms,
                                onClick = { viewModel.setPollingIntervalMs(ms) },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        }

        // 2. Анімовані індикатори системних ресурсів (CPU, RAM, Батарея, Мережа, Сховище)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(cardPad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Стан апаратних ресурсів у реальному часі",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                val cpuLevel = ResourceStatusEvaluator.evaluateCpu(snap.cpuUsagePct)
                AnimatedResourceBar(
                    label = "Процесор (CPU)",
                    valueText = String.format(Locale.US, "%.1f%%", snap.cpuUsagePct),
                    detailText = "Середнє за вікно: ${String.format(Locale.US, "%.1f%%", state.avgCpuPct)}",
                    fraction = snap.cpuUsagePct / 100f,
                    level = cpuLevel,
                    tag = "resource_cpu"
                )

                val ramLevel = ResourceStatusEvaluator.evaluateRam(snap.ramUsagePct)
                AnimatedResourceBar(
                    label = "Оперативна пам'ять (RAM)",
                    valueText = "${snap.ramUsedMb} / ${snap.ramTotalMb} МБ (${String.format(Locale.US, "%.0f%%", snap.ramUsagePct)})",
                    detailText = "JVM Heap застосунку: ${snap.jvmHeapUsedMb} / ${snap.jvmHeapMaxMb} МБ • Пік: ${String.format(Locale.US, "%.0f%%", state.peakRamPct)}",
                    fraction = snap.ramUsagePct / 100f,
                    level = ramLevel,
                    tag = "resource_ram"
                )

                val batLevel = ResourceStatusEvaluator.evaluateBattery(snap.batteryLevelPct)
                AnimatedResourceBar(
                    label = "Батарея пристрою",
                    valueText = "${snap.batteryLevelPct}%${if (snap.isCharging) " ⚡" else ""}",
                    detailText = "Температура батареї: ${String.format(Locale.US, "%.1f °C", snap.batteryTempC)} • ${if (snap.isCharging) "Заряджається" else "Автономно"}",
                    fraction = snap.batteryLevelPct / 100f,
                    level = batLevel,
                    tag = "resource_battery"
                )

                val netNorm = (snap.totalNetworkKbps / 512f).coerceIn(0f, 1f)
                AnimatedResourceBar(
                    label = "Мережева активність (TrafficStats)",
                    valueText = String.format(Locale.US, "%.1f КБ/с", snap.totalNetworkKbps),
                    detailText = "Прийом Rx: ${String.format(Locale.US, "%.1f", snap.networkRxKbps)} КБ/с • Передача Tx: ${String.format(Locale.US, "%.1f", snap.networkTxKbps)} КБ/с",
                    fraction = netNorm,
                    level = ResourceHealthLevel.OPTIMAL,
                    overrideColor = CyanAccent,
                    tag = "resource_network"
                )

                val storageLevel = ResourceStatusEvaluator.evaluateStorage(snap.storageUsedPct)
                AnimatedResourceBar(
                    label = "Внутрішнє сховище",
                    valueText = String.format(Locale.US, "%.0f%% зайнято", snap.storageUsedPct),
                    detailText = "Вільно: ${String.format(Locale.US, "%.2f ГБ", snap.storageFreeGb)}",
                    fraction = snap.storageUsedPct / 100f,
                    level = storageLevel,
                    tag = "resource_storage"
                )
            }
        }

        // 3. Користувацький Canvas-графік історії ресурсів у реальному часі
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(cardPad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Історія ресурсів (${state.history.size}/30 точок)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LegendDot("CPU", AmberWarning)
                        LegendDot("RAM", CyanAccent)
                        LegendDot("Бат.", EmeraldLight)
                    }
                }

                ResourceHistoryCanvasChart(
                    history = state.history,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = viewModel::toggleMonitoring,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_toggle_resource_monitor")
                    ) {
                        Text(if (state.isMonitoringActive) "⏸ Пауза" else "▶ Відновити")
                    }
                    OutlinedButton(
                        onClick = viewModel::clearHistory,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_clear_resource_history")
                    ) {
                        Text("Очистити графік")
                    }
                }
            }
        }

        // 4. Паспорт релізної збірки та конфігурації (ПЗ №27)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("release_metadata_card")
        ) {
            Column(modifier = Modifier.padding(cardPad), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Параметри релізної збірки (ПЗ №27)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    StatusChip(
                        text = BuildConfig.ENVIRONMENT_NAME,
                        color = if (BuildConfig.IS_DEMO_MODE) AmberWarning else EmeraldLight
                    )
                }
                BuildMetaRow("Application ID", BuildConfig.APPLICATION_ID)
                BuildMetaRow("Версія", "${BuildConfig.VERSION_NAME} (versionCode = ${BuildConfig.VERSION_CODE})")
                BuildMetaRow("Тип збірки / Flavor", "${BuildConfig.BUILD_TYPE} / ${BuildConfig.FLAVOR}")
                BuildMetaRow("R8 / ProGuard", if (BuildConfig.R8_ENABLED) "Увімкнено (minify + shrink)" else "Debug (вимкнено)")
                BuildMetaRow("API-середовище", BuildConfig.API_ENDPOINT_LABEL)
                BuildMetaRow("Платформа пристрою", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            }
        }
    }
}

@Composable
private fun AnimatedResourceBar(
    label: String,
    valueText: String,
    detailText: String,
    fraction: Float,
    level: ResourceHealthLevel,
    overrideColor: Color? = null,
    tag: String
) {
    val targetColor = overrideColor ?: when (level) {
        ResourceHealthLevel.OPTIMAL -> MaterialTheme.colorScheme.primary
        ResourceHealthLevel.ELEVATED -> AmberWarning
        ResourceHealthLevel.CRITICAL -> StormAlert
    }
    val animatedFill by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(420),
        label = "${tag}_fill"
    )
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(350),
        label = "${tag}_color"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = animatedColor
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFill.coerceAtLeast(0.02f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(animatedColor)
            )
        }
        Text(
            text = detailText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ResourceHistoryCanvasChart(
    history: List<ResourceHistoryPoint>,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLowest

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(10.dp)
    ) {
        val w = size.width
        val h = size.height

        // Горизонтальні лінії сітки 25%, 50%, 75%, 100%
        for (i in 0..4) {
            val y = h * (i / 4f)
            drawLine(
                color = gridColor.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        if (history.size < 2) return@Canvas

        fun drawSeries(values: List<Float>, color: Color) {
            val path = Path()
            val stepX = w / (history.size - 1).coerceAtLeast(1)
            values.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = h - (v.coerceIn(0f, 100f) / 100f) * h
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        drawSeries(history.map { it.cpuPct }, AmberWarning)
        drawSeries(history.map { it.ramPct }, CyanAccent)
        drawSeries(history.map { it.batteryPct }, EmeraldLight)
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BuildMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
