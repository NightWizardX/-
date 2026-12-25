package com.nwx.expensetracker.data

import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import net.zetetic.database.sqlcipher.SQLiteDatabase as CipherDatabase

/**
 * The database file on a real Android: SQLCipher encrypts it, a wrong key changes nothing, and the
 * unencrypted database of app version 1.x moves into an encrypted one with nothing lost.
 */
@RunWith(AndroidJUnit4::class)
class SecureDatabaseTest {
    private val context = targetContext
    private val dbFile: File get() = context.getDatabasePath(SecureDatabase.NAME)
    private val secret = "รหัสลับ ข้าวมันไก่ร้านประจำ"

    @Before
    fun setUp() = wipeAppData(context)

    @After
    fun tearDown() = wipeAppData(context)

    private fun expense(note: String = secret) =
        Expense(amount = 4_500, categoryId = 1, note = note, time = 1_764_045_000_000)

    /** Fails with the reason encrypting failed, which otherwise only the device's log would show. */
    private fun assertEncrypted() {
        if (SecureDatabase.encrypted) return
        val failure = SecureDatabase.encryptFailure
        val causes = generateSequence<Throwable>(failure) { it.cause }.joinToString(" <- ") { "${it.javaClass.name}: ${it.message}" }
        val where = failure?.stackTrace?.take(8)?.joinToString(" < ") ?: "-"
        throw AssertionError("encrypting the old database failed: $causes at $where", failure)
    }

