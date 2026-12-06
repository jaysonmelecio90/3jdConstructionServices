package com.jcm.threejd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcm.threejd.domain.Money

/** 0 → 1 once when the chart first appears (and again when [key] changes). */
@Composable
fun rememberGrow(key: Any? = Unit, millis: Int = 900): Float {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, tween(millis, easing = FastOutSlowInEasing)) }
    return a.value
}

data class Slice(val label: String, val value: Long, val color: Color)

/** Donut with a gap between slices; [center] is drawn in the hole. */
@Composable
fun DonutChart(
    slices: List<Slice>,
    modifier: Modifier = Modifier.size(170.dp),
    thickness: Float = 26f,
    center: @Composable () -> Unit = {},
) {
    val total = slices.sumOf { it.value }.coerceAtLeast(1)
    val grow = rememberGrow(slices.map { it.value })
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = thickness.dp.toPx()
            val d = size.minDimension - stroke
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(track, 0f, 360f, false, topLeft, Size(d, d), style = Stroke(stroke))
            var start = -90f
            val gap = if (slices.count { it.value > 0 } > 1) 2.5f else 0f
            slices.filter { it.value > 0 }.forEach { s ->
                val sweep = 360f * s.value / total * grow
                if (sweep > gap) drawArc(s.color, start + gap / 2, sweep - gap, false, topLeft, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Butt))
                start += sweep
            }
        }
        center()
    }
}

/** Legend row: colored dot, label, share and amount. */
@Composable
fun LegendRow(s: Slice, total: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(s.color, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(s.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text("${if (total > 0) (s.value * 1000 / total) / 10.0 else 0.0}%", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 10.dp))
        Text(Money.compact(s.value), style = MoneyStyle.copy(fontSize = 13.sp))
    }
}

/** Ring showing how much of a budget is used; turns red past 100 %. */
@Composable
fun RingProgress(fraction: Float, modifier: Modifier = Modifier.size(56.dp), thickness: Float = 7f, label: String? = null) {
    val grow = rememberGrow(fraction)
    val over = fraction > 1f
    val color = when { over -> Palette.bad; fraction > 0.85f -> Palette.brandHover; else -> Palette.good }
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = thickness.dp.toPx()
            val d = size.minDimension - stroke
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(stroke))
            drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f) * grow, false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        if (label != null) Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (over) Palette.bad else MaterialTheme.colorScheme.onSurface)
    }
}

data class Series(val label: String, val color: Color, val values: List<Long>)

/**
 * Stacked monthly bars. Tap a bar to select it; [selected] / [onSelect] let the caller show the
 * month's figures. Y axis shows 0, half and the top in compact pesos.
 */
@Composable
fun StackedBarChart(
    labels: List<String>,
    series: List<Series>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth().height(190.dp),
) {
    val n = labels.size
    if (n == 0) return
    val totals = (0 until n).map { i -> series.sumOf { it.values.getOrElse(i) { 0L } } }
    val max = niceMax(totals.maxOrNull() ?: 0)
    val grow = rememberGrow(totals)
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val axisStyle = TextStyle(fontSize = 10.sp, color = axisColor)
    Canvas(
        modifier.pointerInput(n) {
            detectTapGestures { p ->
                val left = 44.dp.toPx()
                val slot = (size.width - left) / n
                val i = ((p.x - left) / slot).toInt()
                onSelect(if (i in 0 until n && i != selected) i else null)
            }
        },
    ) {
        val left = 44.dp.toPx(); val bottom = 20.dp.toPx(); val top = 6.dp.toPx()
        val h = size.height - bottom - top
        val slot = (size.width - left) / n
        val barW = (slot * 0.62f).coerceAtMost(28.dp.toPx())
        // Grid + Y labels.
        listOf(0f, 0.5f, 1f).forEach { f ->
            val y = top + h * (1 - f)
            drawLine(grid, Offset(left, y), Offset(size.width, y), 1.dp.toPx(),
                pathEffect = if (f == 0f) null else PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            val t = measurer.measure(Money.compact((max * f).toLong()), axisStyle)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y - t.size.height / 2))
        }
        for (i in 0 until n) {
            val x = left + slot * i + (slot - barW) / 2
            var y = top + h
            val dim = selected != null && selected != i
            series.forEach { s ->
                val v = s.values.getOrElse(i) { 0L }
                if (v > 0) {
                    val bh = h * v / max * grow
                    drawRoundRect(s.color.copy(alpha = if (dim) 0.35f else 1f), Offset(x, y - bh), Size(barW, bh), CornerRadius(3.dp.toPx()))
                    y -= bh
                }
            }
            // X labels: every label when there is room, else every other one.
            if (n <= 8 || i % 2 == (n - 1) % 2) {
                val t = measurer.measure(labels[i], axisStyle.copy(fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Normal))
                drawText(t, topLeft = Offset(left + slot * i + (slot - t.size.width) / 2, size.height - t.size.height))
            }
        }
    }
}

