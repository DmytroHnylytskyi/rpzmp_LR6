package ua.kpi.windpower.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.kpi.windpower.data.resources.AccentPalette
import ua.kpi.windpower.data.visuals.AnimationProfile
import ua.kpi.windpower.data.visuals.DynamicVisualsCalculator
import ua.kpi.windpower.ui.components.DynamicPowerWindGauge
import ua.kpi.windpower.ui.components.InteractiveAnimatedMetricBar
import ua.kpi.windpower.ui.components.StatusChip
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.theme.WindPowerPlantTheme
import kotlin.math.cos
import kotlin.math.sin

/**
 * Спільна оболонка екрана AeroGrid 6.0 для Compose Preview (ПЗ №21–27).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AeroGridPreviewShell(
    selectedTabIndex: Int,
    darkTheme: Boolean = true,
    accentPalette: AccentPalette = AccentPalette.EMERALD_ECO,
    topPdfSelected: Boolean = false,
    content: @Composable () -> Unit
) {
    val tabs = listOf(
        "⚡" to "Пульт",
        "✨" to "Динаміка",
        "📂" to "CSV/JSON",
        "🖼" to "Медіа",
        "⚙" to "Система"
    )
    WindPowerPlantTheme(darkTheme = darkTheme, accentPalette = accentPalette) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "AeroGrid 6.0 • ВЕС",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    actions = {
                        TextButton(onClick = {}) {
                            Text(
                                text = "📄 PDF",
                                fontWeight = FontWeight.SemiBold,
                                color = if (topPdfSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = {}) {
                            Text(
                                text = "🔔 2",
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp
                ) {
                    tabs.forEachIndexed { idx, (icon, label) ->
                        val selected = idx == selectedTabIndex && !topPdfSelected
                        NavigationBarItem(
                            selected = selected,
                            onClick = {},
                            icon = { Text(icon, fontSize = if (selected) 19.sp else 16.sp) },
                            label = {
                                Text(
                                    text = label,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                content()
            }
        }
    }
}

/**
 * Прев'ю 1: ПЗ №21 — Анімація та динамічна візуалізація змін даних ВЕС.
 */
@Preview(name = "PZ21_DynamicVisuals", widthDp = 412, heightDp = 892, showBackground = true)
@Composable
fun PreviewPz21DynamicVisuals() {
    val prev = DynamicVisualsCalculator.compute(9.2, 3.0)
    val snap = DynamicVisualsCalculator.compute(
        windSpeedMps = 13.4,
        pitchAngleDeg = 4.5,
        previous = prev,
        tiltX = 2.4f,
        tiltY = -1.6f
    )
    AeroGridPreviewShell(selectedTabIndex = 1) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "ДИНАМІЧНА ВІЗУАЛІЗАЦІЯ ВЕС",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = CyanAccent.copy(alpha = 0.12f)),
                border = BorderStroke(2.dp, CyanAccent.copy(alpha = 0.65f)),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusChip(text = snap.regime.title, color = CyanAccent)
                        Text("Взаємодій: 7 • Spring", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(snap.regime.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    DynamicPowerWindGauge(snapshot = snap, profile = AnimationProfile.SPRING)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(selected = true, onClick = {}, label = { Text("Spring", fontSize = 11.sp) })
                        FilterChip(selected = false, onClick = {}, label = { Text("Tween 650мс", fontSize = 11.sp) })
                        Spacer(modifier = Modifier.weight(1f))
                        Text("SCADA Live", style = MaterialTheme.typography.labelSmall, color = EmeraldLight, modifier = Modifier.align(Alignment.CenterVertically))
                    }
                    Slider(value = 13.4f, onValueChange = {}, valueRange = 0f..30f)
                }
            }
            InteractiveAnimatedMetricBar(
                title = "Сумарна потужність парку",
                formattedValue = "${snap.parkPowerMw} МВт",
                fraction = (snap.parkPowerMw / snap.ratedPowerMw).toFloat(),
                accentColor = CyanAccent,
                trendText = "▲ +${snap.powerDeltaMw} МВт (${snap.loadFactorPct}% номіналу)",
                detailNote = "Кубічний закон Беца з корекцією кута атаки ${snap.pitchAngleDeg}°. Зміна вітру каскадно перераховує тепловий режим і ККД.",
                isExpanded = true,
                profile = AnimationProfile.SPRING,
                onToggleExpand = {},
                onDecrement = {},
                onIncrement = {},
                testTagPrefix = "p"
            )
            InteractiveAnimatedMetricBar(
                title = "Аеродинамічний ККД (межа Беца)",
                formattedValue = "${snap.efficiencyPct}%",
                fraction = (snap.efficiencyPct / 59.3).toFloat(),
                accentColor = EmeraldLight,
                trendText = "Максимум за Бецом: 59.3% • t статора ${snap.generatorTempC} °C",
                detailNote = "",
                isExpanded = false,
                profile = AnimationProfile.SPRING,
                onToggleExpand = {},
                testTagPrefix = "e"
            )
        }
    }
}

