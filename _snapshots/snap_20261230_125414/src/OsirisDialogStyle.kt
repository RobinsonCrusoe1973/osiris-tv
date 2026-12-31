package com.arczi.osiris

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.TextView

internal fun osirisTintDialogTree(view: View, accent: Int, textColor: Int) {
    when (view) {
        is Button -> {
            view.setTextColor(accent)
            view.isAllCaps = false
        }
        is TextView -> {
            view.setTextColor(textColor)
        }
    }
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            osirisTintDialogTree(view.getChildAt(i), accent, textColor)
        }
    }
}

private fun osirisApplyCalmDialogWindow(window: Window?) {
    val win = window ?: return
    win.setBackgroundDrawable(ColorDrawable(Color.parseColor("#141923")))
    val accent = Color.parseColor("#7CC4FA")
    val textColor = Color.parseColor("#E6EDF3")
    osirisTintDialogTree(win.decorView, accent, textColor)
}

internal fun osirisApplyCalmDialogStyle(dialog: android.app.AlertDialog) {
    osirisApplyCalmDialogWindow(dialog.window)
}

internal fun osirisApplyCalmDialogStyle(dialog: androidx.appcompat.app.AlertDialog) {
    osirisApplyCalmDialogWindow(dialog.window)
}