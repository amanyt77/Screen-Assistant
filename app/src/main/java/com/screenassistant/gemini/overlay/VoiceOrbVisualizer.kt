package com.screenassistant.gemini.overlay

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.screenassistant.gemini.ui.theme.AmberWarning
import com.screenassistant.gemini.ui.theme.BrightCyan
import com.screenassistant.gemini.ui.theme.DimSlate
import com.screenassistant.gemini.ui.theme.ElectricCyan
import com.screenassistant.gemini.ui.theme.IndigoAccent
import com.screenassistant.gemini.ui.theme.LuminousBlue
import com.screenassistant.gemini.ui.theme.RoseError
import com.screenassistant.gemini.voice.AssistantVoiceState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Custom Canvas animated AI Voice Orb & audio-reactive waveform visualization.
 * - Pre-allocates reusable Path and FloatArray buffers to avoid per-frame GC allocations.
 * - Pauses infinite transitions when muted to save CPU and battery.
 */
@Composable
fun VoiceOrbVisualizer(
    voiceState: AssistantVoiceState,
    micAmplitude: Float,
    outputAmplitude: Float,
    modifier: Modifier = Modifier
) {
    val isMuted = voiceState == AssistantVoiceState.MUTED

    val breathe: Float
    val orbitAngle: Float
    val wavePhase: Float

    if (isMuted) {
        // Freeze continuous clock ticks while muted for minimal battery draw
        breathe = 0.5f
        orbitAngle = 0f
        wavePhase = 0f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "orb_transition")
        breathe = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breathe"
        ).value
        orbitAngle = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbit"
        ).value
        wavePhase = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave"
        ).value
    }

    val activeAmplitudeTarget = when (voiceState) {
        AssistantVoiceState.LISTENING -> (0.14f + micAmplitude * 0.86f).coerceIn(0.14f, 1f)
        AssistantVoiceState.SPEAKING -> (0.28f + outputAmplitude * 0.72f).coerceIn(0.28f, 1f)
        AssistantVoiceState.PROCESSING -> 0.42f
        AssistantVoiceState.CONNECTING, AssistantVoiceState.RECONNECTING -> 0.30f
        AssistantVoiceState.IDLE -> 0.12f
        AssistantVoiceState.MUTED -> 0.03f
        AssistantVoiceState.ERROR -> 0.18f
    }

    val smoothAmplitude by animateFloatAsState(
        targetValue = activeAmplitudeTarget,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 320f),
        label = "amp"
    )

    val primaryGlow by animateColorAsState(
        targetValue = when (voiceState) {
            AssistantVoiceState.LISTENING -> ElectricCyan
            AssistantVoiceState.PROCESSING -> IndigoAccent
            AssistantVoiceState.SPEAKING -> BrightCyan
            AssistantVoiceState.CONNECTING, AssistantVoiceState.RECONNECTING -> LuminousBlue
            AssistantVoiceState.MUTED -> DimSlate
            AssistantVoiceState.ERROR -> RoseError
            AssistantVoiceState.IDLE -> LuminousBlue
        },
        animationSpec = tween(350),
        label = "primary_glow"
    )

    val secondaryGlow by animateColorAsState(
        targetValue = when (voiceState) {
            AssistantVoiceState.LISTENING -> LuminousBlue
            AssistantVoiceState.PROCESSING -> ElectricCyan
            AssistantVoiceState.SPEAKING -> ElectricCyan
            AssistantVoiceState.CONNECTING, AssistantVoiceState.RECONNECTING -> ElectricCyan
            AssistantVoiceState.MUTED -> Color(0xFF334155)
            AssistantVoiceState.ERROR -> AmberWarning
            AssistantVoiceState.IDLE -> ElectricCyan
        },
        animationSpec = tween(350),
        label = "secondary_glow"
    )

    // Pre-allocated drawing primitives to keep 60fps Canvas drawing allocation-free
    val starPath = remember { Path() }
    val ringRadii = remember { FloatArray(3) }
    val strokePrimaryRing = remember { Stroke(width = 2.2f) }
    val strokeSecondaryRing = remember { Stroke(width = 1.3f) }
    val strokePrimaryArc = remember { Stroke(width = 3.2f, cap = StrokeCap.Round) }
    val strokeSecondaryArc = remember { Stroke(width = 2.0f, cap = StrokeCap.Round) }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(168.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = size.minDimension / 2f
                val activityFactor = if (isMuted) 0.2f else 1f
                val breatheScale = 1f + (breathe - 0.5f) * 0.08f * activityFactor
                val dynamicBoost = smoothAmplitude * 14f
                val coreRadius = (maxRadius * 0.36f * breatheScale) + dynamicBoost * 0.45f

                // 1. Atmospheric outer bloom
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = (0.34f + smoothAmplitude * 0.26f) * activityFactor),
                            secondaryGlow.copy(alpha = 0.12f * activityFactor),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxRadius * (0.94f + smoothAmplitude * 0.08f)
                    ),
                    radius = maxRadius,
                    center = center
                )

                // 2. Concentric subtle rings (reusing pre-allocated FloatArray)
                ringRadii[0] = maxRadius * 0.55f + dynamicBoost * 0.45f
                ringRadii[1] = maxRadius * 0.72f + dynamicBoost * 0.65f
                ringRadii[2] = maxRadius * 0.88f + dynamicBoost * 0.35f

                for (idx in 0 until 3) {
                    val radius = ringRadii[idx]
                    val ringAlpha = when (voiceState) {
                        AssistantVoiceState.MUTED -> 0.14f - idx * 0.03f
                        AssistantVoiceState.SPEAKING -> 0.42f - idx * 0.10f
                        AssistantVoiceState.PROCESSING -> 0.38f - idx * 0.08f
                        else -> 0.30f - idx * 0.07f
                    }.coerceAtLeast(0.06f)

                    drawCircle(
                        color = if (idx % 2 == 0) primaryGlow.copy(alpha = ringAlpha)
                        else secondaryGlow.copy(alpha = ringAlpha),
                        radius = radius.coerceAtMost(maxRadius * 0.96f),
                        center = center,
                        style = if (idx == 0) strokePrimaryRing else strokeSecondaryRing
                    )
                }

                // 3. Rotating active arcs
                if (!isMuted) {
                    val arcSpeed = when (voiceState) {
                        AssistantVoiceState.PROCESSING -> 2.4f
                        AssistantVoiceState.CONNECTING, AssistantVoiceState.RECONNECTING -> 1.8f
                        AssistantVoiceState.SPEAKING -> 1.4f
                        else -> 0.85f
                    }
                    val arcRadius1 = maxRadius * 0.62f + dynamicBoost * 0.35f
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                primaryGlow.copy(alpha = 0.85f),
                                BrightCyan.copy(alpha = 0.95f),
                                Color.Transparent
                            ),
                            center = center
                        ),
                        startAngle = (orbitAngle * arcSpeed) % 360f,
                        sweepAngle = if (voiceState == AssistantVoiceState.PROCESSING) 130f else 85f,
                        useCenter = false,
                        topLeft = Offset(center.x - arcRadius1, center.y - arcRadius1),
                        size = Size(arcRadius1 * 2f, arcRadius1 * 2f),
                        style = strokePrimaryArc
                    )

                    val arcRadius2 = maxRadius * 0.78f
                    drawArc(
                        color = secondaryGlow.copy(alpha = 0.62f),
                        startAngle = (360f - (orbitAngle * arcSpeed * 0.75f) % 360f),
                        sweepAngle = 70f,
                        useCenter = false,
                        topLeft = Offset(center.x - arcRadius2, center.y - arcRadius2),
                        size = Size(arcRadius2 * 2f, arcRadius2 * 2f),
                        style = strokeSecondaryArc
                    )
                }

                // 4. Lightweight orbiting particles
                val particleCount = if (isMuted) 4 else 12
                for (i in 0 until particleCount) {
                    val baseAngleRad = Math.toRadians(
                        (i * (360.0 / particleCount)) + orbitAngle * (if (i % 2 == 0) 0.55 else -0.4)
                    )
                    val orbitDist = maxRadius * (0.58f + (i % 3) * 0.12f) +
                        sin(wavePhase + i.toFloat()) * (4f + smoothAmplitude * 8f)
                    val px = center.x + (cos(baseAngleRad) * orbitDist).toFloat()
                    val py = center.y + (sin(baseAngleRad) * orbitDist).toFloat()
                    val dotAlpha = (0.35f + 0.5f * ((sin(wavePhase + i) + 1f) / 2f)) * activityFactor
                    val dotRadius = if (i % 3 == 0) 3.4f else 2.1f
                    drawCircle(
                        color = if (i % 2 == 0) BrightCyan.copy(alpha = dotAlpha)
                        else primaryGlow.copy(alpha = dotAlpha),
                        radius = dotRadius,
                        center = Offset(px, py)
                    )
                }

                // 5. Glowing circular AI core orb
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            if (isMuted) Color(0xFF475569) else Color(0xFFE0F7FF),
                            primaryGlow,
                            secondaryGlow.copy(alpha = 0.92f),
                            Color(0xFF0A1628)
                        ),
                        center = Offset(center.x - coreRadius * 0.18f, center.y - coreRadius * 0.18f),
                        radius = coreRadius * 1.15f
                    ),
                    radius = coreRadius,
                    center = center
                )

                // 6. Crisp geometric inner 4-point star emblem (reusing pre-allocated Path)
                if (!isMuted) {
                    val starSize = coreRadius * (0.48f + smoothAmplitude * 0.14f)
                    val inner = starSize * 0.28f
                    starPath.reset()
                    starPath.moveTo(center.x, center.y - starSize)
                    starPath.lineTo(center.x + inner, center.y - inner)
                    starPath.lineTo(center.x + starSize, center.y)
                    starPath.lineTo(center.x + inner, center.y + inner)
                    starPath.lineTo(center.x, center.y + starSize)
                    starPath.lineTo(center.x - inner, center.y + inner)
                    starPath.lineTo(center.x - starSize, center.y)
                    starPath.lineTo(center.x - inner, center.y - inner)
                    starPath.close()
                    drawPath(
                        path = starPath,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                }
            }

            if (isMuted) {
                Icon(
                    imageVector = Icons.Rounded.MicOff,
                    contentDescription = "Microphone muted",
                    tint = Color(0xFFE2E8F0),
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        AudioWaveformStrip(
            voiceState = voiceState,
            amplitude = smoothAmplitude,
            phase = wavePhase,
            primaryColor = primaryGlow,
            secondaryColor = secondaryGlow,
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .height(34.dp)
        )
    }
}