/**
 * Прев'ю 2: ПЗ №22 — Робота з файлами CSV і JSON + інтерактивний графік.
 */
@Preview(name = "PZ22_AnalyticsCsvJson", widthDp = 412, heightDp = 892, showBackground = true)
@Composable
fun PreviewPz22AnalyticsCsvJson() {
    AeroGridPreviewShell(selectedTabIndex = 2) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "АНАЛІТИКА ФАЙЛІВ CSV / JSON",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = false, onClick = {}, label = { Text("Формат CSV") })
                        FilterChip(selected = true, onClick = {}, label = { Text("Формат JSON") })
                    }
                    Text(
                        text = "Файл: files/analytics/wind_analytics.json • 4 382 байт • Записів: 12",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("✓ Запис VES-204 збережено у CSV та JSON", style = MaterialTheme.typography.labelSmall, color = EmeraldLight)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = false, onClick = {}, label = { Text("24 год", fontSize = 11.sp) })
                        FilterChip(selected = true, onClick = {}, label = { Text("7 днів", fontSize = 11.sp) })
                        FilterChip(selected = false, onClick = {}, label = { Text("30 днів", fontSize = 11.sp) })
                        FilterChip(selected = false, onClick = {}, label = { Text("Усі", fontSize = 11.sp) })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PreviewMiniKpi("Записів", "8", EmeraldLight)
                        PreviewMiniKpi("Сер. вітер", "11.5 м/с", CyanAccent)
                        PreviewMiniKpi("Сер. потужн.", "11.8 МВт", EmeraldLight)
                        PreviewMiniKpi("Пік", "16.1 МВт", AmberWarning)
                    }
                }
            }
            // Графік динаміки зчитаних даних CSV/JSON
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Графік потужності та вітру з JSON (7 днів)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    PreviewAnalyticsChart(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(145.dp)
                    )
                }
            }
            // Прев'ю структури JSON
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "{\n  \"schemaVersion\": 2,\n  \"plantVariant\": \"Варіант №2: Вітрова електростанція\",\n  \"summary\": { \"avgWindMps\": 11.5, \"peakPowerMw\": 16.1 },\n  \"records\": [ { \"id\": \"VES-101\", \"stationName\": \"Приморська ВЕС\", \"powerMw\": 13.85 } ]\n}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    lineHeight = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp)
                )
            }
            // Картки зчитаних записів
            PreviewAnalyticsRow("Приморська ВЕС (VES-101)", "2026-12-14 00:05", "11.4 м/с", "13.85 МВт", "Оптимально", EmeraldLight)
            PreviewAnalyticsRow("Тилігульська ВЕС (VES-103)", "2026-12-13 14:05", "13.2 м/с", "15.60 МВт", "Оптимально", EmeraldLight)
        }
    }
}

/**
 * Прев'ю 3: ПЗ №23 — Фотографії та документи енергетичних об'єктів.
 */
