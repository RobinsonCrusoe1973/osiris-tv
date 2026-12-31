package com.arczi.osiris

import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OsirisEpgEntry(
    val title: String,
    val startMs: Long,
    val endMs: Long
)

object OsirisEpgOverlayBinder {

    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    fun bind(
        root: View,
        channelName: String,
        categoryName: String?,
        entries: List<OsirisEpgEntry>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val tvChannel = root.findViewById<TextView>(R.id.tvOsdChannel)
        val tvCategory = root.findViewById<TextView>(R.id.tvOsdCategory)
        val tvTimeRange = root.findViewById<TextView>(R.id.tvOsdTimeRange)
        val pbProgress = root.findViewById<ProgressBar>(R.id.pbOsdProgress)
        val tvRemaining = root.findViewById<TextView>(R.id.tvOsdRemaining)
        val tvNow = root.findViewById<TextView>(R.id.tvOsdNow)
        val tvNext = root.findViewById<TextView>(R.id.tvOsdNext)
        val tvLater = root.findViewById<TextView>(R.id.tvOsdLater)

        tvChannel.text = channelName
        if (categoryName.isNullOrBlank()) {
            tvCategory.visibility = View.GONE
        } else {
            tvCategory.visibility = View.VISIBLE
            tvCategory.text = categoryName
        }

        val sorted = entries.filter { it.endMs > it.startMs }.sortedBy { it.startMs }
        val current = sorted.firstOrNull { nowMs in it.startMs until it.endMs }
        val upcoming = sorted.filter { it.startMs >= (current?.endMs ?: nowMs) }

        if (current != null) {
            val total = (current.endMs - current.startMs).coerceAtLeast(1L)
            val elapsed = (nowMs - current.startMs).coerceIn(0L, total)
            val progress = ((elapsed * 100L) / total).toInt().coerceIn(0, 100)
            val remMin = ((current.endMs - nowMs) / 60_000L).coerceAtLeast(0L)

            tvTimeRange.text = "${fmt(current.startMs)} - ${fmt(current.endMs)}"
            pbProgress.progress = progress
            tvRemaining.text = "-${remMin} min"
            tvNow.text = current.title
            tvNow.isSelected = true
        } else {
            tvTimeRange.text = ""
            pbProgress.progress = 0
            tvRemaining.text = ""
            tvNow.text = "Brak danych EPG"
            tvNow.isSelected = false
        }

        bindSecondary(tvNext, "Następnie", upcoming.getOrNull(0))
        bindSecondary(tvLater, "Później", upcoming.getOrNull(1))
    }

    private fun bindSecondary(view: TextView, prefix: String, entry: OsirisEpgEntry?) {
        if (entry == null) {
            view.visibility = View.GONE
        } else {
            view.visibility = View.VISIBLE
            view.text = "$prefix: ${fmt(entry.startMs)} ${entry.title}"
        }
    }

    private fun fmt(ms: Long): String = timeFmt.format(Date(ms))
}