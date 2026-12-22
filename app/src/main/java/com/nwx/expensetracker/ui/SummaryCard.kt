package com.nwx.expensetracker.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.DashboardData
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.Period
import com.nwx.expensetracker.data.PeriodType
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * How spending compares with the period before; null when there is nothing to compare with. A period that
 * is still going on is held against as many days of the one before (see [Period.toCompare]), and today
 * against nothing: what yesterday came to is said, but whether today is less can't be known yet.
 */
internal fun comparison(d: DashboardData, today: LocalDate): String? {
    val period = d.period
    if (d.prevTotal == 0L || today < period.start) return null
    val current = today in period
    if (current && period.type == PeriodType.DAY) return "เมื่อวานใช้ ${Money.format(d.prevTotal)}"
    val before = when (period.type) {
        PeriodType.DAY -> "วัน"
        PeriodType.WEEK -> "สัปดาห์"
        PeriodType.MONTH -> "เดือน"
        PeriodType.YEAR -> "ปี"
        PeriodType.RANGE -> "ช่วง"
    } + if (current && period.type != PeriodType.RANGE) "ก่อน" else "ก่อนหน้า" // "last month", or "the month before that"
    val compared = when {
        !current -> before
        period.type != PeriodType.RANGE -> "ช่วงเดียวกันของ$before"
        today == period.end -> before // as long as this one, so it is all of it
        else -> " ${ChronoUnit.DAYS.between(period.start, today) + 1} วันแรกของ$before"
    }
    val diff = d.totalSoFar - d.prevTotal
    val percent = abs(diff) * 100 / d.prevTotal
    return when {
        d.totalSoFar == 0L -> "${compared.trim()}ใช้ ${Money.format(d.prevTotal)}"
        diff == 0L -> "เท่ากับ$compared"
        percent == 0L -> "ใกล้เคียงกับ$compared"
        diff < 0 -> "▼ น้อยกว่า$compared $percent%"
        percent < 100 -> "▲ มากกว่า$compared $percent%"
        else -> "▲ มากกว่า$compared ${Money.format(diff)}" // "340%" says little
    }
}

/** "7 รายการ · เฉลี่ย ฿217.75/วัน" */
private fun averages(d: DashboardData): String = "${d.expenses.size} รายการ" + when {
    d.period.type == PeriodType.YEAR -> " · เฉลี่ย ${Money.format(d.avgPerMonth)}/เดือน"
    d.period.days > 1 -> " · เฉลี่ย ${Money.format(d.avgPerDay)}/วัน"
    else -> ""
}

/** What the period came to, in few words: while a plan runs, today's budget is the card that stands out. */
@Composable
internal fun SummaryCard(d: DashboardData, today: LocalDate) {
    SectionCard(title = null) {
        // One stop for a screen reader.
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            SummaryLines(
                d, today,
                amountStyle = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                smallColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The same as the card that stands out, for someone without a plan: with the monthly budget, if there is
 * one. Its bubbles drift a little whenever the period changes.
 */
@Composable
internal fun BigSummaryCard(d: DashboardData, today: LocalDate) {
    val budget = d.periodBudget
    val over = budget in 1..<d.total
    // They come to rest: moving on and on would distract from the numbers and use up the battery.
    var driftTo by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(d.period) { driftTo = 1f - driftTo }
    val drift by animateFloatAsState(driftTo, tween(4_000), label = "drift")

    ColoredCard(if (over) BudgetLevel.OVER else BudgetLevel.FINE) { color ->
        Column(
            Modifier
                .drawBehind {
                    // Away from the color of the text, so that it is easier to read on them, not harder.
                    val bubble = (if (color.luminance() > 0.5f) Color.Black else Color.White).copy(alpha = 0.08f)
                    fun bubble(radius: Float, x: Float, y: Float) =
                        drawCircle(bubble, size.height * radius, Offset(size.width * x, size.height * y))
                    bubble(0.75f, 0.92f - 0.08f * drift, 0.05f + 0.15f * drift)
                    bubble(0.35f, 0.10f + 0.06f * drift, 1.05f - 0.1f * drift)
                    bubble(0.12f, 0.55f + 0.1f * drift, 0.25f + 0.2f * drift)
                }
                .padding(20.dp),
        ) {
            SummaryLines(
                d, today,
                amountStyle = MaterialTheme.typography.displaySmall,
                color = color,
                smallColor = color,
                emoji = moodEmoji(d, today),
            )
            if (budget > 0) {
                Spacer(Modifier.height(14.dp))
                Meter(d.total.toFloat() / budget, color = color, track = trackUnder(color), height = 10.dp)
                Spacer(Modifier.height(6.dp))
                val name = if (d.period.type == PeriodType.YEAR) "งบทั้งปี" else "งบทั้งเดือน"
                FactsText(
                    if (over) "เกิน$name ${Money.format(d.total - budget)} · ตั้งไว้ ${Money.format(budget)}"
                    else "เหลือ ${Money.format(budget - d.total)} จาก$name ${Money.format(budget)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                    fontWeight = if (over) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun SummaryLines(
    d: DashboardData,
    today: LocalDate,
    amountStyle: TextStyle,
    color: Color,
    smallColor: Color,
    emoji: String? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("ใช้ไปทั้งหมด", style = MaterialTheme.typography.labelLarge, color = smallColor, modifier = Modifier.weight(1f))
        if (emoji != null) MoodEmoji(emoji)
    }
    AnimatedMoney(value = d.total, style = amountStyle.copy(fontWeight = FontWeight.Bold), color = color)
    Spacer(Modifier.height(4.dp))
    FactsText(averages(d), style = MaterialTheme.typography.bodyMedium, color = smallColor)
    comparison(d, today)?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = smallColor)
    }
}

private fun moodEmoji(d: DashboardData, today: LocalDate): String = when {
    d.total == 0L -> "🌱"
    d.periodBudget > 0 -> when (d.total * 100 / d.periodBudget) {
        in 0..50 -> "😎"
        in 51..80 -> "🙂"
        else -> "😬"
    }
    // Nothing to be glad or sorry about: see [comparison].
    d.prevTotal == 0L || today < d.period.start || (d.period.type == PeriodType.DAY && today in d.period) -> "💸"
    d.totalSoFar < d.prevTotal -> "😊"
    d.totalSoFar > d.prevTotal -> "😅"
    else -> "🙂"
}

/** Pops in with a springy bounce whenever it changes. */
@Composable
private fun MoodEmoji(emoji: String) {
    var shown by rememberSaveable { mutableStateOf("") }
    val scale = remember { Animatable(if (shown == emoji) 1f else 0f) }
    LaunchedEffect(emoji) {
        if (shown == emoji) return@LaunchedEffect
        shown = emoji
        scale.snapTo(0.3f)
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessLow))
    }
    // For the eye only: what it stands for is said in words beside it.
    Text(emoji, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.scale(scale.value).clearAndSetSemantics {})
}