@Preview(name = "PZ23_MediaVault", widthDp = 412, heightDp = 892, showBackground = true)
@Composable
fun PreviewPz23MediaVault() {
    AeroGridPreviewShell(selectedTabIndex = 3) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("ФОТО ТА ДОКУМЕНТИ ВЕС", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Text("📄 PDF-звіт →", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = true, onClick = {}, label = { Text("Приморська ВЕС", fontSize = 11.sp) })
                        FilterChip(selected = false, onClick = {}, label = { Text("Ботієвська ВЕС", fontSize = 11.sp) })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {}, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) { Text("📷 Камера", fontSize = 12.sp) }
                        FilledTonalButton(onClick = {}, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) { Text("🖼 Фото", fontSize = 12.sp) }
                        OutlinedButton(onClick = {}, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) { Text("📄 PDF/DOCX", fontSize = 11.sp) }
                    }
                    Text("✓ Ініціалізовано медіа-архів ВЕС (LruCache + оптимізація 1280px)", style = MaterialTheme.typography.labelSmall, color = EmeraldLight)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = true, onClick = {}, label = { Text("Усі (4)", fontSize = 11.sp) })
                    FilterChip(selected = false, onClick = {}, label = { Text("Фото", fontSize = 11.sp) })
                    FilterChip(selected = false, onClick = {}, label = { Text("Документи", fontSize = 11.sp) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = true, onClick = {}, label = { Text("⊞") })
                    FilterChip(selected = false, onClick = {}, label = { Text("☰") })
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PreviewMediaCard(
                    title = "Фотоогляд ВЕУ-01 (ротор і гондола)",
                    meta = "Приморська ВЕС • 142.4 КБ",
                    badge = "IMG",
                    badgeColor = EmeraldLight,
                    kind = "turbine",
                    modifier = Modifier.weight(1f)
                )
                PreviewMediaCard(
                    title = "Підстанція 35 кВ — шини та Т1",
                    meta = "Ботієвська ВЕС • 128.9 КБ",
                    badge = "IMG",
                    badgeColor = EmeraldLight,
                    kind = "substation",
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PreviewMediaCard(
                    title = "Технічний паспорт Приморська ВЕС",
                    meta = "Приморська ВЕС • 46.2 КБ",
                    badge = "PDF",
                    badgeColor = StormAlert,
                    kind = "pdf",
                    modifier = Modifier.weight(1f)
                )
                PreviewMediaCard(
                    title = "Акт інспекції лопатей ВЕУ-03",
                    meta = "Тилігульська ВЕС • 28.5 КБ",
                    badge = "DOCX",
                    badgeColor = CyanAccent,
                    kind = "docx",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Прев'ю 4: ПЗ №24 — Генерація та багатосторінковий перегляд PDF-звітів.
 */
@Preview(name = "PZ24_PdfReportGenerator", widthDp = 412, heightDp = 892, showBackground = true)
@Composable
fun PreviewPz24PdfReports() {
    AeroGridPreviewShell(selectedTabIndex = 0, topPdfSelected = true) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "ГЕНЕРАТОР PDF-ЗВІТІВ ВЕС",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = "12", onValueChange = {}, label = { Text("Точок") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = "16.2", onValueChange = {}, label = { Text("Pmax МВт") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = "36.0", onValueChange = {}, label = { Text("Tmin °C") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PreviewCheck("Таблиця")
                        PreviewCheck("Графіки")
                        PreviewCheck("Висновки")
                    }
                    Text("✓ PDF сформовано: AeroGrid_Report_prymorska.pdf (3 стор., 49.4 КБ)", style = MaterialTheme.typography.labelSmall, color = EmeraldLight)
                    Button(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                        Text("📄 Згенерувати багатосторінковий PDF")
                    }
                }
            }
            // Картка попереднього перегляду 1-ї сторінки PDF-документа (PdfRenderer)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, EmeraldLight.copy(alpha = 0.55f)),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Попередній перегляд (PdfRenderer)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("Стор. 1 / 3", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = EmeraldLight)
                    }
                    // Схематичний рендер білого аркуша A4 звіту
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(275.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF0C1822))
                                    .padding(10.dp)
                            ) {
                                Column {
                                    Text("Аналітичний звіт роботи ВЕС", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("AeroGrid 6.0 SCADA • Приморська ВЕС • Варіант №2", color = Color(0xFF94A3B8), fontSize = 8.5.sp)
                                }
                            }
                            Box(modifier = Modifier.fillMaxWidth().height(2.5.dp).background(Color(0xFF10B981)))
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    PdfPaperKpi("Сер. потужн.", "11.42 МВт", Modifier.weight(1f))
                                    PdfPaperKpi("Пік", "16.10 МВт", Modifier.weight(1f))
                                    PdfPaperKpi("Сер. вітер", "10.3 м/с", Modifier.weight(1f))
                                    PdfPaperKpi("КВВП", "70.5%", Modifier.weight(1f))
                                }
                                Text("1. Таблиця показників телеметрії ВЕС", color = Color(0xFF0F172A), fontWeight = FontWeight.Bold, fontSize = 9.sp)
                                Box(modifier = Modifier.fillMaxWidth().background(Color(0xFF0F172A)).padding(horizontal = 4.dp, vertical = 3.dp)) {
                                    Text("№  Час    Вітер     Потужн.    t ген.   U шин    Статус", color = Color.White, fontSize = 7.sp, fontFamily = FontFamily.Monospace)
                                }
                                PdfPaperRow("1  00:00  8.4 м/с   7.24 МВт   51.2°C  34.9 кВ  Норма", false)
                                PdfPaperRow("2  02:00  10.8 м/с  13.10 МВт  64.5°C  35.2 кВ  Норма", true)
                                PdfPaperRow("3  04:00  13.2 м/с  16.10 МВт  75.8°C  35.4 кВ  Норма", false)
                                PdfPaperRow("4  06:00  14.1 м/с  16.20 МВт  78.0°C  35.4 кВ  Норма", true)
                                Spacer(modifier = Modifier.weight(1f))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("AeroGrid 6.0 • Гнилицький Д. Д. (ТВ-33)", color = Color(0xFF64748B), fontSize = 7.sp)
                                    Text("Сторінка 1 / 3", color = Color(0xFF64748B), fontSize = 7.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) { Text("← Попередня", fontSize = 11.sp) }
                        OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) { Text("Наступна →", fontSize = 11.sp) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = {}, modifier = Modifier.weight(1f)) { Text("У Медіа-архів", fontSize = 11.sp) }
                        FilledTonalButton(onClick = {}, modifier = Modifier.weight(1f)) { Text("Поділитися PDF", fontSize = 11.sp) }
                    }
                }
            }
        }
    }
}

