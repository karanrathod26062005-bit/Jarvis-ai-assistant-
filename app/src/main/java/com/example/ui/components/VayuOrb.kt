package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CyanArc
import com.example.ui.theme.EmeraldPulse
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
}

@Composable
fun VayuOrb(
    orbState: OrbState,
    rmsLevel: Float,
    orbSize: Dp = 180.dp,
    onClick: () -> Unit,
) {
    val infinite = rememberInfiniteTransition(label = "vayu_orb_transition")

    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.THINKING -> 1800
                    OrbState.LISTENING -> 3200
                    OrbState.SPEAKING -> 4200
                    OrbState.IDLE -> 11000
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_rotation",
    )

    val breathe by infinite.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.IDLE -> 2400
                    OrbState.SPEAKING -> 580
                    else -> 720
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb_breathe",
    )

    val pulseRing by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.LISTENING -> 1100
                    OrbState.SPEAKING -> 1300
                    OrbState.THINKING -> 1500
                    OrbState.IDLE -> 2800
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_shockwave",
    )

    val smoothRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 80),
        label = "orb_rms",
    )

    val ringColor = when (orbState) {
        OrbState.LISTENING -> EmeraldPulse
        OrbState.THINKING -> AmberGold
        OrbState.SPEAKING -> CyanArc
        OrbState.IDLE -> CyanArc
    }

    val secondaryColor = when (orbState) {
        OrbState.LISTENING -> CyanArc
        OrbState.THINKING -> Color(0xFFFFD166)
        OrbState.SPEAKING -> EmeraldPulse
        OrbState.IDLE -> AmberGold
    }

    val accessibilityLabel = when (orbState) {
        OrbState.IDLE -> "Tap to speak to Vayu AI"
        OrbState.LISTENING -> "Listening, tap to stop and send"
        OrbState.THINKING -> "Vayu is analyzing your voice"
        OrbState.SPEAKING -> "Vayu is speaking, tap to stop"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(orbSize)
            .semantics { contentDescription = accessibilityLabel }
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, color = ringColor),
                onClick = onClick,
            )
            .testTag("vayu_orb_button"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            // Deep radiant reactor bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = if (orbState == OrbState.IDLE) 0.30f else 0.52f),
                        ringColor.copy(alpha = if (orbState == OrbState.IDLE) 0.09f else 0.20f),
                        ringColor.copy(alpha = 0f),
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )

            // Expanding voice shockwave ring
            val waveRadius = radius * (0.62f + pulseRing * 0.36f + (if (orbState == OrbState.LISTENING) smoothRms * 0.06f else 0f))
            val waveAlpha = (1f - pulseRing) * if (orbState == OrbState.IDLE) 0.22f else 0.55f
            drawCircle(
                color = ringColor.copy(alpha = waveAlpha),
                radius = waveRadius.coerceAtMost(radius * 0.99f),
                center = center,
                style = Stroke(width = if (orbState == OrbState.IDLE) 2f else 3.2f),
            )

            // 48-tick tactical HUD dial around outer edge
            val tickCount = 48
            val tickInner = radius * 0.91f
            val tickOuter = radius * 0.965f
            for (i in 0 until tickCount) {
                val angleRad = ((i * (360f / tickCount)) + rotation * 0.12f) * PI / 180.0
                val isMajor = i % 4 == 0
                val startR = if (isMajor) tickInner - (radius * 0.024f) else tickInner
                drawLine(
                    color = if (isMajor) ringColor.copy(alpha = 0.78f) else ringColor.copy(alpha = 0.22f),
                    start = Offset(
                        center.x + (startR * cos(angleRad)).toFloat(),
                        center.y + (startR * sin(angleRad)).toFloat(),
                    ),
                    end = Offset(
                        center.x + (tickOuter * cos(angleRad)).toFloat(),
                        center.y + (tickOuter * sin(angleRad)).toFloat(),
                    ),
                    strokeWidth = if (isMajor) 2.8f else 1.4f,
                    cap = StrokeCap.Round,
                )
            }

            // Bold outer rotating arc segments
            val outerStroke = radius * 0.05f
            val outerRadius = radius * 0.845f
            val arcTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
            val arcSize = Size(outerRadius * 2f, outerRadius * 2f)

            drawArc(
                color = ringColor.copy(alpha = 0.92f),
                startAngle = rotation,
                sweepAngle = 82f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = outerStroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = secondaryColor.copy(alpha = if (orbState == OrbState.THINKING) 0.95f else 0.58f),
                startAngle = rotation + 132f,
                sweepAngle = 60f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = outerStroke * 0.9f, cap = StrokeCap.Round),
            )
            drawArc(
                color = ringColor.copy(alpha = 0.65f),
                startAngle = rotation + 235f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = outerStroke, cap = StrokeCap.Round),
            )

            // Counter-rotating inner precision segmented ring
            val innerRadius = radius * 0.745f
            val innerTopLeft = Offset(center.x - innerRadius, center.y - innerRadius)
            val innerSize = Size(innerRadius * 2f, innerRadius * 2f)
            drawArc(
                color = ringColor.copy(alpha = 0.45f),
                startAngle = -rotation * 1.45f,
                sweepAngle = 128f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = outerStroke * 0.55f, cap = StrokeCap.Round),
            )
            drawArc(
                color = secondaryColor.copy(alpha = 0.40f),
                startAngle = -rotation * 1.45f + 175f,
                sweepAngle = 115f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = outerStroke * 0.55f, cap = StrokeCap.Round),
            )

            // Subtle voice-reactive core halo ring
            if (orbState == OrbState.LISTENING && smoothRms > 0.05f) {
                drawCircle(
                    color = EmeraldPulse.copy(alpha = (0.28f + smoothRms * 0.5f).coerceAtMost(0.85f)),
                    radius = radius * (0.64f + smoothRms * 0.08f),
                    center = center,
                    style = Stroke(width = 4f),
                )
            }
        }

        // Core crystal sphere with luminous metallic ring
        val coreScale = breathe * (if (orbState == OrbState.LISTENING) 1f + smoothRms * 0.14f else 1f)
        Image(
            painter = painterResource(id = R.drawable.img_vayu_core_orb_1797698245718),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(orbSize * 0.62f)
                .scale(coreScale)
                .clip(CircleShape)
                .border(
                    width = if (orbState == OrbState.IDLE) 2.dp else 2.5.dp,
                    brush = Brush.linearGradient(
                        listOf(ringColor, secondaryColor)
                    ),
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
fun AudioWaveformBars(
    orbState: OrbState,
    rmsLevel: Float,
    modifier: Modifier = Modifier,
) {
    val active = orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING || orbState == OrbState.THINKING
    val infinite = rememberInfiniteTransition(label = "waveform_bars")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (orbState == OrbState.SPEAKING) 760 else 950, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "waveform_phase",
    )

    val barBrush = when (orbState) {
        OrbState.LISTENING -> Brush.verticalGradient(listOf(CyanArc, EmeraldPulse))
        OrbState.THINKING -> Brush.verticalGradient(listOf(Color(0xFFFFE599), AmberGold))
        OrbState.SPEAKING -> Brush.verticalGradient(listOf(EmeraldPulse, CyanArc))
        OrbState.IDLE -> Brush.verticalGradient(listOf(CyanArc.copy(alpha = 0.48f), CyanArc.copy(alpha = 0.18f)))
    }

    val barCount = 15
    Row(
        modifier = modifier.height(30.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until barCount) {
            val mid = (barCount - 1) / 2f
            val centerWeight = 1f - (abs(i - mid) / mid) * 0.55f
            val targetFraction = if (!active) {
                0.18f + centerWeight * 0.18f
            } else {
                val wave = ((sin(phase + i * 0.72f) + 1f) * 0.5f)
                val harmonic = ((cos(phase * 1.4f - i * 0.55f) + 1f) * 0.5f)
                val energy = when (orbState) {
                    OrbState.LISTENING -> 0.20f + (rmsLevel * 0.85f).coerceAtLeast(0.24f) * (0.65f * wave + 0.35f * harmonic)
                    OrbState.SPEAKING -> 0.25f + 0.75f * (0.6f * wave + 0.4f * harmonic)
                    OrbState.THINKING -> 0.22f + 0.48f * wave
                    OrbState.IDLE -> 0.18f
                }
                (energy * centerWeight).coerceIn(0.16f, 1f)
            }
            val heightDp = (5f + targetFraction * 25f).dp
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(heightDp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barBrush),
            )
        }
    }
}
