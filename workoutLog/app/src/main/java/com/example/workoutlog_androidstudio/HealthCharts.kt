package com.example.workoutlog_androidstudio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

// ---------------------------------------------------------------------------
// Shared chart kit: a clean, health-app style look for every graph in the app.
//
//  - A summary header above the chart (small caps label, big number, muted
//    date caption) that switches to the touched point while you scrub.
//  - Soft solid gridlines with the values on the RIGHT edge, faint dotted
//    vertical lines at each period start, short period labels underneath.
//  - Fully rounded bars / a smooth line with a fade underneath.
//  - Tap or drag sideways across the chart to inspect any point; everything
//    else dims while one is picked. Vertical swipes still scroll the page.
//  - A segmented range picker with a sliding thumb.
// ---------------------------------------------------------------------------

/** One value on a chart. [highlight] marks points drawn with more emphasis
 *  (a new best, for example). */
data class ChartPoint(val date: LocalDate, val value: Float, val highlight: Boolean = false)

/** The time window shown on the x axis, both ends inclusive. */
data class ChartWindow(val start: LocalDate, val end: LocalDate) {
    val days: Long get() = ChronoUnit.DAYS.between(start, end).coerceAtLeast(0L) + 1L
}

val ChartGrid = Color(0xFF2A2A2E)
val ChartTrack = Color(0xFF232327)
private val ChartThumb = Color(0xFF3A3A40)
private val CHART_LABEL_GUTTER = 36.dp
private val CHART_X_LABEL_ROW = 20.dp

// ---------------------------------------------------------------------------
// Header + range picker
// ---------------------------------------------------------------------------

/**
 * The block above a chart: "BEST" / "142.5 kg" / "1 Sep – 6 Dec 2026".
 * [badge] sits top-right, e.g. the change over the range.
 */
@Composable
fun ChartSummaryHeader(
    label: String,
    value: String,
    unit: String,
    caption: String,
    modifier: Modifier = Modifier,
    labelColor: Color = AppTextMuted,
    badge: String? = null,
    badgePositive: Boolean = true
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = labelColor,
                maxLines = 1
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppTextPrimary,
                    maxLines = 1
                )
                if (unit.isNotBlank()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = AppTextSecondary,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
            }
            Text(
                text = caption,
                style = MaterialTheme.typography.labelMedium,
                color = AppTextSecondary,
                maxLines = 1
            )
        }
        if (badge != null) {
            Spacer(modifier = Modifier.width(8.dp))
            ChartChangeBadge(text = badge, positive = badgePositive)
        }
    }
}

