package com.nwx.expensetracker.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** When money comes in. Each budget period ends the day before the next payday. */
sealed interface Cycle {
    /** On [day] of every month; in a shorter month, on its last day (so 31 = the end of every month). */
    data class Monthly(val day: Int) : Cycle {
        init {
            require(day in 1..31) { "day of month $day" }
        }
    }

    /** Every week on [day], e.g. weekly pocket money. */
    data class Weekly(val day: DayOfWeek) : Cycle

    /** A Thai civil servant's salary paid in one round a month: on the pay day in [GovernmentPay]. */
    data object GovernmentSalary : Cycle

    /** The first payday after [date]. */
    fun nextPayday(date: LocalDate): LocalDate = when (this) {
        is Monthly -> {
            val inMonth = date.withDayOfMonth(minOf(day, date.lengthOfMonth()))
            if (inMonth.isAfter(date)) {
                inMonth
            } else {
                val next = date.plusMonths(1)
                next.withDayOfMonth(minOf(day, next.lengthOfMonth()))
            }
        }
        is Weekly -> date.with(TemporalAdjusters.next(day))
        GovernmentSalary -> GovernmentPay.nextSalaryDay(date)
    }

    /** Last day of a period that starts on [start]: the day before the next payday. */
    fun periodEnd(start: LocalDate): LocalDate = nextPayday(start).minusDays(1)

    fun encode(): String = when (this) {
        is Monthly -> "M$day"
        is Weekly -> "W${day.value}"
        // 1: paid in one round. Pay in two rounds would need its own code.
        GovernmentSalary -> "G1"
    }

    companion object {
        fun decode(s: String): Cycle? {
            val n = s.drop(1).toIntOrNull() ?: return null
            return when (s.firstOrNull()) {
                'M' -> if (n in 1..31) Monthly(n) else null
                'W' -> if (n in 1..7) Weekly(DayOfWeek.of(n)) else null
                'G' -> if (n == 1) GovernmentSalary else null
                else -> null
            }
        }
    }
}

/** One budget period with its savings target. Amounts are in satang. */
data class Plan(
    val id: Long = 0,
    val start: LocalDate,
    val end: LocalDate,
    val cycle: Cycle,
    /** Money available on [start], what was saved before not included. */
    val startingMoney: Long,
    /** To still have at the end of the period: what the plan holds back for its [Pot]s, together. */
    val target: Long,
    /** Emergency money that stays untouched (not counted as saved). */
    val reserve: Long,
    val mode: LeftoverMode,
) {
    val days: Int get() = ChronoUnit.DAYS.between(start, end).toInt() + 1

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)

    companion object {
        /** Longest period allowed: a quarter. */
        const val MAX_DAYS = 92
    }
}

/** What money is held back for in every period: a [Bill] to pay, or a [Pot] to put savings into. */
sealed interface PlanItem {
    val id: Long
    val name: String
    /** What it usually takes in a period. */
    val amount: Long
    /** Offered for new plans. */
    val active: Boolean

    companion object {
        const val MAX_NAME_LENGTH = 40
        /** Most bills in a plan, and most pots. */
        const val MAX_COUNT = 30
    }
}

/** A bill paid every period, e.g. rent. */
data class Bill(
    override val id: Long = 0,
    override val name: String,
    override val amount: Long,
    override val active: Boolean = true,
) : PlanItem

/** Something money is saved for in every period, e.g. a savings account: like a bill, but the money stays the user's. */
data class Pot(
    override val id: Long = 0,
    override val name: String,
    override val amount: Long,
    override val active: Boolean = true,
) : PlanItem {
    companion object {
        /** The name of the first pot, for someone who just saves. */
        const val DEFAULT_NAME = "เงินเก็บ"
    }
}

/** Money received during a period. The pay that starts a period is its starting money, not an income. */
data class Income(val id: Long = 0, val amount: Long, val time: Long, val note: String = "")

/** Money put into a pot, e.g. transferred to a savings account. It isn't an expense. */
data class Deposit(val id: Long = 0, val potId: Long, val amount: Long, val time: Long, val note: String = "")

/** A bill or a pot in one plan. */
sealed interface ItemStatus {
    val item: PlanItem
    /** What the plan holds back for it. */
    val planned: Long
    /** What is still to be paid, or put aside. */
    val due: Long
}

/** A bill in one plan, and what has been paid towards it. */
data class BillStatus(val bill: Bill, override val planned: Long, val paid: Long, val paidOn: LocalDate?) : ItemStatus {
    val isPaid: Boolean get() = paidOn != null
    override val item get() = bill
    override val due get() = if (isPaid) 0L else planned
}

/** A pot in one plan, and what has gone into it during the period, the earliest first. */
data class PotStatus(val pot: Pot, override val planned: Long, val deposits: List<Deposit>) : ItemStatus {
    val putAside: Long get() = deposits.sumOf { it.amount }
    override val item get() = pot
    override val due get() = (planned - putAside).coerceAtLeast(0L)
}

