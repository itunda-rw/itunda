package rw.itunda.iris

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

internal enum class IrisCharacterState(val message: String) {
    IDLE("I'm here. Tell me what you need."),
    LISTENING("I'm listening."),
    THINKING("Let me think about that."),
    WORKING("I'm working on it."),
    RESPONDING("Here's what I found.")
}

/**
 * Iris's persistent visual presence. This is a simple, lightweight Compose-drawn
 * character so it works offline and does not depend on downloaded artwork.
 */
@Composable
internal fun IrisCharacter(
    state: IrisCharacterState,
    modifier: Modifier = Modifier,
) {
    val motion = rememberInfiniteTransition(label = "iris_character")
    val breathe by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathing",
    )
    val orbit by motion.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == IrisCharacterState.WORKING || state == IrisCharacterState.THINKING) 5200 else 14000,
                easing = FastOutSlowInEasing,
            ),
        ),
        label = "orbit",
    )
    val pulse = 1f + breathe * if (state == IrisCharacterState.LISTENING) 0.055f else 0.025f
    val accent = when (state) {
        IrisCharacterState.LISTENING -> Color(0xFF63D9D1)
        IrisCharacterState.THINKING -> Color(0xFF9B91FF)
        IrisCharacterState.WORKING -> Color(0xFF8F89FF)
        IrisCharacterState.RESPONDING -> Color(0xFFFFB86B)
        IrisCharacterState.IDLE -> Color(0xFF8F89FF)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(184.dp)
                .padding(horizontal = 24.dp),
        ) {
            val cx = size.width / 2f
            val cy = size.height * 0.49f
            val unit = size.minDimension / 190f
            val radius = 48f * unit * pulse

            // Soft stage glow keeps the character visually present without a heavy panel.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.25f), accent.copy(alpha = 0.08f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = 100f * unit,
                ),
                radius = 100f * unit,
                center = Offset(cx, cy),
            )

            // Two orbit rings create a subtle living / holographic silhouette.
            rotate(orbit, pivot = Offset(cx, cy)) {
                drawOval(
                    color = accent.copy(alpha = 0.42f),
                    topLeft = Offset(cx - 67f * unit, cy - 29f * unit),
                    size = Size(134f * unit, 58f * unit),
                    style = Stroke(width = 1.5f * unit),
                )
            }
            rotate(-orbit * 0.62f, pivot = Offset(cx, cy)) {
                drawOval(
                    color = Color.White.copy(alpha = 0.48f),
                    topLeft = Offset(cx - 58f * unit, cy - 38f * unit),
                    size = Size(116f * unit, 76f * unit),
                    style = Stroke(width = 1f * unit),
                )
            }

            // Main character body.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFF7FFFF), accent.copy(alpha = 0.96f), Color(0xFF5147B9)),
                    center = Offset(cx - 17f * unit, cy - 20f * unit),
                    radius = 76f * unit,
                ),
                radius = radius,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.62f),
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = 2f * unit),
            )

            // Face: friendly eyes with expression changes by state.
            val eyeY = cy - 5f * unit
            val eyeSpacing = 17f * unit
            val eyeRadius = if (state == IrisCharacterState.THINKING) 3.4f else 4.5f
            if (state == IrisCharacterState.THINKING) {
                drawLine(Color(0xFF332D70), Offset(cx - eyeSpacing - 4f * unit, eyeY), Offset(cx - eyeSpacing + 4f * unit, eyeY - 2f * unit), 2.5f * unit, cap = StrokeCap.Round)
                drawCircle(Color(0xFF332D70), eyeRadius, Offset(cx + eyeSpacing, eyeY))
            } else {
                drawCircle(Color(0xFF332D70), eyeRadius, Offset(cx - eyeSpacing, eyeY))
                drawCircle(Color(0xFF332D70), eyeRadius, Offset(cx + eyeSpacing, eyeY))
                drawCircle(Color.White.copy(alpha = 0.9f), 1.3f * unit, Offset(cx - eyeSpacing - 1f * unit, eyeY - 1.5f * unit))
                drawCircle(Color.White.copy(alpha = 0.9f), 1.3f * unit, Offset(cx + eyeSpacing - 1f * unit, eyeY - 1.5f * unit))
            }

            // Small expressive mouth; speaking/working opens slightly.
            val mouthWidth = if (state == IrisCharacterState.RESPONDING || state == IrisCharacterState.WORKING) 13f else 10f
            val mouthTop = cy + 13f * unit
            drawArc(
                color = Color(0xFF51418B),
                startAngle = 15f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(cx - mouthWidth * unit / 2f, mouthTop - 4f * unit),
                size = Size(mouthWidth * unit, 9f * unit),
                style = Stroke(width = 2.2f * unit, cap = StrokeCap.Round),
            )

            // State indicator particles.
            val particleAlpha = 0.45f + breathe * 0.35f
            listOf(
                Offset(cx - 76f * unit, cy - 27f * unit),
                Offset(cx + 76f * unit, cy + 22f * unit),
                Offset(cx + 4f * unit, cy - 76f * unit),
            ).forEachIndexed { index, point ->
                drawCircle(
                    color = accent.copy(alpha = (particleAlpha - index * 0.08f).coerceIn(0.1f, 1f)),
                    radius = (2.5f + index) * unit,
                    center = point,
                )
            }
        }

        Text(
            text = "IRIS",
            style = MaterialTheme.typography.labelLarge,
            color = accent,
        )
        Text(
            text = state.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
