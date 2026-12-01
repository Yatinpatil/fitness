package com.fittrack.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fittrack.ui.theme.LocalChartColors
import kotlin.math.abs

data class ChartPoint(val label: String, val value: Float, val detail: String)

/** A small value bubble above a mark (the tap-to-inspect readout). Inverse colours so it reads on any card. */
private fun DrawScope.bubble(tm: TextMeasurer, text: String, anchor: Offset, bg: Color, fg: Color) {
    val layout = tm.measure(text, TextStyle(color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
    val padX = 8.dp.toPx()
    val padY = 4.dp.toPx()
    val w = layout.size.width + padX * 2
    val h = layout.size.height + padY * 2
    val left = (anchor.x - w / 2f).coerceIn(0f, size.width - w)
    val top = (anchor.y - h - 6.dp.toPx()).coerceAtLeast(0f)
    drawRoundRect(bg, Offset(left, top), Size(w, h), CornerRadius(h / 2f, h / 2f))
    drawText(layout, topLeft = Offset(left + padX, top + padY))
}

/**
 * Single-series column chart: columns up to 22 dp wide with a 4 dp rounded data end and a square base, a recessive
 * hairline grid, and tap-to-inspect (the selected column is full strength with a value bubble; the rest step back).
 * The card title names the series, so there's no legend box.
 */
@Composable
fun BarChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
    goal: Float? = null,
    goalLabel: String = "Goal",
    yFormat: (Float) -> String = { com.fittrack.domain.Units.num(it.toDouble(), 0) },
    color: Color = LocalChartColors.current.green,
) {
    if (points.isEmpty()) return
    var selected by remember(points) { mutableIntStateOf(points.lastIndex) }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val axisText = MaterialTheme.colorScheme.onSurfaceVariant
    val goalColor = MaterialTheme.colorScheme.outline
    val bubbleBg = MaterialTheme.colorScheme.inverseSurface
    val bubbleFg = MaterialTheme.colorScheme.inverseOnSurface
    val tm = rememberTextMeasurer()
    val maxV = maxOf(points.maxOf { it.value }, goal ?: 0f, 1f) * 1.12f

    Column(modifier.fillMaxWidth()) {
        val sel = points.getOrNull(selected)
        Text(sel?.let { "${it.label}: ${it.detail}" } ?: "", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(10.dp))
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .semantics { contentDescription = points.joinToString { "${it.label} ${it.detail}" } }
                .pointerInput(points) {
                    detectTapGestures { o ->
                        val slot = size.width / points.size
                        selected = (o.x / slot).toInt().coerceIn(0, points.lastIndex)
                    }
                },
        ) {
            val labelH = 20.dp.toPx()
            val plotH = size.height - labelH
            val slot = size.width / points.size
            val barW = (slot - 2.dp.toPx()).coerceAtMost(22.dp.toPx()).coerceAtLeast(2.dp.toPx())
            val r = 4.dp.toPx()
            listOf(0.5f, 1f).forEach { f ->
                val y = plotH - plotH * f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            drawLine(grid, Offset(0f, plotH), Offset(size.width, plotH), strokeWidth = 1f)

            points.forEachIndexed { i, p ->
                val h = (p.value / maxV) * plotH
                if (h <= 0f) return@forEachIndexed
                val left = i * slot + (slot - barW) / 2f
                val top = plotH - h
                val c = if (i == selected) color else color.copy(alpha = 0.45f)
                drawRoundRect(c, topLeft = Offset(left, top), size = Size(barW, h), cornerRadius = CornerRadius(r, r))
                // Square the base: only the data end is rounded.
                if (h > r) drawRect(c, topLeft = Offset(left, plotH - r), size = Size(barW, r))
            }
            goal?.takeIf { it > 0 }?.let { g ->
                val y = plotH - (g / maxV) * plotH
                drawLine(goalColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                val layout = tm.measure(goalLabel, TextStyle(color = axisText, fontSize = 10.sp))
                drawText(layout, topLeft = Offset(size.width - layout.size.width, y - layout.size.height - 2f))
            }
            sel?.let { p ->
                val cx = selected * slot + slot / 2f
                val top = plotH - (p.value / maxV) * plotH
                if (p.value > 0f) bubble(tm, yFormat(p.value), Offset(cx, top), bubbleBg, bubbleFg)
            }
            // Every label when there's room (a week), otherwise first, middle and last.
            val idx = if (points.size <= 8) points.indices.toList() else listOf(0, points.size / 2, points.lastIndex).distinct()
            idx.forEach { i ->
                val style = TextStyle(color = axisText, fontSize = 10.sp, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal)
                val layout = tm.measure(points[i].label, style)
                val cx = i * slot + slot / 2f - layout.size.width / 2f
                drawText(layout, topLeft = Offset(cx.coerceIn(0f, size.width - layout.size.width), plotH + 6f))
            }
        }
    }
}

data class LinePoint(val x: Float, val y: Float, val label: String)

/**
 * Trend line: optional raw entries as small muted dots plus a 2 dp trend line over a light area wash. Two series show
 * a compact legend. Tap to inspect the nearest point; the selected point gets a ringed marker and a value bubble.
 */
@Composable
fun TrendChart(
    raw: List<LinePoint>,
    trend: List<LinePoint>,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    rawName: String = "Entries",
    trendName: String = "7-day average",
    yFormat: (Float) -> String = { com.fittrack.domain.Units.num(it.toDouble(), 1) },
    color: Color = LocalChartColors.current.violet,
) {
    if (raw.isEmpty() && trend.isEmpty()) return
    val all = raw + trend
    var selected by remember(raw, trend) { mutableStateOf(raw.lastOrNull() ?: trend.lastOrNull()) }
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant
    val ring = cardColor()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val axisText = MaterialTheme.colorScheme.onSurfaceVariant
    val bubbleBg = MaterialTheme.colorScheme.inverseSurface
    val bubbleFg = MaterialTheme.colorScheme.inverseOnSurface
    val tm = rememberTextMeasurer()
    val minX = all.minOf { it.x }
    val maxX = all.maxOf { it.x }
    var minY = all.minOf { it.y }
    var maxY = all.maxOf { it.y }
    if (abs(maxY - minY) < 1e-3f) { minY -= 1f; maxY += 1f }
    val pad = (maxY - minY) * 0.18f
    minY -= pad; maxY += pad

    Column(modifier.fillMaxWidth()) {
        Text(selected?.label ?: "", style = MaterialTheme.typography.labelLarge)
        if (raw.isNotEmpty() && trend.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(4.dp)); Muted(rawName, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(14.dp).height(2.dp).background(color))
                Spacer(Modifier.width(4.dp)); Muted(trendName, style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.height(8.dp))
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .semantics { contentDescription = "Trend from ${all.first().label} to ${all.last().label}" }
                .pointerInput(raw, trend) {
                    detectTapGestures { o ->
                        val tx = minX + (o.x / size.width) * (maxX - minX).coerceAtLeast(1f)
                        selected = (raw.ifEmpty { trend }).minByOrNull { abs(it.x - tx) }
                    }
                },
        ) {
            val labelH = 20.dp.toPx()
            val plotH = size.height - labelH
            val spanX = (maxX - minX).coerceAtLeast(1f)
            fun px(x: Float) = (x - minX) / spanX * size.width
            fun py(y: Float) = plotH - (y - minY) / (maxY - minY) * plotH
            listOf(0f, 0.5f, 1f).forEach { f ->
                val y = plotH * f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            drawText(tm, yFormat(maxY), topLeft = Offset(0f, 2f), style = TextStyle(color = axisText, fontSize = 10.sp))
            drawText(tm, yFormat(minY), topLeft = Offset(0f, plotH - 14.dp.toPx()), style = TextStyle(color = axisText, fontSize = 10.sp))

            raw.forEach { p -> drawCircle(dotColor.copy(alpha = 0.55f), radius = 3.dp.toPx(), center = Offset(px(p.x), py(p.y))) }
            if (trend.size >= 2) {
                val line = Path()
                trend.forEachIndexed { i, p -> if (i == 0) line.moveTo(px(p.x), py(p.y)) else line.lineTo(px(p.x), py(p.y)) }
                val area = Path().apply {
                    addPath(line)
                    lineTo(px(trend.last().x), plotH)
                    lineTo(px(trend.first().x), plotH)
                    close()
                }
                drawPath(area, color.copy(alpha = 0.10f))
                drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            selected?.let { s ->
                val c = Offset(px(s.x), py(s.y))
                drawLine(grid, Offset(c.x, 0f), Offset(c.x, plotH), strokeWidth = 1f)
                drawCircle(ring, radius = 6.dp.toPx(), center = c)
                drawCircle(color, radius = 4.dp.toPx(), center = c)
                bubble(tm, yFormat(s.y), c, bubbleBg, bubbleFg)
            }
            val first = all.minBy { it.x }
            val last = all.maxBy { it.x }
            listOf(first, last).distinct().forEach { p ->
                val text = p.label.substringBefore(":")
                val layout = tm.measure(text, TextStyle(color = axisText, fontSize = 10.sp))
                drawText(layout, topLeft = Offset((px(p.x) - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width), plotH + 6f))
            }
        }
    }
}

/** Accessible table fallback for any chart. */
@Composable
fun ChartTableToggle(rows: List<Pair<String, String>>) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) { Text(if (open) "Hide table" else "Show as table") }
    if (open) {
        Column(Modifier.fillMaxWidth()) {
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(k, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text(v, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