/** Small rounded badge for a change over the range, e.g. "+7.5 kg". */
@Composable
fun ChartChangeBadge(text: String, positive: Boolean) {
    val color = if (positive) AppSuccess else AppDanger
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** Segmented control with a thumb that slides to the picked option. */
@Composable
fun ChartRangePicker(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ChartTrack)
            .padding(2.dp)
    ) {
        val segment = maxWidth / options.size
        val thumbX by animateDpAsState(
            targetValue = segment * selectedIndex,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
            label = "rangeThumb"
        )
        Box(
            modifier = Modifier
                .offset(x = thumbX)
                .width(segment)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(ChartThumb)
        )
        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { index, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (index == selectedIndex) FontWeight.Bold else FontWeight.Medium,
                        color = if (index == selectedIndex) AppTextPrimary else AppTextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Bar chart
// ---------------------------------------------------------------------------

/**
 * Rounded bars placed by date across [window]. Each bar covers [bucketDays]
 * days (1 = a day, 7 = a week, 30 = a month), and is as wide as that slot
 * allows. Bars grow in when the data changes. [selectedIndex] is controlled
 * by the caller so the header can show the picked bar.
 */
@Composable
fun HealthBarChart(
    points: List<ChartPoint>,
    window: ChartWindow,
    bucketDays: Int,
    selectedIndex: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    color: Color = AppAccent,
    emptyText: String = "No data in this range."
) {
    if (points.isEmpty()) {
        ChartEmpty(height, emptyText, modifier)
        return
    }
    val maxValue = points.maxOf { it.value }.coerceAtLeast(0.0001f)
    val ticks = remember(maxValue) { niceTicks(0f, maxValue) }
    val axisMax = ticks.last()
    val progress = remember(points, window) { Animatable(0f) }
    LaunchedEffect(points, window) { progress.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }

    ChartFrame(
        points = points,
        window = window,
        ticks = ticks,
        axisMin = 0f,
        axisMax = axisMax,
        bucketDays = bucketDays,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        height = height,
        modifier = modifier
    ) { geo ->
        points.forEachIndexed { i, p ->
            // Width from the part of the bucket inside the window, so a
            // half-shown month gets a bar that stays inside the chart.
            val slot = geo.dayWidth * geo.spanDays(i)
            val barW = (slot * 0.62f).coerceIn(2.dp.toPx(), 22.dp.toPx())
            val radius = CornerRadius(minOf(barW / 2f, 6.dp.toPx()))
            val x = geo.xOf(i).coerceIn(barW / 2f, geo.plotRight - barW / 2f)
            val top = geo.yOf(p.value * progress.value)
            val h = (geo.chartBottom - top).coerceAtLeast(if (p.value > 0f) 2.dp.toPx() else 0f)
            val dim = selectedIndex != null && selectedIndex != i
            val base = if (p.highlight || selectedIndex == i) color else color.copy(alpha = 0.78f)
            drawRoundRect(
                color = if (dim) base.copy(alpha = 0.28f) else base,
                topLeft = Offset(x - barW / 2f, geo.chartBottom - h),
                size = Size(barW, h),
                cornerRadius = radius
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Line chart
// ---------------------------------------------------------------------------

/**
 * A line through [points] placed by date across [window], with a soft fade
 * underneath. Highlighted points get a solid dot. [backgroundPoints] are drawn
 * as faint dots behind the line (raw weigh-ins under a trend line, say).
 * [reference] draws a dashed horizontal line labelled [referenceLabel].
 * The y axis hugs the data rather than starting at zero, so change is visible.
 */
@Composable
fun HealthLineChart(
    points: List<ChartPoint>,
    window: ChartWindow,
    selectedIndex: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    color: Color = AppAccent,
    backgroundPoints: List<ChartPoint> = emptyList(),
    reference: Float? = null,
    referenceLabel: String? = null,
    showAllDots: Boolean = true,
    emptyText: String = "No data in this range."
) {
    if (points.isEmpty()) {
        ChartEmpty(height, emptyText, modifier)
        return
    }
    val all = points.map { it.value } + backgroundPoints.map { it.value } + listOfNotNull(reference)
    val lo = all.min()
    val hi = all.max()
    val ticks = remember(lo, hi) { niceTicks(lo, hi, padded = true) }
    val progress = remember(points, window) { Animatable(0f) }
    LaunchedEffect(points, window) { progress.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    val measurer = rememberTextMeasurer()
    val refStyle = TextStyle(color = AppTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)

    ChartFrame(
        points = points,
        window = window,
        ticks = ticks,
        axisMin = ticks.first(),
        axisMax = ticks.last(),
        bucketDays = 1,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        height = height,
        modifier = modifier
    ) { geo ->
        if (reference != null) {
            val ry = geo.yOf(reference)
            drawLine(
                color = AppTextSecondary.copy(alpha = 0.7f),
                start = Offset(0f, ry),
                end = Offset(geo.plotRight, ry),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
            )
            if (referenceLabel != null) {
                val l = measurer.measure(referenceLabel, refStyle)
                drawText(l, topLeft = Offset(4.dp.toPx(), ry - l.size.height - 2.dp.toPx()))
            }
        }

        val dim = selectedIndex != null
        backgroundPoints.forEach { p ->
            drawCircle(
                AppTextMuted.copy(alpha = if (dim) 0.25f else 0.55f),
                radius = 2.2.dp.toPx(),
                center = Offset(geo.xOfDate(p.date), geo.yOf(p.value))
            )
        }

        val pts = points.indices.map { Offset(geo.xOf(it), geo.yOf(points[it].value)) }
        clipRect(right = geo.plotRight * progress.value + 8.dp.toPx()) {
            if (pts.size >= 2) {
                val line = smoothPath(pts)
                val area = Path().apply {
                    addPath(line)
                    lineTo(pts.last().x, geo.chartBottom)
                    lineTo(pts.first().x, geo.chartBottom)
                    close()
                }
                drawPath(
                    area,
                    brush = Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = if (dim) 0.12f else 0.26f), color.copy(alpha = 0f)),
                        startY = pts.minOf { it.y },
                        endY = geo.chartBottom
                    )
                )
                drawPath(
                    line,
                    color = if (dim) color.copy(alpha = 0.55f) else color,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            points.forEachIndexed { i, p ->
                if (i == selectedIndex) return@forEachIndexed
                when {
                    p.highlight -> {
                        drawCircle(AppSurface, radius = 5.5.dp.toPx(), center = pts[i])
                        drawCircle(color, radius = 4.dp.toPx(), center = pts[i])
                    }
                    showAllDots || pts.size == 1 -> {
                        drawCircle(AppSurface, radius = 3.dp.toPx(), center = pts[i])
                        drawCircle(color, radius = 3.dp.toPx(), center = pts[i], style = Stroke(1.6.dp.toPx()))
                    }
                }
            }
        }
        selectedIndex?.let { i ->
            val p = pts.getOrNull(i) ?: return@let
            drawCircle(color.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = p)
            drawCircle(AppSurface, radius = 6.dp.toPx(), center = p)
            drawCircle(color, radius = 4.5.dp.toPx(), center = p)
        }
    }
}

// ---------------------------------------------------------------------------
// Frame shared by both charts: grid, axes, scrubbing
// ---------------------------------------------------------------------------

/** Coordinates handed to a chart's drawing block. */
class ChartGeometry(
    val plotRight: Float,
    val chartBottom: Float,
    val dayWidth: Float,
    private val xOfDateFn: (LocalDate) -> Float,
    private val yOfFn: (Float) -> Float,
    private val pointX: List<Float>,
    private val pointSpan: List<Long>
) {
    fun xOfDate(d: LocalDate): Float = xOfDateFn(d)
    fun yOf(v: Float): Float = yOfFn(v)
    fun xOf(index: Int): Float = pointX[index]
    /** Days of this point's bucket that fall inside the window. */
    fun spanDays(index: Int): Long = pointSpan[index]
}

@Composable
private fun ChartFrame(
    points: List<ChartPoint>,
    window: ChartWindow,
    ticks: List<Float>,
    axisMin: Float,
    axisMax: Float,
    bucketDays: Int,
    selectedIndex: Int?,
    onSelect: (Int?) -> Unit,
    height: Dp,
    modifier: Modifier,
    content: DrawScope.(ChartGeometry) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val axisStyle = TextStyle(color = AppTextMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    val haptics = LocalHapticFeedback.current
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val xTicks = remember(window) { periodTicks(window) }

    // Each point's bucket clipped to the window: a month bar whose month
    // started before the window (or ends after today) only covers the
    // visible days, and sits in the middle of them.
    val visible: List<Pair<Long, Long>> = remember(points, window, bucketDays) {
        points.map { p ->
            val s = if (p.date.isBefore(window.start)) window.start else p.date
            val endRaw = chartBucketEnd(p.date, bucketDays)
            val e = if (endRaw.isAfter(window.end)) window.end else endRaw
            val first = ChronoUnit.DAYS.between(window.start, s)
            first to (ChronoUnit.DAYS.between(window.start, e) - first + 1).coerceAtLeast(1L)
        }
    }

    // Same maths as the drawing, for hit-testing.
    fun pointXs(width: Float, gutter: Float, inset: Float): List<Float> {
        val plotW = width - gutter - inset * 2
        val dayW = plotW / window.days.toFloat()
        return visible.map { (first, span) -> inset + (first + span / 2f) * dayW }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height + CHART_X_LABEL_ROW)
            .pointerInput(points, window) {
                val gutter = CHART_LABEL_GUTTER.toPx()
                val inset = 6.dp.toPx()
                fun nearest(x: Float): Int? {
                    val xs = pointXs(size.width.toFloat(), gutter, inset)
                    return xs.indices.minByOrNull { abs(xs[it] - x) }
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val before = currentSelected
                    var dragging = false
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!dragging) {
                                val hit = nearest(down.position.x)
                                currentOnSelect(if (hit == before) null else hit)
                            }
                            break
                        }
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (!dragging) {
                            if (abs(dy) > slop && abs(dy) > abs(dx)) break // page scroll wins
                            if (abs(dx) > slop) dragging = true
                        }
                        if (dragging) {
                            change.consume()
                            val hit = nearest(change.position.x)
                            if (hit != currentSelected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelect(hit)
                            }
                        }
                    }
                }
            }
    ) {
        val gutter = CHART_LABEL_GUTTER.toPx()
        val inset = 6.dp.toPx()
        val chartBottom = height.toPx()
        val chartTop = 8.dp.toPx()
        val plotRight = size.width - gutter
        val plotW = plotRight - inset * 2
        val dayW = plotW / window.days.toFloat()
        fun xOfDate(d: LocalDate): Float = inset + (ChronoUnit.DAYS.between(window.start, d) + 0.5f) * dayW
        fun yOf(v: Float): Float =
            chartBottom - (chartBottom - chartTop) * ((v - axisMin) / (axisMax - axisMin).coerceAtLeast(0.0001f))

        // Vertical dotted lines at each period start, labels underneath.
        xTicks.forEach { (date, label) ->
            val x = inset + ChronoUnit.DAYS.between(window.start, date) * dayW
            drawLine(
                color = ChartGrid,
                start = Offset(x, chartTop),
                end = Offset(x, chartBottom),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))
            )
            val l = measurer.measure(label, axisStyle)
            if (x + 3.dp.toPx() + l.size.width <= plotRight) {
                drawText(l, topLeft = Offset(x + 3.dp.toPx(), chartBottom + 4.dp.toPx()))
            }
        }

        // Horizontal gridlines with values on the right.
        ticks.forEachIndexed { index, value ->
            val y = yOf(value)
            drawLine(
                color = if (index == 0) AppBorder.copy(alpha = 1f) else ChartGrid.copy(alpha = 0.8f),
                start = Offset(0f, y),
                end = Offset(plotRight, y),
                strokeWidth = 1.dp.toPx()
            )
            val l = measurer.measure(formatTick(value, ticks), axisStyle)
            drawText(l, topLeft = Offset(plotRight + 6.dp.toPx(), y - l.size.height / 2f))
        }

        val xs = pointXs(size.width, gutter, inset)
        val geo = ChartGeometry(plotRight, chartBottom, dayW, { xOfDate(it) }, { yOf(it) }, xs, visible.map { it.second })

        // Guide line behind the selected point.
        selectedIndex?.let { i ->
            val x = xs.getOrNull(i) ?: return@let
            drawLine(
                color = AppTextSecondary.copy(alpha = 0.6f),
                start = Offset(x, 0f),
                end = Offset(x, chartBottom),
                strokeWidth = 1.dp.toPx()
            )
        }

        content(geo)
    }
}

@Composable
private fun ChartEmpty(height: Dp, text: String, modifier: Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().height(height + CHART_X_LABEL_ROW),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = AppTextMuted)
    }
}

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

