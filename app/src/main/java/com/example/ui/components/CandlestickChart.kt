package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.model.Candle
import com.example.data.model.Timeframe
import com.example.ui.theme.AxisLiveBadgeBg
import com.example.ui.theme.AxisLiveBadgeInk
import com.example.ui.theme.AxisSurfaceScrim
import com.example.ui.theme.BearRed
import com.example.ui.theme.BearRedSoft
import com.example.ui.theme.BullGreen
import com.example.ui.theme.BullGreenSoft
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.NumericMicroStyle
import com.example.ui.theme.ObsidianNavy
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.SurfaceNavyElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.Formatters
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val DEFAULT_VISIBLE_CANDLES = 48f
private const val MIN_VISIBLE_CANDLES = 8f
private const val MAX_VISIBLE_CANDLES = 220f
private const val MIN_VERTICAL_SCALE = 0.35f
private const val MAX_VERTICAL_SCALE = 4.5f
private const val FUTURE_MARGIN_SLOTS = 1.6f

/**
 * TradingView-grade interactive candlestick chart with:
 * - Nice-step right Y-axis price scale (e.g. 3,648.5, 3,648.0, 3,647.5)
 * - Stacked white live-price + live 1m/3m/15m candle-close countdown pill
 * - Horizontal pinch/button zoom, history pan, vertical Y-axis drag scaling & Auto reset
 */