data class PlanStatus(
    val plan: Plan,
    val bills: List<BillStatus>,
    val pots: List<PotStatus>,
    val incomes: List<Income>,
    /** Each day's budget from the first day through today, or through the last day once the period is over. */
    val days: List<DayBudget>,
    /** Today's budget; null when today is not in the period. */
    val today: DayBudget?,
    /** Tomorrow's limit if nothing more is spent today; null on the period's last day, and when today is outside it. */
    val tomorrowLimit: Long?,
    val finished: Boolean,
    /** Starting money + income − bills − target − reserve: what the whole period may spend. */
    val forSpending: Long,
    /** Saved if nothing more is spent, whether it is in a pot yet or not; for a finished period, what it saved. */
    val saved: Long,
)

/** How recording something changes today's budget. */
data class BudgetImpact(
    val before: DayBudget,
    val after: DayBudget,
    /** Tomorrow's limit after the change; null on the period's last day. */
    val tomorrowLimit: Long?,
)

/** The daily budget worked out from what is recorded; no Android code, so plain unit tests cover it. */
object PlanMath {
    fun Expense.date(): LocalDate = time.toLocalDateTime().toLocalDate()
    fun Income.date(): LocalDate = time.toLocalDateTime().toLocalDate()
    fun Deposit.date(): LocalDate = time.toLocalDateTime().toLocalDate()

    /** Spending per day that counts against the daily limit: not a payment of one of [billIds], not excluded. */
    fun spending(expenses: List<Expense>, billIds: Set<Long>): Map<LocalDate, Long> =
        expenses.filter { !it.excluded && (it.billId == null || it.billId !in billIds) }
            .groupBy { it.date() }
            .mapValues { (_, list) -> list.sumOf { it.amount } }

    /**
     * What went into savings on top of what the plan holds back for them ([planned], by pot), per day. A pot
     * the plan doesn't have has nothing held back.
     */
    private fun extraSavings(planned: Map<Long, Long>, deposits: List<Deposit>): Map<LocalDate, Long> {
        val inPots = HashMap<Long, Long>()
        val extra = HashMap<LocalDate, Long>()
        for (d in deposits.sortedBy { it.time }) {
            val held = planned[d.potId] ?: 0L
            val before = inPots[d.potId] ?: 0L
            val after = before + d.amount
            inPots[d.potId] = after
            extra.merge(d.date(), maxOf(after, held) - maxOf(before, held), Long::plus)
        }
        return extra
    }

    /**
     * [bills] and [pots]: the plan's, with the amount it planned for each. [expenses], [incomes] and [deposits]
     * may include records outside the period; they are ignored.
     */
    fun status(
        plan: Plan,
        bills: List<Pair<Bill, Long>>,
        expenses: List<Expense>,
        incomes: List<Income>,
        today: LocalDate,
        pots: List<Pair<Pot, Long>> = emptyList(),
        deposits: List<Deposit> = emptyList(),
    ): PlanStatus {
        val inPlan = expenses.filter { it.date() in plan }
        val billIds = bills.map { it.first.id }.toSet()
        // A bill counts as paid from the day of its first payment, for everything paid towards it.
        val payments = inPlan.filter { it.billId != null && it.billId in billIds }.groupBy { it.billId }
        val billStatus = bills.map { (bill, planned) ->
            val paid = payments[bill.id].orEmpty()
            BillStatus(bill, planned, paid.sumOf { it.amount }, paid.minOfOrNull { it.date() })
        }
        val spentByDay = spending(inPlan, billIds)
        val planIncomes = incomes.filter { it.date() in plan }.sortedBy { it.time }
        val incomeByDay = planIncomes.groupBy { it.date() }.mapValues { (_, list) -> list.sumOf { it.amount } }
        val planDeposits = deposits.filter { it.date() in plan }.sortedBy { it.time }
        val extraByDay = extraSavings(pots.associate { (pot, planned) -> pot.id to planned }, planDeposits)
        val savings = SavingsPlan(
            start = plan.start,
            end = plan.end,
            startingMoney = plan.startingMoney.coerceAtLeast(0),
            savingsTarget = plan.target.coerceAtLeast(0),
            reserve = plan.reserve.coerceAtLeast(0),
            bills = billStatus.map { PlannedBill(it.bill.name, it.planned.coerceAtLeast(0), it.paidOn, it.paid) },
            mode = plan.mode,
        )
        val tomorrow = today.plusDays(1)
        val withTomorrow = if (today.isBefore(plan.start)) {
            emptyList()
        } else {
            DailyBudget.history(savings, tomorrow, spentByDay, incomeByDay, extraByDay)
        }
        val days = withTomorrow.filter { it.date != tomorrow }
        return PlanStatus(
            plan = plan,
            bills = billStatus,
            pots = pots.map { (pot, planned) -> PotStatus(pot, planned, planDeposits.filter { it.potId == pot.id }) },
            incomes = planIncomes,
            days = days,
            today = if (today in plan) days.last() else null,
            tomorrowLimit = withTomorrow.lastOrNull()?.takeIf { it.date == tomorrow }?.limit,
            finished = today.isAfter(plan.end),
            forSpending = forSpending(plan, billStatus.sumOf { if (it.isPaid) it.paid else it.planned }, incomeByDay.values.sum()),
            saved = DailyBudget.saved(savings, spentByDay, incomeByDay),
        )
    }

