package com.nwx.expensetracker

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * What a long press on the app's icon offers; each can also be dragged onto the home screen. They only
 * open a screen, after the PIN if the app is locked, and show nothing of the user's data. Made here and
 * not in XML, where the package name would have to be fixed: that of the trial build is another.
 */
@SuppressLint("ReportShortcutUsage") // Two shortcuts in a fixed order: nothing for the launcher to rank.
internal fun publishShortcuts(context: Context) {
    fun shortcut(id: String, label: String, longLabel: String, @DrawableRes icon: Int) =
        ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(label)
            .setLongLabel(longLabel)
            .setIcon(IconCompat.createWithResource(context, icon))
            .setIntent(
                // The same as that of the app's icon but for the extra, which Android doesn't look at:
                // with any other intent, the icon would later open a second copy of the app on top.
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClass(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(Request.EXTRA_SHORTCUT, id)
            )

    ShortcutManagerCompat.setDynamicShortcuts(
        context,
        listOf(
            shortcut(Request.SHORTCUT_ADD, "บันทึกรายจ่าย", "บันทึกรายจ่ายใหม่", R.drawable.shortcut_add).setRank(0).build(),
            shortcut(Request.SHORTCUT_SLIP, "บันทึกจากสลิป", "บันทึกจากรูปสลิป", R.drawable.shortcut_slip).setRank(1).build(),
        ),
    )
}
