package com.nwx.expensetracker.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What happens to the part of a day's limit that isn't spent. */
enum class LeftoverMode {
    /** Spread over the days left, so the following days' limits grow a little. */
    ROLLOVER,
    /** Set aside as extra savings when the day ends, so later limits stay the same. */
    SAVE,
}

/** A bill due in the period. Its [planned] amount is held back until it is paid; after that, what was paid counts. */
data class PlannedBill(
    val name: String,
    val planned: Long,
    val paidOn: LocalDate? = null,
    val paid: Long = 0,
)

/** One budget period, e.g. payday to the day before the next payday. Amounts are in satang. */
data class SavingsPlan(
    val start: LocalDate,
    val end: LocalDate,
    /** Money available for the period on [start], savings not included. */
    val startingMoney: Long,
    /** To still have at the end of the period. */
    val savingsTarget: Long,
    /** Emergency money that stays untouched. */
    val reserve: Long = 0,
    val bills: List<PlannedBill> = emptyList(),
    val mode: LeftoverMode = LeftoverMode.ROLLOVER,
) {
    init {
        require(!end.isBefore(start)) { "period ends before it starts" }
        require(startingMoney >= 0 && savingsTarget >= 0 && reserve >= 0) { "negative amount" }
        require(bills.all { it.planned >= 0 && it.paid >= 0 }) { "negative bill" }
    }

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}

data class DayBudget(
    val date: LocalDate,
    /** May be spent on [date]; 0 once the money for spending has run out. */
    val limit: Long,
    /** Spent on [date], bills not included. */
    val spent: Long,
    /** Days left in the period, [date] included. */
    val daysLeft: Int,
    /** Money for spending left for the rest of the period after this day's spending; negative = overspent. */
    val left: Long,
    /** Saved on top of the target: leftovers set aside before [date] in [LeftoverMode.SAVE], and what else was put into savings by [date]. */
    val savedExtra: Long,
) {
    /** Left to spend on [date]; negative = over the day's limit. */
    val remaining: Long get() = limit - spent
}

object DailyBudget {
    /**
     * Today's limit: the money for spending that is still left, shared evenly over the days left.
     * It is worked out again from the records every time, so edits to earlier days and days the
     * app wasn't opened need no special handling.
     *
     * [spentByDay]: spending per day, bill payments excluded. [incomeByDay]: money received during the period.
     * [extraSavingsByDay]: put into savings beyond the target; it can't be spent any more.
     */
    fun today(
        plan: SavingsPlan,
        today: LocalDate,
        spentByDay: Map<LocalDate, Long>,
        incomeByDay: Map<LocalDate, Long> = emptyMap(),
        extraSavingsByDay: Map<LocalDate, Long> = emptyMap(),
    ): DayBudget {
        require(today in plan) { "$today is outside the period" }
        return history(plan, today, spentByDay, incomeByDay, extraSavingsByDay).last()
    }

    /** Every day's budget from the start of the period through [until] (at most the last day). */
    fun history(
        plan: SavingsPlan,
        until: LocalDate,
        spentByDay: Map<LocalDate, Long>,
        incomeByDay: Map<LocalDate, Long> = emptyMap(),
        extraSavingsByDay: Map<LocalDate, Long> = emptyMap(),
    ): List<DayBudget> {
        require(!until.isBefore(plan.start)) { "$until is before the period" }
        val last = if (until.isAfter(plan.end)) plan.end else until
        val days = ArrayList<DayBudget>()
        var income = 0L
        var spentBefore = 0L
        var leftovers = 0L // set aside, and not in the savings yet
        var extraSavings = 0L
        var day = plan.start
        while (true) {
            income += incomeByDay[day] ?: 0L
            // The leftovers go into the savings first: they were taken out of the money to spend already.
            val extra = extraSavingsByDay[day] ?: 0L
            leftovers = (leftovers - extra).coerceAtLeast(0L)
            extraSavings += extra
            val savedExtra = leftovers + extraSavings
            val bills = plan.bills.sumOf { b -> if (b.paidOn != null && !b.paidOn.isAfter(day)) b.paid else b.planned }
            val forSpending = plan.startingMoney + income - bills - plan.savingsTarget - plan.reserve
            val available = forSpending - spentBefore - savedExtra
            val daysLeft = ChronoUnit.DAYS.between(day, plan.end).toInt() + 1
            val limit = if (available > 0) available / daysLeft else 0L
            val spent = spentByDay[day] ?: 0L
            days += DayBudget(day, limit, spent, daysLeft, available - spent, savedExtra)
            if (day == last) return days
            if (plan.mode == LeftoverMode.SAVE) leftovers += (limit - spent).coerceAtLeast(0L)
            spentBefore += spent
            day = day.plusDays(1)
        }
    }

    /** Saved in a finished period: what is left after bills and spending, not counting the untouched reserve. */
    fun saved(plan: SavingsPlan, spentByDay: Map<LocalDate, Long>, incomeByDay: Map<LocalDate, Long> = emptyMap()): Long {
        val income = incomeByDay.filterKeys { it in plan }.values.sum()
        val spent = spentByDay.filterKeys { it in plan }.values.sum()
        val bills = plan.bills.sumOf { if (it.paidOn != null) it.paid else it.planned }
        return plan.startingMoney + income - bills - spent - plan.reserve
    }

    /** Savings needed per period to reach [goal] from [saved] in [periodsLeft] periods, rounded up. */
    fun targetPerPeriod(goal: Long, saved: Long, periodsLeft: Int): Long {
        require(periodsLeft > 0) { "no periods left" }
        val missing = (goal - saved).coerceAtLeast(0L)
        return (missing + periodsLeft - 1) / periodsLeft
    }
}