@Composable
private fun AudioWaveformStrip(
    voiceState: AssistantVoiceState,
    amplitude: Float,
    phase: Float,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val barCount = 29
        val spacing = size.width / barCount
        val midY = size.height / 2f
        val maxHalfHeight = size.height * 0.44f
        val strokePx = 3.2.dp.toPx().coerceAtMost(spacing * 0.48f)

        for (i in 0 until barCount) {
            val normalizedPos = (i.toFloat() / (barCount - 1)) * 2f - 1f
            val envelope = (1f - normalizedPos * normalizedPos).coerceIn(0.12f, 1f)

            val heightFraction = when (voiceState) {
                AssistantVoiceState.MUTED -> 0.08f
                AssistantVoiceState.IDLE -> 0.14f + 0.08f * ((sin(phase + i * 0.45f) + 1f) / 2f)
                AssistantVoiceState.PROCESSING -> {
                    val ripple = (sin(phase * 1.6f - i * 0.42f) + 1f) / 2f
                    0.18f + ripple * 0.55f * envelope
                }
                AssistantVoiceState.SPEAKING -> {
                    val w1 = (sin(phase * 2.1f + i * 0.55f) + 1f) / 2f
                    val w2 = (cos(phase * 1.4f - i * 0.35f) + 1f) / 2f
                    (0.16f + (w1 * 0.6f + w2 * 0.4f) * amplitude * 0.95f) * envelope
                }
                AssistantVoiceState.LISTENING -> {
                    val w = (sin(phase * 1.8f + i * 0.62f) + 1f) / 2f
                    (0.14f + w * amplitude * 0.95f) * envelope
                }
                else -> (0.14f + 0.28f * ((sin(phase + i * 0.5f) + 1f) / 2f)) * envelope
            }

            val halfBar = (maxHalfHeight * heightFraction).coerceAtLeast(2.2f)
            val x = spacing * i + spacing / 2f
            val color = if (i % 2 == 0) primaryColor else secondaryColor
            val alpha = if (voiceState == AssistantVoiceState.MUTED) 0.25f else (0.45f + 0.55f * envelope)

            drawLine(
                color = color.copy(alpha = alpha),
                start = Offset(x, midY - halfBar),
                end = Offset(x, midY + halfBar),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
    }
}
