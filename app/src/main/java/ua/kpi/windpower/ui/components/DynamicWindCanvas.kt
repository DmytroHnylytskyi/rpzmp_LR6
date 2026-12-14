package ua.kpi.windpower.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ua.kpi.windpower.data.visuals.AnimationProfile
import ua.kpi.windpower.data.visuals.CoupledWindSnapshot
import ua.kpi.windpower.data.visuals.OperatingRegime
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.StormAlert
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Радіальний анімований індикатор стану ВЕС на Compose Canvas (ПЗ №21).
 *
 * Поєднує кілька типів анімацій Compose:
 * - `animateFloatAsState` для плавної дуги потужності, дуги швидкості вітру та зміщення маркера нахилу;
 * - `animateColorAsState` для плавного переходу кольору режиму (штиль / генерація / шторм);
 * - `rememberInfiniteTransition` для безперервної анімації індикатора повітряного потоку.
 */
@Composable
fun DynamicPowerWindGauge(
    snapshot: CoupledWindSnapshot,
    profile: AnimationProfile,
    modifier: Modifier = Modifier
) {
    val floatSpec = if (profile == AnimationProfile.SPRING) {
        spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
    } else {
        tween<Float>(durationMillis = 650, easing = FastOutSlowInEasing)
    }

    val powerFraction by animateFloatAsState(
        targetValue = (snapshot.parkPowerMw / snapshot.ratedPowerMw).toFloat().coerceIn(0f, 1f),
        animationSpec = floatSpec,
        label = "PowerArcFraction"
    )
    val windFraction by animateFloatAsState(
        targetValue = (snapshot.windSpeedMps / 30.0).toFloat().coerceIn(0f, 1f),
        animationSpec = floatSpec,
        label = "WindArcFraction"
    )
    val tiltXAnim by animateFloatAsState(
        targetValue = (snapshot.tiltX / 10f).coerceIn(-1f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy),
        label = "TiltXBubble"
    )
    val tiltYAnim by animateFloatAsState(
        targetValue = (snapshot.tiltY / 10f).coerceIn(-1f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy),
        label = "TiltYBubble"
    )

    val regimeColor by animateColorAsState(
        targetValue = when (snapshot.regime) {
            OperatingRegime.CALM -> AmberWarning
            OperatingRegime.OPTIMAL -> EmeraldLight
            OperatingRegime.PEAK -> CyanAccent
            OperatingRegime.STORM -> StormAlert
        },
        animationSpec = tween(450),
        label = "RegimeGaugeColor"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "WindFlowOrbit")
    val flowPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "FlowOrbitAngle"
    )

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier.size(220.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(220.dp)) {
            val outerStroke = 16.dp.toPx()
            val innerStroke = 9.dp.toPx()
            val padOuter = outerStroke / 2f + 6.dp.toPx()
            val outerSize = Size(size.width - padOuter * 2, size.height - padOuter * 2)
            val outerTopLeft = Offset(padOuter, padOuter)

            // Фонова дуга потужності (240 градусів)
            drawArc(
                color = trackColor,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = outerTopLeft,
                size = outerSize,
                style = Stroke(width = outerStroke, cap = StrokeCap.Round)
            )
            // Анімована дуга поточної потужності парку
            drawArc(
                color = regimeColor,
                startAngle = 150f,
                sweepAngle = 240f * powerFraction,
                useCenter = false,
                topLeft = outerTopLeft,
                size = outerSize,
                style = Stroke(width = outerStroke, cap = StrokeCap.Round)
            )

            // Внутрішня дуга швидкості вітру
            val padInner = padOuter + outerStroke + 8.dp.toPx()
            val innerSize = Size(size.width - padInner * 2, size.height - padInner * 2)
            val innerTopLeft = Offset(padInner, padInner)
            drawArc(
                color = trackColor.copy(alpha = 0.65f),
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = innerStroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = CyanAccent,
                startAngle = 150f,
                sweepAngle = 240f * windFraction,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = innerStroke, cap = StrokeCap.Round)
            )

            // Орбітальна хвиля повітряного потоку (infiniteTransition)
            val center = Offset(size.width / 2f, size.height / 2f)
            val orbitRadius = (innerSize.width / 2f) - 12.dp.toPx()
            if (snapshot.windSpeedMps >= 1.0) {
                val rad = (flowPhase * PI / 180.0)
                val dotPos = Offset(
                    x = center.x + (orbitRadius * cos(rad)).toFloat(),
                    y = center.y + (orbitRadius * sin(rad)).toFloat()
                )
                drawCircle(
                    color = regimeColor.copy(alpha = 0.8f),
                    radius = 4.dp.toPx(),
                    center = dotPos
                )
            }

            // Індикатор нахилу пристрою за даними акселерометра
            val maxBubbleOffset = 18.dp.toPx()
            val bubbleCenter = Offset(
                x = center.x - tiltXAnim * maxBubbleOffset,
                y = center.y + tiltYAnim * maxBubbleOffset + 48.dp.toPx()
            )
            drawCircle(
                color = onSurfaceVariant.copy(alpha = 0.25f),
                radius = 12.dp.toPx(),
                center = Offset(center.x, center.y + 48.dp.toPx()),
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = CyanAccent,
                radius = 4.5.dp.toPx(),
                center = bubbleCenter
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = String.format(Locale.US, "%.2f", snapshot.parkPowerMw),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = onSurface
            )
            Text(
                text = "МВт із ${String.format(Locale.US, "%.1f", snapshot.ratedPowerMw)}",
                style = MaterialTheme.typography.labelMedium,
                color = onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Вітер ${String.format(Locale.US, "%.1f", snapshot.windSpeedMps)} м/с",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = CyanAccent
            )
            Spacer(modifier = Modifier.height(40.dp))
            Text(
                text = "нахил",
                fontSize = 9.sp,
                color = onSurfaceVariant
            )
        }
    }
}