@Composable
fun CandlestickChart(
    candles: List<Candle>,
    currentPrice: Double?,
    timeframe: Timeframe,
    isMarketLive: Boolean,
    modifier: Modifier = Modifier,
) {
    var visibleCount by remember { mutableFloatStateOf(DEFAULT_VISIBLE_CANDLES) }
    var endOffset by remember { mutableFloatStateOf(0f) }
    var verticalScale by remember { mutableFloatStateOf(1f) }
    var verticalOffsetRatio by remember { mutableFloatStateOf(0f) }
    var isAutoScale by remember { mutableStateOf(true) }
    var selectedCandleIndex by remember { mutableStateOf<Int?>(null) }

    // 1 Hz wall-clock tick aligned cleanly to second boundaries for exact candle close countdowns
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timeframe, isMarketLive) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            val delayToNextSec = (1000L - (current % 1000L)).coerceIn(100L, 1000L)
            delay(delayToNextSec)
        }
    }

    LaunchedEffect(candles.size) {
        val maxOffset = max(0f, (candles.size - 4).toFloat())
        if (endOffset > maxOffset) endOffset = maxOffset
    }

    LaunchedEffect(timeframe) {
        selectedCandleIndex = null
        endOffset = 0f
        verticalScale = 1f
        verticalOffsetRatio = 0f
        isAutoScale = true
    }

    val pulseTransition = rememberInfiniteTransition(label = "live_price_pulse")
    val livePulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_ring",
    )

    val context = LocalContext.current
    val density = LocalDensity.current
    val axisWidthDp = 76.dp
    val axisWidthPx = with(density) { axisWidthDp.toPx() }
    val bottomAxisPx = with(density) { 26.dp.toPx() }
    val topPaddingPx = with(density) { 14.dp.toPx() }

    val monoTypeface = remember(context) {
        runCatching { ResourcesCompat.getFont(context, R.font.jetbrains_mono) }
            .getOrNull() ?: Typeface.MONOSPACE
    }
    val monoBold = remember(monoTypeface) {
        Typeface.create(monoTypeface, Typeface.BOLD)
    }

    val labelPaint = remember(density, monoTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = TextSecondary.copy(alpha = 0.92f).toArgb()
            textSize = with(density) { 10.5.sp.toPx() }
            typeface = monoTypeface
            textAlign = Paint.Align.RIGHT
        }
    }

    val timePaint = remember(density, monoTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = TextMuted.toArgb()
            textSize = with(density) { 9.5.sp.toPx() }
            typeface = monoTypeface
            textAlign = Paint.Align.CENTER
        }
    }

    val cornerDatePaint = remember(density, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = TextSecondary.copy(alpha = 0.85f).toArgb()
            textSize = with(density) { 9.sp.toPx() }
            typeface = monoBold
            textAlign = Paint.Align.CENTER
        }
    }

    val livePricePaint = remember(density, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = AxisLiveBadgeInk.toArgb()
            textSize = with(density) { 10.8.sp.toPx() }
            typeface = monoBold
            textAlign = Paint.Align.CENTER
        }
    }

    val liveCountdownPaint = remember(density, monoTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = AxisLiveBadgeInk.copy(alpha = 0.86f).toArgb()
            textSize = with(density) { 10.sp.toPx() }
            typeface = monoTypeface
            textAlign = Paint.Align.CENTER
        }
    }

    val crosshairPillPaint = remember(density, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = ObsidianNavy.toArgb()
            textSize = with(density) { 9.8.sp.toPx() }
            typeface = monoBold
            textAlign = Paint.Align.CENTER
        }
    }

    val gridColor = HairlineBorder.copy(alpha = 0.42f)
    val bullColor = BullGreen
    val bearColor = BearRed
    val dashedEffect = remember(density) {
        val dash = with(density) { 3.5.dp.toPx() }
        val gap = with(density) { 3.dp.toPx() }
        PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f)
    }
    val liveDashedEffect = remember(density) {
        val dash = with(density) { 2.5.dp.toPx() }
        val gap = with(density) { 2.5.dp.toPx() }
        PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f)
    }

    var lastChartWidth by remember { mutableFloatStateOf(1f) }
    var lastStartIdx by remember { mutableIntStateOf(0) }
    var lastEndIdx by remember { mutableIntStateOf(0) }
    var lastCandleStep by remember { mutableFloatStateOf(8f) }

    val glassShape = RoundedCornerShape(18.dp)

    val countdownText = remember(nowMs, timeframe, isMarketLive, candles.lastOrNull()?.openTimeMs) {
        if (!isMarketLive) {
            "--:--"
        } else {
            val sec = ChartAxisMath.remainingCandleSeconds(
                timeframe = timeframe,
                nowMs = nowMs,
                latestCandle = candles.lastOrNull(),
            )
            ChartAxisMath.formatCountdown(sec)
        }
    }

    fun maxVisibleAllowed(): Float = max(MIN_VISIBLE_CANDLES + 4f, min(candles.size.toFloat(), MAX_VISIBLE_CANDLES))

    fun zoomBy(factor: Float) {
        visibleCount = (visibleCount * factor).coerceIn(MIN_VISIBLE_CANDLES, maxVisibleAllowed())
        selectedCandleIndex = null
    }

    fun resetVerticalScale() {
        verticalScale = 1f
        verticalOffsetRatio = 0f
        isAutoScale = true
    }

    fun resetAllView() {
        visibleCount = DEFAULT_VISIBLE_CANDLES.coerceAtMost(maxVisibleAllowed())
        endOffset = 0f
        resetVerticalScale()
        selectedCandleIndex = null
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .clip(glassShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            SurfaceNavy.copy(alpha = 0.64f),
                            ObsidianNavy.copy(alpha = 0.78f),
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.16f),
                            HairlineBorder.copy(alpha = 0.65f),
                            GoldPrimary.copy(alpha = 0.22f),
                        )
                    ),
                    shape = glassShape,
                )
                .testTag("candlestick_chart_canvas"),
        ) {
            if (candles.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "در انتظار دریافت کندل‌های واقعی...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                return@Box
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(candles.size) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val maxVis = max(
                                MIN_VISIBLE_CANDLES + 4f,
                                min(candles.size.toFloat(), MAX_VISIBLE_CANDLES),
                            )
                            if (abs(zoom - 1f) > 0.002f) {
                                visibleCount = (visibleCount / zoom).coerceIn(MIN_VISIBLE_CANDLES, maxVis)
                                selectedCandleIndex = null
                            }

                            val chartW = max(1f, size.width - axisWidthPx)
                            val chartH = max(1f, size.height - bottomAxisPx - topPaddingPx)
                            val candleStep = chartW / max(1f, visibleCount)

                            if (abs(pan.x) > 0.5f) {
                                val deltaCandles = pan.x / candleStep
                                val maxOffset = max(0f, (candles.size - 4).toFloat())
                                endOffset = (endOffset + deltaCandles).coerceIn(0f, maxOffset)
                            }

                            val verticalIntent = !isAutoScale || (abs(pan.y) > abs(pan.x) * 1.35f && abs(pan.y) > 4f)
                            if (verticalIntent && abs(pan.y) > 0.5f) {
                                isAutoScale = false
                                verticalOffsetRatio = (verticalOffsetRatio + pan.y / chartH).coerceIn(-2.0f, 2.0f)
                            }

                            if (abs(pan.x) > 4f || abs(pan.y) > 4f || abs(zoom - 1f) > 0.02f) {
                                selectedCandleIndex = null
                            }
                        }
                    }
                    .pointerInput(candles.size) {
                        detectTapGestures(
                            onTap = { tapOffset ->
                                val plotW = max(1f, lastChartWidth)
                                if (tapOffset.x > plotW || lastEndIdx <= lastStartIdx) {
                                    selectedCandleIndex = null
                                    return@detectTapGestures
                                }
                                val localIdx = (tapOffset.x / max(1f, lastCandleStep)).toInt()
                                val count = lastEndIdx - lastStartIdx
                                if (localIdx in 0 until count) {
                                    val idx = lastStartIdx + localIdx
                                    selectedCandleIndex = if (selectedCandleIndex == idx) null else idx
                                } else {
                                    selectedCandleIndex = null
                                }
                            },
                            onDoubleTap = {
                                resetAllView()
                            },
                        )
                    },
            ) {
                val plotWidth = max(1f, size.width - axisWidthPx)
                val plotHeight = max(1f, size.height - bottomAxisPx - topPaddingPx)
                val priceHeight = plotHeight * 0.78f
                val volumeTop = topPaddingPx + priceHeight + (plotHeight * 0.04f)
                val volumeHeight = plotHeight * 0.18f

                val hairlinePx = 0.75.dp.toPx()
                val labelRightPad = 8.dp.toPx()
                val bottomPadY = 7.dp.toPx()
                val labelBaselineShift = -(labelPaint.fontMetrics.ascent + labelPaint.fontMetrics.descent) / 2f
                val crossBaselineShift = -(crosshairPillPaint.fontMetrics.ascent + crosshairPillPaint.fontMetrics.descent) / 2f

                lastChartWidth = plotWidth

                val intVisible = visibleCount.roundToInt().coerceIn(1, candles.size)
                val intEndOffset = endOffset.roundToInt().coerceIn(0, max(0, candles.size - 1))
                val endIndex = (candles.size - intEndOffset).coerceIn(1, candles.size)
                val startIndex = (endIndex - intVisible).coerceAtLeast(0)

                lastStartIdx = startIndex
                lastEndIdx = endIndex

                val visible = candles.subList(startIndex, endIndex)
                if (visible.isEmpty()) return@Canvas

                val visMin = visible.minOf { it.low }
                val visMax = visible.maxOf { it.high }
                val baseRange = max(visMax - visMin, max(visMax * 0.0006, 0.5))
                val baseMid = (visMax + visMin) / 2.0
                val basePaddedRange = baseRange * 1.18

                val effectiveRange = if (isAutoScale) {
                    basePaddedRange
                } else {
                    basePaddedRange / verticalScale.toDouble()
                }
                val effectiveMid = if (isAutoScale) {
                    baseMid
                } else {
                    baseMid + verticalOffsetRatio.toDouble() * effectiveRange
                }
                val displayMin = effectiveMid - effectiveRange / 2.0
                val displayMax = effectiveMid + effectiveRange / 2.0
                val priceRange = max(displayMax - displayMin, 1e-6)

                fun priceToY(p: Double): Float {
                    val norm = ((p - displayMin) / priceRange).toFloat()
                    return topPaddingPx + priceHeight * (1f - norm)
                }

                // Nice-step Y-axis ticks matching TradingView density
                val priceScale = ChartAxisMath.computeNicePriceScale(
                    minPrice = displayMin,
                    maxPrice = displayMax,
                    availableHeightPx = priceHeight,
                    targetSpacingPx = 25.dp.toPx(),
                )

                // Right Y-axis clean dark backing so numbers pop with 4K contrast
                drawRect(
                    color = AxisSurfaceScrim.copy(alpha = 0.80f),
                    topLeft = Offset(plotWidth, 0f),
                    size = Size(axisWidthPx, size.height),
                )

                // Subtle horizontal grid lines across plot
                for (tick in priceScale.ticks) {
                    val y = priceToY(tick)
                    if (y < topPaddingPx - 2f || y > topPaddingPx + priceHeight + 2f) continue
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(plotWidth, y),
                        strokeWidth = hairlinePx,
                    )
                }

                val count = visible.size
                val rightSlots = if (endIndex == candles.size) FUTURE_MARGIN_SLOTS else 0.4f
                val candleStep = plotWidth / max(1f, count + rightSlots)
                lastCandleStep = candleStep

                // Aligned bottom X-axis timestamps in Iran time (IRST UTC+03:30) for 1m / 3m / 15m
                val firstTime = visible.first().openTimeMs
                val lastTime = visible.last().openTimeMs + timeframe.intervalMs
                val visibleSpanMs = max(timeframe.intervalMs, lastTime - firstTime)
                val minLabelSpacingPx = 56.dp.toPx()
                val maxLabels = max(2, (plotWidth / minLabelSpacingPx).toInt())
                val timeStepMs = ChartAxisMath.pickTimeAxisStepMs(timeframe, visibleSpanMs, maxLabels)
                val timeEdgeMargin = 22.dp.toPx()

                var lastDrawnLabelX = -Float.MAX_VALUE
                visible.forEachIndexed { localIdx, candle ->
                    val alignedToIran = ((candle.openTimeMs + Formatters.IRAN_OFFSET_MS) % timeStepMs) == 0L
                    if (!alignedToIran) return@forEachIndexed
                    val x = (localIdx + 0.5f) * candleStep
                    if (x < timeEdgeMargin || x > plotWidth - timeEdgeMargin) return@forEachIndexed
                    if (x - lastDrawnLabelX < minLabelSpacingPx) return@forEachIndexed
                    drawLine(
                        color = gridColor.copy(alpha = 0.24f),
                        start = Offset(x, topPaddingPx),
                        end = Offset(x, topPaddingPx + plotHeight),
                        strokeWidth = hairlinePx,
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        Formatters.formatAxisTickIran(candle.openTimeMs),
                        x,
                        size.height - bottomPadY,
                        timePaint,
                    )
                    lastDrawnLabelX = x
                }
                // Fallback evenly-spaced labels if window has no exact boundary ticks
                if (lastDrawnLabelX < 0f) {
                    val step = max(1, count / maxLabels)
                    for (i in 0 until count step step) {
                        val x = (i + 0.5f) * candleStep
                        if (x < timeEdgeMargin || x > plotWidth - timeEdgeMargin) continue
                        drawContext.canvas.nativeCanvas.drawText(
                            Formatters.formatAxisTickIran(visible[i].openTimeMs),
                            x,
                            size.height - bottomPadY,
                            timePaint,
                        )
                    }
                }

                // 2. Clipped plot area: gradient volume bars + OLED candlesticks + live dashed line
                val livePx = currentPrice ?: candles.last().close
                val liveY = priceToY(livePx)
                val liveInView = liveY in topPaddingPx..(topPaddingPx + priceHeight)
                val lastCandleBull = candles.last().isBullish
                val liveColor = if (lastCandleBull) bullColor else bearColor

                clipRect(
                    left = 0f,
                    top = topPaddingPx,
                    right = plotWidth,
                    bottom = topPaddingPx + plotHeight,
                ) {
                    val maxVol = max(visible.maxOfOrNull { it.volume } ?: 1.0, 1e-9)
                    val bodyWidth = (candleStep * 0.68f).coerceIn(1.5.dp.toPx(), 18.dp.toPx())
                    val wickStroke = (bodyWidth * 0.14f).coerceIn(1.0.dp.toPx(), 2.0.dp.toPx())
                    val candleCorner = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
                    val volCorner = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                    val minBodyH = 1.5.dp.toPx()

                    visible.forEachIndexed { localIdx, candle ->
                        val centerX = (localIdx + 0.5f) * candleStep
                        val bull = candle.isBullish
                        val cColor = if (bull) bullColor else bearColor
                        val cHighlight = if (bull) BullGreenSoft else BearRedSoft

                        // Volume bar
                        val volNorm = (candle.volume / maxVol).toFloat().coerceIn(0f, 1f)
                        val barH = max(1.5.dp.toPx(), volNorm * volumeHeight)
                        val barTop = volumeTop + volumeHeight - barH
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(cColor.copy(alpha = 0.44f), cColor.copy(alpha = 0.08f)),
                                startY = barTop,
                                endY = volumeTop + volumeHeight,
                            ),
                            topLeft = Offset(centerX - bodyWidth / 2f, barTop),
                            size = Size(bodyWidth, barH),
                            cornerRadius = volCorner,
                        )

                        // Wick
                        val highY = priceToY(candle.high)
                        val lowY = priceToY(candle.low)
                        drawLine(
                            color = cHighlight,
                            start = Offset(centerX, highY),
                            end = Offset(centerX, lowY),
                            strokeWidth = wickStroke,
                            cap = StrokeCap.Round,
                        )

                        // Candle body
                        val openY = priceToY(candle.open)
                        val closeY = priceToY(candle.close)
                        val bodyTop = min(openY, closeY)
                        val bodyH = max(minBodyH, abs(closeY - openY))
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = if (bull) {
                                    listOf(cHighlight, cColor)
                                } else {
                                    listOf(cColor, cHighlight.copy(alpha = 0.92f))
                                },
                                startY = bodyTop,
                                endY = bodyTop + bodyH,
                            ),
                            topLeft = Offset(centerX - bodyWidth / 2f, bodyTop),
                            size = Size(bodyWidth, bodyH),
                            cornerRadius = candleCorner,
                        )
                    }

                    // Subtle live horizontal dashed line & pulsing beacon
                    if (liveInView) {
                        drawLine(
                            color = liveColor.copy(alpha = 0.68f),
                            start = Offset(0f, liveY),
                            end = Offset(plotWidth, liveY),
                            strokeWidth = 0.9.dp.toPx(),
                            pathEffect = liveDashedEffect,
                        )
                        if (endIndex == candles.size) {
                            val lastCenterX = (visible.size - 0.5f) * candleStep
                            drawCircle(
                                color = liveColor.copy(alpha = (1f - livePulse) * 0.45f),
                                radius = 3.dp.toPx() + livePulse * 8.dp.toPx(),
                                center = Offset(lastCenterX, liveY),
                            )
                            drawCircle(
                                color = liveColor,
                                radius = 2.6.dp.toPx(),
                                center = Offset(lastCenterX, liveY),
                            )
                        }
                    }

                    // Crosshair lines
                    val selectedIdx = selectedCandleIndex
                    if (selectedIdx != null && selectedIdx in startIndex until endIndex) {
                        val localIdx = selectedIdx - startIndex
                        val selectedCandle = candles[selectedIdx]
                        val crossX = (localIdx + 0.5f) * candleStep
                        val crossY = priceToY(selectedCandle.close)
                        val crossStroke = 0.9.dp.toPx()
                        drawLine(
                            color = GoldPrimary.copy(alpha = 0.8f),
                            start = Offset(crossX, topPaddingPx),
                            end = Offset(crossX, topPaddingPx + plotHeight),
                            strokeWidth = crossStroke,
                            pathEffect = dashedEffect,
                        )
                        drawLine(
                            color = GoldPrimary.copy(alpha = 0.8f),
                            start = Offset(0f, crossY),
                            end = Offset(plotWidth, crossY),
                            strokeWidth = crossStroke,
                            pathEffect = dashedEffect,
                        )
                        drawCircle(
                            color = GoldPrimary.copy(alpha = 0.28f),
                            radius = 7.dp.toPx(),
                            center = Offset(crossX, crossY),
                        )
                        drawCircle(
                            color = GoldPrimary,
                            radius = 3.2.dp.toPx(),
                            center = Offset(crossX, crossY),
                        )
                    }
                }

                // 3. Collision-free Right Y-Axis Badges & Numbers (matching TradingView screenshot)
                val badgeSidePad = 4.dp.toPx()
                val badgeW = axisWidthPx - badgeSidePad * 2f
                val badgeLeft = plotWidth + badgeSidePad
                val badgeCenterX = badgeLeft + badgeW / 2f
                val exclusionBands = ArrayList<Pair<Float, Float>>(4)
                val collisionPad = 3.dp.toPx()

                // 3a. Priority #1: Stacked white Live Price + Countdown pill (e.g. 3,642.2 / 03:12)
                val liveBadgeH = 36.dp.toPx()
                val liveBadgeTop = (liveY - liveBadgeH / 2f).coerceIn(topPaddingPx, topPaddingPx + priceHeight - liveBadgeH)
                val liveBadgeBottom = liveBadgeTop + liveBadgeH
                exclusionBands.add((liveBadgeTop - collisionPad) to (liveBadgeBottom + collisionPad))

                fun overlapsExclusion(top: Float, bottom: Float): Boolean =
                    exclusionBands.any { (eTop, eBottom) -> bottom >= eTop && top <= eBottom }

                // 3b. Regular evenly-spaced right-aligned price labels (never collide with live pill!)
                for (tick in priceScale.ticks) {
                    val y = priceToY(tick)
                    if (y < topPaddingPx + 4.dp.toPx() || y > topPaddingPx + priceHeight - 4.dp.toPx()) continue
                    val halfLabelH = 6.dp.toPx()
                    if (overlapsExclusion(y - halfLabelH, y + halfLabelH)) continue
                    drawContext.canvas.nativeCanvas.drawText(
                        ChartAxisMath.formatAxisPrice(tick, priceScale.decimals),
                        size.width - labelRightPad,
                        y + labelBaselineShift,
                        labelPaint,
                    )
                }

                // Render stacked white Live Price + Countdown pill
                drawRoundRect(
                    color = AxisLiveBadgeBg,
                    topLeft = Offset(badgeLeft, liveBadgeTop),
                    size = Size(badgeW, liveBadgeH),
                    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                )
                val priceLineY = liveBadgeTop + liveBadgeH * 0.34f -
                    (livePricePaint.fontMetrics.ascent + livePricePaint.fontMetrics.descent) / 2f
                val countdownLineY = liveBadgeTop + liveBadgeH * 0.72f -
                    (liveCountdownPaint.fontMetrics.ascent + liveCountdownPaint.fontMetrics.descent) / 2f

                drawContext.canvas.nativeCanvas.drawText(
                    ChartAxisMath.formatAxisPrice(livePx, priceScale.decimals),
                    badgeCenterX,
                    priceLineY,
                    livePricePaint,
                )
                drawContext.canvas.nativeCanvas.drawText(
                    countdownText,
                    badgeCenterX,
                    countdownLineY,
                    liveCountdownPaint,
                )

                // Optional Gold crosshair price pill (right axis) + Iran date/time pill (bottom axis)
                val inspectedIdx = selectedCandleIndex
                if (inspectedIdx != null && inspectedIdx in startIndex until endIndex) {
                    val c = candles[inspectedIdx]
                    val cy = priceToY(c.close).coerceIn(topPaddingPx, topPaddingPx + priceHeight)
                    val chH = 19.dp.toPx()
                    val chTop = (cy - chH / 2f).coerceIn(topPaddingPx, topPaddingPx + priceHeight - chH)
                    drawRoundRect(
                        color = GoldPrimary,
                        topLeft = Offset(badgeLeft, chTop),
                        size = Size(badgeW, chH),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        ChartAxisMath.formatAxisPrice(c.close, priceScale.decimals),
                        badgeCenterX,
                        chTop + chH / 2f + crossBaselineShift,
                        crosshairPillPaint,
                    )

                    val crossX = ((inspectedIdx - startIndex) + 0.5f) * candleStep
                    val timePillW = 82.dp.toPx()
                    val timePillH = 19.dp.toPx()
                    val timePillLeft = (crossX - timePillW / 2f).coerceIn(4.dp.toPx(), max(4.dp.toPx(), plotWidth - timePillW - 4.dp.toPx()))
                    val timePillTop = size.height - bottomAxisPx + (bottomAxisPx - timePillH) / 2f
                    drawRoundRect(
                        color = GoldPrimary,
                        topLeft = Offset(timePillLeft, timePillTop),
                        size = Size(timePillW, timePillH),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        Formatters.formatCrosshairAxisTimeIran(c.openTimeMs),
                        timePillLeft + timePillW / 2f,
                        timePillTop + timePillH / 2f + crossBaselineShift,
                        crosshairPillPaint,
                    )
                }

                // Bottom-right corner Jalali (Iran) date aligned with time axis
                val refTimeMs = selectedCandleIndex?.let { candles.getOrNull(it)?.openTimeMs }
                    ?: visible.last().openTimeMs
                drawContext.canvas.nativeCanvas.drawText(
                    Formatters.formatJalaliDate(refTimeMs),
                    plotWidth + axisWidthPx / 2f,
                    size.height - bottomPadY,
                    cornerDatePaint,
                )

                // Crisp right Y-axis vertical divider
                drawLine(
                    color = HairlineBorder.copy(alpha = 0.72f),
                    start = Offset(plotWidth, 0f),
                    end = Offset(plotWidth, size.height),
                    strokeWidth = hairlinePx,
                )
            }

            // Dedicated right Y-axis drag strip: vertical drag stretches/compresses candle height (TradingView style!)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(axisWidthDp)
                    .fillMaxHeight()
                    .testTag("chart_price_axis_scaler")
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { change, dragAmount ->
                            change.consume()
                            isAutoScale = false
                            // Drag UP -> stretch candles taller (zoom in vertically)
                            // Drag DOWN -> compress candles shorter (zoom out vertically)
                            val scaleFactor = exp((-dragAmount * 0.008f).toDouble()).toFloat()
                            verticalScale = (verticalScale * scaleFactor).coerceIn(
                                MIN_VERTICAL_SCALE,
                                MAX_VERTICAL_SCALE,
                            )
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                resetVerticalScale()
                            },
                        )
                    },
            )

            // Crosshair OHLCV tooltip overlay
            val inspected = selectedCandleIndex?.let { candles.getOrNull(it) }
            if (inspected != null) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        color = SurfaceNavyElevated.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f)),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "زمان ایران:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                )
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = Formatters.formatDateTime(inspected.openTimeMs),
                                        style = NumericMicroStyle.copy(fontWeight = FontWeight.Bold),
                                        color = GoldPrimary,
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OhlcMiniItem("O", Formatters.formatPriceCompact(inspected.open), TextPrimary)
                                OhlcMiniItem("H", Formatters.formatPriceCompact(inspected.high), bullColor)
                                OhlcMiniItem("L", Formatters.formatPriceCompact(inspected.low), bearColor)
                                OhlcMiniItem(
                                    "C",
                                    Formatters.formatPriceCompact(inspected.close),
                                    if (inspected.isBullish) bullColor else bearColor,
                                )
                            }
                            Text(
                                text = "حجم: ${Formatters.formatBaseVolume(inspected.volume)}  •  معاملات: ${inspected.tradeCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }

            // Bottom-left compact zoom controls (works effortlessly with both touch and mouse)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ZoomControlChip(
                    contentDescription = stringResource(R.string.label_zoom_out),
                    testTag = "chart_zoom_out_button",
                    onClick = { zoomBy(1.28f) },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                ZoomControlChip(
                    contentDescription = stringResource(R.string.label_zoom_in),
                    testTag = "chart_zoom_in_button",
                    onClick = { zoomBy(0.78f) },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }

                AnimatedVisibility(
                    visible = endOffset > 1.5f,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SurfaceNavyElevated.copy(alpha = 0.88f))
                                .border(1.dp, GoldPrimary.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                .testTag("chart_jump_latest_button")
                                .clickable {
                                    endOffset = 0f
                                    selectedCandleIndex = null
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.label_back_to_live),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = GoldPrimary,
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardDoubleArrowLeft,
                                    contentDescription = stringResource(R.string.label_back_to_live),
                                    tint = GoldPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Bottom-right "Auto" reset pill when vertical scale is manually adjusted
            AnimatedVisibility(
                visible = !isAutoScale,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = axisWidthDp + 4.dp, bottom = 26.dp),
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceNavyElevated.copy(alpha = 0.9f))
                        .border(1.dp, GoldPrimary.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .testTag("chart_auto_scale_button")
                        .clickable { resetVerticalScale() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.label_auto_scale),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GoldPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomControlChip(
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceNavyElevated.copy(alpha = 0.78f))
            .border(0.75.dp, HairlineBorder.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun OhlcMiniItem(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = "$label ", style = NumericMicroStyle, color = TextMuted)
        Text(text = value, style = NumericMicroStyle.copy(fontWeight = FontWeight.Bold), color = color)
    }
}