/** Smooth curve through the points that never overshoots between them
 *  (monotone cubic), so a flat stretch stays flat. */
private fun smoothPath(pts: List<Offset>): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts[0].x, pts[0].y)
    if (pts.size == 2) {
        path.lineTo(pts[1].x, pts[1].y)
        return path
    }
    val n = pts.size
    val slopes = FloatArray(n - 1) { i ->
        val dx = pts[i + 1].x - pts[i].x
        if (dx == 0f) 0f else (pts[i + 1].y - pts[i].y) / dx
    }
    val tangents = FloatArray(n) { i ->
        when (i) {
            0 -> slopes[0]
            n - 1 -> slopes[n - 2]
            else -> if (slopes[i - 1] * slopes[i] <= 0f) 0f else (slopes[i - 1] + slopes[i]) / 2f
        }
    }
    for (i in 0 until n - 1) {
        val p0 = pts[i]
        val p1 = pts[i + 1]
        val dx = (p1.x - p0.x) / 3f
        path.cubicTo(p0.x + dx, p0.y + tangents[i] * dx, p1.x - dx, p1.y - tangents[i + 1] * dx, p1.x, p1.y)
    }
    return path
}

/** About four evenly spaced round values covering [lo]..[hi]. With [padded]
 *  the range is not forced to start at zero. */