/**
 * Прев'ю 5: ПЗ №26 — Моніторинг ресурсів пристрою у темній темі SCADA.
 */
@Preview(name = "PZ26_ResourcesDark", widthDp = 412, heightDp = 892, showBackground = true)
@Composable
fun PreviewPz26ResourcesDark() {
    PreviewResourcesContent(darkTheme = true, accent = AccentPalette.EMERALD_ECO, showReleaseCard = false)
}

/**
 * Прев'ю 6: ПЗ №26 + ПЗ №27 — Світла тема з палітрою «Ціан SCADA» та паспорт релізної збірки.
 */
@Preview(name = "PZ26_27_ResourcesLightAndRelease", widthDp = 412, heightDp = 892, showBackground = true)
@Composable
fun PreviewPz26LightAndRelease() {
    PreviewResourcesContent(darkTheme = false, accent = AccentPalette.CYAN_SCADA, showReleaseCard = true)
}

/**
 * Прев'ю 7: Головний пульт AeroGrid 6.0 (ЛР №1–6).
 */
@Preview(name = "LR6_DashboardHub", widthDp = 412, heightDp = 892, showBackground = true)
@Composable
fun PreviewLr6DashboardHub() {
    AeroGridPreviewShell(selectedTabIndex = 0) {
        DashboardScreen(
            onNavigateToFleet = {},
            onNavigateToCalculator = {},
            onNavigateToMap = {},
            onNavigateToDatabase = {},
            onNavigateToTelemetry = {},
            onNavigateToForecast = {},
            onNavigateToSensors = {},
            onNavigateToCharts = {},
            onNavigateToAlerts = {},
            onNavigateToDynamicVisuals = {},
            onNavigateToAnalyticsFiles = {},
            onNavigateToMediaVault = {},
            onNavigateToPdfReports = {},
            onNavigateToDeviceResources = {},
            onNavigateToProfile = {}
        )
    }
}

