package ua.kpi.windpower.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import ua.kpi.windpower.data.sensors.ReadingQuality
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.MaintenanceSlate
import ua.kpi.windpower.ui.theme.StormAlert

/**
 * Колір, що відповідає якісному стану показника.
 *
 * Використовується у чіпах, смугах тренду та рамках карток для єдиного
 * візуального кодування станів у всіх екранах ЛР №5.
 */
fun qualityColor(quality: ReadingQuality): Color = when (quality) {
    ReadingQuality.CRITICAL -> StormAlert
    ReadingQuality.WARNING -> AmberWarning
    ReadingQuality.UNAVAILABLE -> MaintenanceSlate
    ReadingQuality.NORMAL -> EmeraldLight
}

/**
 * Чіп якісного стану відліку давача.
 */
@Composable
fun QualityChip(quality: ReadingQuality) {
    StatusChip(text = quality.title, color = qualityColor(quality))
}
