package com.nwx.expensetracker.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import org.robolectric.Robolectric
import java.io.File
import java.io.FileNotFoundException

/** The app behind the system's file picker (Files, Google Drive...): each document is a file in a folder of its own. */
internal class FakeDocuments : ContentProvider() {
    /** Refuses to open anything for writing, like a cloud app without a connection. */
    var offline = false

    private val folder: File by lazy { File(context!!.cacheDir, "documents").apply { mkdirs() } }

    fun file(name: String) = File(folder, name)

    fun uri(name: String): Uri = Uri.parse("content://$AUTHORITY/document/$name")

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (offline && 'w' in mode) throw FileNotFoundException("offline")
        return ParcelFileDescriptor.open(file(uri.lastPathSegment!!), ParcelFileDescriptor.parseMode(mode))
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == "android:deleteDocument") {
            @Suppress("DEPRECATION")
            val uri = extras!!.getParcelable<Uri>("uri")!!
            check(DocumentsContract.getDocumentId(uri) == uri.lastPathSegment)
            file(uri.lastPathSegment!!).delete()
            return Bundle()
        }
        return super.call(method, arg, extras)
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

    companion object {
        private const val AUTHORITY = "com.nwx.expensetracker.test.documents"

        fun install(): FakeDocuments = Robolectric.buildContentProvider(FakeDocuments::class.java).create(AUTHORITY).get()
    }
}
