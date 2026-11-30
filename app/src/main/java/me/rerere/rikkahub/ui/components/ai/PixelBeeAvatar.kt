package me.rerere.rikkahub.ui.components.ai

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.swarm.SwarmRole

private val BeeAmberLight = Color(0xFFFFD866)
private val BeeAmberDark = Color(0xFFE89B1E)
private val BeeInk = Color(0xFF1D1A16)
private val BeeWingTint = Color(0xE6EAF6FF)
private val BeeCrownGold = Color(0xFFFFDF6B)

/**
 * Clean, smooth vector Honeybee avatar drawn natively on Compose [Canvas] — replacing the
 * blocky pixel grid with crisp rounded stripes, translucent fluttering wings, tiny antennae,
 * and distinct role accents (crowned Queen Bee for Coordinator, distinct role tiles for
 * Worker, Verifier, and Monitor).
 */
@Composable
fun PixelBeeAvatar(
    role: SwarmRole,
    size: Dp = 28.dp,
    isActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val tileBrush = when (role) {
        SwarmRole.COORDINATOR -> Brush.linearGradient(listOf(Color(0xFF2B2438), Color(0xFF1B1724)))
        SwarmRole.WORKER -> Brush.linearGradient(listOf(Color(0xFF3A2A1F), Color(0xFF251A13)))
        SwarmRole.VERIFIER -> Brush.linearGradient(listOf(Color(0xFF1B3346), Color(0xFF122230)))
        SwarmRole.MONITOR -> Brush.linearGradient(listOf(Color(0xFF1B3834), Color(0xFF112421)))
    }

    val wingAngle = if (isActive) {
        val transition = rememberInfiniteTransition(label = "bee_wing")
        val anim by transition.animateFloat(
            initialValue = -10f,
            targetValue = 12f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 220),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "wing_flutter",
        )
        anim
    } else {
        0f
    }

    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp)),
    ) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            brush = tileBrush,
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f),
        )

        // Translucent angled wings behind the body
        rotate(degrees = -22f + wingAngle, pivot = Offset(w * 0.44f, h * 0.44f)) {
            drawOval(
                color = BeeWingTint,
                topLeft = Offset(w * 0.26f, h * 0.19f),
                size = Size(w * 0.24f, h * 0.30f),
            )
        }
        rotate(degrees = 20f - wingAngle, pivot = Offset(w * 0.58f, h * 0.44f)) {
            drawOval(
                color = BeeWingTint.copy(alpha = 0.78f),
                topLeft = Offset(w * 0.50f, h * 0.20f),
                size = Size(w * 0.24f, h * 0.28f),
            )
        }

        // Optional crisp golden crown for Coordinator (Queen Bee)
        if (role == SwarmRole.COORDINATOR) {
            val crownPath = Path().apply {
                moveTo(w * 0.34f, h * 0.28f)
                lineTo(w * 0.37f, h * 0.14f)
                lineTo(w * 0.46f, h * 0.22f)
                lineTo(w * 0.50f, h * 0.12f)
                lineTo(w * 0.54f, h * 0.22f)
                lineTo(w * 0.63f, h * 0.14f)
                lineTo(w * 0.66f, h * 0.28f)
                close()
            }
            drawPath(path = crownPath, color = BeeCrownGold)
        }

        // Smooth golden-amber oval body
        val bodyLeft = w * 0.20f
        val bodyTop = h * 0.38f
        val bodyW = w * 0.60f
        val bodyH = h * 0.40f
        drawOval(
            brush = Brush.verticalGradient(
                colors = listOf(BeeAmberLight, BeeAmberDark),
                startY = bodyTop,
                endY = bodyTop + bodyH,
            ),
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
        )

        // Two crisp dark bee stripes clipped visually to the body curve
        val stripeStroke = w * 0.085f
        drawLine(
            color = BeeInk,
            start = Offset(w * 0.46f, bodyTop + bodyH * 0.08f),
            end = Offset(w * 0.46f, bodyTop + bodyH * 0.92f),
            strokeWidth = stripeStroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = BeeInk,
            start = Offset(w * 0.63f, bodyTop + bodyH * 0.14f),
            end = Offset(w * 0.63f, bodyTop + bodyH * 0.86f),
            strokeWidth = stripeStroke * 0.92f,
            cap = StrokeCap.Round,
        )

        // Cute eye + tiny white specular dot
        val eyeCenter = Offset(w * 0.31f, h * 0.55f)
        drawCircle(color = BeeInk, radius = w * 0.055f, center = eyeCenter)
        drawCircle(
            color = Color.White,
            radius = w * 0.02f,
            center = Offset(eyeCenter.x - w * 0.015f, eyeCenter.y - h * 0.015f),
        )

        // Tiny curved antennae
        drawLine(
            color = BeeAmberLight,
            start = Offset(w * 0.27f, h * 0.42f),
            end = Offset(w * 0.18f, h * 0.30f),
            strokeWidth = (w * 0.04f).coerceAtLeast(1.2f),
            cap = StrokeCap.Round,
        )

        // Tiny stinger on tail
        val stinger = Path().apply {
            moveTo(w * 0.78f, h * 0.54f)
            lineTo(w * 0.87f, h * 0.58f)
            lineTo(w * 0.78f, h * 0.62f)
            close()
        }
        drawPath(stinger, color = BeeInk)

        // Subtle role border ring
        drawRoundRect(
            color = Color.White.copy(alpha = 0.10f),
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f),
            style = Stroke(width = 1f),
        )
    }
}

/**
 * Draws a sleek vector flying honeybee particle centered at [center] on any Compose [DrawScope]
 * (used along active Swarm Graph edges and the Swarm tool track).
 */
fun DrawScope.drawFlyingPixelBee(
    center: Offset,
    pixelSize: Float = 2.6f,
) {
    val r = pixelSize * 3.4f
    // Translucent fluttering wings
    drawOval(
        color = BeeWingTint,
        topLeft = Offset(center.x - r * 0.45f, center.y - r * 1.05f),
        size = Size(r * 0.75f, r * 0.65f),
    )
    // Golden oval body
    drawOval(
        color = BeeAmberLight,
        topLeft = Offset(center.x - r, center.y - r * 0.55f),
        size = Size(r * 2.0f, r * 1.15f),
    )
    // Two crisp stripes
    drawLine(
        color = BeeInk,
        start = Offset(center.x - r * 0.15f, center.y - r * 0.48f),
        end = Offset(center.x - r * 0.15f, center.y + r * 0.52f),
        strokeWidth = (pixelSize * 0.9f).coerceAtLeast(1.4f),
        cap = StrokeCap.Round,
    )
    drawLine(
        color = BeeInk,
        start = Offset(center.x + r * 0.42f, center.y - r * 0.42f),
        end = Offset(center.x + r * 0.42f, center.y + r * 0.46f),
        strokeWidth = (pixelSize * 0.85f).coerceAtLeast(1.3f),
        cap = StrokeCap.Round,
    )
}
