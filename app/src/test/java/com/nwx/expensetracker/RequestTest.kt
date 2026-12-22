package com.nwx.expensetracker

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.drawable.AdaptiveIconDrawable
import android.net.Uri
import android.os.BadParcelableException
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Every app on the phone can open this one with an intent of its choice. */
@RunWith(RobolectricTestRunner::class)
class RequestTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun share(uri: String?, type: String? = "image/jpeg") = Intent(Intent.ACTION_SEND).apply {
        setType(type)
        if (uri != null) putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
    }

    @Test
    fun aSharedImageIsReadAsASlip() {
        assertEquals(Request.ReadSlip("content://bank/slip/1"), Request.from(share("content://bank/slip/1")))
        assertNull(Request.from(share("content://bank/statement", type = "application/pdf")))
        assertNull(Request.from(share("content://bank/slip/1", type = null)))
        assertNull(Request.from(share(null)))
    }

    @Test
    fun aFileOfThisAppIsNotReadForAnotherApp() {
        assertNull(Request.from(share("file:///data/data/com.nwx.expensetracker/databases/expenses.db")))
        assertNull(Request.from(share("https://example.com/slip.jpg")))
        // Something else than an address in its place must not crash the app either.
        assertNull(Request.from(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, "text")))
        assertNull(Request.from(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, ClipData.newPlainText("a", "b"))))
    }

    @Test
    fun extrasThatCannotBeReadAreNoReasonToCrash() {
        val broken = object : Intent(ACTION_MAIN) {
            override fun getStringExtra(name: String?): String? = throw BadParcelableException("a class of the other app")
        }
        assertNull(Request.from(broken))
    }

    @Test
    fun whatWasAskedForEarlierIsNotDoneAgainFromRecentApps() {
        publishShortcuts(context)
        for (intent in shortcuts().map { it.intent } + share("content://bank/slip/1")) {
            assertNotNull(Request.from(intent))
            assertNull(Request.from(intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        }
        assertNull(Request.from(icon))
        assertNull(Request.from(null))
    }

    private val icon = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(context, MainActivity::class.java)

    private fun shortcuts() = ShortcutManagerCompat.getDynamicShortcuts(context).sortedBy { it.rank }

    @Test
    fun theShortcutsOpenThisAppForWhatTheySay() {
        publishShortcuts(context)
        publishShortcuts(context) // as at every start
        assertEquals(
            listOf("บันทึกรายจ่าย" to Request.AddExpense, "บันทึกจากสลิป" to Request.PickSlip),
            shortcuts().map { it.shortLabel.toString() to Request.from(it.intent) },
        )
        for (shortcut in shortcuts()) {
            // To Android the same as the icon, which then brings back this app and not a second copy of it.
            assertTrue(shortcut.intent.filterEquals(icon))
            assertNotNull(shortcut.intent.resolveActivity(context.packageManager))
        }
        for (icon in listOf(R.drawable.shortcut_add, R.drawable.shortcut_slip)) {
            assertTrue(context.getDrawable(icon) is AdaptiveIconDrawable)
        }
    }
}