    /** Reads [file] with Android's own SQLite, as sqlite3 on a computer would. */
    private fun readWithPlainSqlite(file: File): Long =
        // A handler that does nothing: the default one deletes a file it can't read.
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY, DatabaseErrorHandler { }).use { db ->
            db.rawQuery("SELECT COUNT(*) FROM expenses", null).use { c -> c.moveToFirst(); c.getLong(0) }
        }

    @Test
    fun aNewDatabaseIsEncrypted() {
        Repository.open(context).saveExpense(expense())
        Repository.close()

        assertEncrypted()
        assertFalse("the file starts like a plain database", dbFile.isPlainSqlite())
        assertFalse("the note can be read in the file", dbFile.readBytes().containsBytes(secret.toByteArray()))
        try {
            readWithPlainSqlite(dbFile)
            fail("SQLite without the key read the database")
        } catch (e: SQLiteException) {
            // expected: "file is not a database"
        }
        assertEquals(secret, Repository.open(context).allExpenses().single().note)
    }

    @Test
    fun aWrongKeyOpensNothingAndChangesNothing() {
        Repository.open(context).saveExpense(expense())
        Repository.close()
        val before = sha256(dbFile)

        val wrongKey = sqlcipherRawKey(ByteArray(32) { 7 })
        val wrong = ExpenseDb(context, SecureDatabase.NAME, SupportOpenHelperFactory(wrongKey))
        try {
            wrong.writableDatabase
            fail("opened with the wrong key")
        } catch (e: SQLiteException) {
            // expected
        } finally {
            wrong.close()
        }

        assertEquals("the file was changed", before, sha256(dbFile))
        assertEquals(secret, Repository.open(context).allExpenses().single().note)
    }

    /** The database exactly as app version 1.0 left it, unencrypted (schema copied from that release). */
    private fun createVersion1Database() {
        dbFile.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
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
            // Deleted: ids stay used (AUTOINCREMENT), so the next expense is 13, not 10.
            db.execSQL("INSERT INTO expenses (id, amount, category_id, note, time) VALUES (12, 100, 1, 'ลบแล้ว', 1764217900000)")
            db.execSQL("DELETE FROM expenses WHERE id = 12")
            db.version = 1
        }
    }

    private val version1Expenses = listOf(
        Expense(1, 4500, 1, "ข้าวมันไก่", 1764045000000),
        Expense(7, 350000, 6, "", 1764131400000),
        Expense(9, 12000, 11, "อาหารแมว, ทราย", 1764217800000),
    )

    @Test
    fun anOldUnencryptedDatabaseIsEncryptedWithEverythingInIt() {
        createVersion1Database()
        assertTrue("the version 1 database isn't a plain SQLite file", dbFile.isPlainSqlite())

        val repo = Repository.open(context)
        assertEncrypted()
        assertEquals(listOf(1L, 5L, 6L, 11L), repo.categories().map { it.id }.sorted())
        assertEquals(version1Expenses, repo.allExpenses().sortedBy { it.id })
        // The upgrade to the current schema ran on the encrypted copy...
        assertNull(repo.plans.latest())
        // ...and the next id comes after the highest ever used, as before (sqlite_sequence came along).
        assertEquals(13L, repo.saveExpense(expense()))
        Repository.close()

        assertFalse("the moved database is still plain", dbFile.isPlainSqlite())
        assertFalse("a note can be read in the moved database", dbFile.readBytes().containsBytes("อาหารแมว".toByteArray()))
        assertFalse("the encrypted copy is still there", context.getDatabasePath("expenses-encrypting.db").exists())
        for (suffix in listOf("-journal", "-wal")) {
            val leftover = File(dbFile.path + suffix)
            assertFalse("$suffix holds old data", leftover.exists() && leftover.readBytes().containsBytes("อาหารแมว".toByteArray()))
        }
        try {
            readWithPlainSqlite(dbFile)
            fail("SQLite without the key read the moved database")
        } catch (e: SQLiteException) {
            // expected
        }
    }

    /** The trial versions of 2.0 left an encrypted database of version 2, whose plans had one amount to save. */
    @Test
    fun anEncryptedDatabaseIsUpgradedWithEverythingInIt() {
        var repo = Repository.open(context)
        repo.saveExpense(expense())
        repo.monthlyBudget = 1_200_000
        Repository.close()
        val password = sqlcipherRawKey(DbKey.load(context))
        CipherDatabase.openDatabase(dbFile.path, password, null, CipherDatabase.OPEN_READWRITE, null, null).use { db ->
            for (table in listOf("pots", "plan_pots", "deposits")) db.execSQL("DROP TABLE $table")
            db.execSQL(
                "INSERT INTO plans (id, start_date, end_date, cycle, starting_money, target, reserve, mode) " +
                    "VALUES (5, '2025-11-25', '2025-12-24', 'G1', 1600000, 300000, 0, 'SAVE')"
            )
            db.version = 2
        }

        repo = Repository.open(context)
        assertEncrypted()
        assertEquals(secret, repo.allExpenses().single().note)
        assertEquals(1_200_000L, repo.monthlyBudget)
        val pot = Pot(1, "เงินเก็บ", 300_000)
        assertEquals(listOf(pot to 300_000L), repo.plans.planPots(repo.plans.latest()!!.id))
        repo.plans.saveDeposit(Deposit(potId = pot.id, amount = 300_000, time = 1_764_045_000_000))
        Repository.close()
        assertEquals(mapOf(pot.id to 300_000L), Repository.open(context).plans.putAside())
        assertFalse("the upgraded database is plain", dbFile.isPlainSqlite())
    }

    @Test
    fun changesStillInTheWriteAheadLogAreKept() {
        // Android keeps an app's recent changes in expenses.db-wal until a checkpoint. Copy a
        // database in that state, as an app closed by the system at that moment leaves it.
        val seedName = "seed.db"
        val seedFile = context.getDatabasePath(seedName)
        val seed = ExpenseDb(context, seedName, FrameworkSQLiteOpenHelperFactory())
        try {
            seed.writableDatabase.enableWriteAheadLogging()
            val repo = Repository(context, seed)
            repo.saveExpense(expense("บันทึกล่าสุด ยังอยู่ใน WAL"))
            repo.monthlyBudget = 1_200_000
            val wal = File(seedFile.path + "-wal")
            assertTrue("nothing waiting in the write-ahead log", wal.length() > 0)
            seedFile.copyTo(dbFile, overwrite = true)
            wal.copyTo(File(dbFile.path + "-wal"), overwrite = true)
        } finally {
            seed.close()
            context.deleteDatabase(seedName)
        }
        assertTrue("the copied database isn't a plain SQLite file", dbFile.isPlainSqlite())

        val repo = Repository.open(context)
        assertEncrypted()
        assertEquals("บันทึกล่าสุด ยังอยู่ใน WAL", repo.allExpenses().single().note)
        assertEquals(1_200_000L, repo.monthlyBudget)
        Repository.close()
        assertFalse("the moved database is still plain", dbFile.isPlainSqlite())
        assertFalse("the old write-ahead log is still there", File(dbFile.path + "-wal").exists())
    }

    @Test
    fun whenEncryptingFailsTheOldDatabaseStaysUsableAndIsEncryptedNextTime() {
        createVersion1Database()
        // Something in the way of the encrypted copy: a folder where its file would go.
        val blocker = context.getDatabasePath("expenses-encrypting.db")
        blocker.mkdirs()
        File(blocker, "in-the-way").writeText("x")

        var repo = Repository.open(context)
        assertFalse("encrypted although the copy was blocked", SecureDatabase.encrypted)
        assertEquals(version1Expenses, repo.allExpenses().sortedBy { it.id })
        repo.saveExpense(expense("บันทึกตอนยังไม่เข้ารหัส"))
        Repository.close()
        assertTrue("the old file was replaced although the copy failed", dbFile.isPlainSqlite())

        blocker.deleteRecursively()
        repo = Repository.open(context)
        assertEncrypted()
        assertEquals(4, repo.allExpenses().size)
        Repository.close()
        assertFalse("the moved database is still plain", dbFile.isPlainSqlite())
    }

    @Test
    fun aMissingOrUnusableKeyIsReportedAndTheDataIsKept() {
        Repository.open(context).saveExpense(expense())
        Repository.close()
        val before = sha256(dbFile)

        deleteKeystoreKey(DB_KEY_ALIAS)
        val unavailable = try {
            Repository.open(context)
            null
        } catch (e: SecureDatabase.OpenException) {
            e.problem
        }
        assertEquals(SecureDatabase.Problem.KEY_UNAVAILABLE, unavailable)

        File(context.noBackupFilesDir, DB_KEY_FILE).delete()
        val missing = try {
            Repository.open(context)
            null
        } catch (e: SecureDatabase.OpenException) {
            e.problem
        }
        assertEquals(SecureDatabase.Problem.KEY_MISSING, missing)

        assertEquals("the database was touched", before, sha256(dbFile))
    }

    @Test
    fun deletingEverythingStartsAnEmptyDatabaseWithANewKey() {
        Repository.open(context).saveExpense(expense())
        Repository.deleteEverything(context)
        assertFalse(dbFile.exists())
        assertFalse(DbKey.exists(context))

        assertTrue(Repository.open(context).allExpenses().isEmpty())
        assertTrue(DbKey.exists(context))
    }
}