    fun forSpending(plan: Plan, bills: Long, income: Long): Long =
        plan.startingMoney + income - bills - plan.target - plan.reserve

    /**
     * How replacing [before] with [after] (a new expense has no [before]; a deleted one no [after]) changes
     * today. [saving]: money put into a pot, in place of an expense.
     */
    fun impact(
        plan: Plan,
        bills: List<Pair<Bill, Long>>,
        expenses: List<Expense>,
        incomes: List<Income>,
        today: LocalDate,
        before: Expense?,
        after: Expense?,
        pots: List<Pair<Pot, Long>> = emptyList(),
        deposits: List<Deposit> = emptyList(),
        saving: Deposit? = null,
    ): BudgetImpact? {
        if (today !in plan) return null
        val changed = expenses.filter { before == null || it.id != before.id } + listOfNotNull(after)
        val was = status(plan, bills, expenses, incomes, today, pots, deposits)
        val now = status(plan, bills, changed, incomes, today, pots, deposits + listOfNotNull(saving))
        return BudgetImpact(was.today ?: return null, now.today ?: return null, now.tomorrowLimit)
    }

    /**
     * The money a plan beginning [today] starts with, for someone who has [now] left at this moment. What is
     * already recorded today counts in the plan too, so what was spent and put aside is added back and money
     * received is taken off again: otherwise it would count twice. Not below 0: then some of today's spending
     * isn't recorded yet.
     */
    fun startingMoney(now: Long, today: LocalDate, expenses: List<Expense>, incomes: List<Income>, deposits: List<Deposit> = emptyList()): Long =
        (now + spentOn(today, expenses) + putAsideOn(today, deposits) - receivedOn(today, incomes)).coerceAtLeast(0)

    /** The other way round: what there is now, for a plan beginning [today] to start with [startingMoney]. */
    fun moneyNow(startingMoney: Long, today: LocalDate, expenses: List<Expense>, incomes: List<Income>, deposits: List<Deposit>): Long =
        startingMoney - spentOn(today, expenses) - putAsideOn(today, deposits) + receivedOn(today, incomes)

    /** Everything recorded on [day] that a plan counts: spending and bills, but not what is left out of the budget. */
    fun spentOn(day: LocalDate, expenses: List<Expense>): Long =
        expenses.filter { !it.excluded && it.date() == day }.sumOf { it.amount }

    fun receivedOn(day: LocalDate, incomes: List<Income>): Long = incomes.filter { it.date() == day }.sumOf { it.amount }

    fun putAsideOn(day: LocalDate, deposits: List<Deposit>): Long = deposits.filter { it.date() == day }.sumOf { it.amount }

    /**
     * Average spent per day over the 30 days before [today], leaving out fixed costs, bill payments
     * and excluded expenses. Null until there are two weeks of records to go by.
     * [expenses]: at least those of the 30 days before [today]. [firstRecord]: date of the oldest expense.
     */
    fun usualDailySpending(
        expenses: List<Expense>,
        fixedCategories: Set<Long>,
        firstRecord: LocalDate?,
        today: LocalDate,
    ): Long? {
        if (firstRecord == null) return null
        val days = ChronoUnit.DAYS.between(firstRecord, today).coerceAtMost(30).toInt()
        if (days < 14) return null
        val from = today.minusDays(days.toLong())
        val total = expenses
            .filter { e ->
                val d = e.date()
                !d.isBefore(from) && d.isBefore(today) && !e.excluded && e.billId == null && e.categoryId !in fixedCategories
            }
            .sumOf { it.amount }
        return total / days
    }

    /**
     * What a slip for [amount] most likely is among what the plan still holds money back for: a bill or a pot
     * whose name is in the [memo], a bill whose name is the [receiver]'s, otherwise the only one waiting for
     * exactly [amount], if that is a bill. The amount alone never makes it savings, nor does the receiver:
     * an expense taken for savings would be missing from the expenses.
     */
    fun suggest(items: List<ItemStatus>, amount: Long?, memo: String?, receiver: String?): PlanItem? {
        fun String?.names(item: PlanItem): Boolean {
            val name = item.name.trim()
            return this != null && name.length >= 2 && contains(name, ignoreCase = true)
        }
        val due = items.filter { it.due > 0 }
        val status = due.firstOrNull { memo.names(it.item) }
            ?: due.firstOrNull { it is BillStatus && receiver.names(it.item) }
            ?: due.singleOrNull { it.due == amount }?.takeIf { it is BillStatus }
        return status?.item
    }

    /**
     * The largest target that still leaves [perDay] for every day, rounded down to 100 baht; null when
     * even no target leaves that much.
     */
    fun targetFor(perDay: Long, plan: Plan, bills: Long, income: Long): Long? {
        val target = plan.startingMoney + income - bills - plan.reserve - perDay * plan.days
        return if (target < 0) null else target / 10_000 * 10_000
    }
}
