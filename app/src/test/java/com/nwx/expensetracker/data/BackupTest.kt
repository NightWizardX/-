package com.nwx.expensetracker.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.zip.GZIPOutputStream

/** Encrypted backups hold everything and restore it exactly, or change nothing. */
@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private lateinit var context: Context
    private val password = "ออมเงิน 2569!".toCharArray()
    private val fast = 10_000
    private val start = LocalDate.of(2026, 11, 25)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun at(date: LocalDate, hour: Int = 12) = LocalDateTime.of(date, LocalTime.of(hour, 0)).toMillis()

    /** A repository with something of everything a backup must keep. */
    private fun filled(): Repository {
        val repo = testRepository(context)
        val cat = repo.saveCategory(Category(name = "แมว", emoji = "🐱", color = CATEGORY_COLORS[3], fixed = true))
        repo.saveCategory(repo.categories().first { it.name == "บันเทิง" }.copy(hidden = true))
        val payday = Cycle.Monthly(25)
        val planId = repo.plans.save(
            Plan(start = start, end = payday.periodEnd(start), cycle = payday, startingMoney = 1_500_000, target = 300_000, reserve = 100_000, mode = LeftoverMode.SAVE),
            listOf(Bill(name = "ค่าเช่า", amount = 350_000), Bill(name = "ค่าเน็ต", amount = 60_000)),
            listOf(Pot(name = "กองทุน", amount = 200_000), Pot(name = "เงินเก็บ", amount = 100_000)),
        )
        val rent = repo.plans.planBills(planId).first { it.first.name == "ค่าเช่า" }.first
        repo.saveExpense(Expense(amount = 4_500, categoryId = 1, note = "ข้าวมันไก่, \"พิเศษ\"", time = at(start)))
        repo.saveExpense(Expense(amount = 350_000, categoryId = 6, note = "", time = at(start, 9), billId = rent.id))
        repo.saveExpense(Expense(amount = 12_000, categoryId = cat, note = "อาหารแมว", time = at(start.plusDays(1)), excluded = true))
        repo.plans.saveIncome(Income(amount = 200_000, time = at(start.plusDays(3)), note = "งานเสริม"))
        val fund = repo.plans.activePots().first { it.name == "กองทุน" }
        repo.plans.saveDeposit(Deposit(potId = fund.id, amount = 200_000, time = at(start.plusDays(1)), note = "งวด ธ.ค."))
        repo.monthlyBudget = 1_200_000
        return repo
    }

    /** Everything the screens read, to compare two repositories. */
    private fun snapshot(repo: Repository): List<Any?> = listOf(
        repo.categories(),
        repo.allExpenses(),
        repo.plans.allPlans(),
        repo.plans.allPlans().map { repo.plans.planBills(it.id) },
        repo.plans.allPlans().map { repo.plans.planPots(it.id) },
        repo.plans.allBills(),
        repo.plans.allPots(),
        repo.plans.incomes(0, Long.MAX_VALUE),
        repo.plans.deposits(0, Long.MAX_VALUE),
        repo.monthlyBudget,
    )

    private fun export(repo: Repository): ByteArray = repo.createBackup(password, fast).bytes

    @Test
    fun restoreBringsBackEverything() {
        val original = filled()
        val file = export(original)

        val other = testRepository(context)
        other.saveExpense(Expense(amount = 99, categoryId = 1, note = "จะหายไป", time = at(start)))
        val backup = other.readBackup(ByteArrayInputStream(file), password)
        assertEquals(3, backup.expenseCount)
        assertEquals(1, backup.planCount)
        other.restoreBackup(backup)

        assertEquals(snapshot(original), snapshot(other))
        // New records get ids after the restored ones.
        val next = other.saveExpense(Expense(amount = 100, categoryId = 1, note = "", time = at(start)))
        assertEquals(original.allExpenses().maxOf { it.id } + 1, next)
    }

    @Test
    fun wrongPasswordChangesNothing() {
        val file = export(filled())
        val other = testRepository(context)
        other.saveExpense(Expense(amount = 99, categoryId = 1, note = "ยังอยู่", time = at(start)))
        val before = snapshot(other)
        try {
            other.readBackup(ByteArrayInputStream(file), "ออมเงิน 2569".toCharArray())
            fail("opened with the wrong password")
        } catch (e: BackupCrypto.WrongPasswordException) {
            // expected
        }
        assertEquals(before, snapshot(other))
    }

    private fun sealedJson(json: JSONObject): ByteArray {
        val gz = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(json.toString().toByteArray()) } }
        return BackupCrypto.seal(gz.toByteArray(), password, fast)
    }

    /** The JSON inside a real backup, to change in the tests below. */
    private fun realJson(): JSONObject {
        val repo = filled()
        val content = java.io.ByteArrayInputStream(BackupCrypto.open(export(repo), password))
        return JSONObject(java.util.zip.GZIPInputStream(content).readBytes().toString(Charsets.UTF_8))
    }

    private fun assertRejected(json: JSONObject, newer: Boolean = false) {
        val repo = testRepository(context)
        val before = snapshot(repo)
        try {
            repo.readBackup(ByteArrayInputStream(sealedJson(json)), password)
            fail("accepted $json")
        } catch (e: BackupContentException) {
            assertEquals(newer, e.newer)
        }
        assertEquals(before, snapshot(repo))
    }

    /** Version 2 of the database had an amount to save and nothing about where it went. */
    @Test
    fun inABackupMadeBeforeThereWerePotsTheTargetBecomesOne() {
        val json = realJson().put("schema", 2)
        json.getJSONObject("tables").apply { listOf("pots", "plan_pots", "deposits").forEach { remove(it) } }
        val repo = filled() // with pots of its own, which are replaced
        repo.restoreBackup(repo.readBackup(ByteArrayInputStream(sealedJson(json)), password))
        val pot = repo.plans.allPots().single()
        assertEquals(Pot(1, "เงินเก็บ", 300_000), pot)
        assertEquals(listOf(pot to 300_000L), repo.plans.planPots(repo.plans.latest()!!.id))
        assertEquals(emptyList<Deposit>(), repo.plans.deposits(0, Long.MAX_VALUE))
        assertEquals(3, repo.allExpenses().size)
    }

    @Test
    fun backupFromANewerAppIsRefused() {
        assertRejected(realJson().put("schema", ExpenseDb.VERSION + 1), newer = true)
    }

    @Test
    fun contentOfTheWrongShapeIsRefused() {
        fun expenses(json: JSONObject) = json.getJSONObject("tables").getJSONObject("expenses")
        assertRejected(realJson().put("app", "com.example.other"))
        assertRejected(realJson().apply { expenses(this).getJSONArray("rows").getJSONArray(0).put(1, "4500") })
        assertRejected(realJson().apply { expenses(this).getJSONArray("rows").getJSONArray(0).put(1, 45.5) })
        assertRejected(realJson().apply { expenses(this).getJSONArray("rows").getJSONArray(0).remove(6) })
        assertRejected(realJson().apply { expenses(this).getJSONArray("columns").put(6, "deleted") })
        assertRejected(realJson().apply { expenses(this).getJSONArray("rows").getJSONArray(0).put(2, JSONObject.NULL) })
    }

    @Test
    fun aFailingRestoreLeavesTheDataAsItWas() {
        // Two expenses with the same id: the insert fails halfway through.
        val json = realJson()
        val rows = json.getJSONObject("tables").getJSONObject("expenses").getJSONArray("rows")
        rows.put(JSONArray(rows.getJSONArray(0).toString()))
        val repo = filled()
        val before = snapshot(repo)
        val backup = repo.readBackup(ByteArrayInputStream(sealedJson(json)), password)
        try {
            repo.restoreBackup(backup)
            fail("restored a backup with a repeated id")
        } catch (e: android.database.SQLException) {
            // expected
        }
        assertEquals(before, snapshot(repo))
    }

    @Test
    fun longTextIsCutToTheAppsLimits() {
        val json = realJson()
        json.getJSONObject("tables").getJSONObject("expenses").getJSONArray("rows").getJSONArray(0).put(3, "ก".repeat(5_000))
        val repo = testRepository(context)
        repo.restoreBackup(repo.readBackup(ByteArrayInputStream(sealedJson(json)), password))
        assertTrue(repo.allExpenses().all { it.note.length <= MAX_NOTE_LENGTH })
    }
}
