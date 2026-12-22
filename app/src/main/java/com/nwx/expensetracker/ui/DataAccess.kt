package com.nwx.expensetracker.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.retain
import com.nwx.expensetracker.AppData
import com.nwx.expensetracker.AppScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

/**
 * Reads from the database off the main thread. If the database itself fails (a damaged file, say),
 * the problem screen takes the place of the screens and this never returns, instead of a crash each
 * time the app is opened.
 */
internal suspend fun <T> readData(read: () -> T): T =
    try {
        withContext(Dispatchers.IO) { read() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (!AppData.readFailed(e)) throw e
        awaitCancellation()
    }

/**
 * What [read] returns, read again whenever one of [keys] changes. [initial] until the first time. It is
 * kept while another screen covers this one: going back shows it at once, scrolled to where it was.
 */
@Composable
internal fun <T> rememberData(initial: T, vararg keys: Any?, read: () -> T): State<T> {
    val state = retain { mutableStateOf(initial) }
    LaunchedEffect(keys = keys) { state.value = readData(read) }
    return state
}

/**
 * Changes something in the database off the main thread. Once started it finishes even if the
 * screen that asked for it goes away, because the app locks for example. False when it failed, with
 * nothing changed: the phone's storage is full, say. The caller tells the user.
 */
internal suspend fun trySave(write: () -> Unit): Boolean =
    AppScope.async(Dispatchers.IO) {
        try {
            write()
            true
        } catch (e: Exception) {
            // Only the kind of error: never anything from the data.
            Log.w("DataAccess", "Couldn't save: ${e.javaClass.simpleName}")
            false
        }
    }.await()

internal const val SAVE_FAILED = "บันทึกไม่สำเร็จ ตรวจพื้นที่ว่างในเครื่องแล้วลองอีกครั้ง"
internal const val DELETE_FAILED = "ลบไม่สำเร็จ ตรวจพื้นที่ว่างในเครื่องแล้วลองอีกครั้ง"

/** Opens the system's file or photo picker, or says that the phone has none (some let the Files app be turned off). */
internal fun <I> ActivityResultLauncher<I>.launchPicker(context: Context, input: I) {
    try {
        launch(input)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "ไม่พบแอปเลือกไฟล์ในเครื่องนี้ ตรวจว่าแอป \"ไฟล์\" (Files) ไม่ได้ถูกปิดใช้งาน", Toast.LENGTH_LONG).show()
    }
}
