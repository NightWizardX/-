package com.nwx.expensetracker.data

import android.content.Context
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory

/**
 * The app's repository on Android's own SQLite, which Robolectric runs on the JVM (SQLCipher needs
 * a device: see the androidTest tests). [name] null keeps the database in memory.
 */
internal fun testRepository(context: Context, name: String? = null) =
    Repository(context, ExpenseDb(context, name, FrameworkSQLiteOpenHelperFactory()))
