package com.nwx.expensetracker.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.Bar
import com.nwx.expensetracker.data.Category
import com.nwx.expensetracker.data.Money
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** Ease-out with a small overshoot, so bars "pop" into place. */
private val BackOut = Easing { x ->
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val t = x - 1f
    1f + c3 * t * t * t + c1 * t * t
}

/** Colored circle with the category emoji. */
@Composable
fun CategoryBadge(category: Category, size: Dp = 40.dp) =
    EmojiBadge(category.emoji, Color(category.color).copy(alpha = 0.22f), size)

/** An emoji in a circle, as large as the circle allows: it doesn't grow with the phone's text size. For the eye only. */
@Composable
internal fun EmojiBadge(emoji: String, color: Color, size: Dp = 40.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .background(color, CircleShape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = with(LocalDensity.current) { (size * 0.5f).toSp() })
    }
}

/** Fades and slides its content up the first time it is shown, not each time it is scrolled or navigated back to. */
@Composable
fun Appear(delayMillis: Int = 0, enabled: Boolean = true, content: @Composable () -> Unit) {
    var shown by rememberSaveable { mutableStateOf(!enabled) }
    val progress = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            shown = true
            delay(delayMillis.toLong())
            progress.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
        }
    }
    Box(
        Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 36.dp.toPx()
        }
    ) { content() }
}

/** A money amount that counts up from 0 when it is first shown, and from there to each new value. */
@Composable
fun AnimatedMoney(
    value: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    compact: Boolean = false,
) {
    // Last value drawn; plain holder (not state) so writing it during composition is harmless.
    val lastShown = rememberSaveable { LongArray(1) }
    val from = remember { longArrayOf(lastShown[0]) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(value) {
        from[0] = lastShown[0]
        progress.snapTo(0f)
        progress.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
    val shown = from[0] + ((value - from[0]) * progress.value.toDouble()).roundToLong()
    lastShown[0] = shown
    // With satang all the way if it ends with some, and else without: they would come and go.
    val showSatang = value % 100 != 0L
    Text(
        text = if (compact) Money.compact(shown, showSatang) else Money.format(shown, showSatang),
        style = style,
        color = color,
        // A screen reader reads the amount itself, not the numbers on the way there.
        modifier = modifier.clearAndSetSemantics { text = AnnotatedString(if (compact) Money.compact(value) else Money.format(value)) },
    )
}

/**
 * Short facts with " · " between them, like "งบวันนี้ ฿494 · ใช้ไป ฿157". One that has no room left on a line goes
 * to the next as a whole: with large text an amount stays beside the words that say what it is.
 */
@Composable
internal fun FactsText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, fontWeight: FontWeight? = null) {
    val measurer = rememberTextMeasurer()
    val look = style.copy(fontWeight = fontWeight ?: style.fontWeight)
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val lines = remember(text, look, room, measurer) {
            breakBetweenFacts(text) { measurer.measure(it, look).size.width <= room }
        }
        Text(lines, style = look, color = color)
    }
}

/** [text] with a new line instead of a " · " wherever the next fact no longer [fits] on the line. */
internal fun breakBetweenFacts(text: String, fits: (line: String) -> Boolean): String =
    text.split(" · ").reduce { lines, fact ->
        if (fits("${lines.substringAfterLast('\n')} · $fact")) "$lines · $fact" else "$lines\n$fact"
    }

/** Goes from 0 to 1 once for each [content] of a chart: not again when that is scrolled or navigated back to. */
@Composable
private fun rememberEntrance(content: Any, spec: AnimationSpec<Float>): Animatable<Float, AnimationVector1D> {
    var played by rememberSaveable { mutableIntStateOf(0) }
    val hash = content.hashCode()
    val progress = remember(content) { Animatable(if (played == hash) 1f else 0f) }
    LaunchedEffect(content) {
        played = hash
        progress.animateTo(1f, spec)
    }
    return progress
}

/**
 * Bars grow in with a stagger; tap a bar for a tooltip. The dashed line is the [average] of a bar: so much [per] day, say.
 * With [limits] (one per bar), each bar gets a line at its limit instead, and bars over it turn red.
 * For a screen reader the chart is a slider that goes from bar to bar.
 */
