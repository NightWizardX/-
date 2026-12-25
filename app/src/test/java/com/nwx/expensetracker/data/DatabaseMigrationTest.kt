package com.nwx.expensetracker.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Upgrading must keep everything recorded with version 1.0 of the app, and with the trial versions since. */
@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    /** A database exactly as version 1.0 of the app left it (schema copied from that release). */
    private fun createVersion1Database(name: String) {
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE categories (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                    "emoji TEXT NOT NULL, color INTEGER NOT NULL, hidden INTEGER NOT NULL DEFAULT 0, " +
                    "sort INTEGER NOT NULL DEFAULT 0)"
            )
            db.execSQL(
                "CREATE TABLE expenses (id INTEGER PRIMARY KEY AUTOINCREMENT, amount INTEGER NOT NULL, " +
                    "category_id INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '', time INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX idx_expenses_time ON expenses(time)")
            db.execSQL("INSERT INTO categories (id, name, emoji, color, hidden, sort) VALUES (1, 'อาหาร', '🍜', -10044, 0, 0)")
            db.execSQL("INSERT INTO categories (id, name, emoji, color, hidden, sort) VALUES (5, 'บิล/ค่าน้ำไฟ', '💡', -13784, 0, 4)")
            db.execSQL("INSERT INTO categories (id, name, emoji, color, hidden, sort) VALUES (6, 'ที่พัก', '🏠', -8497214, 1, 5)")
            db.execSQL("INSERT INTO categories (id, name, emoji, color, hidden, sort) VALUES (11, 'แมว', '🐱', -1, 0, 10)")
            db.execSQL("INSERT INTO expenses (id, amount, category_id, note, time) VALUES (1, 4500, 1, 'ข้าวมันไก่', 1764045000000)")
            db.execSQL("INSERT INTO expenses (id, amount, category_id, note, time) VALUES (7, 350000, 6, '', 1764131400000)")
            db.execSQL("INSERT INTO expenses (id, amount, category_id, note, time) VALUES (9, 12000, 11, 'อาหารแมว, ทราย', 1764217800000)")
            db.version = 1
        }
    }

    /** A database as the trial versions with plans left it, before there were pots (schema copied from them). */
    private fun createVersion2Database(name: String, vararg plans: String) {
        createVersion1Database(name)
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("ALTER TABLE expenses ADD COLUMN bill_id INTEGER")
            db.execSQL("ALTER TABLE expenses ADD COLUMN excluded INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX idx_expenses_bill ON expenses(bill_id)")
            db.execSQL("ALTER TABLE categories ADD COLUMN fixed INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE categories SET fixed = 1 WHERE name IN ('บิล/ค่าน้ำไฟ', 'ที่พัก')")
            db.execSQL(
                "CREATE TABLE bills (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                    "amount INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1, sort INTEGER NOT NULL DEFAULT 0)"
            )
            db.execSQL(
                "CREATE TABLE plans (id INTEGER PRIMARY KEY AUTOINCREMENT, start_date TEXT NOT NULL, " +
                    "end_date TEXT NOT NULL, cycle TEXT NOT NULL, starting_money INTEGER NOT NULL, " +
                    "target INTEGER NOT NULL, reserve INTEGER NOT NULL DEFAULT 0, mode TEXT NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE plan_bills (plan_id INTEGER NOT NULL, bill_id INTEGER NOT NULL, " +
                    "planned INTEGER NOT NULL, PRIMARY KEY (plan_id, bill_id))"
            )
            db.execSQL(
                "CREATE TABLE incomes (id INTEGER PRIMARY KEY AUTOINCREMENT, amount INTEGER NOT NULL, " +
                    "time INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '')"
            )
            db.execSQL("CREATE INDEX idx_incomes_time ON incomes(time)")
            db.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            db.execSQL("INSERT INTO settings (key, value) VALUES ('monthly_budget', '1200000')")
            db.execSQL("INSERT INTO bills (id, name, amount) VALUES (4, 'ค่าเช่า', 350000)")
            db.execSQL("INSERT INTO incomes (id, amount, time, note) VALUES (2, 200000, 1764217800000, 'งานเสริม')")
            db.execSQL("UPDATE expenses SET bill_id = 4 WHERE id = 7")
            db.execSQL("UPDATE expenses SET excluded = 1 WHERE id = 9")
            for (p in plans) {
                db.execSQL("INSERT INTO plans (id, start_date, end_date, cycle, starting_money, target, reserve, mode) VALUES ($p)")
                db.execSQL("INSERT INTO plan_bills VALUES (${p.substringBefore(',')}, 4, 350000)")
            }
            db.version = 2
        }
    }

    @Test
    fun theTargetOfEachPlanBecomesWhatGoesIntoItsPot() {
        createVersion2Database(
            "trial.db",
            "3, '2025-10-25', '2025-11-24', 'M25', 1500000, 250000, 100000, 'ROLLOVER'",
            "5, '2025-11-25', '2025-12-24', 'G1', 1600000, 300000, 0, 'SAVE'",
        )
        val repo = testRepository(context, "trial.db")

        val pot = Pot(1, "เงินเก็บ", 300_000)
        assertEquals("offered for the next plan", listOf(pot), repo.plans.activePots())
        assertEquals(listOf(pot to 300_000L), repo.plans.planPots(5))
        assertEquals(listOf(pot to 250_000L), repo.plans.planPots(3))
        assertEquals(emptyMap<Long, Long>(), repo.plans.putAside())

        // Everything else is what it was.
        val start = LocalDate.of(2025, 11, 25)
        assertEquals(
            listOf(
                Plan(5, start, LocalDate.of(2025, 12, 24), Cycle.GovernmentSalary, 1_600_000, 300_000, 0, LeftoverMode.SAVE),
                Plan(3, LocalDate.of(2025, 10, 25), LocalDate.of(2025, 11, 24), Cycle.Monthly(25), 1_500_000, 250_000, 100_000, LeftoverMode.ROLLOVER),
            ),
            repo.plans.allPlans(),
        )
        assertEquals(listOf(Bill(4, "ค่าเช่า", 350_000) to 350_000L), repo.plans.planBills(5))
        assertEquals(listOf(Income(2, 200_000, 1764217800000, "งานเสริม")), repo.plans.incomes(0, Long.MAX_VALUE))
        assertEquals(listOf(null, 4L, null), repo.allExpenses().sortedBy { it.id }.map { it.billId })
        assertEquals(listOf(false, false, true), repo.allExpenses().sortedBy { it.id }.map { it.excluded })
        assertEquals(1_200_000L, repo.monthlyBudget)

        // Saving goes on from there.
        repo.plans.saveDeposit(Deposit(potId = pot.id, amount = 300_000, time = 1764217800000))
        val status = repo.plans.status(repo.plans.latest()!!, start.plusDays(3))
        assertEquals(listOf(0L), status.pots.map { it.due })
        assertEquals(1_600_000L + 200_000 - 350_000 - 300_000, status.forSpending)
    }

    /** Someone who stopped saving isn't asked to again; what the earlier plan saved stays what it was. */
    @Test
    fun aPlanWithoutATargetGetsNoPot() {
        createVersion2Database(
            "stopped.db",
            "3, '2025-10-25', '2025-11-24', 'M25', 1500000, 250000, 100000, 'ROLLOVER'",
            "5, '2025-11-25', '2025-12-24', 'M25', 1600000, 0, 0, 'ROLLOVER'",
        )
        val stopped = testRepository(context, "stopped.db").plans
        assertTrue(stopped.activePots().isEmpty())
        assertTrue(stopped.planPots(5).isEmpty())
        assertEquals(listOf("เงินเก็บ" to 250_000L), stopped.planPots(3).map { (pot, planned) -> pot.name to planned })

        createVersion2Database("never.db", "3, '2025-10-25', '2025-11-24', 'M25', 1500000, 0, 0, 'ROLLOVER'")
        val never = testRepository(context, "never.db").plans
        assertTrue(never.allPots().isEmpty())
        assertEquals(1, never.allPlans().size)
    }

    @Test
    fun upgradeKeepsEveryRecordAndMovesTheBudgetIntoTheDatabase() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(LEGACY_BUDGET_KEY, 1_200_000L).putLong("last_category", 11L).commit()
        createVersion1Database("upgrade.db")

        val repo = testRepository(context, "upgrade.db")

        val cats = repo.categories()
        assertEquals(listOf(1L, 5L, 6L, 11L), cats.map { it.id })
        assertEquals(listOf("อาหาร", "บิล/ค่าน้ำไฟ", "ที่พัก", "แมว"), cats.map { it.name })
        assertEquals(listOf(false, false, true, false), cats.map { it.hidden })
        assertEquals(listOf(false, true, true, false), cats.map { it.fixed })

        val expenses = repo.allExpenses().sortedBy { it.id }
        assertEquals(
            listOf(
                Expense(1, 4500, 1, "ข้าวมันไก่", 1764045000000),
                Expense(7, 350000, 6, "", 1764131400000),
                Expense(9, 12000, 11, "อาหารแมว, ทราย", 1764217800000),
            ),
            expenses,
        )

        assertEquals(1_200_000L, repo.monthlyBudget)
        assertFalse("old copy left in SharedPreferences", prefs.contains(LEGACY_BUDGET_KEY))
        assertEquals("other settings stay", 11L, repo.lastCategoryId)

        // New tables work.
        assertNull(repo.plans.latest())
        assertTrue(repo.plans.activeBills().isEmpty())
        // New expenses still get fresh ids after the old ones.
        assertEquals(10L, repo.saveExpense(Expense(amount = 100, categoryId = 1, note = "", time = 1764300000000)))
    }

    @Test
    fun newAndUpgradedDatabasesHaveTheSameSchema() {
        createVersion1Database("old.db")
        createVersion2Database("trial.db")
        listOf("old.db", "trial.db", "new.db").forEach { testRepository(context, it).categories() }

        assertEquals(schema("new.db"), schema("old.db"))
        assertEquals(schema("new.db"), schema("trial.db"))
        assertTrue(schema("new.db").any { it.contains("CREATE TABLE plans") })
    }

    @Test
    fun newDatabaseHasTheDefaultCategoriesWithFixedCosts() {
        val cats = testRepository(context, "fresh.db").categories()
        assertEquals(10, cats.size)
        assertEquals(setOf("บิล/ค่าน้ำไฟ", "ที่พัก"), cats.filter { it.fixed }.map { it.name }.toSet())
        assertEquals(0L, testRepository(context, "fresh.db").monthlyBudget)
    }

    private fun schema(name: String): List<String> =
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT type, name, sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' AND name != 'android_metadata' ORDER BY name", null)
                .use { c -> buildList { while (c.moveToNext()) add("${c.getString(0)} ${c.getString(1)}: ${c.getString(2)}") } } +
                "version ${db.version}"
        }
}