/**
 * Інтерактивний анімований індикатор параметра ВЕС (ПЗ №21).
 *
 * Реалізує:
 * - `animateFloatAsState` для ширини прогрес-шкали;
 * - `animateColorAsState` для семантичного кольорового кодування;
 * - `animateDpAsState` для товщини рамки при розкритті;
 * - `Animatable` для пружинного імпульсу при натисканні;
 * - `Modifier.animateContentSize()` для плавного розгортання аналітичної картки.
 */
@Composable
fun InteractiveAnimatedMetricBar(
    title: String,
    formattedValue: String,
    fraction: Float,
    accentColor: Color,
    trendText: String,
    detailNote: String,
    isExpanded: Boolean,
    profile: AnimationProfile,
    onToggleExpand: () -> Unit,
    onDecrement: (() -> Unit)? = null,
    onIncrement: (() -> Unit)? = null,
    testTagPrefix: String
) {
    val floatSpec = if (profile == AnimationProfile.SPRING) {
        spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
    } else {
        tween<Float>(durationMillis = 600, easing = FastOutSlowInEasing)
    }

    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = floatSpec,
        label = "${testTagPrefix}_bar"
    )
    val animatedColor by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(400),
        label = "${testTagPrefix}_color"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isExpanded) 1.5.dp else 0.75.dp,
        animationSpec = tween(250),
        label = "${testTagPrefix}_border"
    )

    val pulseScale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(formattedValue) {
        pulseScale.snapTo(1.02f)
        pulseScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .scale(pulseScale.value)
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            .testTag("metric_card_$testTagPrefix")
            .clickable {
                scope.launch {
                    pulseScale.animateTo(0.985f, tween(70))
                    pulseScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                }
                onToggleExpand()
            },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = borderWidth,
            color = if (isExpanded) animatedColor.copy(alpha = 0.75f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(animatedColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = formattedValue,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = animatedColor,
                    modifier = Modifier.testTag("metric_value_$testTagPrefix")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Анімована шкала з плавним заповненням
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction.coerceAtLeast(0.02f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(animatedColor)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = trendText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (isExpanded) "Згорнути ▲" else "Деталі ▼",
                    style = MaterialTheme.typography.labelSmall,
                    color = animatedColor
                )
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = detailNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onDecrement != null && onIncrement != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onDecrement,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_dec_$testTagPrefix")
                        ) {
                            Text("− Зменшити")
                        }
                        FilledTonalButton(
                            onClick = onIncrement,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_inc_$testTagPrefix")
                        ) {
                            Text("+ Збільшити")
                        }
                    }
                }
            }
        }
    }
}