/**
 * Two smooth area lines (e.g. income vs spending) over the same months. Tap to select a month:
 * a guide line and dots mark it.
 */
@Composable
fun AreaLineChart(
    labels: List<String>,
    a: Series,
    b: Series,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth().height(200.dp),
) {
    val n = labels.size
    if (n == 0) return
    val max = niceMax(maxOf(a.values.maxOrNull() ?: 0, b.values.maxOrNull() ?: 0))
    val grow = rememberGrow(a.values + b.values)
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val axisStyle = TextStyle(fontSize = 10.sp, color = axisColor)
    Canvas(
        modifier.pointerInput(n) {
            detectTapGestures { p ->
                val left = 44.dp.toPx()
                val step = if (n > 1) (size.width - left - 8.dp.toPx()) / (n - 1) else 0f
                val i = if (n > 1) Math.round((p.x - left) / step) else 0
                onSelect(if (i in 0 until n && i != selected) i else null)
            }
        },
    ) {
        val left = 44.dp.toPx(); val right = 8.dp.toPx(); val bottom = 20.dp.toPx(); val top = 8.dp.toPx()
        val h = size.height - bottom - top
        val w = size.width - left - right
        val step = if (n > 1) w / (n - 1) else 0f
        fun pt(i: Int, v: Long) = Offset(left + step * i + if (n == 1) w / 2 else 0f, top + h - h * v / max * grow)

        listOf(0f, 0.5f, 1f).forEach { f ->
            val y = top + h * (1 - f)
            drawLine(grid, Offset(left, y), Offset(size.width - right, y), 1.dp.toPx(),
                pathEffect = if (f == 0f) null else PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            val t = measurer.measure(Money.compact((max * f).toLong()), axisStyle)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y - t.size.height / 2))
        }

        fun smooth(vals: List<Long>): Path {
            val p = Path()
            vals.forEachIndexed { i, v ->
                val c = pt(i, v)
                if (i == 0) p.moveTo(c.x, c.y) else {
                    val prev = pt(i - 1, vals[i - 1])
                    val mx = (prev.x + c.x) / 2
                    p.cubicTo(mx, prev.y, mx, c.y, c.x, c.y)
                }
            }
            return p
        }
        listOf(b, a).forEach { s ->
            val line = smooth(s.values)
            val fill = Path().apply {
                addPath(line)
                lineTo(pt(n - 1, 0).x, top + h); lineTo(pt(0, 0).x, top + h); close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(s.color.copy(alpha = 0.32f), s.color.copy(alpha = 0.02f)), startY = top, endY = top + h))
            drawPath(line, s.color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        selected?.takeIf { it in 0 until n }?.let { i ->
            val x = pt(i, 0).x
            drawLine(axisColor.copy(alpha = 0.5f), Offset(x, top), Offset(x, top + h), 1.dp.toPx())
            listOf(a, b).forEach { s ->
                val c = pt(i, s.values.getOrElse(i) { 0 })
                drawCircle(surface, 6.dp.toPx(), c); drawCircle(s.color, 4.dp.toPx(), c)
            }
        }
        for (i in 0 until n) {
            if (n <= 8 || i % 2 == (n - 1) % 2) {
                val t = measurer.measure(labels[i], axisStyle.copy(fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Normal))
                val cx = pt(i, 0).x
                drawText(t, topLeft = Offset((cx - t.size.width / 2).coerceIn(left - 10f, size.width - t.size.width), size.height - t.size.height))
            }
        }
    }
}

/** Tiny trend line for KPI cards. */
@Composable
fun Sparkline(values: List<Long>, color: Color, modifier: Modifier = Modifier.width(84.dp).height(32.dp)) {
    if (values.size < 2) return
    val grow = rememberGrow(values)
    Canvas(modifier) {
        val mx = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        val step = size.width / (values.size - 1)
        val p = Path()
        values.forEachIndexed { i, v ->
            val x = step * i; val y = size.height - size.height * v / mx * grow
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(p, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Rounds the axis top up to 1 / 2 / 2.5 / 5 × 10^k so gridline labels read nicely. */
fun niceMax(v: Long): Long {
    if (v <= 0) return 100
    var mag = 1L
    while (mag * 10 <= v) mag *= 10
    for (m in longArrayOf(1, 2, 25, 5, 10)) {
        val c = if (m == 25L) mag * 5 / 2 else mag * m
        if (c >= v) return c
    }
    return mag * 10
}