@Composable
private fun PreviewResourcesContent(
    darkTheme: Boolean,
    accent: AccentPalette,
    showReleaseCard: Boolean
) {
    AeroGridPreviewShell(selectedTabIndex = 4, darkTheme = darkTheme, accentPalette = accent) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("РЕСУРСИ ПРИСТРОЮ ТА ТЕМА UI", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                StatusChip(text = "LIVE", color = EmeraldLight)
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(
                                text = if (darkTheme) "Темна тема SCADA" else "Світла денна тема",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text("Збереження вибору у SharedPreferences", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = darkTheme, onCheckedChange = {})
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AccentPalette.entries.take(3).forEach { pal ->
                            FilterChip(selected = pal == accent, onClick = {}, label = { Text(pal.title.substringBefore(" "), fontSize = 11.sp) })
                        }
                    }
                }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Стан апаратних ресурсів у реальному часі", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    PreviewResBar("Процесор (CPU)", "28.4%", "Середнє за 30 с: 26.1%", 0.284f, MaterialTheme.colorScheme.primary)
                    PreviewResBar("Оперативна пам'ять (RAM)", "3 420 / 6 144 МБ (56%)", "JVM Heap: 48 / 256 МБ", 0.56f, AmberWarning)
                    PreviewResBar("Батарея пристрою", "84% ⚡", "Температура: 29.5 °C • Заряджається", 0.84f, EmeraldLight)
                    PreviewResBar("Мережева активність", "42.8 КБ/с", "Rx: 31.2 КБ/с • Tx: 11.6 КБ/с", 0.34f, CyanAccent)
                }
            }
            if (!showReleaseCard) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Історія ресурсів CPU / RAM / Батарея (Canvas)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        PreviewResourceHistoryCanvas(modifier = Modifier.fillMaxWidth().height(130.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = {}, modifier = Modifier.weight(1f)) { Text("⏸ Пауза", fontSize = 12.sp) }
                            OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) { Text("Очистити графік", fontSize = 12.sp) }
                        }
                    }
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Параметри релізної збірки (ПЗ №27)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            StatusChip(text = "PROD", color = EmeraldLight)
                        }
                        PreviewMetaRow("Application ID", "ua.kpi.windpower.lr6")
                        PreviewMetaRow("Версія", "6.0.0 (versionCode = 6)")
                        PreviewMetaRow("Збірка / Flavor", "release / prod (також demo)")
                        PreviewMetaRow("R8 / ProGuard", "Увімкнено (minify + shrink, -82.8%)")
                        PreviewMetaRow("Підпис APK / AAB", "PKCS12 RSA-2048 (SHA-256 V2 OK)")
                        PreviewMetaRow("Розмір APK / AAB", "2.62 МБ APK • 6.07 МБ AAB")
                        PreviewMetaRow("API-середовище", "scada.aerogrid.kpi.ua")
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewMiniKpi(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PreviewAnalyticsRow(station: String, date: String, wind: String, power: String, status: String, color: Color) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(station, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text("$date • Вітер $wind • $power", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusChip(text = status, color = color)
        }
    }
}

@Composable
private fun PreviewAnalyticsChart(modifier: Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest
    Canvas(modifier = modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(10.dp)) {
        val w = size.width
        val h = size.height
        for (i in 0..4) {
            drawLine(grid.copy(alpha = 0.4f), Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1.dp.toPx())
        }
        val powerVals = listOf(0.45f, 0.72f, 0.94f, 0.30f, 0.98f, 0.12f, 0.78f, 0.86f)
        val windVals = listOf(0.38f, 0.56f, 0.76f, 0.32f, 0.85f, 0.92f, 0.64f, 0.70f)
        fun plot(vals: List<Float>, color: Color, strokeW: Float) {
            val path = Path()
            vals.forEachIndexed { idx, v ->
                val x = w * idx / (vals.size - 1)
                val y = h * (1f - v)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = strokeW, cap = StrokeCap.Round))
            vals.forEachIndexed { idx, v ->
                drawCircle(color, 3.5.dp.toPx(), Offset(w * idx / (vals.size - 1), h * (1f - v)))
            }
        }
        plot(windVals, CyanAccent, 2.dp.toPx())
        plot(powerVals, EmeraldLight, 3.dp.toPx())
    }
}