@Composable
fun BarChart(
    bars: List<Bar>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    average: Long = 0,
    per: String = "",
    limits: List<Long>? = null,
) {
    if (bars.isEmpty()) return
    var selected by remember(bars) { mutableStateOf<Int?>(null) }
    val grow = rememberEntrance(bars, tween(1100, easing = LinearEasing))
    val haptic = LocalHapticFeedback.current

    val max = maxOf(bars.maxOfOrNull { it.value } ?: 0L, limits?.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val overColor = MaterialTheme.colorScheme.error
    val limitColor = MaterialTheme.colorScheme.tertiary
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val tipStyle = MaterialTheme.typography.labelMedium.copy(
        color = MaterialTheme.colorScheme.inverseOnSurface,
        fontWeight = FontWeight.SemiBold,
    )
    val tipBg = MaterialTheme.colorScheme.inverseSurface
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val avgColor = MaterialTheme.colorScheme.tertiary

    Column(modifier) {
        fun describe(i: Int): String {
            val limit = limits?.getOrNull(i)
            val amount = Money.format(bars[i].value)
            return "${bars[i].detail}: " + if (limit != null) "ใช้ $amount · งบ ${Money.format(limit)}" else amount
        }
        FactsText(
            text = selected?.let(::describe) ?: if (limits != null) {
                "เส้น = งบของวัน · แท่งสีแดง = ใช้เกิน · แตะแท่งเพื่อดูยอด"
            } else {
                "เส้นประ = ค่าเฉลี่ย ${Money.format(average)}/$per · แตะแท่งเพื่อดูยอด"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (selected != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .pointerInput(bars) {
                    detectTapGestures { offset ->
                        val slot = size.width.toFloat() / bars.size
                        val idx = (offset.x / slot).toInt().coerceIn(0, bars.lastIndex)
                        selected = if (selected == idx) null else idx
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                .semantics {
                    contentDescription = "กราฟแท่ง ${bars.size} แท่ง"
                    stateDescription = selected?.let(::describe) ?: "มากที่สุด ${describe(bars.indices.maxBy { bars[it].value })}"
                    // Before the first bar: none is selected, and the state above is about them all.
                    val position = selected?.let { it + 1f } ?: 0f
                    progressBarRangeInfo = ProgressBarRangeInfo(position, 0f..bars.size.toFloat(), steps = bars.size - 1)
                    setProgress { wanted ->
                        val next = if (wanted > position) ceil(wanted) else floor(wanted)
                        selected = (next.toInt().coerceIn(0, bars.size) - 1).takeIf { it >= 0 }
                        true
                    }
                },
        ) {
            val labelHeight = 18.dp.toPx()
            val topRoom = 28.dp.toPx() // space for the tooltip and the overshoot
            val chartHeight = size.height - labelHeight
            val usable = chartHeight - topRoom
            val slot = size.width / bars.size
            val barWidth = (slot * 0.68f).coerceAtMost(32.dp.toPx())
            val t = grow.value
            val n = bars.size

            drawLine(gridColor, Offset(0f, chartHeight), Offset(size.width, chartHeight), strokeWidth = 2f)
            drawLine(gridColor, Offset(0f, chartHeight - usable), Offset(size.width, chartHeight - usable), strokeWidth = 1f)

            // Right edge of the last label drawn; a label that would overlap it is skipped.
            var labelsEnd = Float.NEGATIVE_INFINITY
            bars.forEachIndexed { i, bar ->
                if (bar.value > 0) {
                    val delayFrac = if (n > 1) i.toFloat() / (n - 1) * 0.45f else 0f
                    val local = ((t - delayFrac) / 0.55f).coerceIn(0f, 1f)
                    val full = (bar.value.toFloat() / max * usable).coerceAtLeast(3.dp.toPx())
                    val h = full * BackOut.transform(local)
                    if (h > 0f) {
                        val x = i * slot + (slot - barWidth) / 2
                        val active = selected == null || selected == i
                        val over = limits != null && bar.value > (limits.getOrNull(i) ?: Long.MAX_VALUE)
                        val base = if (over) overColor else color
                        val c = if (active) base else base.copy(alpha = 0.3f)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(c, c.copy(alpha = c.alpha * 0.55f)),
                                startY = chartHeight - h,
                                endY = chartHeight,
                            ),
                            topLeft = Offset(x, chartHeight - h),
                            size = Size(barWidth, h),
                            cornerRadius = CornerRadius(barWidth / 4, barWidth / 4),
                        )
                    }
                }
                if (bar.showLabel) {
                    val layout = measurer.measure(AnnotatedString(bar.label), labelStyle)
                    val lx = (i * slot + slot / 2 - layout.size.width / 2)
                        .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
                    if (lx >= labelsEnd + 2.dp.toPx()) {
                        drawText(layout, topLeft = Offset(lx, chartHeight + 3.dp.toPx()))
                        labelsEnd = lx + layout.size.width
                    }
                }
            }

            limits?.forEachIndexed { i, limit ->
                if (i < n) {
                    val y = chartHeight - limit.toFloat() / max * usable
                    val inset = slot * 0.06f
                    drawLine(
                        color = limitColor,
                        start = Offset(i * slot + inset, y),
                        end = Offset((i + 1) * slot - inset, y),
                        strokeWidth = 2.dp.toPx(),
                        alpha = t.coerceIn(0f, 1f),
                    )
                }
            }

            if (average > 0 && limits == null) {
                val y = chartHeight - average.toFloat() / max * usable
                drawLine(
                    color = avgColor,
                    start = Offset(0f, y),
                    end = Offset(size.width * t, y),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                )
            }

            val si = selected
            if (si != null && bars[si].value > 0) {
                val layout = measurer.measure(AnnotatedString(Money.compact(bars[si].value)), tipStyle)
                val padH = 8.dp.toPx()
                val padV = 4.dp.toPx()
                val w = layout.size.width + padH * 2
                val h = layout.size.height + padV * 2
                val barTop = chartHeight - bars[si].value.toFloat() / max * usable
                val x = (si * slot + slot / 2 - w / 2).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
                val y = (barTop - h - 4.dp.toPx()).coerceAtLeast(0f)
                drawRoundRect(tipBg, Offset(x, y), Size(w, h), CornerRadius(6.dp.toPx(), 6.dp.toPx()))
                drawText(layout, topLeft = Offset(x + padH, y + padV))
            }
        }
    }
}

/**
 * Donut that sweeps in with a little swirl. Tap a slice to select it; the selected slice
 * gets thicker and the others fade.
 */
@Composable
fun DonutChart(
    slices: List<Pair<Color, Long>>,
    modifier: Modifier = Modifier,
    selectedIndex: Int? = null,
    onSliceClick: ((Int) -> Unit)? = null,
    center: @Composable () -> Unit = {},
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val sweep = rememberEntrance(slices, tween(1100, easing = FastOutSlowInEasing))
    val dim by animateFloatAsState(if (selectedIndex != null) 1f else 0f, tween(350), label = "donutDim")
    val total = slices.sumOf { it.second }.toFloat()
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier.pointerInput(slices, onSliceClick) {
            val click = onSliceClick ?: return@pointerInput
            detectTapGestures { o ->
                if (total <= 0f) return@detectTapGestures
                val dx = o.x - size.width / 2f
                val dy = o.y - size.height / 2f
                val r = sqrt(dx * dx + dy * dy)
                val outer = min(size.width, size.height) / 2f
                if (r < outer * 0.55f || r > outer) return@detectTapGestures
                var angle = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat() + 90f
                if (angle < 0f) angle += 360f
                var acc = 0f
                slices.forEachIndexed { i, (_, v) ->
                    acc += v / total * 360f
                    if (angle <= acc) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        click(i)
                        return@detectTapGestures
                    }
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.14f
            val d = size.minDimension - stroke * 1.5f
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
            val arcSize = Size(d, d)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            if (total > 0f) {
                val p = sweep.value
                var start = -90f - 120f * (1f - p)
                val gap = if (slices.size > 1) 1.5f else 0f
                slices.forEachIndexed { i, (c, v) ->
                    val angle = v / total * 360f * p
                    val isSelected = selectedIndex == i
                    val alpha = if (selectedIndex == null || isSelected) 1f else 1f - 0.7f * dim
                    val width = if (isSelected) stroke * (1f + 0.45f * dim) else stroke
                    if (angle > gap) {
                        drawArc(
                            c.copy(alpha = alpha), start + gap / 2, angle - gap, false, topLeft, arcSize,
                            style = Stroke(width),
                        )
                    }
                    start += angle
                }
            }
        }
        center()
    }
}
