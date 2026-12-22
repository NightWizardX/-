package com.nwx.expensetracker.ui

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.FakeDocuments
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.testRepository
import com.nwx.expensetracker.security.AppLock
import com.nwx.expensetracker.security.FakeClock
import com.nwx.expensetracker.security.SoftwareMac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

/** The files the settings screen makes and reads: a backup that exists is never lost by accident. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class SettingsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val restoration = StateRestorationTester(rule)

    private lateinit var documents: FakeDocuments
    private lateinit var repo: Repository

    /** What the user picks in the system's file picker. */
    private var picked: Uri? = null

    private val filePicker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                dispatchResult(requestCode, picked)
            }
        }
    }

    @Before
    fun setUp() {
        documents = FakeDocuments.install()
        repo = testRepository(rule.activity)
        repo.saveExpense(Expense(amount = 4_500, categoryId = 1, note = "ข้าวมันไก่", time = 1_764_045_000_000))
        val prefs = rule.activity.getSharedPreferences("settings-screen-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val lock = AppLock(prefs, SoftwareMac(), FakeClock())
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides filePicker) {
                AppTheme {
                    SettingsScreen(repo, lock, onBack = {}, onCategories = {}, onPlan = {}, onSecurity = {}, onDeleteEverything = {})
                }
            }
        }
    }

    private fun isShown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitForToast(start: String) = rule.waitUntil(20_000) {
        rule.waitForIdle()
        ShadowToast.getTextOfLatestToast()?.startsWith(start) == true
    }

    private fun startBackup(name: String) {
        picked = documents.uri(name)
        rule.onNodeWithText("สร้างไฟล์สำรอง").performScrollTo().performClick()
        rule.waitUntil(10_000) { isShown("ตั้งรหัสผ่านไฟล์สำรอง") }
    }

    private fun typePasswordAndConfirm() {
        rule.onNodeWithText("รหัสผ่าน").performTextInput(PASSWORD)
        rule.onNodeWithText("ใส่รหัสผ่านอีกครั้ง").performTextInput(PASSWORD)
        rule.onNodeWithText("สร้างไฟล์").performClick()
    }

    @Test
    fun aFinishedBackupOpensAndIsNotAskedAboutAgain() {
        documents.file("new.etbackup").createNewFile() // as the picker does
        startBackup("new.etbackup")
        typePasswordAndConfirm()
        waitForToast("สร้างไฟล์สำรองแล้ว (รายจ่าย 1 รายการ) จำรหัสผ่าน")

        val file = documents.file("new.etbackup")
        assertEquals(1, file.inputStream().use { repo.readBackup(it, PASSWORD.toCharArray()) }.expenseCount)
        assertEquals(LocalDate.now(), repo.lastBackup)

        // Android closed the app meanwhile: the question about the file, whose "cancel" removes it, must not return.
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertFalse(isShown("ตั้งรหัสผ่านไฟล์สำรอง"))
        assertTrue(file.length() > 0)
    }

    @Test
    fun cancellingKeepsAnOlderBackupButNotAnEmptyFile() {
        documents.file("old.etbackup").writeText("last month's backup")
        startBackup("old.etbackup")
        rule.onNodeWithText("ยกเลิก").performClick()
        rule.waitForIdle()

        documents.file("new.etbackup").createNewFile()
        startBackup("new.etbackup")
        rule.onNodeWithText("ยกเลิก").performClick()
        rule.waitUntil(10_000) { !documents.file("new.etbackup").exists() }

        assertEquals("last month's backup", documents.file("old.etbackup").readText())
        assertNull(repo.lastBackup)
    }

    @Test
    fun aBackupThatCannotBeWrittenKeepsTheOlderOne() {
        documents.file("old.etbackup").writeText("last month's backup")
        documents.offline = true
        startBackup("old.etbackup")
        typePasswordAndConfirm()
        waitForToast("สร้างไฟล์สำรองไม่สำเร็จ")
        assertEquals("last month's backup", documents.file("old.etbackup").readText())
        assertNull(repo.lastBackup)
    }

    @Test
    fun importingAFileThatIsNoExportSaysSo() {
        documents.file("contacts.csv").writeText("ชื่อ,เบอร์โทร\nสมชาย,0812345678\n")
        picked = documents.uri("contacts.csv")
        rule.onNodeWithText("นำเข้า CSV").performScrollTo().performClick()
        waitForToast("ไม่พบรายจ่ายที่อ่านได้ในไฟล์นี้")

        documents.file("export.csv").writeText("date,time,amount,category,emoji,note\n2026-12-01,08:15,45,อาหาร,🍜,โจ๊ก\n2026-12-01,08:15,,อาหาร,🍜,\n")
        picked = documents.uri("export.csv")
        rule.onNodeWithText("นำเข้า CSV").performScrollTo().performClick()
        waitForToast("นำเข้า 1 รายการใหม่ · อ่านไม่ได้ 1 แถว")
    }

    private fun openBudget(shown: String) {
        rule.waitUntil(5_000) { isShown(shown) }
        rule.onNodeWithText("งบประมาณต่อเดือน").performScrollTo().performClick()
    }

    private val budgetField get() = rule.onNodeWithText("฿ ", substring = true)

    @Test
    fun theBudgetKeepsWhatIsBeingTypedUntilItIsSaved() {
        openBudget(shown = "ยังไม่ได้ตั้ง")
        budgetField.performTextInput("12000")
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertEquals(0, repo.monthlyBudget)
        budgetField.assertTextContains("12000")

        rule.onNodeWithText("บันทึก").performClick()
        waitForToast("ตั้งงบ ฿12,000/เดือน แล้ว")
        assertEquals(1_200_000, repo.monthlyBudget)
        openBudget(shown = "฿12,000 ต่อเดือน")
        budgetField.assertTextContains("12000")
    }

    /** Only an empty field turns the budget off. */
    @Test
    fun aTypoDoesNotTurnTheBudgetOff() {
        repo.monthlyBudget = 500_000
        openBudget(shown = "฿5,000 ต่อเดือน")
        budgetField.performTextReplacement(".")
        rule.onNodeWithText("จำนวนเงินไม่ถูกต้อง", substring = true).assertExists()
        rule.onNodeWithText("บันทึก").assertIsNotEnabled()

        rule.onNodeWithText("จำนวนเงินไม่ถูกต้อง", substring = true).performTextReplacement("")
        rule.onNodeWithText("บันทึก").performClick()
        waitForToast("ปิดการใช้งบประมาณแล้ว")
        assertEquals(0, repo.monthlyBudget)
    }

    private companion object {
        const val PASSWORD = "ออมเงิน 2569!"
    }
}
