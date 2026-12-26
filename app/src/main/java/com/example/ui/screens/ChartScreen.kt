package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MarketStatus
import com.example.data.model.MarketStatusType
import com.example.data.model.Timeframe
import com.example.ui.components.CandlestickChart
import com.example.ui.theme.BearRed
import com.example.ui.theme.BearRedContainer
import com.example.ui.theme.BullGreen
import com.example.ui.theme.BullGreenContainer
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.NeutralAmber
import com.example.ui.theme.NeutralAmberContainer
import com.example.ui.theme.NumericBodyStyle
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.NumericMicroStyle
import com.example.ui.theme.ObsidianNavy
import com.example.ui.theme.SurfaceNavy
import com.example.ui.theme.SurfaceNavyElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.GoldAiUiState
import com.example.util.Formatters

@Composable
fun ChartScreen(
    uiState: GoldAiUiState,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Live Price & 24h Stats Strip
        PriceHeaderCard(uiState = uiState)

        // Offline / Market Halted / Weekend Notice Banner (never hides last real price)
        AnimatedVisibility(
            visible = uiState.marketStatus.type != MarketStatusType.LIVE &&
                uiState.marketStatus.type != MarketStatusType.LOADING,
        ) {
            MarketStatusBanner(
                status = uiState.marketStatus,
                onRetry = onRetry,
            )
        }

        // Always-accessible 1m / 3m / 15m Timeframe Bar
        TimeframeControlBar(
            selected = uiState.selectedTimeframe,
            onSelectTimeframe = onSelectTimeframe,
        )

        // Expansive Hero Candlestick Chart Container
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 320.dp),
        ) {
            when {
                uiState.isLoading && uiState.candles.isEmpty() -> {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = SurfaceNavy,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(color = GoldPrimary, strokeWidth = 3.dp)
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "در حال دریافت کندل‌های واقعی Hyperliquid HIP-3...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                uiState.candles.isEmpty() && uiState.errorMessageFa != null -> {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = SurfaceNavy,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, BearRed.copy(alpha = 0.5f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = "خطا در دریافت داده",
                                tint = BearRed,
                                modifier = Modifier.size(36.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = uiState.errorMessageFa,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onRetry,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GoldPrimary,
                                    contentColor = ObsidianNavy,
                                ),
                                modifier = Modifier.testTag("chart_retry_button"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.label_retry))
                            }
                        }
                    }
                }

                else -> {
                    CandlestickChart(
                        candles = uiState.candles,
                        currentPrice = uiState.currentDisplayPrice,
                        timeframe = uiState.selectedTimeframe,
                        isMarketLive = uiState.isOnline && uiState.marketStatus.type == MarketStatusType.LIVE,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // Subtle chart tip & last update timestamp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.label_chart_hint),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "ایران:",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = Formatters.formatDateTimeHmsIran(uiState.lastSyncMs ?: uiState.marketStatus.lastUpdateMs),
                        style = NumericMicroStyle,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PriceHeaderCard(uiState: GoldAiUiState) {
    val changePct = uiState.marketInfo?.change24hPercent
    val isUp = (changePct ?: 0.0) >= 0.0
    val changeColor = if (changePct == null) TextSecondary else if (isUp) BullGreen else BearRed
    val changeBg = if (changePct == null) SurfaceNavyElevated else if (isUp) BullGreenContainer else BearRedContainer

    Surface(
        color = SurfaceNavy.copy(alpha = 0.68f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = 1.dp,
            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.18f),
                    HairlineBorder.copy(alpha = 0.7f),
                    GoldPrimary.copy(alpha = 0.25f),
                )
            ),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = Formatters.formatPrice(uiState.currentDisplayPrice),
                        style = NumericDisplayStyle,
                        color = if (changePct == null) TextPrimary else changeColor,
                        modifier = Modifier.testTag("live_price_text"),
                    )
                }

                if (changePct != null) {
                    Surface(
                        color = changeBg,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = Formatters.formatSignedPercent(changePct),
                                style = NumericBodyStyle.copy(fontWeight = FontWeight.Bold),
                                color = changeColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StatChip(
                    label = stringResource(R.string.label_high_24h),
                    value = Formatters.formatPrice(uiState.sessionHigh),
                    valueColor = BullGreen,
                )
                StatChip(
                    label = stringResource(R.string.label_low_24h),
                    value = Formatters.formatPrice(uiState.sessionLow),
                    valueColor = BearRed,
                )
                StatChip(
                    label = stringResource(R.string.label_volume_24h),
                    value = Formatters.formatVolume(uiState.marketInfo?.dayNotionalVolume)
                        .takeIf { it != "—" }
                        ?: uiState.sessionVolume?.let { Formatters.formatBaseVolume(it) }
                        ?: "—",
                    valueColor = TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(text = value, style = NumericBodyStyle, color = valueColor)
        }
    }
}

@Composable
private fun TimeframeControlBar(
    selected: Timeframe,
    onSelectTimeframe: (Timeframe) -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Timeframe.entries.forEach { tf ->
                val isSelected = tf == selected
                Surface(
                    color = if (isSelected) GoldPrimary else SurfaceNavyElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) GoldPrimary else HairlineBorder,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("timeframe_btn_${tf.apiValue}")
                        .clickable { onSelectTimeframe(tf) },
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tf.apiValue,
                            style = NumericBodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) ObsidianNavy else TextPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketStatusBanner(
    status: MarketStatus,
    onRetry: () -> Unit,
) {
    val isOffline = status.type == MarketStatusType.OFFLINE_CACHED || status.type == MarketStatusType.ERROR
    val accent = if (isOffline) BearRed else NeutralAmber
    val bg = if (isOffline) BearRedContainer else NeutralAmberContainer
    val icon = if (isOffline) Icons.Rounded.CloudOff else Icons.Rounded.Schedule

    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("market_status_banner"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = status.titleFa,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = status.titleFa,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                )
                Text(
                    text = status.detailFa,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary.copy(alpha = 0.88f),
                )
                if (status.lastPrice != null || status.lastUpdateMs != null) {
                    Text(
                        text = "آخرین قیمت واقعی: ${Formatters.formatPrice(status.lastPrice)}  •  ${Formatters.formatDateTime(status.lastUpdateMs)}",
                        style = NumericMicroStyle,
                        color = TextSecondary,
                    )
                }
            }
            if (isOffline) {
                Surface(
                    color = accent.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onRetry),
                ) {
                    Text(
                        text = stringResource(R.string.label_retry),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