internal fun niceTicks(lo: Float, hi: Float, padded: Boolean = false): List<Float> {
    var low = if (padded) lo else 0f
    var high = hi
    if (high - low < 0.0001f) {
        high += if (padded) maxOf(1f, abs(high) * 0.05f) else 1f
        if (padded) low -= maxOf(1f, abs(low) * 0.05f)
    }
    val rough = (high - low) / 4f
    val mag = 10.0.pow(floor(log10(rough.toDouble()))).toFloat()
    val step = listOf(1f, 2f, 2.5f, 5f, 10f).map { it * mag }.first { it >= rough }
    val start = floor(low / step) * step
    val end = ceil(high / step) * step
    val out = mutableListOf<Float>()
    var v = start
    while (v <= end + step / 2f) {
        out += v
        v += step
    }
    if (out.size < 2) out += start + step
    return out
}

private fun formatTick(value: Float, ticks: List<Float>): String {
    val step = if (ticks.size >= 2) ticks[1] - ticks[0] else 1f
    return when {
        abs(value) >= 10000f -> formatDecimal(Math.round(value / 100f) / 10.0) + "k"
        step < 1f -> formatDecimal(Math.round(value * 10f) / 10.0)
        else -> Math.round(value).toString()
    }
}

/** Where the x axis gets a dotted line and label, depending on how long the
 *  window is: days of the week, weeks, months or years. */
