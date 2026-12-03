package com.nwx.expensetracker.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.time.LocalDate

/** Reads and writes plans, bills and incomes. The arithmetic is in [PlanMath]. */
class PlanStore internal constructor(private val repo: Repository, private val helper: ExpenseDb) {

    // ---------- plans ----------

    private fun readPlans(db: SQLiteDatabase, where: String, args: Array<String>?): List<Plan> =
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
     * Saves [plan] with its [bills], which also become the bills a new plan starts with. A new plan
     * that overlaps an earlier one ends that one the day before (one that began the same day is
     * replaced). No plan may start inside this one's period after its first day. Returns the plan's id.
     */
    fun save(plan: Plan, bills: List<Bill>): Long {
        require(!plan.end.isBefore(plan.start) && plan.days <= Plan.MAX_DAYS) { "bad period" }
        require(plan.startingMoney >= 0 && plan.target >= 0 && plan.reserve >= 0) { "negative amount" }
        require(bills.size <= Bill.MAX_COUNT && bills.all { it.amount > 0 && it.name.isNotBlank() }) { "bad bill" }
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
            val billIds = bills.mapIndexed { i, b ->
                val values = ContentValues().apply {
                    put("name", safeTake(b.name.trim(), Bill.MAX_NAME_LENGTH))
                    put("amount", b.amount)
                    put("active", 1)
                    put("sort", i)
                }
                if (b.id == 0L) {
                    db.insert("bills", null, values)
                } else {
                    db.update("bills", values, "id = ?", arrayOf(b.id.toString()))
                    b.id
                }
            }
            // Bills left out are no longer offered for new plans; plans that had them keep them.
            val keep = billIds.joinToString(",") { "?" }
            db.execSQL(
                if (billIds.isEmpty()) "UPDATE bills SET active = 0" else "UPDATE bills SET active = 0 WHERE id NOT IN ($keep)",
                billIds.map { it.toString() }.toTypedArray(),
            )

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
                id = db.insert("plans", null, values)
            } else {
                db.update("plans", values, "id = ?", arrayOf(plan.id.toString()))
                id = plan.id
            }
            db.delete("plan_bills", "plan_id = ?", arrayOf(id.toString()))
            bills.zip(billIds).forEach { (b, billId) ->
                db.insert("plan_bills", null, ContentValues().apply {
                    put("plan_id", id)
                    put("bill_id", billId)
                    put("planned", b.amount)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        repo.changed()
        return id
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

    private fun deletePlan(db: SQLiteDatabase, planId: Long) {
        db.delete("plan_bills", "plan_id = ?", arrayOf(planId.toString()))
        db.delete("plans", "id = ?", arrayOf(planId.toString()))
    }

    // ---------- bills ----------

    private fun readBills(sql: String, args: Array<String>?): List<Bill> =
        helper.readableDatabase.rawQuery(sql, args).use { c ->
            buildList { while (c.moveToNext()) add(c.toBill()) }
        }

    private fun Cursor.toBill() = Bill(getLong(0), getString(1), getLong(2), getInt(3) != 0)

    /** The bills a new plan starts with. */
    fun activeBills(): List<Bill> = readBills("SELECT id, name, amount, active FROM bills WHERE active = 1 ORDER BY sort, id", null)

    /** Every bill ever made, also those no longer used (old expenses may have paid them). */
    fun allBills(): List<Bill> = readBills("SELECT id, name, amount, active FROM bills ORDER BY sort, id", null)

    /** The bills of plan [planId], each with the amount that plan holds back for it. */
    fun planBills(planId: Long): List<Pair<Bill, Long>> =
        helper.readableDatabase.rawQuery(
            "SELECT b.id, b.name, b.amount, b.active, pb.planned FROM plan_bills pb JOIN bills b ON b.id = pb.bill_id " +
                "WHERE pb.plan_id = ? ORDER BY b.sort, b.id",
            arrayOf(planId.toString()),
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.toBill() to c.getLong(4)) }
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
            db.insert("incomes", null, values)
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

    fun status(plan: Plan, today: LocalDate): PlanStatus =
        PlanMath.status(plan, planBills(plan.id), plan.expenses(), plan.incomes(), today)

    /** For the dashboard: the running plan, or once it's over the last one, until a new one starts. */
    fun dashboardStatus(today: LocalDate): PlanStatus? {
        val plan = planOn(today) ?: latest()?.takeIf { it.end.isBefore(today) } ?: return null
        return status(plan, today)
    }

    /** How saving [after] in place of [before] changes today's budget; null without a plan for today. */
    fun impact(today: LocalDate, before: Expense?, after: Expense?): BudgetImpact? {
        val plan = planOn(today) ?: return null
        return PlanMath.impact(plan, planBills(plan.id), plan.expenses(), plan.incomes(), today, before, after)
    }

    /** See [PlanMath.usualDailySpending]. */
    fun usualDailySpending(today: LocalDate): Long? {
        val fixed = repo.categories().filter { it.fixed }.map { it.id }.toSet()
        val recent = repo.expenses(today.minusDays(30).startMillis(), today.startMillis())
        return PlanMath.usualDailySpending(recent, fixed, repo.firstExpenseDate(), today)
    }
}
