package com.nwx.expensetracker.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.DayBudget
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.PlanStatus

/** What the card about today says, around the amount that is left to spend ([DayBudget.remaining]). */
internal data class TodayWords(val level: BudgetLevel, val title: String, val outlook: String)

internal fun todayWords(status: PlanStatus, day: DayBudget): TodayWords {
    val target = status.plan.target
    val tomorrow = status.tomorrowLimit
    val nearlyUsed = day.spent * 10 >= day.limit * 8
    // Nothing to spend today and nothing spent: the money for the whole period is gone.
    val nothingLeft = day.limit == 0L && day.spent == 0L

    val payday = if (day.daysLeft == 1) "พรุ่งนี้เงินเข้า" else "อีก ${day.daysLeft} วันเงินเข้า"
    // What was put aside on earlier days goes first, before the target does.
    val saved = day.savedExtra + minOf(day.left, 0)
    val goal = when {
        saved < 0 && target > 0 -> "ขาดจากเป้า ${Money.format(-saved)}"
        saved < 0 -> "ใช้เกินแผน ${Money.format(-saved)}"
        status.pots.isNotEmpty() && status.pots.all { it.due == 0L } && target > 0 -> "เก็บครบแล้ว ${Money.format(target)}"
        target > 0 -> "ยังเก็บได้ตามเป้า ${Money.format(target)}"
        else -> null
    }
    val extra = if (saved > 0) "เก็บเพิ่มแล้ว ${Money.format(saved)}" else null

    return TodayWords(
        level = when {
            day.remaining < 0 || day.left < 0 -> BudgetLevel.OVER
            nearlyUsed -> BudgetLevel.NEARLY_USED
            else -> BudgetLevel.FINE
        },
        title = when {
            day.remaining < 0 -> "วันนี้ใช้เกินงบ"
            nothingLeft -> "เงินใช้ของรอบนี้หมดแล้ว"
            day.remaining == 0L -> "งบวันนี้หมดพอดี"
            nearlyUsed -> "งบวันนี้ใกล้หมด เหลือ"
            else -> "วันนี้ใช้ได้อีก"
        },
        // Once today's money is gone, the question is what that means for tomorrow.
        outlook = when {
            day.remaining > 0 || nothingLeft || tomorrow == null -> listOfNotNull(payday, goal, extra)
            tomorrow > 0 && target > 0 -> listOf("พรุ่งนี้ใช้ได้ ${Money.format(tomorrow)} แล้วยังเก็บได้ตามเป้า")
            tomorrow > 0 -> listOf("พรุ่งนี้ใช้ได้ ${Money.format(tomorrow)}", payday)
            else -> listOfNotNull("เงินใช้ของรอบนี้หมดแล้ว", goal, payday)
        }.joinToString(" · "),
    )
}

/** While a plan runs: what is left to spend today. On the dashboard it opens the plan ([onOpen]). */
@Composable
internal fun TodayBudgetCard(status: PlanStatus, onOpen: (() -> Unit)? = null) {
    val day = status.today ?: return
    val words = todayWords(status, day)
    ColoredCard(words.level, onClick = onOpen?.let { "ดูแผน" to it }) { color ->
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(words.title, style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.weight(1f))
                if (onOpen != null) {
                    // For the eye: a screen reader says what a tap on the card does.
                    Row(Modifier.padding(start = 8.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                        Text("ดูแผน", style = MaterialTheme.typography.labelLarge, color = color)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = color)
                    }
                }
            }
            AnimatedMoney(
                value = day.remaining,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = color,
            )
            Spacer(Modifier.height(4.dp))
            Column(Modifier.padding(end = 8.dp)) {
                FactsText(
                    "งบวันนี้ ${Money.format(day.limit)} · ใช้ไป ${Money.format(day.spent)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                )
                Spacer(Modifier.height(10.dp))
                Meter(
                    if (day.limit > 0) day.spent.toFloat() / day.limit else 1f,
                    color = color,
                    track = trackUnder(color),
                    height = 10.dp,
                )
                Spacer(Modifier.height(10.dp))
                FactsText(
                    words.outlook,
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                    fontWeight = if (words.level == BudgetLevel.OVER) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}