@Composable
private fun PreviewMediaCard(
    title: String,
    meta: String,
    badge: String,
    badgeColor: Color,
    kind: String,
    modifier: Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.45f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF10202C)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    when (kind) {
                        "turbine" -> {
                            drawLine(EmeraldLight, Offset(cx, cy), Offset(cx, size.height * 0.9f), 4.dp.toPx())
                            drawCircle(EmeraldLight.copy(alpha = 0.25f), size.minDimension * 0.34f, Offset(cx, cy))
                            for (a in listOf(-30.0, 90.0, 210.0)) {
                                val r = Math.toRadians(a)
                                drawLine(
                                    Color.White,
                                    Offset(cx, cy),
                                    Offset(cx + (size.minDimension * 0.32f * cos(r)).toFloat(), cy + (size.minDimension * 0.32f * sin(r)).toFloat()),
                                    3.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                        "substation" -> {
                            drawLine(CyanAccent, Offset(size.width * 0.15f, size.height * 0.25f), Offset(size.width * 0.85f, size.height * 0.25f), 3.dp.toPx())
                            drawLine(CyanAccent, Offset(size.width * 0.15f, size.height * 0.75f), Offset(size.width * 0.85f, size.height * 0.75f), 3.dp.toPx())
                            drawCircle(CyanAccent, size.minDimension * 0.16f, Offset(cx, cy - 8.dp.toPx()), style = Stroke(2.5.dp.toPx()))
                            drawCircle(CyanAccent, size.minDimension * 0.16f, Offset(cx, cy + 8.dp.toPx()), style = Stroke(2.5.dp.toPx()))
                        }
                        else -> {
                            drawRect(Color.White.copy(alpha = 0.92f), topLeft = Offset(size.width * 0.28f, size.height * 0.14f), size = androidx.compose.ui.geometry.Size(size.width * 0.44f, size.height * 0.72f))
                            drawRect(badgeColor, topLeft = Offset(size.width * 0.28f, size.height * 0.14f), size = androidx.compose.ui.geometry.Size(size.width * 0.44f, size.height * 0.16f))
                        }
                    }
                }
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    StatusChip(text = badge, color = badgeColor)
                }
            }
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("✎ Назва", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                Text("✕", fontSize = 11.sp, color = StormAlert)
            }
        }
    }
}

@Composable
private fun PreviewCheck(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = true, onCheckedChange = {})
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun PdfPaperKpi(label: String, value: String, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFFF1F5F9))
            .padding(5.dp)
    ) {
        Text(label, color = Color(0xFF64748B), fontSize = 6.5.sp)
        Text(value, color = Color(0xFF0F172A), fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PdfPaperRow(text: String, striped: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (striped) Color(0xFFF8FAFC) else Color.White)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(text, color = Color(0xFF1E293B), fontSize = 7.5.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun PreviewResBar(label: String, value: String, detail: String, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(9.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(color)
            )
        }
        Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PreviewResourceHistoryCanvas(modifier: Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest
    Canvas(modifier = modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(8.dp)) {
        val w = size.width
        val h = size.height
        for (i in 0..4) drawLine(grid.copy(alpha = 0.4f), Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1.dp.toPx())
        fun line(vals: List<Float>, color: Color) {
            val p = Path()
            vals.forEachIndexed { idx, v ->
                val x = w * idx / (vals.size - 1)
                val y = h * (1f - v)
                if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            drawPath(p, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        line(listOf(0.84f, 0.84f, 0.84f, 0.83f, 0.83f, 0.84f, 0.84f, 0.84f, 0.84f, 0.84f), EmeraldLight)
        line(listOf(0.52f, 0.54f, 0.55f, 0.53f, 0.56f, 0.57f, 0.56f, 0.55f, 0.56f, 0.56f), CyanAccent)
        line(listOf(0.22f, 0.31f, 0.27f, 0.36f, 0.25f, 0.29f, 0.33f, 0.26f, 0.30f, 0.28f), AmberWarning)
    }
}

@Composable
private fun PreviewMetaRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}
