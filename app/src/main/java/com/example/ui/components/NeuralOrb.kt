package com.example.ui.components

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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.OrbPhase
import com.example.ui.theme.BioEmerald
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.MayraIris

@Composable
fun NeuralOrb(
    phase: OrbPhase,
    rmsLevel: Float,
    modifier: Modifier = Modifier,
    orbSize: Dp = 128.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb_transition")

    val rotationSpeedMs = when (phase) {
        OrbPhase.IDLE -> 9000
        OrbPhase.LISTENING -> 3200
        OrbPhase.THINKING -> 1600
        OrbPhase.EXECUTING -> 2000
        OrbPhase.SPEAKING -> 2800
    }

    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = rotationSpeedMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )

    val breathScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath_scale"
    )

    val animatedRms by animateFloatAsState(
        targetValue = if (phase == OrbPhase.LISTENING) rmsLevel else 0f,
        animationSpec = spring(stiffness = 400f),
        label = "rms_pulse"
    )

    val accentColor = when (phase) {
        OrbPhase.IDLE -> JarvisCyan
        OrbPhase.LISTENING -> JarvisCyan
        OrbPhase.THINKING -> MayraIris
        OrbPhase.EXECUTING -> BioEmerald
        OrbPhase.SPEAKING -> Color(0xFF38BDF8)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(orbSize),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = (size.minDimension / 2f) * 0.72f
                val pulseBonus = (animatedRms * 14.dp.toPx()) + ((breathScale - 1f) * 8.dp.toPx())

                // Ambient glow radial gradient
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.30f),
                            MayraIris.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = size.minDimension / 2f
                    ),
                    radius = size.minDimension / 2f,
                    center = center
                )

                // Outer segmented HUD ring
                val outerRadius = (baseRadius + pulseBonus).coerceAtMost(size.minDimension * 0.48f)
                drawArc(
                    color = accentColor.copy(alpha = 0.85f),
                    startAngle = sweepAngle,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
                    size = Size(outerRadius * 2f, outerRadius * 2f),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = MayraIris.copy(alpha = 0.75f),
                    startAngle = sweepAngle + 180f,
                    sweepAngle = 95f,
                    useCenter = false,
                    topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
                    size = Size(outerRadius * 2f, outerRadius * 2f),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )

                // Inner counter-rotating ring
                val innerRadius = outerRadius * 0.82f
                drawArc(
                    color = accentColor.copy(alpha = 0.45f),
                    startAngle = -sweepAngle * 1.4f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(center.x - innerRadius, center.y - innerRadius),
                    size = Size(innerRadius * 2f, innerRadius * 2f),
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            Image(
                painter = painterResource(id = R.drawable.img_mayra_orb_hero),
                contentDescription = "Mayra AI neural core orb",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(orbSize * 0.58f)
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(listOf(accentColor, MayraIris)),
                        shape = CircleShape
                    )
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Surface(
            color = accentColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(50),
            border = androidx.compose.foundation.BorderStroke(
                width = 1.dp,
                color = accentColor.copy(alpha = 0.45f)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "MAYRA // ${phase.statusLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor
                )
            }
        }
    }
}
