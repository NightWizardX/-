package com.nwx.expensetracker.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase.CONFLICT_NONE
import androidx.core.content.edit
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper

private val DEFAULT_CATEGORIES = listOf(
    Triple("อาหาร", "🍜", 0xFFFF7043),
    Triple("เครื่องดื่ม", "☕", 0xFF8D6E63),
    Triple("เดินทาง", "🚗", 0xFF42A5F5),
    Triple("ช้อปปิ้ง", "🛍️", 0xFFEC407A),
    Triple("บิล/ค่าน้ำไฟ", "💡", 0xFFFFCA28),
    Triple("ที่พัก", "🏠", 0xFF7E57C2),
    Triple("สุขภาพ", "💊", 0xFF66BB6A),
    Triple("บันเทิง", "🎬", 0xFFAB47BC),
    Triple("การศึกษา", "📚", 0xFF26A69A),
    Triple("อื่นๆ", "📦", 0xFF78909C),
)

/** Where the monthly budget lived before it moved into the database (version 2). */
internal const val PREFS_NAME = "settings"
internal const val LEGACY_BUDGET_KEY = "monthly_budget"

/**
 * The app's SQLite database.
 *
 * A new install builds version 1 and then runs every migration, so a new database and an upgraded
 * one always end up with the same schema. The open helper runs onCreate/onUpgrade and the version
 * bump in one transaction: if a migration fails, nothing changes and the old version opens next time.
 *
 * [factory] decides the SQLite underneath: SQLCipher in the app ([SecureDatabase]), Android's own
 * SQLite in the JVM tests. [name] null keeps the database in memory.
 */
internal class ExpenseDb(context: Context, name: String?, factory: SupportSQLiteOpenHelper.Factory) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val helper = factory.create(
        SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(Callback()).build()
    )

    private var closed = false

    val readableDatabase: SupportSQLiteDatabase get() = opened { helper.readableDatabase }
    val writableDatabase: SupportSQLiteDatabase get() = opened { helper.writableDatabase }

    /**
     * For good. The open helper would open the file again for a straggler, such as a screen still
     * reading while "delete all data" runs, and so make a new file under the deleted key.
     */
    fun close() = synchronized(this) {
        closed = true
        helper.close()
    }

    private inline fun opened(database: () -> SupportSQLiteDatabase): SupportSQLiteDatabase = synchronized(this) {
        check(!closed) { "The database has been closed" }
        database()
    }

    internal fun legacyMonthlyBudget(): Long = prefs.getLong(LEGACY_BUDGET_KEY, 0L)

    private inner class Callback : SupportSQLiteOpenHelper.Callback(VERSION) {
        override fun onCreate(db: SupportSQLiteDatabase) {
            createVersion1(db)
            onUpgrade(db, 1, VERSION)
        }

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // MIGRATIONS[i] takes the database from version i + 1 to i + 2, one version at a time.
            for (version in oldVersion until newVersion) MIGRATIONS[version - 1](db, this@ExpenseDb)
        }

        // onDowngrade keeps its default: refuse to open (an older app must not guess at a newer schema).

        override fun onOpen(db: SupportSQLiteDatabase) {
            // Runs after the upgrade transaction has committed, so the copy in the database is safe now.
            if (prefs.contains(LEGACY_BUDGET_KEY)) prefs.edit { remove(LEGACY_BUDGET_KEY) }
        }

        override fun onCorruption(db: SupportSQLiteDatabase) {
            // The default deletes the file and starts an empty database. An encrypted database opened
            // with the wrong key looks just like a damaged one, so keep the file: opening fails and
            // the app offers to restore a backup instead (see SecureDatabase).
        }
    }

    companion object {
        /** Each entry upgrades by one version. Add new ones at the end; never change a released one. */
        private val MIGRATIONS: List<(SupportSQLiteDatabase, ExpenseDb) -> Unit> = listOf(
            ::migrateTo2,
            ::migrateTo3,
        )

        val VERSION = MIGRATIONS.size + 1
    }
}

/** Runs [sql] with [args] (null: none); the same call for Android's SQLite and SQLCipher. */
internal fun SupportSQLiteDatabase.rawQuery(sql: String, args: Array<out Any?>?): Cursor =
    if (args == null) query(sql) else query(sql, args)

/** Inserts a row and returns its id. Throws if it can't (unlike Android's insert, which returns -1). */
internal fun SupportSQLiteDatabase.insert(table: String, values: ContentValues): Long = insert(table, CONFLICT_NONE, values)

