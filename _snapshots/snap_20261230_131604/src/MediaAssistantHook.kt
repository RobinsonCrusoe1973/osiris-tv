package com.arczi.osiris

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

class MediaAssistantHook(
    private val activity: Activity,
    private val rootContainer: ViewGroup,
    private val apiKeyProvider: () -> String = { "" },
    private val langTagProvider: () -> String = { "pl-PL" }
) {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var attached = false
    private var localCatalog: List<MediaCatalogItem> = emptyList()

    private val card = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        setPadding(dp(18), dp(14), dp(18), dp(14))
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(Color.parseColor("#F0101520"))
            setStroke(dp(2), Color.parseColor("#884CC9F0"))
        }
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = dp(68)
        }
    }

    private val titleView = TextView(activity).apply {
        setTextColor(Color.parseColor("#4CC9F0"))
        textSize = 15f
    }

    private val bodyView = TextView(activity).apply {
        setTextColor(Color.WHITE)
        textSize = 17f
        maxLines = 5
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) }
    }

    init {
        card.addView(titleView)
        card.addView(bodyView)
    }

    fun setLocalCatalog(items: List<MediaCatalogItem>) {
        localCatalog = items
    }

    fun ask(question: String, currentTitle: String, durationMs: Long = 16_000L) {
        ensureAttached()
        showCard("AI", "Szukam informacji o \"$currentTitle\"...", durationMs)

        io.execute {
            val apiKey = apiKeyProvider()
            val remote = TmdbAssistantClient.fetchEnrichedCatalog(apiKey, currentTitle, langTagProvider())
            val merged = (remote + localCatalog).distinctBy { it.title.lowercase() }
            val reply = MediaAssistantHelper.answer(question, currentTitle, merged)

            main.post {
                val extra = if (reply.suggestions.isNotEmpty() && reply.intent != MediaQueryIntent.ACTOR) {
                    "\n• " + reply.suggestions.joinToString("\n• ")
                } else ""
                showCard(reply.headline, reply.body + extra, durationMs)
            }
        }
    }

    fun hide() {
        main.removeCallbacksAndMessages(null)
        card.animate().alpha(0f).setDuration(180L).withEndAction { card.visibility = View.GONE }.start()
    }

    fun release() {
        hide()
        io.shutdownNow()
    }

    private fun ensureAttached() {
        if (!attached) {
            rootContainer.addView(card)
            attached = true
        }
    }

    private fun showCard(headline: String, text: String, durationMs: Long) {
        titleView.text = headline
        bodyView.text = text
        main.removeCallbacksAndMessages(null)
        card.alpha = 0f
        card.visibility = View.VISIBLE
        card.animate().alpha(1f).setDuration(220L).start()
        main.postDelayed({ hide() }, durationMs)
    }

    private fun dp(v: Int): Int = (v * activity.resources.displayMetrics.density).toInt()
}