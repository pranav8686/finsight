package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.Formatters
import com.example.domain.CandlePoint
import com.example.domain.DataStatus
import com.example.domain.MarketQuote
import com.example.domain.ReplayPoint
import com.example.ui.theme.FinMonoNumberStyle
import com.example.ui.theme.LocalFinColors
import kotlinx.coroutines.delay

/**
 * Slim revolving top market ticker for NIFTY 50, SENSEX, BANK NIFTY, and supported stocks
 * with Pause/Resume control and reduced-motion support.
 */
@Composable
fun MarketTickerBar(
    quotes: List<MarketQuote>,
    paused: Boolean,
    onTogglePause: () -> Unit,
    onQuoteClick: (MarketQuote) -> Unit,
    modifier: Modifier = Modifier
) {
    val finColors = LocalFinColors.current
    val scrollState = rememberScrollState()

    LaunchedEffect(paused, quotes.size) {
        if (paused || quotes.isEmpty()) return@LaunchedEffect
        while (!paused) {
            delay(45L)
            val max = scrollState.maxValue
            if (max > 0) {
                val next = if (scrollState.value + 2 >= max) 0 else scrollState.value + 2
                scrollState.scrollTo(next)
            }
        }
    }

    Surface(
        color = finColors.heroBg,
        contentColor = finColors.heroFg,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .padding(horizontal = 6.dp)
        ) {
            IconButton(
                onClick = onTogglePause,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("ticker_pause_button")
            ) {
                Icon(
                    imageVector = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = if (paused) "Resume market ticker" else "Pause market ticker",
                    tint = finColors.heroFg,
                    modifier = Modifier.size(16.dp)
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val displayItems = if (quotes.isEmpty()) emptyList() else quotes + quotes
                displayItems.forEach { quote ->
                    val isUp = quote.change >= 0.0
                    val deltaColor = if (isUp) Color(0xFF63DDB0) else Color(0xFFFF8D9D)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onQuoteClick(quote) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = quote.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = finColors.heroFg,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = Formatters.formatRupees(quote.price, showDecimals = quote.price < 10_000),
                            style = FinMonoNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = finColors.heroFg,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = Formatters.formatPct(quote.changePct),
                            style = FinMonoNumberStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            color = deltaColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(status: DataStatus, modifier: Modifier = Modifier) {
    val finColors = LocalFinColors.current
    val (bg, fg) = when (status) {
        DataStatus.LIVE -> finColors.gainSoft to finColors.gain
        DataStatus.CACHED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
        DataStatus.ARCHIVE, DataStatus.SNAPSHOT -> finColors.warningSoft to finColors.warning
        DataStatus.SIMULATED -> finColors.benchmarkSoft to finColors.benchmark
        DataStatus.UNCONFIGURED -> finColors.lossSoft to finColors.loss
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun FinCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    val finColors = LocalFinColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, finColors.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            content = content
        )
    }
}

@Composable
fun KpiMetricTile(
    label: String,
    value: String,
    subValue: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    val finColors = LocalFinColors.current
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(finColors.raisedSurface)
            .border(1.dp, finColors.cardBorder, MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = FinMonoNumberStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (!subValue.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CandlestickVolumeChart(
    candles: List<CandlePoint>,
    modifier: Modifier = Modifier
) {
    val finColors = LocalFinColors.current
    val gainColor = finColors.gain
    val lossColor = finColors.loss
    val smaColor = finColors.benchmark
    val gridColor = finColors.cardBorder

    if (candles.isEmpty()) {
        Box(modifier.height(180.dp), contentAlignment = Alignment.Center) {
            Text("No price history available", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    val slice = candles.takeLast(45)
    val minPrice = slice.minOf { it.low }
    val maxPrice = slice.maxOf { it.high }
    val priceSpan = (maxPrice - minPrice).coerceAtLeast(1.0)
    val maxVol = slice.maxOf { it.volume }.coerceAtLeast(1L).toFloat()

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
        ) {
            val priceAreaHeight = size.height * 0.74f
            val volTop = size.height * 0.80f
            val volHeight = size.height * 0.20f
            val stepX = size.width / slice.size.coerceAtLeast(1)
            val bodyWidth = (stepX * 0.58f).coerceAtLeast(3f)

            // Horizontal reference grid lines
            for (g in 0..3) {
                val y = priceAreaHeight * (g / 3f)
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }

            val smaPath = Path()
            var smaStarted = false

            slice.forEachIndexed { idx, c ->
                val cx = idx * stepX + stepX / 2f
                val isUp = c.close >= c.open
                val col = if (isUp) gainColor else lossColor

                fun yFor(p: Double): Float {
                    return priceAreaHeight - (((p - minPrice) / priceSpan).toFloat() * (priceAreaHeight - 10f)) - 5f
                }

                // Wick
                drawLine(col, Offset(cx, yFor(c.high)), Offset(cx, yFor(c.low)), strokeWidth = 2f)
                // Body
                val top = minOf(yFor(c.open), yFor(c.close))
                val bottom = maxOf(yFor(c.open), yFor(c.close))
                drawRect(
                    color = col,
                    topLeft = Offset(cx - bodyWidth / 2f, top),
                    size = Size(bodyWidth, (bottom - top).coerceAtLeast(2f))
                )

                // Volume bar
                val vh = (c.volume.toFloat() / maxVol) * volHeight
                drawRect(
                    color = col.copy(alpha = 0.35f),
                    topLeft = Offset(cx - bodyWidth / 2f, volTop + (volHeight - vh)),
                    size = Size(bodyWidth, vh.coerceAtLeast(1f))
                )

                // 10-point trailing SMA overlay
                if (idx >= 9) {
                    val sma = slice.subList(idx - 9, idx + 1).map { it.close }.average()
                    val sy = yFor(sma)
                    if (!smaStarted) {
                        smaPath.moveTo(cx, sy)
                        smaStarted = true
                    } else {
                        smaPath.lineTo(cx, sy)
                    }
                }
            }
            if (smaStarted) {
                drawPath(smaPath, color = smaColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Low ${Formatters.formatRupees(minPrice)} • High ${Formatters.formatRupees(maxPrice)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Purple: Moving Avg",
                style = MaterialTheme.typography.labelSmall,
                color = smaColor
            )
        }
    }
}

@Composable
fun DualLineReplayChart(
    points: List<ReplayPoint>,
    highlightIndex: Int,
    modifier: Modifier = Modifier
) {
    val finColors = LocalFinColors.current
    val origColor = finColors.benchmark
    val revColor = finColors.gain
    val gridColor = finColors.cardBorder

    if (points.isEmpty()) return

    val allVals = points.flatMap { listOf(it.originalEquity, it.revisedEquity) }
    val minV = allVals.minOrNull() ?: 0.0
    val maxV = allVals.maxOrNull() ?: 1.0
    val span = (maxV - minV).coerceAtLeast(1.0)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
        ) {
            val stepX = size.width / (points.size - 1).coerceAtLeast(1)
            for (g in 0..3) {
                val y = size.height * (g / 3f)
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }

            fun yFor(v: Double): Float {
                return size.height - (((v - minV) / span).toFloat() * (size.height - 16f)) - 8f
            }

            val origPath = Path()
            val revPath = Path()
            points.forEachIndexed { idx, pt ->
                val x = idx * stepX
                val yo = yFor(pt.originalEquity)
                val yr = yFor(pt.revisedEquity)
                if (idx == 0) {
                    origPath.moveTo(x, yo)
                    revPath.moveTo(x, yr)
                } else {
                    origPath.lineTo(x, yo)
                    revPath.lineTo(x, yr)
                }
            }
            drawPath(origPath, color = origColor, style = Stroke(width = 4f, cap = StrokeCap.Round))
            drawPath(revPath, color = revColor, style = Stroke(width = 5f, cap = StrokeCap.Round))

            val safeIdx = highlightIndex.coerceIn(0, points.lastIndex)
            val hx = safeIdx * stepX
            drawLine(gridColor, Offset(hx, 0f), Offset(hx, size.height), strokeWidth = 2f)
            drawCircle(origColor, radius = 6f, center = Offset(hx, yFor(points[safeIdx].originalEquity)))
            drawCircle(revColor, radius = 7f, center = Offset(hx, yFor(points[safeIdx].revisedEquity)))
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(origColor))
                Spacer(Modifier.width(6.dp))
                Text("Original Portfolio", style = MaterialTheme.typography.labelSmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(revColor))
                Spacer(Modifier.width(6.dp))
                Text("Revised Allocation", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