private fun periodTicks(window: ChartWindow): List<Pair<LocalDate, String>> {
    val days = window.days
    val out = mutableListOf<Pair<LocalDate, String>>()
    when {
        days <= 8 -> {
            var d = window.start
            while (!d.isAfter(window.end)) {
                out += d to d.dayOfWeek.name.take(1)
                d = d.plusDays(1)
            }
        }
        days <= 45 -> {
            var d = window.start
            while (d.dayOfWeek != DayOfWeek.MONDAY) d = d.plusDays(1)
            while (!d.isAfter(window.end)) {
                out += d to d.dayOfMonth.toString()
                d = d.plusWeeks(1)
            }
        }
        days <= 400 -> {
            var d = window.start.withDayOfMonth(1).let { if (it.isBefore(window.start)) it.plusMonths(1) else it }
            val fmt = DateTimeFormatter.ofPattern(if (days > 200) "MMMMM" else "MMM")
            while (!d.isAfter(window.end)) {
                out += d to d.format(fmt)
                d = d.plusMonths(1)
            }
        }
        else -> {
            val years = days / 365
            val stepMonths = when {
                years >= 4 -> 12L
                years >= 2 -> 6L
                else -> 3L
            }
            var d = window.start.withDayOfMonth(1).let { if (it.isBefore(window.start)) it.plusMonths(1) else it }
            while ((d.monthValue - 1) % stepMonths.toInt() != 0) d = d.plusMonths(1)
            while (!d.isAfter(window.end)) {
                out += d to if (d.monthValue == 1) d.year.toString() else d.format(DateTimeFormatter.ofPattern("MMM"))
                d = d.plusMonths(stepMonths)
            }
        }
    }
    return out
}

/** "1 Sep – 6 Dec 2026", dropping the repeated year or month where it can. */
fun chartWindowCaption(start: LocalDate, end: LocalDate): String {
    if (start == end) return end.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
    val left = when {
        start.year != end.year -> start.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
        start.month != end.month -> start.format(DateTimeFormatter.ofPattern("d MMM"))
        else -> start.dayOfMonth.toString()
    }
    return "$left – ${end.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}"
}

/** Last day of the bucket that starts on [start]. */
fun chartBucketEnd(start: LocalDate, bucketDays: Int): LocalDate = when {
    bucketDays >= 28 -> start.withDayOfMonth(start.lengthOfMonth())
    bucketDays >= 7 -> start.plusDays(6)
    else -> start
}

/** Start of the bucket that holds [date]: the day, the Monday of its week,
 *  or the 1st of its month. */
fun chartBucketStart(date: LocalDate, bucketDays: Int): LocalDate = when {
    bucketDays >= 28 -> date.withDayOfMonth(1)
    bucketDays >= 7 -> date.minusDays((date.dayOfWeek.value - 1).toLong())
    else -> date
}
