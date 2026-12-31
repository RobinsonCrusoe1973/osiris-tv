package com.arczi.osiris

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

class ReminderBubbleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val stageView = ReminderStageView(context).apply {
        layoutParams = LayoutParams(dp(76), dp(76))
    }

    private val textView = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 18f
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(12)
        }
    }

    private val timeBadge = TextView(context).apply {
        setTextColor(Color.parseColor("#FFD166"))
        textSize = 13f
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(10)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { hideBubble() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        setPadding(dp(14), dp(12), dp(18), dp(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(Color.parseColor("#E6141821"))
            setStroke(dp(2), Color.parseColor("#66FFD166"))
        }
        addView(stageView)
        addView(textView)
        addView(timeBadge)
    }

    fun showReminder(item: ScheduledReminder, message: String, durationMs: Long = 12_000L) {
        stageView.scene = item.scene
        stageView.emoji = item.emoji
        stageView.urgency = ReminderUrgency.DUE
        textView.text = message
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = item.triggerAtMillis }
        timeBadge.text = String.format("%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))

        handler.removeCallbacks(hideRunnable)
        alpha = 0f
        translationY = -dp(24).toFloat()
        visibility = View.VISIBLE
        animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(260L)
            .start()

        handler.postDelayed(hideRunnable, durationMs)
    }

    fun hideBubble() {
        handler.removeCallbacks(hideRunnable)
        animate()
            .alpha(0f)
            .translationY(-dp(20).toFloat())
            .setDuration(220L)
            .withEndAction { visibility = View.GONE }
            .start()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}