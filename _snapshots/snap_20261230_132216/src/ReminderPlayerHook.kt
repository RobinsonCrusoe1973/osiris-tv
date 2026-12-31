package com.arczi.osiris

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout

class ReminderPlayerHook(
    private val activity: Activity,
    private val rootContainer: ViewGroup,
    private val durationMs: Long = 15_000L
) {
    private val handler = Handler(Looper.getMainLooper())
    private val bubble = ReminderBubbleView(activity).apply {
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply {
            topMargin = (24 * resources.displayMetrics.density).toInt()
        }
    }

    private var attached = false
    private val tick = object : Runnable {
        override fun run() {
            val due = ReminderScheduler.pollDueReminder(activity)
            if (due != null) {
                val msg = ReminderScheduler.resolveDisplayText(activity, due)
                bubble.showReminder(due, msg, durationMs)
            }
            handler.postDelayed(this, 1000L)
        }
    }

    fun start() {
        if (!attached) {
            rootContainer.addView(bubble)
            attached = true
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    fun stop() {
        handler.removeCallbacks(tick)
        bubble.hideBubble()
    }
}