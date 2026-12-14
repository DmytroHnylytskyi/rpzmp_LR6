package ua.kpi.windpower.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.kpi.windpower.data.sensors.SensorReading
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Користувацький Compose-компонент візуалізації векторних сенсорів (ПЗ №20).
 *
 * Компонент суміщає три інформаційні шари:
 * - зовнішню шкалу компасного типу з поділками та позначеннями сторін світу;
 * - стрілку напрямку вітру, що обертається відповідно до модельованого флюгера;
 * - вектор відхилення пристрою за акселерометром і дугу кутової швидкості за
 *   гіроскопом.
 *
 * Усі переходи пом'якшені анімацією [animateFloatAsState], завдяки чому
 * компонент плавно реагує на зміну відліків із частотою оновлення сенсорів.
 * Колір, масштаб і набір видимих шарів задаються параметрами, що дає змогу
 * використовувати компонент у різних конфігураціях панелі.
 *
 * @param accelerometer Поточний відлік акселерометра.
 * @param gyroscope Поточний відлік гіроскопа.
 * @param windDirectionDeg Напрямок вітру в градусах.
 * @param windSpeed Швидкість вітру для підпису.
 * @param accent Основний колір шкали та вектора прискорення.
 * @param secondary Колір дуги кутової швидкості.
 * @param scale Масштаб вектора відхилення (0,5…2,0).
 * @param showAccelerometer Ознака показу вектора прискорення.
 * @param showGyroscope Ознака показу дуги гіроскопа.
 * @param showWindNeedle Ознака показу стрілки вітру.
 */
@Composable
fun SensorVectorDial(
    accelerometer: SensorReading?,
    gyroscope: SensorReading?,
    windDirectionDeg: Float,
    windSpeed: Double,
    accent: Color,
    secondary: Color,
    scale: Float,
    showAccelerometer: Boolean,
    showGyroscope: Boolean,
    showWindNeedle: Boolean,
    modifier: Modifier = Modifier
) {
    val axesX = accelerometer?.axes?.getOrNull(0)?.toFloat() ?: 0f
    val axesY = accelerometer?.axes?.getOrNull(1)?.toFloat() ?: 0f
    val gyroMagnitude = gyroscope?.value?.toFloat() ?: 0f

    val animatedX by animateFloatAsState(
        targetValue = axesX,
        animationSpec = tween(durationMillis = 180),
        label = "AccelerometerX"
    )
    val animatedY by animateFloatAsState(
        targetValue = axesY,
        animationSpec = tween(durationMillis = 180),
        label = "AccelerometerY"
    )
    val animatedGyro by animateFloatAsState(
        targetValue = gyroMagnitude,
        animationSpec = tween(durationMillis = 260),
        label = "GyroscopeMagnitude"
    )
    val animatedWind by animateFloatAsState(
        targetValue = windDirectionDeg,
        animationSpec = tween(durationMillis = 400),
        label = "WindDirection"
    )

    val labelMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = accent.copy(alpha = 0.8f)
    )
    // Кольори матеріальної теми зчитуються на етапі композиції:
    // у DrawScope звернення до MaterialTheme недоступне.
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - 14.dp.toPx()

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.12f),
                        surfaceColor.copy(alpha = 0.02f)
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            drawCircle(
                color = accent.copy(alpha = 0.35f),
                radius = radius,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )
            drawCircle(
                color = accent.copy(alpha = 0.15f),
                radius = radius * 0.66f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Поділки шкали: кожні 10°, довші — кожні 90°.
            repeat(36) { index ->
                val angle = Math.toRadians(index * 10.0)
                val isCardinal = index % 9 == 0
                val inner = radius * if (isCardinal) 0.86f else 0.92f
                val start = Offset(
                    x = center.x + (cos(angle) * inner).toFloat(),
                    y = center.y + (sin(angle) * inner).toFloat()
                )
                val end = Offset(
                    x = center.x + (cos(angle) * radius).toFloat(),
                    y = center.y + (sin(angle) * radius).toFloat()
                )
                drawLine(
                    color = accent.copy(alpha = if (isCardinal) 0.75f else 0.3f),
                    start = start,
                    end = end,
                    strokeWidth = if (isCardinal) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Позначення сторін світу.
            listOf("Пн" to -90.0, "Сх" to 0.0, "Пд" to 90.0, "Зх" to 180.0).forEach { (label, degrees) ->
                val angle = Math.toRadians(degrees)
                val layout = labelMeasurer.measure(AnnotatedString(label), style = labelStyle)
                val labelRadius = radius * 0.76f
                val position = Offset(
                    x = center.x + (cos(angle) * labelRadius).toFloat() - layout.size.width / 2f,
                    y = center.y + (sin(angle) * labelRadius).toFloat() - layout.size.height / 2f
                )
                drawText(layout, topLeft = position)
            }

            // Стрілка напрямку вітру.
            if (showWindNeedle) {
                rotate(degrees = animatedWind, pivot = center) {
                    val tip = Offset(center.x, center.y - radius * 0.58f)
                    drawLine(
                        color = secondary,
                        start = center,
                        end = tip,
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = secondary, radius = 6.dp.toPx(), center = tip)
                    drawCircle(
                        color = secondary.copy(alpha = 0.25f),
                        radius = 13.dp.toPx(),
                        center = tip
                    )
                }
            }

            // Дуга кутової швидкості гіроскопа.
            if (showGyroscope) {
                val sweep = (animatedGyro / GYROSCOPE_SCALE_MAX).coerceIn(0f, 1f) * 300f
                drawArc(
                    color = secondary.copy(alpha = 0.12f),
                    startAngle = -90f,
                    sweepAngle = 300f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius * 0.55f, center.y - radius * 0.55f),
                    size = androidx.compose.ui.geometry.Size(radius * 1.1f, radius * 1.1f),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(center.x - radius * 0.55f, center.y - radius * 0.55f),
                    size = androidx.compose.ui.geometry.Size(radius * 1.1f, radius * 1.1f),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Вектор відхилення пристрою за акселерометром.
            if (showAccelerometer) {
                val limit = radius * 0.46f * scale
                val target = Offset(
                    x = center.x + (animatedX / ACCELEROMETER_SCALE_MAX).coerceIn(-1f, 1f) * limit,
                    y = center.y + (animatedY / ACCELEROMETER_SCALE_MAX).coerceIn(-1f, 1f) * limit
                )
                drawLine(
                    color = accent,
                    start = center,
                    end = target,
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = accent.copy(alpha = 0.22f),
                    radius = 14.dp.toPx(),
                    center = target
                )
                drawCircle(color = accent, radius = 6.dp.toPx(), center = target)
            }

            drawCircle(
                color = surfaceColor,
                radius = 9.dp.toPx(),
                center = center
            )
            drawCircle(
                color = accent,
                radius = 9.dp.toPx(),
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        Text(
            text = "Вітер ${String.format(Locale.US, "%.1f", windSpeed)} м/с • " +
                "${animatedWind.toInt()}°",
            style = MaterialTheme.typography.labelSmall,
            color = onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
        )
    }
}

/** Граничне значення шкали акселерометра для нормалізації вектора, м/с². */
private const val ACCELEROMETER_SCALE_MAX = 20f

/** Граничне значення шкали гіроскопа для нормалізації дуги, рад/с. */
private const val GYROSCOPE_SCALE_MAX = 12f
