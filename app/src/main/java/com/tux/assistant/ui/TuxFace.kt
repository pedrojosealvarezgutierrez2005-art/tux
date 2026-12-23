package com.tux.assistant.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.random.Random

/**
 * The face of Tux: a penguin drawn with code. It blinks, breathes, opens its
 * beak when it speaks and glows when it listens or thinks. No images, no assets.
 */
@Composable
fun TuxFace(
    modifier: Modifier = Modifier,
    speaking: Boolean = false,
    listening: Boolean = false,
    thinking: Boolean = false,
) {
    val transition = rememberInfiniteTransition(label = "tux")

    val breathe by transition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.02f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    val mouth by transition.animateFloat(
        initialValue = 0.15f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(150, easing = LinearEasing), RepeatMode.Reverse),
        label = "mouth",
    )
    val glow by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow",
    )

    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5600))
            blink = true
            delay(110)
            blink = false
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val unit = min(size.width, size.height) * breathe
        val cx = size.width / 2f
        val cy = size.height / 2f

        val headRadius = unit * 0.33f
        val headTop = Offset(cx, cy - unit * 0.06f)

        // Halo: listening is mint, thinking is amber.
        val halo = when {
            listening -> TuxMint
            thinking -> TuxAmber
            else -> TuxMint.copy(alpha = 0.25f)
        }
        drawCircle(
            color = halo.copy(alpha = if (listening || thinking) 0.16f * glow else 0.05f),
            radius = headRadius * (1.5f + 0.05f * glow),
            center = headTop,
        )

        // Body.
        drawCircle(color = Color(0xFF0D171D), radius = headRadius, center = headTop)
        drawCircle(
            color = Color(0xFF16262E),
            radius = headRadius,
            center = headTop,
            style = Stroke(width = unit * 0.012f),
        )

        // Belly / face plate.
        drawOval(
            color = Color(0xFFEAF7F1),
            topLeft = Offset(cx - headRadius * 0.68f, cy - unit * 0.26f),
            size = Size(headRadius * 1.36f, headRadius * 1.16f),
        )

        // Tuft.
        val tuft = Path().apply {
            moveTo(cx - headRadius * 0.22f, cy - unit * 0.36f)
            quadraticTo(cx - headRadius * 0.05f, cy - unit * 0.47f, cx + headRadius * 0.1f, cy - unit * 0.35f)
        }
        drawPath(tuft, color = Color(0xFF16262E), style = Stroke(width = unit * 0.018f))

        // Eyes.
        val eyeY = cy - unit * 0.11f
        val eyeDx = headRadius * 0.34f
        val eyeRadius = headRadius * 0.15f
        if (blink) {
            listOf(-1f, 1f).forEach { side ->
                drawLine(
                    color = Color(0xFF0B1014),
                    start = Offset(cx + side * eyeDx - eyeRadius, eyeY),
                    end = Offset(cx + side * eyeDx + eyeRadius, eyeY),
                    strokeWidth = unit * 0.022f,
                )
            }
        } else {
            listOf(-1f, 1f).forEach { side ->
                drawCircle(color = Color(0xFF0B1014), radius = eyeRadius, center = Offset(cx + side * eyeDx, eyeY))
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = eyeRadius * 0.34f,
                    center = Offset(cx + side * eyeDx + eyeRadius * 0.3f, eyeY - eyeRadius * 0.35f),
                )
            }
        }

        // Cheeks when listening.
        if (listening) {
            listOf(-1f, 1f).forEach { side ->
                drawCircle(
                    color = TuxAmber.copy(alpha = 0.25f),
                    radius = headRadius * 0.09f,
                    center = Offset(cx + side * headRadius * 0.62f, eyeY + headRadius * 0.34f),
                )
            }
        }

        // Beak.
        val beakTop = eyeY + headRadius * 0.3f
        val beak = Path().apply {
            moveTo(cx - headRadius * 0.17f, beakTop)
            lineTo(cx + headRadius * 0.17f, beakTop)
            lineTo(cx, beakTop + headRadius * 0.22f)
            close()
        }
        drawPath(beak, color = TuxAmber)

        // Mouth: opens while Tux speaks.
        if (speaking) {
            val open = mouth * headRadius * 0.2f
            drawOval(
                color = Color(0xFF3A1F1A),
                topLeft = Offset(cx - headRadius * 0.1f, beakTop + headRadius * 0.2f),
                size = Size(headRadius * 0.2f, open),
            )
        }

        // Listening dots.
        if (listening) {
            repeat(3) { index ->
                val alpha = (glow * (1f - index * 0.25f)).coerceIn(0.15f, 1f)
                drawCircle(
                    color = TuxMint.copy(alpha = alpha),
                    radius = unit * 0.012f,
                    center = Offset(cx - unit * 0.06f + index * unit * 0.06f, cy + unit * 0.26f),
                )
            }
        }
    }
}
