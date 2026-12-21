package com.nwx.expensetracker.ui

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.FakeDocuments
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.testRepository
import com.nwx.expensetracker.security.AppLock
import com.nwx.expensetracker.security.FakeClock
import com.nwx.expensetracker.security.SoftwareMac
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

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

    private fun waitForToast(start: String) = rule.waitUntil(20_000) {
        rule.waitForIdle()
        ShadowToast.getTextOfLatestToast()?.startsWith(start) == true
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

    @Test
    fun theBudgetFieldKeepsWhatIsBeingTyped() {
        rule.onNodeWithText("฿ ", substring = true).performTextInput("12000")
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText("12000", substring = true).assertExists()
    }
}
