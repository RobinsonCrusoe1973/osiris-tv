package com.arczi.osiris

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class ScheduledReminder(
    val id: String,
    val presetKey: String,
    val customText: String,
    val emoji: String,
    val scene: ReminderScene,
    val triggerAtMillis: Long,
    val fired: Boolean = false
)

object ReminderScheduler {
    private const val PREFS = "osiris_reminders_prefs"
    private const val KEY_LIST = "items_json"

    fun scheduleAtMinutesFromNow(
        context: Context,
        preset: ReminderPreset,
        minutesFromNow: Int,
        customText: String = "",
        customEmoji: String? = null
    ): ScheduledReminder {
        val triggerAt = System.currentTimeMillis() + minutesFromNow.coerceAtLeast(1) * 60_000L
        return scheduleAtMillis(context, preset, triggerAt, customText, customEmoji)
    }

    fun scheduleAtHourMinute(
        context: Context,
        preset: ReminderPreset,
        hourOfDay: Int,
        minute: Int,
        customText: String = "",
        customEmoji: String? = null
    ): ScheduledReminder {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hourOfDay.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        return scheduleAtMillis(context, preset, cal.timeInMillis, customText, customEmoji)
    }

    fun scheduleAtMillis(
        context: Context,
        preset: ReminderPreset,
        triggerAtMillis: Long,
        customText: String = "",
        customEmoji: String? = null
    ): ScheduledReminder {
        val item = ScheduledReminder(
            id = "${System.currentTimeMillis()}_${preset.key}",
            presetKey = preset.key,
            customText = customText.trim(),
            emoji = customEmoji ?: preset.emoji,
            scene = preset.scene,
            triggerAtMillis = triggerAtMillis,
            fired = false
        )
        val list = getAll(context).toMutableList()
        list.add(item)
        saveAll(context, list)
        return item
    }

    fun getAll(context: Context): List<ScheduledReminder> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val sceneName = o.optString("scene", ReminderScene.CUSTOM.name)
                    val scene = runCatching { ReminderScene.valueOf(sceneName) }.getOrDefault(ReminderScene.CUSTOM)
                    add(
                        ScheduledReminder(
                            id = o.getString("id"),
                            presetKey = o.optString("presetKey", "reminder_custom"),
                            customText = o.optString("customText", ""),
                            emoji = o.optString("emoji", "🤪"),
                            scene = scene,
                            triggerAtMillis = o.getLong("triggerAtMillis"),
                            fired = o.optBoolean("fired", false)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun pollDueReminder(context: Context, nowMillis: Long = System.currentTimeMillis()): ScheduledReminder? {
        val list = getAll(context).toMutableList()
        var due: ScheduledReminder? = null
        var changed = false
        for (i in list.indices) {
            val item = list[i]
            if (!item.fired && nowMillis >= item.triggerAtMillis) {
                val updated = item.copy(fired = true)
                list[i] = updated
                due = updated
                changed = true
                break
            }
        }
        if (changed) saveAll(context, list)
        return due
    }

    fun snooze(context: Context, item: ScheduledReminder, minutes: Int = 10): ScheduledReminder {
        val next = item.copy(
            id = "${System.currentTimeMillis()}_${item.presetKey}",
            triggerAtMillis = System.currentTimeMillis() + minutes * 60_000L,
            fired = false
        )
        val list = getAll(context).filterNot { it.id == item.id }.toMutableList()
        list.add(next)
        saveAll(context, list)
        return next
    }

    fun dismiss(context: Context, id: String) {
        val filtered = getAll(context).filterNot { it.id == id }
        saveAll(context, filtered)
    }

    fun resolveDisplayText(context: Context, item: ScheduledReminder): String {
        return if (item.customText.isNotBlank()) item.customText
        else ReminderPresets.resolveText(context, item.presetKey)
    }

    private fun saveAll(context: Context, items: List<ScheduledReminder>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("presetKey", item.presetKey)
                    put("customText", item.customText)
                    put("emoji", item.emoji)
                    put("scene", item.scene.name)
                    put("triggerAtMillis", item.triggerAtMillis)
                    put("fired", item.fired)
                }
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }
}