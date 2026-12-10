package com.shreyas.pie

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** Ways to open Pie straight on the right screen: long-press shortcuts (res/xml/shortcuts.xml) and a home-screen icon. */
object Shortcuts {
    const val ADD_EXPENSE = "com.shreyas.pie.ADD_EXPENSE"
    const val ADD_INCOME = "com.shreyas.pie.ADD_INCOME"
    const val HISTORY = "com.shreyas.pie.HISTORY"

    fun canPin(ctx: Context): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)

    /** Asks the launcher to put an "Add expense" icon on the home screen. */
    fun pinAddExpense(ctx: Context): Boolean {
        val info = ShortcutInfoCompat.Builder(ctx, "pin_add_expense")
            .setShortLabel("Pie: spend")
            .setLongLabel("Add an expense")
            .setIcon(IconCompat.createWithResource(ctx, R.mipmap.ic_sc_expense))
            .setIntent(Intent(ctx, MainActivity::class.java).setAction(ADD_EXPENSE))
            .build()
        return ShortcutManagerCompat.requestPinShortcut(ctx, info, null)
    }
}
