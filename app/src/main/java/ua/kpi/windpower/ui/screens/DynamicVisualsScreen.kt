package ua.kpi.windpower.ui.screens

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.kpi.windpower.data.visuals.AnimationProfile
import ua.kpi.windpower.data.visuals.DynamicVisualsCalculator
import ua.kpi.windpower.data.visuals.OperatingRegime
import ua.kpi.windpower.di.AppContainer
import ua.kpi.windpower.ui.components.DynamicPowerWindGauge
import ua.kpi.windpower.ui.components.InteractiveAnimatedMetricBar
import ua.kpi.windpower.ui.components.StatusChip
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.viewmodels.DynamicVisualsViewModel
import java.util.Locale

/**
 * Екран динамічної візуалізації та анімації змін даних ВЕС (ПЗ №21).
 *
 * Основні можливості екрана:
 * - синхронізована мультипараметрична анімація `updateTransition` для зміни режиму ВЕС;
 * - інтерактивний Canvas-індикатор потужності, швидкості вітру та нахилу акселерометра;
 * - взаємопов'язані анімовані індикатори (зміна вітру або кута лопатей перераховує
 *   потужність, температуру генератора та аеродинамічний ККД);
 * - вибір профілю анімації (`Spring` / `Tween`) та підключення до потоку SCADA.
 */
