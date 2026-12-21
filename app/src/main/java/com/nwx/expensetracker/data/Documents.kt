package com.nwx.expensetracker.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException
import java.io.InputStream

/**
 * Files the user chose in the system's file picker, on the phone or in a cloud app such as Google
 * Drive. The app reaches only these; it has no access to other files.
 */
internal object Documents {

    /** Throws [IOException] when the file can't be opened. */
    fun open(context: Context, uri: Uri): InputStream = opened { context.contentResolver.openInputStream(uri) }

    /**
     * Makes [bytes] the whole content of the file. Returns whether reading it back gave the same
     * bytes. False doesn't mean that it failed: a cloud app may still be storing it. Throws
     * [IOException] when the file can't be written.
     */
    fun write(context: Context, uri: Uri, bytes: ByteArray): Boolean {
        // "wt" truncates: overwriting a longer file must not leave its old tail behind.
        val out = opened { context.contentResolver.openOutputStream(uri, "wt") }
        try {
            out.use { it.write(bytes) }
        } catch (e: IOException) {
            // The old content is gone by now, and half a file would only fail to open later.
            delete(context, uri)
            throw e
        }
        return runCatching { open(context, uri).use { it.readLimited(bytes.size) }.contentEquals(bytes) }.getOrDefault(false)
    }

    /**
     * Removes a file that the picker has just made and nothing was written to. The user can also
     * choose an existing file, such as the previous backup: one that holds something stays.
     */
    fun deleteIfEmpty(context: Context, uri: Uri) {
        val empty = runCatching { open(context, uri).use { it.read() } == -1 }.getOrDefault(false)
        if (empty) delete(context, uri)
    }

    private fun delete(context: Context, uri: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
    }

    /** The app behind the file may also refuse (SecurityException), or give nothing at all. */
    private inline fun <T : Any> opened(open: () -> T?): T =
        try {
            open()
        } catch (e: RuntimeException) {
            throw IOException("the file's app refused", e)
        } ?: throw IOException("the file's app gave nothing")
}
