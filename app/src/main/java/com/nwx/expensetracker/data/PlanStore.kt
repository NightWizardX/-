package com.nwx.expensetracker.data

import android.content.ContentValues
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate

/** Reads and writes plans, their bills and savings, and incomes. The arithmetic is in [PlanMath]. */
class PlanStore internal constructor(private val repo: Repository, private val helper: ExpenseDb) {

    // ---------- plans ----------

    private fun readPlans(db: SupportSQLiteDatabase, where: String, args: Array<String>?): List<Plan> =
        db.rawQuery(
            "SELECT id, start_date, end_date, cycle, starting_money, target, reserve, mode FROM plans $where " +
                "ORDER BY start_date DESC, id DESC",
            args,
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    runCatching {
                        Plan(
                            id = c.getLong(0),
                            start = LocalDate.parse(c.getString(1)),
                            end = LocalDate.parse(c.getString(2)),
                            cycle = Cycle.decode(c.getString(3)) ?: Cycle.Monthly(1),
                            startingMoney = c.getLong(4),
                            target = c.getLong(5),
                            reserve = c.getLong(6),
                            mode = LeftoverMode.entries.firstOrNull { it.name == c.getString(7) } ?: LeftoverMode.ROLLOVER,
                        )
                    }.getOrNull()?.let(::add)
                }
            }
        }

    private fun readPlans(where: String, args: Array<String>?) = readPlans(helper.readableDatabase, where, args)

    /** The plan whose period contains [date]. */
    fun planOn(date: LocalDate): Plan? =
        readPlans("WHERE start_date <= ? AND end_date >= ?", arrayOf(date.toString(), date.toString())).firstOrNull()

    /** The plan that started last. */
    fun latest(): Plan? = readPlans("", null).firstOrNull()

    fun plan(id: Long): Plan? = readPlans("WHERE id = ?", arrayOf(id.toString())).firstOrNull()

    /** Every plan, the latest first. */
    fun allPlans(): List<Plan> = readPlans("", null)

    /**
     * Saves [plan] with its [bills] and the [pots] its target goes into, which also become what a new plan
     * starts with. A new plan that overlaps an earlier one ends that one the day before (one that began the
     * same day is replaced). No plan may start inside this one's period after its first day. Returns the
     * plan's id.
     */
    fun save(plan: Plan, bills: List<Bill>, pots: List<Pot>): Long {
        require(!plan.end.isBefore(plan.start) && plan.days <= Plan.MAX_DAYS) { "bad period" }
        require(plan.startingMoney >= 0 && plan.reserve >= 0) { "negative amount" }
        for (items in listOf(bills, pots)) {
            require(items.size <= PlanItem.MAX_COUNT && items.all { it.amount > 0 && it.name.isNotBlank() }) { "bad bill or pot" }
        }
        require(plan.target == pots.sumOf { it.amount }) { "the target isn't what goes into the pots" }
        val db = helper.writableDatabase
        val id: Long
        db.beginTransaction()
        try {
            val later = readPlans(
                db,
                "WHERE id != ? AND start_date > ? AND start_date <= ?",
                arrayOf(plan.id.toString(), plan.start.toString(), plan.end.toString()),
            )
            require(later.isEmpty()) { "overlaps a later plan" }
            val billIds = saveItems(db, "bills", bills)
            // A pot that is taken up again goes on with what was saved in it.
            val oldPots = readItems(db, "pots", "", ::Pot).filter { old -> pots.none { it.id == old.id } }
            val potIds = saveItems(db, "pots", pots.map { pot ->
                val old = if (pot.id == 0L) oldPots.firstOrNull { it.name.equals(pot.name.trim(), ignoreCase = true) } else null
                if (old == null) pot else pot.copy(id = old.id)
            })

            val values = ContentValues().apply {
                put("start_date", plan.start.toString())
                put("end_date", plan.end.toString())
                put("cycle", plan.cycle.encode())
                put("starting_money", plan.startingMoney)
                put("target", plan.target)
                put("reserve", plan.reserve)
                put("mode", plan.mode.name)
            }
            if (plan.id == 0L) {
                for (other in readPlans(db, "WHERE end_date >= ? AND start_date <= ?", arrayOf(plan.start.toString(), plan.start.toString()))) {
                    if (other.start == plan.start) {
                        deletePlan(db, other.id)
                    } else {
                        db.update(
                            "plans",
                            ContentValues().apply { put("end_date", plan.start.minusDays(1).toString()) },
                            "id = ?",
                            arrayOf(other.id.toString()),
                        )
                    }
                }
                id = db.insert("plans", values)
            } else {
                db.update("plans", values, "id = ?", arrayOf(plan.id.toString()))
                id = plan.id
            }
            savePlanned(db, "plan_bills", "bill_id", id, billIds, bills)
            savePlanned(db, "plan_pots", "pot_id", id, potIds, pots)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        repo.changed()
        return id
    }

    /**
     * Writes the [items] of [table] in the order they are in, and returns their ids. Those left out are no
     * longer offered for new plans; plans that had them keep them.
     */
    private fun saveItems(db: SupportSQLiteDatabase, table: String, items: List<PlanItem>): List<Long> {
        val ids = items.mapIndexed { i, item ->
            val values = ContentValues().apply {
                put("name", safeTake(item.name.trim(), PlanItem.MAX_NAME_LENGTH))
                put("amount", item.amount)
                put("active", 1)
                put("sort", i)
            }
            if (item.id == 0L) {
                db.insert(table, values)
            } else {
                db.update(table, values, "id = ?", arrayOf(item.id.toString()))
                item.id
            }
        }
        val keep = ids.joinToString(",") { "?" }
        db.execSQL("UPDATE $table SET active = 0" + if (ids.isEmpty()) "" else " WHERE id NOT IN ($keep)", ids.map { it.toString() }.toTypedArray())
        return ids
    }

    /** What plan [planId] holds back for each of its [items], whose [ids] go into the column [idColumn]. */
    private fun savePlanned(db: SupportSQLiteDatabase, table: String, idColumn: String, planId: Long, ids: List<Long>, items: List<PlanItem>) {
        db.delete(table, "plan_id = ?", arrayOf(planId.toString()))
        ids.zip(items).forEach { (id, item) ->
            db.insert(table, ContentValues().apply {
                put("plan_id", planId)
                put(idColumn, id)
                put("planned", item.amount)
            })
        }
    }

    fun delete(planId: Long) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            deletePlan(db, planId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        repo.changed()
    }

    private fun deletePlan(db: SupportSQLiteDatabase, planId: Long) {
        db.delete("plan_bills", "plan_id = ?", arrayOf(planId.toString()))
        db.delete("plan_pots", "plan_id = ?", arrayOf(planId.toString()))
        db.delete("plans", "id = ?", arrayOf(planId.toString()))
    }

    // ---------- bills and pots ----------

    /** Reads [table] (bills or pots); [make] is the constructor of what is in it. */
    private fun <T : PlanItem> readItems(db: SupportSQLiteDatabase, table: String, where: String, make: (Long, String, Long, Boolean) -> T): List<T> =
        db.rawQuery("SELECT id, name, amount, active FROM $table $where ORDER BY sort, id", null).use { c ->
            buildList { while (c.moveToNext()) add(make(c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3) != 0)) }
        }

    /** What plan [planId] has of [table], each with the amount that plan holds back for it. */
    private fun <T : PlanItem> readPlanned(
        table: String, planTable: String, idColumn: String, planId: Long, make: (Long, String, Long, Boolean) -> T,
    ): List<Pair<T, Long>> =
        helper.readableDatabase.rawQuery(
            "SELECT i.id, i.name, i.amount, i.active, p.planned FROM $planTable p JOIN $table i ON i.id = p.$idColumn " +
                "WHERE p.plan_id = ? ORDER BY i.sort, i.id",
            arrayOf(planId.toString()),
        ).use { c ->
            buildList { while (c.moveToNext()) add(make(c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3) != 0) to c.getLong(4)) }
        }

    /** The bills a new plan starts with. */
    fun activeBills(): List<Bill> = readItems(helper.readableDatabase, "bills", "WHERE active = 1", ::Bill)

    /** Every bill ever made, also those no longer used (old expenses may have paid them). */
    fun allBills(): List<Bill> = readItems(helper.readableDatabase, "bills", "", ::Bill)

    /** The bills of plan [planId], each with the amount that plan holds back for it. */
    fun planBills(planId: Long): List<Pair<Bill, Long>> = readPlanned("bills", "plan_bills", "bill_id", planId, ::Bill)

    /** The pots a new plan starts with. */
    fun activePots(): List<Pot> = readItems(helper.readableDatabase, "pots", "WHERE active = 1", ::Pot)

    /** Every pot ever made, also those no longer saved into. */
    fun allPots(): List<Pot> = readItems(helper.readableDatabase, "pots", "", ::Pot)

    /** The pots of plan [planId], each with the amount that plan holds back for it. */
    fun planPots(planId: Long): List<Pair<Pot, Long>> = readPlanned("pots", "plan_pots", "pot_id", planId, ::Pot)

    // ---------- money put aside ----------

    fun deposits(startMs: Long, endMs: Long): List<Deposit> =
        helper.readableDatabase.rawQuery(
            "SELECT id, pot_id, amount, time, note FROM deposits WHERE time >= ? AND time < ? ORDER BY time, id",
            arrayOf(startMs.toString(), endMs.toString()),
        ).use { c ->
            buildList { while (c.moveToNext()) add(Deposit(c.getLong(0), c.getLong(1), c.getLong(2), c.getLong(3), c.getString(4))) }
        }

    /** All that was ever put into each pot, by its id. */
    fun putAside(): Map<Long, Long> =
        helper.readableDatabase.rawQuery("SELECT pot_id, SUM(amount) FROM deposits GROUP BY pot_id", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getLong(0), c.getLong(1)) }
        }

    /** Records [deposit]. [insteadOf]: the expense it was recorded as before, which is deleted. Returns the deposit's id. */
    fun saveDeposit(deposit: Deposit, insteadOf: Long? = null): Long {
        require(deposit.amount > 0) { "amount must be positive" }
        val db = helper.writableDatabase
        val id: Long
        db.beginTransaction()
        try {
            id = db.insert("deposits", ContentValues().apply {
                put("pot_id", deposit.potId)
                put("amount", deposit.amount)
                put("time", deposit.time)
                put("note", safeTake(deposit.note.trim(), MAX_NOTE_LENGTH))
            })
            if (insteadOf != null) db.delete("expenses", "id = ?", arrayOf(insteadOf.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        repo.changed()
        return id
    }

    fun deleteDeposit(id: Long) {
        helper.writableDatabase.delete("deposits", "id = ?", arrayOf(id.toString()))
        repo.changed()
    }

    // ---------- money coming in ----------

    fun incomes(startMs: Long, endMs: Long): List<Income> =
        helper.readableDatabase.rawQuery(
            "SELECT id, amount, time, note FROM incomes WHERE time >= ? AND time < ? ORDER BY time, id",
            arrayOf(startMs.toString(), endMs.toString()),
        ).use { c ->
            buildList { while (c.moveToNext()) add(Income(c.getLong(0), c.getLong(1), c.getLong(2), c.getString(3))) }
        }

    fun saveIncome(income: Income): Long {
        require(income.amount > 0) { "amount must be positive" }
        val db = helper.writableDatabase
        val values = ContentValues().apply {
            put("amount", income.amount)
            put("time", income.time)
            put("note", safeTake(income.note.trim(), MAX_NOTE_LENGTH))
        }
        val id = if (income.id == 0L) {
            db.insert("incomes", values)
        } else {
            db.update("incomes", values, "id = ?", arrayOf(income.id.toString()))
            income.id
        }
        repo.changed()
        return id
    }

    fun deleteIncome(id: Long) {
        helper.writableDatabase.delete("incomes", "id = ?", arrayOf(id.toString()))
        repo.changed()
    }

    // ---------- the daily budget ----------

    private fun Plan.expenses() = repo.expenses(start.startMillis(), end.plusDays(1).startMillis())
    private fun Plan.incomes() = incomes(start.startMillis(), end.plusDays(1).startMillis())
    private fun Plan.deposits() = deposits(start.startMillis(), end.plusDays(1).startMillis())

    /** The plan's pots, and with nothing held back for them the others that [deposits] went into. */
    private fun pots(plan: Plan, deposits: List<Deposit>): List<Pair<Pot, Long>> {
        val planned = planPots(plan.id)
        val others = deposits.map { it.potId }.toSet() - planned.map { (pot, _) -> pot.id }.toSet()
        return if (others.isEmpty()) planned else planned + allPots().filter { it.id in others }.map { it to 0L }
    }

    fun status(plan: Plan, today: LocalDate): PlanStatus {
        val deposits = plan.deposits()
        return PlanMath.status(plan, planBills(plan.id), plan.expenses(), plan.incomes(), today, pots(plan, deposits), deposits)
    }

    /** For the dashboard: the running plan, or once it's over the last one, until a new one starts. */
    fun dashboardStatus(today: LocalDate): PlanStatus? {
        val plan = planOn(today) ?: latest()?.takeIf { it.end.isBefore(today) } ?: return null
        return status(plan, today)
    }

    /**
     * How saving [after], or putting [saving] into a pot, in place of [before] changes today's budget; null
     * without a plan for today.
     */
    fun impact(today: LocalDate, before: Expense?, after: Expense?, saving: Deposit? = null): BudgetImpact? {
        val plan = planOn(today) ?: return null
        val deposits = plan.deposits()
        return PlanMath.impact(
            plan, planBills(plan.id), plan.expenses(), plan.incomes(), today, before, after, pots(plan, deposits), deposits, saving,
        )
    }

    /** See [PlanMath.usualDailySpending]. */
    fun usualDailySpending(today: LocalDate): Long? {
        val fixed = repo.categories().filter { it.fixed }.map { it.id }.toSet()
        val recent = repo.expenses(today.minusDays(30).startMillis(), today.startMillis())
        return PlanMath.usualDailySpending(recent, fixed, repo.firstExpenseDate(), today)
    }
}
