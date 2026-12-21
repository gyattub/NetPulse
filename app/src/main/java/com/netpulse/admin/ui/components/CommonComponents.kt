package com.netpulse.admin.ui.components

import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.admin.model.WifiApInfo
import com.netpulse.admin.model.WifiBand
import com.netpulse.admin.ui.theme.LocalNocColors
import java.util.Locale
import kotlin.math.exp
import kotlin.math.pow

@Composable
fun NocCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalNocColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        color = if (elevated) c.surfaceElevated else c.surface,
        border = BorderStroke(1.dp, c.border)
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun SectionHeader(title: String, trailing: @Composable (() -> Unit)? = null) {
    val c = LocalNocColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title.uppercase(Locale.US),
            color = c.textMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp
        )
        trailing?.invoke()
    }
}

@Composable
fun StatusPill(
    text: String,
    accent: Color,
    showDot: Boolean = false
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        Text(
            text = text,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun CopyableTile(
    label: String,
    value: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    valueColor: Color? = null
) {
    val c = LocalNocColors.current
    Surface(
        modifier = modifier.clickable(onClick = onCopy),
        shape = RoundedCornerShape(12.dp),
        color = c.surfaceElevated,
        border = BorderStroke(1.dp, c.border)
    ) {
        Column(modifier = Modifier.padding(11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label.uppercase(Locale.US),
                    color = c.textMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp
                )
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $label",
                    tint = c.textMuted.copy(alpha = 0.7f),
                    modifier = Modifier.size(13.dp)
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = value,
                color = valueColor ?: c.textPrimary,
                style = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SegmentedPillBar(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalNocColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(c.surfaceElevated)
            .border(1.dp, c.border, RoundedCornerShape(12.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val active = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (active) c.primary else Color.Transparent)
                    .clickable { onSelected(idx) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (active) Color(0xFF00141A) else c.textMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun SparklineChart(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 74.dp,
    secondaryValues: List<Float>? = null,
    secondaryColor: Color? = null
) {
    val c = LocalNocColors.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(c.surfaceElevated.copy(alpha = 0.6f))
            .padding(vertical = 8.dp, horizontal = 4.dp)
    ) {
        val w = size.width
        val h = size.height
        // Subtle horizontal grid
        for (i in 1..2) {
            val y = h * i / 3f
            drawLine(c.border.copy(alpha = 0.5f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        val combinedMax = (values + (secondaryValues ?: emptyList())).maxOrNull()?.coerceAtLeast(1f) ?: 1f

        fun drawSeries(series: List<Float>, color: Color, fill: Boolean) {
            if (series.size < 2) return
            val stepX = w / (series.size - 1).coerceAtLeast(1)
            val path = Path()
            val fillPath = Path()
            series.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = h - ((v / combinedMax).coerceIn(0f, 1f) * h)
                if (idx == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            if (fill) {
                fillPath.lineTo((series.size - 1) * stepX, h)
                fillPath.close()
                drawPath(
                    fillPath,
                    Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), Color.Transparent))
                )
            }
            drawPath(path, color = color, style = Stroke(width = 3f, cap = StrokeCap.Round))
        }

        if (secondaryValues != null && secondaryColor != null) {
            drawSeries(secondaryValues, secondaryColor, fill = false)
        }
        drawSeries(values, lineColor, fill = true)
    }
}

@Composable
fun SpeedArcGauge(
    mbps: Double,
    phaseLabel: String,
    accent: Color,
    maxScaleMbps: Double = 500.0,
    modifier: Modifier = Modifier
) {
    val c = LocalNocColors.current
    val normalized = if (mbps <= 0.0) 0f else (mbps / maxScaleMbps).toFloat().coerceIn(0f, 1f)
    val animatedSweep by animateFloatAsState(
        targetValue = normalized * 240f,
        animationSpec = tween(durationMillis = 220),
        label = "gauge_sweep"
    )

    Box(
        modifier = modifier.size(210.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            val stroke = 20f
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)

            // Track
            drawArc(
                color = c.surfaceElevated,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            // Active sweep
            drawArc(
                brush = Brush.linearGradient(listOf(c.primary, accent)),
                startAngle = 150f,
                sweepAngle = animatedSweep.coerceAtLeast(1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = String.format(Locale.US, if (mbps >= 100) "%.0f" else "%.1f", mbps),
                color = c.textPrimary,
                style = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                )
            )
            Text(
                text = "Mbps",
                color = c.textMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(6.dp))
            StatusPill(text = phaseLabel, accent = accent)
        }
    }
}

@Composable
fun WifiSpectrumChart(
    aps: List<WifiApInfo>,
    band: WifiBand,
    modifier: Modifier = Modifier
) {
    val c = LocalNocColors.current
    val palette = listOf(
        Color(0xFF00D4FF),
        Color(0xFF10B981),
        Color(0xFFF59E0B),
        Color(0xFF818CF8),
        Color(0xFFEC4899),
        Color(0xFF38BDF8)
    )

    val (minCh, maxCh, axisLabels) = when (band) {
        WifiBand.GHZ_2_4 -> Triple(-1f, 15f, listOf(1, 3, 6, 9, 11, 13))
        WifiBand.GHZ_5 -> Triple(30f, 170f, listOf(36, 48, 64, 100, 120, 149, 165))
        WifiBand.GHZ_6 -> Triple(0f, 100f, listOf(1, 17, 33, 49, 65, 81, 97))
    }

    val textPaint = Paint().apply {
        isAntiAlias = true
        textSize = 24f
        color = c.textMuted.toArgb()
        textAlign = Paint.Align.CENTER
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(175.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(c.surfaceElevated.copy(alpha = 0.55f))
            .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 26.dp)
    ) {
        val w = size.width
        val h = size.height
        val range = (maxCh - minCh).coerceAtLeast(1f)

        // dBm grid lines (-30, -50, -70, -90)
        for (i in 0..3) {
            val y = h * i / 3f
            drawLine(c.border.copy(alpha = 0.55f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        // X axis channel labels
        axisLabels.forEach { ch ->
            val x = ((ch - minCh) / range) * w
            drawContext.canvas.nativeCanvas.drawText(ch.toString(), x, h + 22f, textPaint)
        }

        val bandAps = aps.filter { it.band == band && it.channel > 0 }.take(12)
        bandAps.forEachIndexed { idx, ap ->
            val color = palette[idx % palette.size]
            val amplitude = ((ap.rssiDbm + 100f) / 72f).coerceIn(0.08f, 1f)
            val sigma = when (band) {
                WifiBand.GHZ_2_4 -> if (ap.channelWidthMhz >= 40) 2.6f else 1.4f
                WifiBand.GHZ_5 -> (ap.channelWidthMhz / 12f).coerceAtLeast(1.8f)
                WifiBand.GHZ_6 -> (ap.channelWidthMhz / 10f).coerceAtLeast(2.2f)
            }
            val path = Path()
            val fillPath = Path()
            val samples = 72
            for (s in 0..samples) {
                val frac = s.toFloat() / samples
                val ch = minCh + frac * range
                val x = frac * w
                val z = (ch - ap.channel) / sigma
                val g = exp((-0.5f * z.toDouble().pow(2.0)).toFloat())
                val y = h - (amplitude * g * h * 0.92f)
                if (s == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, h)
            fillPath.close()
            drawPath(fillPath, color = color.copy(alpha = 0.14f))
            drawPath(path, color = color, style = Stroke(width = 3f))

            val peakX = (((ap.channel - minCh) / range) * w).coerceIn(24f, w - 24f)
            val peakY = (h - amplitude * h * 0.92f - 6f).coerceAtLeast(14f)
            val labelPaint = Paint().apply {
                isAntiAlias = true
                textSize = 20f
                this.color = color.toArgb()
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            drawContext.canvas.nativeCanvas.drawText(ap.ssid.take(10), peakX, peakY, labelPaint)
        }
    }
}

fun rssiAccent(rssi: Int?, healthy: Color, warn: Color, fault: Color): Color {
    if (rssi == null) return warn
    return when {
        rssi >= -65 -> healthy
        rssi >= -77 -> warn
        else -> fault
    }
}
