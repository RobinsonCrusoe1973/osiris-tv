package com.arczi.osiris

import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class SplashActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        val wrapped = runCatching { OsirisLang.wrap(newBase) }.getOrElse { newBase }
        super.attachBaseContext(wrapped)
    }


    private lateinit var lightning: ImageView
    private lateinit var logoText: TextView
    private var mediaPlayer: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        osirisApplyHomePolish()

        lightning = findViewById(R.id.lightning)
        logoText = findViewById(R.id.logoText)

        startSplashAnimation()
    }

    private fun startSplashAnimation() {
        try {
            mediaPlayer = MediaPlayer.create(this, R.raw.thunder)
            mediaPlayer?.setVolume(0.8f, 0.8f)
            mediaPlayer?.start()
        } catch (_: Exception) { android.util.Log.w("OsirisCatch", "SplashActivity.kt#1") }

        lightning.animate()
            .alpha(1f)
            .setDuration(120)
            .withEndAction {
                lightning.animate()
                    .alpha(0f)
                    .setDuration(450)
                    .start()
            }
            .start()

        logoText.animate()
            .alpha(1f)
            .scaleX(1.08f)
            .scaleY(1.08f)
            .setStartDelay(200)
            .setDuration(700)
            .setInterpolator(OvershootInterpolator(1.1f))
            .withEndAction {
                logoText.postDelayed({
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                }, 800)
            }
            .start()
    }

    override fun onDestroy() {
        mediaPlayer?.release()
        mediaPlayer = null
        super.onDestroy()
    }

    // OsirisHomePolish
    private fun osirisApplyHomePolish() {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val bgDrawable = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF1A0B3B.toInt(), 0xFF31106B.toInt(), 0xFF0A1636.toInt())
        )
        root.background = bgDrawable
        window?.decorView?.setBackgroundColor(0xFF12082A.toInt())

        val fontResId = resources.getIdentifier("osiris_gothic", "font", packageName)
        val gothicTypeface = if (fontResId != 0) {
            runCatching { androidx.core.content.res.ResourcesCompat.getFont(this, fontResId) }.getOrNull()
                ?: android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD_ITALIC)
        } else {
            android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD_ITALIC)
        }

        val prefsNames = listOf("osiris_prefs", "osiris_history_prefs", "osiris_player_prefs", packageName + "_preferences")
        val historyKeys = listOf("last_watched", "last_watched_title", "history_last", "recent_title", "last_channel", "last_media")

        fun readLastWatched(): String {
            for (name in prefsNames) {
                val sp = getSharedPreferences(name, android.content.Context.MODE_PRIVATE)
                for (k in historyKeys) {
                    val v = sp.getString(k, "")?.trim().orEmpty()
                    if (v.isNotBlank()) return v
                }
            }
            val histFile = java.io.File(filesDir, "osiris_history.json")
            if (histFile.exists()) {
                val txt = runCatching { histFile.readText() }.getOrDefault("").trim()
                if (txt.isNotBlank() && txt != "[]" && txt != "{}") {
                    return txt.take(80)
                }
            }
            return "Brak zapisanej historii"
        }

        fun clearWatchHistory() {
            for (name in prefsNames) {
                val sp = getSharedPreferences(name, android.content.Context.MODE_PRIVATE)
                val ed = sp.edit()
                for (k in historyKeys) ed.remove(k)
                ed.remove("history_items")
                ed.remove("watch_history")
                ed.apply()
            }
            listOf("osiris_history.json", "osiris_watch_history.json", "history.json").forEach { fn ->
                runCatching { java.io.File(filesDir, fn).delete() }
            }
        }

        var radioContainer: android.view.ViewGroup? = null
        var anchorRow: android.view.ViewGroup? = null

        fun walk(v: android.view.View) {
            if (v is android.widget.TextView) {
                val txt = v.text?.toString()?.trim().orEmpty()
                if (txt.equals("OSIRIS", ignoreCase = true) && v.textSize >= 18f) {
                    v.typeface = gothicTypeface
                    v.setTextColor(0xFFFDE68A.toInt())
                    v.letterSpacing = 0.08f
                }
                if (txt.startsWith("Radio:", ignoreCase = true)) {
                    val parent = v.parent
                    if (parent is android.view.ViewGroup) {
                        radioContainer = parent
                    }
                }
                if (txt.startsWith("Aktualizuj wszystkie listy", ignoreCase = true) || txt.contains("Moja lista", ignoreCase = true)) {
                    val parent = v.parent
                    if (parent is android.view.ViewGroup && anchorRow == null) {
                        anchorRow = parent
                    }
                }
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)

        radioContainer?.let { rc ->
            rc.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = px(12).toFloat()
                setColor(0xCC1E1035.toInt())
                setStroke(px(3), 0xFFF59E0B.toInt())
            }
            rc.setPadding(px(10), px(8), px(10), px(8))
        }

        val host = anchorRow?.parent as? android.view.ViewGroup
        if (host != null && host.findViewWithTag<android.view.View>("osiris_last_watched_box") == null) {
            val box = android.widget.LinearLayout(this).apply {
                tag = "osiris_last_watched_box"
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(px(14), px(10), px(14), px(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(12).toFloat()
                    setColor(0xD9111827.toInt())
                    setStroke(px(2), 0xFF38BDF8.toInt())
                }
            }

            val infoBtn = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(px(6), px(4), px(10), px(4))
            }
            val titleTv = android.widget.TextView(this).apply {
                text = "Ostatnio oglądane"
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(0xFF7DD3FC.toInt())
            }
            val valueTv = android.widget.TextView(this).apply {
                tag = "osiris_last_watched_value"
                text = readLastWatched()
                textSize = 14f
                setTextColor(0xFFF8FAFC.toInt())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            infoBtn.addView(titleTv)
            infoBtn.addView(valueTv)

            val clearBtn = android.widget.Button(this).apply {
                text = "Kasuj historię"
                isAllCaps = false
                isFocusable = true
                isFocusableInTouchMode = true
                setPadding(px(14), px(8), px(14), px(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(10).toFloat()
                    setColor(0xFF7F1D1D.toInt())
                    setStroke(px(2), 0xFFF87171.toInt())
                }
                setTextColor(0xFFFEF2F2.toInt())
            }

            fun bindFocus(v: android.view.View, activeFill: Int, idleFill: Int, stroke: Int) {
                v.setOnFocusChangeListener { view, hasFocus ->
                    view.background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = px(10).toFloat()
                        setColor(if (hasFocus) activeFill else idleFill)
                        setStroke(px(if (hasFocus) 3 else 2), stroke)
                    }
                    val s = if (hasFocus) 1.03f else 1.0f
                    view.animate().scaleX(s).scaleY(s).setDuration(90).start()
                }
            }
            bindFocus(infoBtn, 0xFF0369A1.toInt(), 0x00000000, 0xFF38BDF8.toInt())
            bindFocus(clearBtn, 0xFF991B1B.toInt(), 0xFF7F1D1D.toInt(), 0xFFFCA5A5.toInt())

            infoBtn.setOnClickListener {
                val current = readLastWatched()
                android.widget.Toast.makeText(this, "Ostatnio: $current", android.widget.Toast.LENGTH_SHORT).show()
            }
            clearBtn.setOnClickListener {
                android.app.AlertDialog.Builder(this)
                    .setTitle("Kasowanie historii")
                    .setMessage("Usunąć zapisaną historię oglądania?")
                    .setPositiveButton("Wyczyść") { _, _ ->
                        clearWatchHistory()
                        valueTv.text = readLastWatched()
                        android.widget.Toast.makeText(this, "Historia wyczyszczona", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Anuluj", null)
                    .show()
            }

            box.addView(infoBtn)
            box.addView(clearBtn)

            val insertIdx = host.indexOfChild(anchorRow)
            val lp = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(10); bottomMargin = px(8) }
            if (insertIdx >= 0) {
                host.addView(box, insertIdx + 1, lp)
            } else {
                host.addView(box, lp)
            }
        }
    }
}