@Composable
fun DynamicVisualsScreen() {
    val context = LocalContext.current
    val container = AppContainer.get(context)
    val viewModel: DynamicVisualsViewModel = viewModel(
        factory = DynamicVisualsViewModel.Factory(container.sensorRepository)
    )
    val state by viewModel.uiState.collectAsState()
    val snap = state.snapshot

    // Синхронізована зміна кольору, товщини рамки та підняття банера через updateTransition
    val regimeTransition = updateTransition(
        targetState = snap.regime,
        label = "OperatingRegimeTransition"
    )
    val regimeColor by regimeTransition.animateColor(
        transitionSpec = { tween(450) },
        label = "RegimeAccentColor"
    ) { regime ->
        when (regime) {
            OperatingRegime.CALM -> AmberWarning
            OperatingRegime.OPTIMAL -> EmeraldLight
            OperatingRegime.PEAK -> CyanAccent
            OperatingRegime.STORM -> StormAlert
        }
    }
    val bannerBorderWidth by regimeTransition.animateDp(
        transitionSpec = { tween(350) },
        label = "RegimeBannerBorder"
    ) { regime ->
        if (regime == OperatingRegime.STORM || regime == OperatingRegime.PEAK) 2.dp else 1.dp
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("dynamic_visuals_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "ДИНАМІЧНА ВІЗУАЛІЗАЦІЯ ВЕС",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // 1. Синхронізована картка поточного режиму (updateTransition)
        Card(
            colors = CardDefaults.cardColors(containerColor = regimeColor.copy(alpha = 0.12f)),
            border = BorderStroke(bannerBorderWidth, regimeColor.copy(alpha = 0.65f)),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusChip(text = snap.regime.title, color = regimeColor)
                    Text(
                        text = "Взаємодій: ${state.interactionCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = snap.regime.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // 2. Радіальна Canvas-діаграма потужності, вітру та нахилу акселерометра
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DynamicPowerWindGauge(
                    snapshot = snap,
                    profile = state.animationProfile
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Живий потік телеметрії SCADA",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (state.autoStreamEnabled) "Автооновлення зі StateFlow активне"
                            else "Інтерактивний режим керування",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoStreamEnabled,
                        onCheckedChange = { viewModel.toggleAutoStream() },
                        modifier = Modifier.testTag("toggle_auto_stream")
                    )
                }
            }
        }

        // 3. Перемикач профілю анімації та швидкі сценарії вітру
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Фізика анімації Compose",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnimationProfile.entries.forEach { profile ->
                        FilterChip(
                            selected = state.animationProfile == profile,
                            onClick = { viewModel.setAnimationProfile(profile) },
                            label = { Text(profile.title) },
                            modifier = Modifier.testTag("anim_profile_${profile.name}")
                        )
                    }
                }

                // Слайдер швидкості вітру
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Швидкість вітру",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f м/с", snap.windSpeedMps),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = CyanAccent
                    )
                }
                Slider(
                    value = snap.windSpeedMps.toFloat(),
                    onValueChange = { viewModel.setWindSpeed(it.toDouble()) },
                    valueRange = 0f..30f,
                    modifier = Modifier.testTag("slider_dynamic_wind")
                )

                // Слайдер кута атаки лопатей
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Кут атаки лопатей (pitch)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f°", snap.pitchAngleDeg),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldLight
                    )
                }
                Slider(
                    value = snap.pitchAngleDeg.toFloat(),
                    onValueChange = { viewModel.setPitchAngle(it.toDouble()) },
                    valueRange = 0f..35f,
                    modifier = Modifier.testTag("slider_dynamic_pitch")
                )

                // Пресети режимів для перемикання робочих станів ВЕС
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RegimePresetButton("Штиль", Modifier.weight(1f), "preset_calm") {
                        viewModel.applyRegimePreset(1.8, 12.0)
                    }
                    RegimePresetButton("Номінал", Modifier.weight(1f), "preset_optimal") {
                        viewModel.applyRegimePreset(10.0, 2.0)
                    }
                    RegimePresetButton("Пік", Modifier.weight(1f), "preset_peak") {
                        viewModel.applyRegimePreset(14.5, 5.5)
                    }
                    RegimePresetButton("Шторм", Modifier.weight(1f), "preset_storm") {
                        viewModel.applyRegimePreset(27.5, 32.0)
                    }
                }
            }
        }

        // 4. Каскадні взаємопов'язані анімовані індикатори
        Text(
            text = "Взаємопов'язані показники (натисніть для деталей)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        val powerTrend = when {
            snap.powerDeltaMw > 0.05 -> "▲ +${String.format(Locale.US, "%.2f", snap.powerDeltaMw)} МВт"
            snap.powerDeltaMw < -0.05 -> "▼ ${String.format(Locale.US, "%.2f", snap.powerDeltaMw)} МВт"
            else -> "• Стабільна віддача (${String.format(Locale.US, "%.0f", snap.loadFactorPct)}% номіналу)"
        }
        InteractiveAnimatedMetricBar(
            title = "Сумарна потужність парку",
            formattedValue = String.format(Locale.US, "%.2f МВт", snap.parkPowerMw),
            fraction = (snap.parkPowerMw / snap.ratedPowerMw).toFloat(),
            accentColor = regimeColor,
            trendText = powerTrend,
            detailNote = "Розрахунок за кубічним законом вітру та корекцією кута атаки лопатей (${String.format(Locale.US, "%.1f°", snap.pitchAngleDeg)}). Номінальна потужність 5 турбін: ${String.format(Locale.US, "%.1f", snap.ratedPowerMw)} МВт.",
            isExpanded = state.expandedMetricKey == "power",
            profile = state.animationProfile,
            onToggleExpand = { viewModel.toggleExpandedMetric("power") },
            onDecrement = { viewModel.nudgeWindSpeed(-2.0) },
            onIncrement = { viewModel.nudgeWindSpeed(2.0) },
            testTagPrefix = "power"
        )

        InteractiveAnimatedMetricBar(
            title = "Аеродинамічний ККД (межа Беца)",
            formattedValue = String.format(Locale.US, "%.1f%%", snap.efficiencyPct),
            fraction = (snap.efficiencyPct / 59.3).toFloat(),
            accentColor = if (snap.efficiencyPct >= 35.0) EmeraldLight else AmberWarning,
            trendText = "Максимум за Бецом: 59.3% • Кут ${String.format(Locale.US, "%.1f°", snap.pitchAngleDeg)}",
            detailNote = "Відхилення кута атаки від оптимального профілю знижує коефіцієнт використання енергії вітру Cp та вихідну потужність парку.",
            isExpanded = state.expandedMetricKey == "efficiency",
            profile = state.animationProfile,
            onToggleExpand = { viewModel.toggleExpandedMetric("efficiency") },
            onDecrement = { viewModel.nudgePitchAngle(-3.0) },
            onIncrement = { viewModel.nudgePitchAngle(3.0) },
            testTagPrefix = "efficiency"
        )

        val tempColor = when {
            snap.generatorTempC >= 85.0 -> StormAlert
            snap.generatorTempC >= 70.0 -> AmberWarning
            else -> CyanAccent
        }
        InteractiveAnimatedMetricBar(
            title = "Температура статора генератора",
            formattedValue = String.format(Locale.US, "%.1f °C", snap.generatorTempC),
            fraction = ((snap.generatorTempC - 20.0) / 85.0).toFloat(),
            accentColor = tempColor,
            trendText = if (snap.generatorTempC >= 85.0) "⚠ Підвищений тепловий режим" else "Охолодження потоком у нормі",
            detailNote = "Теплова модель враховує електричне навантаження статора (${String.format(Locale.US, "%.0f", snap.loadFactorPct)}%) та природне обдування гондоли повітряним потоком.",
            isExpanded = state.expandedMetricKey == "temperature",
            profile = state.animationProfile,
            onToggleExpand = { viewModel.toggleExpandedMetric("temperature") },
            testTagPrefix = "temperature"
        )

        InteractiveAnimatedMetricBar(
            title = "Швидкість повітряного потоку",
            formattedValue = String.format(Locale.US, "%.1f м/с", snap.windSpeedMps),
            fraction = (snap.windSpeedMps / DynamicVisualsCalculator.MAX_WIND_MPS).toFloat(),
            accentColor = CyanAccent,
            trendText = "Робоче вікно: 3.0 – 25.0 м/с",
            detailNote = "Миттєвий потік на висоті маточини 90 м. Зміна вітру каскадно перераховує потужність, ККД та тепловий баланс турбін.",
            isExpanded = state.expandedMetricKey == "wind",
            profile = state.animationProfile,
            onToggleExpand = { viewModel.toggleExpandedMetric("wind") },
            onDecrement = { viewModel.nudgeWindSpeed(-1.5) },
            onIncrement = { viewModel.nudgeWindSpeed(1.5) },
            testTagPrefix = "wind"
        )
    }
}

@Composable
private fun RegimePresetButton(
    label: String,
    modifier: Modifier,
    tag: String,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.testTag(tag),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        colors = ButtonDefaults.filledTonalButtonColors()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}
