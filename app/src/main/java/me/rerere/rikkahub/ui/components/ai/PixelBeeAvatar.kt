package me.rerere.rikkahub.ui.components.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.swarm.SwarmRole

private val BeeYellow = Color(0xFFF6C445)
private val BeeGold = Color(0xFFE09F24)
private val BeeStripe = Color(0xFF1F1C18)
private val BeeWing = Color(0xFFEAF4FF)
private val CrownGold = Color(0xFFFFD85A)

/**
 * Crisp 10x10 pixel-art Honeybee avatar drawn natively on Compose [Canvas], matching
 * Antigravity's Swarm avatars (crowned Queen Bee for Coordinator, distinct role tiles
 * for Worker, Verifier, and Monitor).
 */
@Composable
fun PixelBeeAvatar(
    role: SwarmRole,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
) {
    val tileColor = when (role) {
        SwarmRole.COORDINATOR -> Color(0xFF201E24)
        SwarmRole.WORKER -> Color(0xFF4A3123)
        SwarmRole.VERIFIER -> Color(0xFF233252)
        SwarmRole.MONITOR -> Color(0xFF1E3A3A)
    }

    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(7.dp)),
    ) {
        drawRect(color = tileColor)
        val px = this.size.width / 10f

        fun cell(x: Int, y: Int, color: Color) {
            drawRect(
                color = color,
                topLeft = Offset(x * px, y * px),
                size = Size(px + 0.4f, px + 0.4f),
            )
        }

        // Optional golden crown for Coordinator (Queen Bee)
        if (role == SwarmRole.COORDINATOR) {
            cell(3, 1, CrownGold)
            cell(5, 1, CrownGold)
            cell(7, 1, CrownGold)
            cell(3, 2, CrownGold)
            cell(4, 2, CrownGold)
            cell(5, 2, CrownGold)
            cell(6, 2, CrownGold)
            cell(7, 2, CrownGold)
        } else {
            // Subtle wings on top
            cell(3, 2, BeeWing)
            cell(4, 2, BeeWing)
            cell(6, 2, BeeWing)
            cell(7, 2, BeeWing)
        }

        // Wings row
        cell(3, 3, BeeWing)
        cell(4, 3, BeeWing)
        cell(6, 3, BeeWing)
        cell(7, 3, BeeWing)

        // Bee body (yellow + black stripes)
        for (y in 4..6) {
            cell(2, y, BeeYellow)
            cell(3, y, BeeYellow)
            cell(4, y, BeeStripe)
            cell(5, y, BeeYellow)
            cell(6, y, BeeStripe)
            cell(7, y, BeeGold)
        }
        // Cute eye + stinger
        cell(2, 5, BeeStripe)
        cell(8, 5, BeeStripe)

        // Rounded bottom highlight
        cell(3, 7, BeeGold)
        cell(4, 7, BeeStripe)
        cell(5, 7, BeeGold)
        cell(6, 7, BeeStripe)
    }
}

/**
 * Draws a tiny crisp pixel-art flying honeybee particle centered at [center] on any
 * Compose [DrawScope] (used to animate bees gliding along active Graph edges!).
 */
fun DrawScope.drawFlyingPixelBee(
    center: Offset,
    pixelSize: Float = 2.6f,
) {
    val ox = center.x - pixelSize * 3f
    val oy = center.y - pixelSize * 2.5f
    fun p(gx: Int, gy: Int, c: Color) {
        drawRect(
            color = c,
            topLeft = Offset(ox + gx * pixelSize, oy + gy * pixelSize),
            size = Size(pixelSize + 0.3f, pixelSize + 0.3f),
        )
    }
    // Wings
    p(2, 0, BeeWing)
    p(4, 0, BeeWing)
    // Striped body
    for (y in 1..3) {
        p(1, y, BeeYellow)
        p(2, y, BeeStripe)
        p(3, y, BeeYellow)
        p(4, y, BeeStripe)
        p(5, y, BeeGold)
    }
}
