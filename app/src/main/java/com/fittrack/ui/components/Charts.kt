package com.fittrack.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

data class ChartPoint(val label: String, val value: Float, val detail: String)

/**
 * Single-series bar chart: thin rounded bars anchored to the baseline, 2 dp gaps, recessive grid,
 * tap a bar to inspect it (mobile stand-in for hover). The card title names the series, so no legend box.
 */
@Composable
fun BarChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp,
    goal: Float? = null,
    goalLabel: String = "Goal",
    yFormat: (Float) -> String = { com.fittrack.domain.Units.num(it.toDouble(), 0) },
) {
    if (points.isEmpty()) return
    var selected by remember(points) { mutableIntStateOf(points.lastIndex) }
    val barColor = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val axisText = MaterialTheme.colorScheme.onSurfaceVariant
    val goalColor = MaterialTheme.colorScheme.outline
    val tm = rememberTextMeasurer()
    val maxV = maxOf(points.maxOf { it.value }, goal ?: 0f, 1f)

    Column(modifier.fillMaxWidth()) {
        val sel = points.getOrNull(selected)
        Text(sel?.let { "${it.label}: ${it.detail}" } ?: "", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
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
            val labelH = 18.dp.toPx()
            val plotH = size.height - labelH
            val slot = size.width / points.size
            val gap = 2.dp.toPx()
            val barW = (slot * 0.62f).coerceAtMost(28.dp.toPx()).coerceAtLeast(2.dp.toPx())
            val r = 4.dp.toPx()
            // recessive grid: 2 lines + baseline
            listOf(0.5f, 1f).forEach { f ->
                val y = plotH - plotH * f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            drawLine(grid, Offset(0f, plotH), Offset(size.width, plotH), strokeWidth = 1.5f)
            drawText(tm, yFormat(maxV), topLeft = Offset(0f, 0f), style = TextStyle(color = axisText, fontSize = 10.sp))

            points.forEachIndexed { i, p ->
                val h = (p.value / maxV) * (plotH - 2f)
                if (h <= 0f) return@forEachIndexed
                val left = i * slot + (slot - barW) / 2f + gap / 2f
                val w = barW - gap
                val top = plotH - h
                val c = if (i == selected) barColor else barColor.copy(alpha = 0.55f)
                // Rounded data-end, square at the baseline.
                drawRoundRect(c, topLeft = Offset(left, top), size = Size(w, h), cornerRadius = CornerRadius(r, r))
                if (h > r) drawRect(c, topLeft = Offset(left, plotH - minOf(h, r * 2) + r), size = Size(w, minOf(h, r * 2) - r))
            }
            goal?.takeIf { it > 0 }?.let { g ->
                val y = plotH - (g / maxV) * plotH
                drawLine(goalColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                val layout = tm.measure(goalLabel, TextStyle(color = axisText, fontSize = 10.sp))
                drawText(layout, topLeft = Offset(size.width - layout.size.width, y - layout.size.height - 2f))
            }
            // Sparse x labels: first, middle, last.
            val idx = listOf(0, points.size / 2, points.lastIndex).distinct()
            idx.forEach { i ->
                val layout = tm.measure(points[i].label, TextStyle(color = axisText, fontSize = 10.sp))
                val cx = i * slot + slot / 2f - layout.size.width / 2f
                drawText(layout, topLeft = Offset(cx.coerceIn(0f, size.width - layout.size.width), plotH + 4f))
            }
        }
    }
}

data class LinePoint(val x: Float, val y: Float, val label: String)

/**
 * Line chart for trends: optional raw entries as small muted dots plus a 2 dp primary trend line.
 * Two series → a compact legend is shown. Tap to inspect the nearest point.
 */
@Composable
fun TrendChart(
    raw: List<LinePoint>,
    trend: List<LinePoint>,
    modifier: Modifier = Modifier,
    height: Dp = 170.dp,
    rawName: String = "Entries",
    trendName: String = "7-day average",
    yFormat: (Float) -> String = { com.fittrack.domain.Units.num(it.toDouble(), 1) },
) {
    if (raw.isEmpty() && trend.isEmpty()) return
    val all = raw + trend
    var selected by remember(raw, trend) { mutableStateOf(raw.lastOrNull() ?: trend.lastOrNull()) }
    val lineColor = MaterialTheme.colorScheme.primary
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant
    val ring = MaterialTheme.colorScheme.surface
    val grid = MaterialTheme.colorScheme.outlineVariant
    val axisText = MaterialTheme.colorScheme.onSurfaceVariant
    val tm = rememberTextMeasurer()
    val minX = all.minOf { it.x }
    val maxX = all.maxOf { it.x }
    var minY = all.minOf { it.y }
    var maxY = all.maxOf { it.y }
    if (abs(maxY - minY) < 1e-3f) { minY -= 1f; maxY += 1f }
    val pad = (maxY - minY) * 0.1f
    minY -= pad; maxY += pad

    Column(modifier.fillMaxWidth()) {
        Text(selected?.label ?: "", style = MaterialTheme.typography.labelLarge)
        if (raw.isNotEmpty() && trend.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(4.dp)); Muted(rawName, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(14.dp).height(2.dp).background(lineColor))
                Spacer(Modifier.width(4.dp)); Muted(trendName, style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .semantics { contentDescription = "Trend from ${all.first().label} to ${all.last().label}" }
                .pointerInput(raw, trend) {
                    detectTapGestures { o ->
                        val labelW = 0f
                        val w = size.width - labelW
                        val tx = minX + (o.x / w) * (maxX - minX).coerceAtLeast(1f)
                        selected = (raw.ifEmpty { trend }).minByOrNull { abs(it.x - tx) }
                    }
                },
        ) {
            val labelH = 18.dp.toPx()
            val plotH = size.height - labelH
            val spanX = (maxX - minX).coerceAtLeast(1f)
            fun px(x: Float) = (x - minX) / spanX * size.width
            fun py(y: Float) = plotH - (y - minY) / (maxY - minY) * plotH
            listOf(0f, 0.5f, 1f).forEach { f ->
                val y = plotH * f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            drawText(tm, yFormat(maxY), topLeft = Offset(0f, 0f), style = TextStyle(color = axisText, fontSize = 10.sp))
            drawText(tm, yFormat(minY), topLeft = Offset(0f, plotH - 14.dp.toPx()), style = TextStyle(color = axisText, fontSize = 10.sp))

            raw.forEach { p -> drawCircle(dotColor.copy(alpha = 0.6f), radius = 3.dp.toPx(), center = Offset(px(p.x), py(p.y))) }
            if (trend.size >= 2) {
                val path = Path()
                trend.forEachIndexed { i, p -> if (i == 0) path.moveTo(px(p.x), py(p.y)) else path.lineTo(px(p.x), py(p.y)) }
                drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            selected?.let { s ->
                val c = Offset(px(s.x), py(s.y))
                drawLine(grid, Offset(c.x, 0f), Offset(c.x, plotH), strokeWidth = 1.5f)
                drawCircle(ring, radius = 6.dp.toPx(), center = c)
                drawCircle(lineColor, radius = 4.dp.toPx(), center = c)
            }
            val first = all.minBy { it.x }
            val last = all.maxBy { it.x }
            listOf(first, last).distinct().forEach { p ->
                val text = p.label.substringBefore(":")
                val layout = tm.measure(text, TextStyle(color = axisText, fontSize = 10.sp))
                drawText(layout, topLeft = Offset((px(p.x) - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width), plotH + 4f))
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
