package com.nwx.expensetracker

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.IntentCompat

/** What the app was opened for from outside it: by another app, or from the menu of its icon ([publishShortcuts]). */
internal sealed interface Request {
    /** Read the slip image shared to the app ("แชร์" → บันทึกรายจ่าย). */
    data class ReadSlip(val uri: String) : Request

    /** An empty form for a new expense. */
    data object AddExpense : Request

    /** Choose the picture of a slip to record. */
    data object PickSlip : Request

    companion object {
        /** In the intent of a shortcut: which one, [SHORTCUT_ADD] or [SHORTCUT_SLIP]. */
        const val EXTRA_SHORTCUT = "com.nwx.expensetracker.SHORTCUT"
        const val SHORTCUT_ADD = "add"
        const val SHORTCUT_SLIP = "slip"

        /** Any app can send an [intent], so what it asks for must be harmless whoever asks. */
        fun from(intent: Intent?): Request? {
            // Opened from Recent apps with the intent of an earlier time: that has been dealt with.
            if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
            return try {
                when (intent.action) {
                    Intent.ACTION_SEND -> sharedImage(intent)?.let { ReadSlip(it.toString()) }
                    Intent.ACTION_MAIN -> when (intent.getStringExtra(EXTRA_SHORTCUT)) {
                        SHORTCUT_ADD -> AddExpense
                        SHORTCUT_SLIP -> PickSlip
                        else -> null
                    }
                    else -> null
                }
            } catch (e: RuntimeException) {
                // Extras that can't be read, e.g. of a class that only the sending app has.
                Log.w("Request", "Couldn't read the intent: ${e.javaClass.simpleName}")
                null
            }
        }

        private fun sharedImage(intent: Intent): Uri? {
            if (intent.type?.startsWith("image/") != true) return null
            // Only content:// (the sharing app grants access to that one item); a file:// path could
            // point into this app's private storage.
            return IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
        }
    }
}
