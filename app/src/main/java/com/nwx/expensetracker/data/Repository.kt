package com.nwx.expensetracker.data

import android.content.ContentValues
import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.InputStream
import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Everything the app stores. The database comes from [SecureDatabase] (in the tests, an unencrypted one). */
class Repository internal constructor(context: Context, private val helper: ExpenseDb) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _changes = MutableStateFlow(0)

    /** Bumped on every write so screens know to reload. */
    val changes: StateFlow<Int> = _changes

    internal fun changed() = _changes.update { it + 1 }

    /** Daily budget plans, bills and money coming in. */
    val plans = PlanStore(this, helper)

    // ---------- categories ----------

    fun categories(): List<Category> =
        helper.readableDatabase.rawQuery(
            "SELECT id, name, emoji, color, hidden, fixed FROM categories ORDER BY sort, id", null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Category(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getInt(4) != 0, c.getInt(5) != 0))
                }
            }
        }

    fun saveCategory(cat: Category): Long {
        val db = helper.writableDatabase
        val values = ContentValues().apply {
            put("name", cat.name)
            put("emoji", cat.emoji)
            put("color", cat.color)
            put("hidden", if (cat.hidden) 1 else 0)
            put("fixed", if (cat.fixed) 1 else 0)
        }
        val id = if (cat.id == 0L) {
            val nextSort = db.rawQuery("SELECT COALESCE(MAX(sort), 0) + 1 FROM categories", null)
                .use { if (it.moveToFirst()) it.getInt(0) else 0 }
            values.put("sort", nextSort)
            db.insert("categories", values)
        } else {
            db.update("categories", values, "id = ?", arrayOf(cat.id.toString()))
            cat.id
        }
        changed()
        return id
    }

    fun categoryUsage(id: Long): Int =
        helper.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM expenses WHERE category_id = ?", arrayOf(id.toString())
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /** Deletes an unused category. A category that is in use is hidden instead so history stays intact. Returns true if deleted. */
    fun deleteCategory(id: Long): Boolean {
        val db = helper.writableDatabase
        val deleted: Boolean
        db.beginTransaction() // nothing starts using the category between the check and the delete
        try {
            deleted = categoryUsage(id) == 0
            if (deleted) {
                db.delete("categories", "id = ?", arrayOf(id.toString()))
            } else {
                db.update("categories", ContentValues().apply { put("hidden", 1) }, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
        return deleted
    }

    // ---------- expenses ----------

    private fun readExpenses(where: String, args: Array<String>?, order: String = "time DESC, id DESC"): List<Expense> =
        helper.readableDatabase.rawQuery(
            "SELECT id, amount, category_id, note, time, bill_id, excluded FROM expenses $where ORDER BY $order", args
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Expense(
                            id = c.getLong(0),
                            amount = c.getLong(1),
                            categoryId = c.getLong(2),
                            note = c.getString(3),
                            time = c.getLong(4),
                            billId = if (c.isNull(5)) null else c.getLong(5),
                            excluded = c.getInt(6) != 0,
                        )
                    )
                }
            }
        }

    /** Expenses with start <= time < end, newest first. */
    fun expenses(startMs: Long, endMs: Long): List<Expense> =
        readExpenses("WHERE time >= ? AND time < ?", arrayOf(startMs.toString(), endMs.toString()))

    fun allExpenses(): List<Expense> = readExpenses("", null)

    /** The [count] expenses recorded last, whichever day they are for: what was just saved comes first. */
    fun latestExpenses(count: Int): List<Expense> = readExpenses("", null, order = "id DESC LIMIT $count")

    fun expenseCount(): Int =
        helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM expenses", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun expense(id: Long): Expense? = readExpenses("WHERE id = ?", arrayOf(id.toString())).firstOrNull()

    /**
     * Another expense than [exceptId], or money put into a pot, of [amount] within two minutes of [time]:
     * probably the same payment.
     */
    fun similar(amount: Long, time: Long, exceptId: Long): Recorded? {
        val same = arrayOf(amount.toString(), (time - 120_000).toString(), (time + 120_000).toString())
        return helper.readableDatabase.rawQuery(
            "SELECT amount, time FROM expenses WHERE amount = ? AND time BETWEEN ? AND ? AND id != ? " +
                "UNION ALL SELECT amount, time FROM deposits WHERE amount = ? AND time BETWEEN ? AND ? LIMIT 1",
            arrayOf(*same, exceptId.toString(), *same),
        ).use { if (it.moveToFirst()) Recorded(it.getLong(0), it.getLong(1)) else null }
    }

    /** The category of the latest expense whose note mentions [text] (say, a slip's receiver). */
    fun categoryForNote(text: String): Long? {
        if (text.isBlank()) return null
        val pattern = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        return helper.readableDatabase.rawQuery(
            "SELECT e.category_id FROM expenses e JOIN categories c ON c.id = e.category_id " +
                "WHERE c.hidden = 0 AND e.note LIKE ? ESCAPE '\\' ORDER BY e.time DESC LIMIT 1",
            arrayOf(pattern),
        ).use { if (it.moveToFirst()) it.getLong(0) else null }
    }

    fun total(startMs: Long, endMs: Long): Long =
        helper.readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE time >= ? AND time < ?",
            arrayOf(startMs.toString(), endMs.toString())
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun saveExpense(e: Expense): Long {
        val db = helper.writableDatabase
        val values = e.toValues()
        val id = if (e.id == 0L) {
            db.insert("expenses", values)
        } else {
            db.update("expenses", values, "id = ?", arrayOf(e.id.toString()))
            e.id
        }
        changed()
        return id
    }

    /** Puts deleted expenses back with their original ids (used by "undo"): all of them or, if that fails, none. */
    fun restoreExpenses(deleted: List<Expense>) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            for (e in deleted) db.insert("expenses", e.toValues().apply { put("id", e.id) })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
    }

    private fun Expense.toValues() = ContentValues().apply {
        put("amount", amount)
        put("category_id", categoryId)
        put("note", note)
        put("time", time)
        if (billId != null) put("bill_id", billId) else putNull("bill_id")
        put("excluded", if (excluded) 1 else 0)
    }

    /** Date of the oldest expense, or null when there are none. */
    fun firstExpenseDate(): LocalDate? =
        helper.readableDatabase.rawQuery("SELECT MIN(time) FROM expenses", null).use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0).toLocalDateTime().toLocalDate() else null
        }

    fun deleteExpense(id: Long) {
        helper.writableDatabase.delete("expenses", "id = ?", arrayOf(id.toString()))
        changed()
    }

    // ---------- settings ----------

    var monthlyBudget: Long
        get() = setting(SETTING_MONTHLY_BUDGET)?.toLongOrNull() ?: 0L
        set(value) {
            setSetting(SETTING_MONTHLY_BUDGET, value.toString())
            changed()
        }

    private fun setting(key: String): String? =
        helper.readableDatabase.rawQuery("SELECT value FROM settings WHERE key = ?", arrayOf(key))
            .use { if (it.moveToFirst()) it.getString(0) else null }

    private fun setSetting(key: String, value: String) {
        helper.writableDatabase.execSQL("INSERT OR REPLACE INTO settings (key, value) VALUES (?, ?)", arrayOf(key, value))
    }

    /**
     * The dashboard's plan card the user closed: [INVITE_DISMISSED] for the invitation to start a plan,
     * otherwise the id of the finished plan whose result card was closed.
     */
    var planCardDismissed: Long
        get() = prefs.getLong("plan_card_dismissed", 0L)
        set(value) {
            prefs.edit { putLong("plan_card_dismissed", value) }
            changed()
        }

    var lastCategoryId: Long
        get() = prefs.getLong("last_category", 0L)
        set(value) = prefs.edit { putLong("last_category", value) }

    /** When the user last made an encrypted backup file on this phone; null if never. */
    var lastBackup: LocalDate?
        get() = prefs.getString("last_backup", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        set(value) {
            prefs.edit { putString("last_backup", value?.toString()) }
            changed()
        }

    var lastPeriodType: PeriodType
        get() = prefs.getString("last_period", null)
            ?.let { name -> PeriodType.entries.firstOrNull { it.name == name } }
            ?: PeriodType.MONTH
        set(value) = prefs.edit { putString("last_period", value.name) }

    // ---------- dashboard ----------

    fun dashboard(period: Period, today: LocalDate = LocalDate.now()): DashboardData {
        val cats = categories().associateBy { it.id }
        val list = expenses(period.startMillis(), period.endMillisExclusive())
        return buildDashboard(
            period = period,
            expenses = list,
            prevTotal = period.toCompare(today)?.let { total(it.startMillis(), it.endMillisExclusive()) } ?: 0L,
            categories = cats,
            monthlyBudget = monthlyBudget,
            today = today,
        )
    }

    // ---------- CSV backup ----------

    fun exportCsv(out: OutputStream): Int {
        val cats = categories().associateBy { it.id }
        val bills = plans.allBills().associateBy { it.id }
        val all = allExpenses().reversed()
        out.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("\uFEFF") // BOM so Excel / Google Sheets read Thai correctly
            w.write("date,time,amount,category,emoji,note,budget\n")
            for (e in all) {
                val dt = e.time.toLocalDateTime()
                val cat = cats[e.categoryId]
                val row = listOf(
                    dt.toLocalDate().toString(),
                    dt.toLocalTime().format(TIME_FORMAT),
                    BigDecimal.valueOf(e.amount, 2).toPlainString(),
                    cat?.name ?: "",
                    cat?.emoji ?: "",
                    e.note,
                    when {
                        e.billId != null -> CSV_BILL_PREFIX + (bills[e.billId]?.name ?: "")
                        e.excluded -> CSV_EXCLUDED
                        else -> ""
                    },
                )
                w.write(row.joinToString(",") { csvEscape(it) })
                w.write("\n")
            }
        }
        return all.size
    }

    /**
     * Imports rows exported by [exportCsv], all at once: if anything fails, nothing is added. Rows
     * that are recorded already are skipped. Throws [TooLargeException] for a file no export could be.
     */
    fun importCsv(input: InputStream): CsvImport {
        val text = input.readLimited(MAX_IMPORT_BYTES).toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val rows = parseCsv(text).filter { r -> r.any { it.isNotBlank() } }
        val db = helper.writableDatabase
        val catsByName = categories().associateBy { it.name }.toMutableMap()
        // When an old, removed bill and a current one share a name, the current one wins (comes last).
        val billsByName = plans.allBills().sortedBy { it.active }.associate { it.name to it.id }
        // Matching rows that were already in the database before this import and are not yet
        // accounted for by a row in the file. Two identical rows in the file (e.g. two coffees in
        // the same minute) must both be imported unless the database already has two.
        val unclaimed = HashMap<String, Int>()
        var added = 0
        var duplicates = 0
        var unreadable = 0
        db.beginTransaction()
        try {
            for (r in rows) {
                if (r[0].trim().equals("date", ignoreCase = true)) continue
                val date = runCatching { LocalDate.parse(r[0].trim()) }.getOrNull()
                val amount = r.getOrNull(2)?.let { Money.parse(it) }
                if (date == null || date.year !in 1900..2200 || amount == null) {
                    unreadable++
                    continue
                }
                val time = runCatching { LocalTime.parse(r[1].trim()) }.getOrDefault(LocalTime.NOON)
                val catName = safeTake(unguardCsvCell(r.getOrNull(3).orEmpty()).trim(), MAX_CATEGORY_NAME_LENGTH)
                    .ifEmpty { "อื่นๆ" }
                val emoji = safeTake(unguardCsvCell(r.getOrNull(4).orEmpty()).trim(), MAX_EMOJI_LENGTH)
                    .ifEmpty { "📦" }
                val note = safeTake(unguardCsvCell(r.getOrNull(5).orEmpty()), MAX_NOTE_LENGTH)
                // Files from before version 2.0 have no budget column: ordinary spending.
                val budget = unguardCsvCell(r.getOrNull(6).orEmpty()).trim()
                val billId = if (budget.startsWith(CSV_BILL_PREFIX)) billsByName[budget.removePrefix(CSV_BILL_PREFIX).trim()] else null
                val cat = catsByName.getOrPut(catName) {
                    val c = Category(
                        name = catName,
                        emoji = emoji,
                        color = CATEGORY_COLORS[catsByName.size % CATEGORY_COLORS.size],
                    )
                    c.copy(id = saveCategory(c))
                }
                val ms = LocalDateTime.of(date, time).toMillis()
                val key = "$ms|$amount|${cat.id}|$note"
                val left = unclaimed.getOrPut(key) {
                    db.rawQuery(
                        "SELECT COUNT(*) FROM expenses WHERE time = ? AND amount = ? AND category_id = ? AND note = ?",
                        arrayOf(ms.toString(), amount.toString(), cat.id.toString(), note)
                    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                }
                if (left > 0) {
                    unclaimed[key] = left - 1
                    duplicates++
                    continue
                }
                db.insert(
                    "expenses",
                    Expense(
                        amount = amount,
                        categoryId = cat.id,
                        note = note,
                        time = ms,
                        billId = billId,
                        excluded = budget == CSV_EXCLUDED,
                    ).toValues(),
                )
                added++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
        return CsvImport(added, duplicates, unreadable)
    }

    // ---------- encrypted backup ----------

    /**
     * Everything in the database as a backup file sealed with [password]. Slow (the password is
     * stretched): call it off the main thread.
     */
    fun createBackup(password: CharArray, iterations: Int = BackupCrypto.ITERATIONS): BackupFile {
        val db = helper.writableDatabase
        val content: ByteArray
        val count: Int
        db.beginTransaction() // one consistent copy, even if something is saved meanwhile
        try {
            content = Backup.dump(db)
            count = db.query("SELECT COUNT(*) FROM expenses").use { if (it.moveToFirst()) it.getInt(0) else 0 }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return BackupFile(BackupCrypto.seal(content, password, iterations), count)
    }

    /**
     * Opens and checks a backup file without changing anything; [restoreBackup] puts it in place.
     * Throws BackupCrypto.NotABackupException, NewerFormatException or WrongPasswordException,
     * [BackupContentException], or IOException when the file can't be read. Slow: call it off the
     * main thread.
     */
    fun readBackup(input: InputStream, password: CharArray): Backup {
        val file = try {
            input.readLimited(MAX_BACKUP_BYTES)
        } catch (e: TooLargeException) {
            throw BackupCrypto.NotABackupException()
        }
        return Backup.parse(BackupCrypto.open(file, password))
    }

    /** Replaces everything in the database with [backup]. If anything fails, nothing changes. */
    fun restoreBackup(backup: Backup) {
        Backup.replaceAll(helper.writableDatabase, backup)
        // These point at records of the replaced data.
        prefs.edit {
            remove("plan_card_dismissed")
            remove("last_category")
        }
        changed()
    }

    companion object {
        /** Backup files are gzipped, so this holds far more than anyone records. */
        private const val MAX_BACKUP_BYTES = 64 * 1024 * 1024

        /** Exports hold ~60 bytes per expense, so this allows well over 100,000 rows. */
        private const val MAX_IMPORT_BYTES = 10_000_000

        /** [planCardDismissed] value for "don't invite me to start a plan". */
        const val INVITE_DISMISSED = -1L

        /** Values of the CSV "budget" column; empty = ordinary spending. */
        internal const val CSV_EXCLUDED = "ไม่นับในงบ"
        internal const val CSV_BILL_PREFIX = "จ่ายบิล: "

        @Volatile
        private var instance: Repository? = null

        /**
         * The open repository. MainActivity opens it ([open]) before it shows any screen, so the
         * screens can take it for granted.
         */
        @Suppress("UNUSED_PARAMETER")
        fun get(context: Context): Repository = checkNotNull(instance) { "The database is not open yet" }

        /**
         * Opens the encrypted database, first encrypting the database of an app version before 2.0.
         * Slow the first time: call it off the main thread. Throws [SecureDatabase.OpenException]
         * when the data can't be opened.
         */
        fun open(context: Context): Repository = synchronized(this) {
            instance ?: Repository(context.applicationContext, SecureDatabase.open(context.applicationContext))
                .also { instance = it }
        }

        /** Closes the database, so its files can be deleted or replaced. [open] opens it again. */
        internal fun close() = synchronized(this) {
            instance?.helper?.close()
            instance = null
        }

        /**
         * "Delete all data": closes the database and deletes it, its key and the app's settings.
         * The next [open] starts an empty database with a new key.
         */
        fun deleteEverything(context: Context) = synchronized(this) {
            close()
            SecureDatabase.deleteEverything(context.applicationContext)
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit(commit = true) { clear() }
        }
    }
}
