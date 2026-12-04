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

/** Upgrading must keep everything recorded with version 1.0 of the app. */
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
        testRepository(context, "old.db").categories()
        testRepository(context, "new.db").categories()

        assertEquals(schema("new.db"), schema("old.db"))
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
