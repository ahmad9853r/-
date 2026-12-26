package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private data class Star(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val twinkleSpeed: Float,
    val twinklePhase: Float,
    val driftSpeedY: Float,
    val driftSpeedX: Float,
    val color: Color,
    val isHero: Boolean,
)

/**
 * High-DPI (4K-ready) cosmic animated starfield background with density-scaled stars,
 * subtle nebula depth layers, diffraction-spike hero stars, graceful shooting stars,
 * and a diamond-cut luminous chromatic border aura rotating around the screen perimeter.
 */
@Composable
fun AnimatedStarfieldBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val stars = remember {
        val rng = Random(20261225L)
        val palette = listOf(
            Color(0xFFFFFFFF), // Pure pearl
            Color(0xFFE0F2FE), // Ice cyan-white
            Color(0xFFFEF3C7), // Warm champagne gold
            Color(0xFFDDD6FE), // Starlight lavender
            Color(0xFFFDE68A), // 24k gold shimmer
            Color(0xFFBAE6FD), // Celestial blue
        )
        List(160) { idx ->
            val hero = idx % 10 == 0
            val medium = !hero && idx % 3 == 0
            Star(
                xFraction = rng.nextFloat(),
                yFraction = rng.nextFloat(),
                radiusDp = when {
                    hero -> 1.35f + rng.nextFloat() * 0.75f
                    medium -> 0.8f + rng.nextFloat() * 0.45f
                    else -> 0.42f + rng.nextFloat() * 0.35f
                },
                baseAlpha = when {
                    hero -> 0.78f + rng.nextFloat() * 0.22f
                    medium -> 0.45f + rng.nextFloat() * 0.38f
                    else -> 0.22f + rng.nextFloat() * 0.42f
                },
                twinkleSpeed = 1f + rng.nextInt(4).toFloat(),
                twinklePhase = rng.nextFloat() * (2f * PI.toFloat()),
                driftSpeedY = when {
                    hero -> 0.015f + rng.nextFloat() * 0.012f
                    medium -> 0.009f + rng.nextFloat() * 0.009f
                    else -> 0.004f + rng.nextFloat() * 0.006f
                },
                driftSpeedX = (rng.nextFloat() - 0.5f) * 0.006f,
                color = palette[rng.nextInt(palette.size)],
                isHero = hero,
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "cosmic_4k_bg")

    val borderAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7_500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "border_rotation",
    )

    val timePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "star_phase",
    )

    val meteorPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6_800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "meteor_phase",
    )

    val matrix = remember { android.graphics.Matrix() }

    val ambientColors = remember {
        intArrayOf(
            android.graphics.Color.argb(105, 242, 193, 78),  // Gold
            android.graphics.Color.argb(105, 244, 114, 182), // Rose
            android.graphics.Color.argb(105, 139, 92, 246),  // Violet
            android.graphics.Color.argb(105, 34, 211, 238),  // Cyan
            android.graphics.Color.argb(105, 16, 201, 129),  // Emerald
            android.graphics.Color.argb(105, 242, 193, 78),  // Seamless loop
        )
    }

    val crispColors = remember {
        intArrayOf(
            android.graphics.Color.rgb(255, 218, 117),  // Luminous 24k Gold
            android.graphics.Color.rgb(244, 114, 182),  // Rose Nebula
            android.graphics.Color.rgb(167, 139, 250),  // Electric Violet
            android.graphics.Color.rgb(56, 189, 248),   // Cosmic Cyan
            android.graphics.Color.rgb(52, 211, 153),   // Emerald Glint
            android.graphics.Color.rgb(255, 218, 117),  // Seamless loop
        )
    }

    val specularColors = remember {
        intArrayOf(
            android.graphics.Color.argb(230, 255, 255, 255),
            android.graphics.Color.argb(40, 255, 255, 255),
            android.graphics.Color.argb(20, 255, 255, 255),
            android.graphics.Color.argb(210, 255, 244, 200),
            android.graphics.Color.argb(30, 255, 255, 255),
            android.graphics.Color.argb(230, 255, 255, 255),
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas
            val center = Offset(w / 2f, h / 2f)

            // 1. Deep OLED cosmic gradient backdrop
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF02040B),
                        Color(0xFF060B1D),
                        Color(0xFF090F24),
                        Color(0xFF030611),
                    )
                )
            )

            // 2. Layered atmospheric nebula blooms (high depth, OLED dark contrast)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF4C1D95).copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(w * 0.18f, h * 0.20f),
                    radius = max(w, h) * 0.56f,
                ),
                center = Offset(w * 0.18f, h * 0.20f),
                radius = max(w, h) * 0.56f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF0891B2).copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(w * 0.86f, h * 0.72f),
                    radius = max(w, h) * 0.52f,
                ),
                center = Offset(w * 0.86f, h * 0.72f),
                radius = max(w, h) * 0.52f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFF59E0B).copy(alpha = 0.09f), Color.Transparent),
                    center = Offset(w * 0.68f, h * 0.14f),
                    radius = max(w, h) * 0.44f,
                ),
                center = Offset(w * 0.68f, h * 0.14f),
                radius = max(w, h) * 0.44f,
            )

            // 3. Density-scaled 4K starfield with parallax drift & twinkle
            val twoPi = (2.0 * PI).toFloat()
            val angleRad = timePhase * twoPi
            val spikeStrokePx = 0.65.dp.toPx()

            stars.forEach { star ->
                val rawX = (star.xFraction + star.driftSpeedX * timePhase * 10f) % 1f
                val rawY = (star.yFraction - star.driftSpeedY * timePhase * 10f) % 1f
                val x = (if (rawX < 0f) rawX + 1f else rawX) * w
                val y = (if (rawY < 0f) rawY + 1f else rawY) * h

                val twinkle = 0.55f + 0.45f * sin(angleRad * star.twinkleSpeed * 2f + star.twinklePhase)
                val alpha = (star.baseAlpha * twinkle).coerceIn(0.08f, 1f)
                val radiusPx = star.radiusDp.dp.toPx()

                if (star.isHero) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                star.color.copy(alpha = alpha * 0.42f),
                                star.color.copy(alpha = alpha * 0.12f),
                                Color.Transparent,
                            ),
                            center = Offset(x, y),
                            radius = radiusPx * 5.2f,
                        ),
                        radius = radiusPx * 5.2f,
                        center = Offset(x, y),
                    )
                    val armLen = radiusPx * (2.9f * twinkle + 1.1f)
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                star.color.copy(alpha = alpha * 0.72f),
                                Color.Transparent,
                            ),
                            start = Offset(x - armLen, y),
                            end = Offset(x + armLen, y),
                        ),
                        start = Offset(x - armLen, y),
                        end = Offset(x + armLen, y),
                        strokeWidth = spikeStrokePx,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                star.color.copy(alpha = alpha * 0.72f),
                                Color.Transparent,
                            ),
                            start = Offset(x, y - armLen),
                            end = Offset(x, y + armLen),
                        ),
                        start = Offset(x, y - armLen),
                        end = Offset(x, y + armLen),
                        strokeWidth = spikeStrokePx,
                        cap = StrokeCap.Round,
                    )
                }

                // Crisp core
                drawCircle(
                    color = star.color.copy(alpha = alpha),
                    radius = radiusPx * (0.86f + 0.18f * twinkle),
                    center = Offset(x, y),
                )
                if (star.isHero) {
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = radiusPx * 0.45f,
                        center = Offset(x, y),
                    )
                }
            }

            // 4. Crisp high-DPI shooting star filament
            if (meteorPhase < 0.34f) {
                val p = meteorPhase / 0.34f
                val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                val startX = w * (0.10f + p * 0.80f)
                val startY = h * (0.07f + p * 0.35f)
                val tailLen = w * 0.24f
                val tailX = startX - tailLen * cos(0.42f)
                val tailY = startY - tailLen * sin(0.42f)

                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF38BDF8).copy(alpha = 0.30f * fade),
                            Color(0xFFFDE68A).copy(alpha = 0.92f * fade),
                        ),
                        start = Offset(tailX, tailY),
                        end = Offset(startX, startY),
                    ),
                    start = Offset(tailX, tailY),
                    end = Offset(startX, startY),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = fade),
                            Color(0xFFFDE68A).copy(alpha = 0.5f * fade),
                            Color.Transparent,
                        ),
                        center = Offset(startX, startY),
                        radius = 6.dp.toPx(),
                    ),
                    radius = 6.dp.toPx(),
                    center = Offset(startX, startY),
                )
                drawCircle(
                    color = Color.White.copy(alpha = fade),
                    radius = 1.4.dp.toPx(),
                    center = Offset(startX, startY),
                )
            }

            // 5. Diamond-cut rotating chromatic perimeter glow
            val inset = 1.8.dp.toPx()
            val borderCorner = CornerRadius(24.dp.toPx(), 24.dp.toPx())
            val borderSize = Size(w - inset * 2f, h - inset * 2f)
            val borderTopLeft = Offset(inset, inset)

            matrix.setRotate(borderAngle, center.x, center.y)

            val ambientShader = android.graphics.SweepGradient(
                center.x,
                center.y,
                ambientColors,
                null,
            ).apply { setLocalMatrix(matrix) }

            val crispShader = android.graphics.SweepGradient(
                center.x,
                center.y,
                crispColors,
                null,
            ).apply { setLocalMatrix(matrix) }

            val specularShader = android.graphics.SweepGradient(
                center.x,
                center.y,
                specularColors,
                null,
            ).apply { setLocalMatrix(matrix) }

            // Wide soft ambient outer glow
            drawRoundRect(
                brush = ShaderBrush(ambientShader),
                topLeft = borderTopLeft,
                size = borderSize,
                cornerRadius = borderCorner,
                style = Stroke(width = 14.dp.toPx()),
            )
            // Primary luminous chromatic ring
            drawRoundRect(
                brush = ShaderBrush(crispShader),
                topLeft = borderTopLeft,
                size = borderSize,
                cornerRadius = borderCorner,
                style = Stroke(width = 2.6.dp.toPx()),
            )
            // Ultra-fine razor-sharp white-gold specular glint hairline
            drawRoundRect(
                brush = ShaderBrush(specularShader),
                topLeft = Offset(inset + 0.6.dp.toPx(), inset + 0.6.dp.toPx()),
                size = Size(w - (inset + 0.6.dp.toPx()) * 2f, h - (inset + 0.6.dp.toPx()) * 2f),
                cornerRadius = borderCorner,
                style = Stroke(width = 0.85.dp.toPx()),
            )
        }

        content()
    }
}
