package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

enum class CoreVisualMode {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    SLEEP,
    ERROR
}

@Composable
fun ArcReactorCore(
    mode: CoreVisualMode,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    coreSize: Dp = 216.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "bela_core_orbit")

    val slowRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mode) {
                    CoreVisualMode.PROCESSING -> 2600
                    CoreVisualMode.LISTENING -> 4500
                    CoreVisualMode.SLEEP -> 24000
                    else -> 12000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "slow_rotation"
    )

    val reverseRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mode) {
                    CoreVisualMode.PROCESSING -> 1800
                    CoreVisualMode.LISTENING -> 3200
                    CoreVisualMode.SLEEP -> 18000
                    else -> 8500
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "reverse_rotation"
    )

    val breathing by infiniteTransition.animateFloat(
        initialValue = if (mode == CoreVisualMode.SLEEP) 0.84f else 0.88f,
        targetValue = if (mode == CoreVisualMode.SLEEP) 0.92f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (mode == CoreVisualMode.SLEEP) 2400 else 1400,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "core_breathing"
    )

    val reactiveAudio by animateFloatAsState(
        targetValue = if (mode == CoreVisualMode.LISTENING) audioLevel.coerceIn(0.1f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 350f),
        label = "audio_level"
    )

    val sleepViolet = Color(0xFF8B5CF6)
    val accentColor by animateColorAsState(
        targetValue = when (mode) {
            CoreVisualMode.IDLE -> MaterialTheme.colorScheme.primary
            CoreVisualMode.LISTENING -> MaterialTheme.colorScheme.primary
            CoreVisualMode.PROCESSING -> MaterialTheme.colorScheme.tertiary
            CoreVisualMode.SPEAKING -> MaterialTheme.colorScheme.secondary
            CoreVisualMode.SLEEP -> sleepViolet
            CoreVisualMode.ERROR -> MaterialTheme.colorScheme.error
        },
        animationSpec = tween(250),
        label = "core_accent"
    )

    val secondaryColor = if (mode == CoreVisualMode.SLEEP) sleepViolet.copy(alpha = 0.45f) else MaterialTheme.colorScheme.secondary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val interactionSource = remember { MutableInteractionSource() }

    val description = when (mode) {
        CoreVisualMode.LISTENING -> "Bela is listening. Tap to stop."
        CoreVisualMode.PROCESSING -> "Bela is processing your command."
        CoreVisualMode.SPEAKING -> "Bela is speaking. Tap to interrupt and listen."
        CoreVisualMode.SLEEP -> "Bela is in Sleep Mode. Tap to wake up or say Sleep mode off."
        else -> "Activate Bela voice command"
    }

    Box(
        modifier = modifier
            .size(coreSize)
            .clip(CircleShape)
            .semantics {
                contentDescription = description
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = accentColor),
                role = Role.Button,
                onClick = onClick
            )
            .testTag("jarvis_core_button"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(coreSize)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f
            val pulseScale = breathing + reactiveAudio * 0.14f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = (if (mode == CoreVisualMode.SLEEP) 0.18f else 0.28f) + reactiveAudio * 0.22f),
                        accentColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius * pulseScale
                ),
                radius = maxRadius * pulseScale,
                center = center
            )

            val tickRadius = maxRadius * 0.90f
            val tickCount = 36
            for (i in 0 until tickCount) {
                val angleRad = Math.toRadians((i * (360.0 / tickCount)) + slowRotation * 0.25)
                val isMajor = i % 3 == 0
                val innerR = tickRadius - if (isMajor) 10.dp.toPx() else 5.dp.toPx()
                val start = Offset(
                    center.x + (innerR * cos(angleRad)).toFloat(),
                    center.y + (innerR * sin(angleRad)).toFloat()
                )
                val end = Offset(
                    center.x + (tickRadius * cos(angleRad)).toFloat(),
                    center.y + (tickRadius * sin(angleRad)).toFloat()
                )
                drawLine(
                    color = accentColor.copy(alpha = if (isMajor) 0.55f else 0.22f),
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            rotate(degrees = slowRotation, pivot = center) {
                val arcRadius = maxRadius * 0.75f
                val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                val stroke = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                for (seg in 0..2) {
                    drawArc(
                        color = accentColor.copy(alpha = 0.85f),
                        startAngle = seg * 120f + 12f,
                        sweepAngle = 76f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = stroke
                    )
                }
            }

            rotate(degrees = reverseRotation, pivot = center) {
                val innerArcRadius = maxRadius * (0.58f + reactiveAudio * 0.06f)
                val topLeft = Offset(center.x - innerArcRadius, center.y - innerArcRadius)
                val arcSize = Size(innerArcRadius * 2f, innerArcRadius * 2f)
                val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                for (seg in 0..3) {
                    drawArc(
                        color = secondaryColor.copy(alpha = 0.8f),
                        startAngle = seg * 90f + 10f,
                        sweepAngle = 52f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke
                    )
                }
            }

            val coreDiscRadius = maxRadius * (0.40f + reactiveAudio * 0.05f)
            drawCircle(
                color = surfaceColor.copy(alpha = 0.92f),
                radius = coreDiscRadius,
                center = center
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.75f),
                radius = coreDiscRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = when (mode) {
                    CoreVisualMode.LISTENING -> Icons.Filled.GraphicEq
                    CoreVisualMode.PROCESSING -> Icons.Filled.Psychology
                    CoreVisualMode.SPEAKING -> Icons.Filled.GraphicEq
                    CoreVisualMode.SLEEP -> Icons.Filled.NightsStay
                    else -> Icons.Filled.Mic
                },
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(38.dp)
            )
        }
    }
}
