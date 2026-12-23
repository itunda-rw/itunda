package rw.itunda.iris

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

internal enum class IrisCharacterState(
    val message: String,
    val visualCue: String,
) {
    PREPARING("I'm getting ready for you.", "…"),
    IDLE("I'm here. Tell me what you need.", "?"),
    LISTENING("I'm listening.", "…"),
    THINKING("Let me think about that.", "⋯"),
    WORKING("I'm working on it.", "↗"),
    RESPONDING("Here's what I found.", "✦")
}

/**
 * Iris's always-visible companion character. Drawn natively in Compose so it
 * remains available offline and does not depend on remote images or animation services.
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
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathing",
    )
    val blink by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(110, delayMillis = 2450, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "natural_blink",
    )
    val sway by motion.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sway",
    )
    val accent = when (state) {
        IrisCharacterState.PREPARING -> Color(0xFF9B91FF)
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
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 2.dp,
        ) {
            Text(
                state.visualCue,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                style = MaterialTheme.typography.titleLarge,
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(204.dp)
                .padding(horizontal = 24.dp),
        ) {
            val u = size.minDimension / 190f
            val cx = size.width / 2f
            val ground = size.height * 0.88f
            val bob = (breathe - 0.5f) * 5f * u
            val lean = sway * if (state == IrisCharacterState.IDLE) 1.8f else 0.6f
            val head = Offset(cx + lean * u, ground - 126f * u + bob)
            val shoulderY = ground - 77f * u + bob
            val hipY = ground - 38f * u + bob
            val bodyWidth = 43f * u

            // Soft floor shadow and ambient character glow.
            drawOval(
                color = Color(0xFF6D69A8).copy(alpha = 0.13f),
                topLeft = Offset(cx - 35f * u, ground - 5f * u),
                size = Size(70f * u, 10f * u),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.18f), accent.copy(alpha = 0.04f), Color.Transparent),
                    center = Offset(cx, ground - 88f * u),
                    radius = 104f * u,
                ),
                radius = 104f * u,
                center = Offset(cx, ground - 88f * u),
            )

            // Legs and shoes.
            val legStroke = 9f * u
            drawLine(Color(0xFF5B568E), Offset(cx - 10f * u, hipY), Offset(cx - 15f * u, ground - 12f * u), legStroke, cap = StrokeCap.Round)
            drawLine(Color(0xFF5B568E), Offset(cx + 10f * u, hipY), Offset(cx + 15f * u, ground - 12f * u), legStroke, cap = StrokeCap.Round)
            drawRoundRect(Color(0xFF34334D), Offset(cx - 25f * u, ground - 16f * u), Size(20f * u, 10f * u), CornerRadius(6f * u))
            drawRoundRect(Color(0xFF34334D), Offset(cx + 5f * u, ground - 16f * u), Size(20f * u, 10f * u), CornerRadius(6f * u))

            // Body: a soft jacket-like silhouette with a clear neck and shoulders.
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFFB8B2FF), Color(0xFF7770D8))),
                topLeft = Offset(cx - bodyWidth / 2f, shoulderY),
                size = Size(bodyWidth, 49f * u),
                cornerRadius = CornerRadius(17f * u),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset(cx - bodyWidth / 2f + 4f * u, shoulderY + 4f * u),
                size = Size(bodyWidth - 8f * u, 39f * u),
                cornerRadius = CornerRadius(13f * u),
                style = Stroke(width = 1.2f * u),
            )
            drawCircle(Color(0xFFF4D8C8), 7f * u, Offset(cx, shoulderY + 1f * u))

            // Arms move into a welcoming pose while listening and a focused pose while working.
            val armWidth = 8f * u
            val listeningLift = if (state == IrisCharacterState.LISTENING) 12f else 0f
            val workingLift = if (state == IrisCharacterState.WORKING || state == IrisCharacterState.THINKING) 7f else 0f
            val leftElbow = Offset(cx - 31f * u, shoulderY + 20f * u - listeningLift * u + bob * 0.12f)
            val rightElbow = Offset(cx + 31f * u, shoulderY + 20f * u - workingLift * u - bob * 0.12f)
            val leftHand = Offset(cx - 39f * u, shoulderY + 36f * u - listeningLift * u)
            val rightHand = Offset(cx + 39f * u, shoulderY + 36f * u - workingLift * u)
            drawLine(Color(0xFF7770D8), Offset(cx - 18f * u, shoulderY + 8f * u), leftElbow, armWidth, cap = StrokeCap.Round)
            drawLine(Color(0xFF7770D8), leftElbow, leftHand, armWidth * 0.78f, cap = StrokeCap.Round)
            drawLine(Color(0xFF7770D8), Offset(cx + 18f * u, shoulderY + 8f * u), rightElbow, armWidth, cap = StrokeCap.Round)
            drawLine(Color(0xFF7770D8), rightElbow, rightHand, armWidth * 0.78f, cap = StrokeCap.Round)
            drawCircle(Color(0xFFF4D8C8), 5f * u, leftHand)
            drawCircle(Color(0xFFF4D8C8), 5f * u, rightHand)

            // Head and hair cap.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFF0E8), Color(0xFFE9C9BC), Color(0xFFC79E9B)),
                    center = Offset(head.x - 8f * u, head.y - 12f * u),
                    radius = 45f * u,
                ),
                radius = 28f * u,
                center = head,
            )
            drawArc(
                color = Color(0xFF38334D),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(head.x - 29f * u, head.y - 31f * u),
                size = Size(58f * u, 38f * u),
                style = Stroke(width = 10f * u, cap = StrokeCap.Round),
            )

            // Friendly face. Thinking gets a curious raised brow; responding gets a wider smile.
            val eyeY = head.y + 1f * u
            val eyeOffset = 10f * u
            if (state == IrisCharacterState.THINKING) {
                drawLine(Color(0xFF493B56), Offset(head.x - eyeOffset - 3f * u, eyeY - 5f * u), Offset(head.x - eyeOffset + 3f * u, eyeY - 7f * u), 2f * u, cap = StrokeCap.Round)
            }
            val eyeHeight = (4.8f * (1f - blink * 0.88f)).coerceAtLeast(0.7f) * u
            val eyeWidth = 4.6f * u
            drawOval(
                color = Color(0xFF493B56),
                topLeft = Offset(head.x - eyeOffset - eyeWidth / 2f, eyeY - eyeHeight / 2f),
                size = Size(eyeWidth, eyeHeight),
            )
            drawOval(
                color = Color(0xFF493B56),
                topLeft = Offset(head.x + eyeOffset - eyeWidth / 2f, eyeY - eyeHeight / 2f),
                size = Size(eyeWidth, eyeHeight),
            )
            if (blink < 0.15f) {
                drawCircle(Color.White.copy(alpha = 0.9f), 0.9f * u, Offset(head.x - eyeOffset + 0.8f * u, eyeY - 0.8f * u))
                drawCircle(Color.White.copy(alpha = 0.9f), 0.9f * u, Offset(head.x + eyeOffset + 0.8f * u, eyeY - 0.8f * u))
            }
            drawCircle(Color(0xFFFFB2A9).copy(alpha = 0.7f), 4f * u, Offset(head.x - 17f * u, head.y + 9f * u))
            drawCircle(Color(0xFFFFB2A9).copy(alpha = 0.7f), 4f * u, Offset(head.x + 17f * u, head.y + 9f * u))
            drawArc(
                color = Color(0xFF9A5363),
                startAngle = 15f,
                sweepAngle = if (state == IrisCharacterState.RESPONDING) 155f else 135f,
                useCenter = false,
                topLeft = Offset(head.x - 6f * u, head.y + 7f * u),
                size = Size(12f * u, 8f * u),
                style = Stroke(width = 2f * u, cap = StrokeCap.Round),
            )

            // Subtle brow changes make focused work readable even without color.
            if (state == IrisCharacterState.WORKING) {
                drawLine(Color(0xFF493B56), Offset(head.x - 14f * u, eyeY - 7f * u), Offset(head.x - 7f * u, eyeY - 5f * u), 1.8f * u, cap = StrokeCap.Round)
                drawLine(Color(0xFF493B56), Offset(head.x + 7f * u, eyeY - 5f * u), Offset(head.x + 14f * u, eyeY - 7f * u), 1.8f * u, cap = StrokeCap.Round)
            }

            // Small light particles orbit the character during focused work.
            if (state == IrisCharacterState.WORKING || state == IrisCharacterState.THINKING) {
                rotate(sway * 18f, pivot = Offset(cx, ground - 82f * u)) {
                    listOf(
                        Offset(cx - 58f * u, ground - 105f * u),
                        Offset(cx + 57f * u, ground - 75f * u),
                        Offset(cx + 2f * u, ground - 151f * u),
                    ).forEachIndexed { index, point ->
                        drawCircle(accent.copy(alpha = 0.65f - index * 0.12f), (3f - index * 0.4f) * u, point)
                    }
                }
            } else {
                drawCircle(accent.copy(alpha = 0.72f), 3f * u, Offset(cx + 50f * u, ground - 108f * u + bob))
                drawCircle(accent.copy(alpha = 0.52f), 2f * u, Offset(cx - 52f * u, ground - 72f * u - bob))
            }
        }

        Text("IRIS", style = MaterialTheme.typography.labelLarge, color = accent)
        Text(state.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
