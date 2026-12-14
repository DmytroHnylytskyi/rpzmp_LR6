package ua.kpi.windpower.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Мініатюрний графік тренду показника для рядка таблиці сенсорів.
 *
 * Будується без сторонніх бібліотек: значення нормалізуються відносно
 * мінімуму та максимуму вибірки, після чого з'єднуються ламаною з
 * напівпрозорою заливкою під нею. Компонент стійкий до вибірок із менш ніж
 * двома точками.
 *
 * @param values Послідовність значень у хронологічному порядку.
 * @param color Колір лінії та заливки.
 */
@Composable
fun Sparkline(
    values: List<Double>,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas

        val minValue = values.min()
        val maxValue = values.max()
        val range = (maxValue - minValue).takeIf { it > 0.0 } ?: 1.0
        val stepX = size.width / (values.size - 1).toFloat()
        val verticalPadding = size.height * 0.12f
        val usableHeight = size.height - verticalPadding * 2f

        fun pointAt(index: Int): Offset {
            val normalized = ((values[index] - minValue) / range).toFloat()
            return Offset(
                x = index * stepX,
                y = size.height - verticalPadding - normalized * usableHeight
            )
        }

        val linePath = Path().apply {
            val first = pointAt(0)
            moveTo(first.x, first.y)
            for (index in 1 until values.size) {
                val point = pointAt(index)
                lineTo(point.x, point.y)
            }
        }

        val fillPath = Path().apply {
            val first = pointAt(0)
            moveTo(first.x, size.height)
            lineTo(first.x, first.y)
            for (index in 1 until values.size) {
                val point = pointAt(index)
                lineTo(point.x, point.y)
            }
            lineTo(size.width, size.height)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f))
            )
        )
        drawPath(
            path = linePath,
            color = color,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