internal fun SupportSQLiteDatabase.update(table: String, values: ContentValues, where: String, args: Array<out Any?>): Int =
    update(table, CONFLICT_NONE, values, where, args)

/** The schema as released in version 1.0 (database version 1). Frozen: change it only through a migration. */
private fun createVersion1(db: SupportSQLiteDatabase) {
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
    DEFAULT_CATEGORIES.forEachIndexed { i, (name, emoji, color) ->
        db.insert("categories", ContentValues().apply {
            put("name", name)
            put("emoji", emoji)
            put("color", color.toInt())
            put("sort", i)
        })
    }
}

/** Daily budget plans: bills, plans, money coming in, and settings that hold money amounts. */
private fun migrateTo2(db: SupportSQLiteDatabase, helper: ExpenseDb) {
    // Which bill an expense paid (null = ordinary spending), and expenses left out of the daily
    // budget on purpose, such as paying off a credit card whose purchases were already recorded.
    db.execSQL("ALTER TABLE expenses ADD COLUMN bill_id INTEGER")
    db.execSQL("ALTER TABLE expenses ADD COLUMN excluded INTEGER NOT NULL DEFAULT 0")
    db.execSQL("CREATE INDEX idx_expenses_bill ON expenses(bill_id)")
    // Fixed costs (rent, utilities) don't count towards "what you usually spend per day".
    db.execSQL("ALTER TABLE categories ADD COLUMN fixed INTEGER NOT NULL DEFAULT 0")
    db.execSQL("UPDATE categories SET fixed = 1 WHERE name IN (?, ?)", arrayOf("บิล/ค่าน้ำไฟ", "ที่พัก"))

    // Bills the user pays every period. A plan copies the amounts it expects (plan_bills), so changing
    // a bill later doesn't rewrite past periods.
    db.execSQL(
        "CREATE TABLE bills (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
            "amount INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1, sort INTEGER NOT NULL DEFAULT 0)"
    )
    // One budget period (inclusive dates, yyyy-MM-dd). cycle: how the next period's dates are found.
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

    // Money settings live in the database so they are protected along with the rest of the data.
    db.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
    val budget = helper.legacyMonthlyBudget()
    if (budget > 0) {
        db.execSQL("INSERT INTO settings (key, value) VALUES (?, ?)", arrayOf<Any>(SETTING_MONTHLY_BUDGET, budget.toString()))
    }
}

/** Savings like bills: the pots a plan puts money into, and what has gone into them. */
private fun migrateTo3(db: SupportSQLiteDatabase, @Suppress("UNUSED_PARAMETER") helper: ExpenseDb) {
    // As for bills, a plan copies the amounts it expects (plan_pots), and plans.target is their sum.
    db.execSQL(
        "CREATE TABLE pots (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
            "amount INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1, sort INTEGER NOT NULL DEFAULT 0)"
    )
    db.execSQL(
        "CREATE TABLE plan_pots (plan_id INTEGER NOT NULL, pot_id INTEGER NOT NULL, " +
            "planned INTEGER NOT NULL, PRIMARY KEY (plan_id, pot_id))"
    )
    db.execSQL(
        "CREATE TABLE deposits (id INTEGER PRIMARY KEY AUTOINCREMENT, pot_id INTEGER NOT NULL, " +
            "amount INTEGER NOT NULL, time INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '')"
    )
    db.execSQL("CREATE INDEX idx_deposits_time ON deposits(time)")
    targetsToPots(db)
}

/**
 * Plans of version 2 only had an amount to save. It becomes one pot that they all put it into, offered for
 * new plans if the latest plan was saving. Also for a backup made with version 2, once it is restored.
 */
internal fun targetsToPots(db: SupportSQLiteDatabase) {
    db.execSQL(
        "INSERT INTO pots (name, amount, active) SELECT 'เงินเก็บ', target, " +
            "(SELECT target > 0 FROM plans ORDER BY start_date DESC, id DESC LIMIT 1) " +
            "FROM plans WHERE target > 0 ORDER BY start_date DESC, id DESC LIMIT 1"
    )
    db.execSQL("INSERT INTO plan_pots (plan_id, pot_id, planned) SELECT plans.id, pots.id, target FROM plans, pots WHERE target > 0")
}

internal const val SETTING_MONTHLY_BUDGET = "monthly_budget"
