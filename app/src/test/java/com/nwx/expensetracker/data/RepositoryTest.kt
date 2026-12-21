package com.nwx.expensetracker.data

import android.content.Context
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private lateinit var context: Context
    private lateinit var repo: Repository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repo = testRepository(context)
    }

    private fun import(csv: String) = repo.importCsv(csv.byteInputStream())

    @Test
    fun importingSaysWhatBecameOfEveryRow() {
        val csv = """
            date,time,amount,category,emoji,note,budget
            2026-12-01,08:15,45,อาหาร,🍜,โจ๊ก,
            2026-12-01,08:15,45,อาหาร,🍜,โจ๊ก,
            2026-12-02,12:00,๖๐.๕๐,อาหาร,🍜,ข้าวแกง,
            1/12/2569,12:00,60,อาหาร,🍜,วันที่แบบ Excel,
            2026-12-03,12:00,ฟรี,อาหาร,🍜,ไม่มียอด,
            2026-12-04
        """.trimIndent()
        // Two bowls in the same minute are two expenses...
        assertEquals(CsvImport(added = 3, duplicates = 0, unreadable = 3), import(csv))
        assertEquals(listOf(6_050L, 4_500L, 4_500L), repo.allExpenses().map { it.amount })
        // ...but importing the same file again adds nothing.
        assertEquals(CsvImport(added = 0, duplicates = 3, unreadable = 3), import(csv))
        assertEquals(3, repo.allExpenses().size)
    }

    @Test
    fun aFileThatIsNoExportAddsNothing() {
        assertEquals(CsvImport(added = 0, duplicates = 0, unreadable = 2), import("ชื่อ;เบอร์โทร\nสมชาย;0812345678\n"))
        assertEquals(CsvImport(added = 0, duplicates = 0, unreadable = 0), import(""))
        assertTrue(repo.allExpenses().isEmpty())
    }

    @Test
    fun aFileTooLargeToBeAnExportIsRefused() {
        val endless = object : InputStream() {
            override fun read() = 'x'.code
            override fun read(b: ByteArray, off: Int, len: Int) = len.also { b.fill('x'.code.toByte(), off, off + len) }
        }
        assertThrows(TooLargeException::class.java) { repo.importCsv(endless) }
    }

    @Test
    fun aCategoryInUseIsHiddenAndAnUnusedOneIsDeleted() {
        val used = repo.categories()[0]
        val unused = repo.categories()[1]
        repo.saveExpense(Expense(amount = 100, categoryId = used.id, note = "", time = 1_764_045_000_000))
        assertFalse(repo.deleteCategory(used.id))
        assertTrue(repo.deleteCategory(unused.id))
        assertTrue(repo.categories().single { it.id == used.id }.hidden)
        assertTrue(repo.categories().none { it.id == unused.id })
    }

    /** "Delete all data" deletes the file next: opening it again would make a new one with the deleted key. */
    @Test
    fun aClosedDatabaseIsNotOpenedAgain() {
        val name = "closed.db"
        val db = ExpenseDb(context, name, FrameworkSQLiteOpenHelperFactory())
        val open = Repository(context, db)
        open.saveExpense(Expense(amount = 100, categoryId = 1, note = "", time = 1_764_045_000_000))
        db.close()
        context.deleteDatabase(name)
        assertThrows(IllegalStateException::class.java) { open.allExpenses() }
        assertThrows(IllegalStateException::class.java) { open.monthlyBudget = 100 }
        assertFalse(context.getDatabasePath(name).exists())
    }
}
