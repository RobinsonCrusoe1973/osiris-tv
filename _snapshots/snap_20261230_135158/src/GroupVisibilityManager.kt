package com.arczi.osiris

import android.content.Context

object GroupVisibilityManager {
    private const val PREFS_NAME = "osiris_groups_prefs"
    private const val KEY_HIDDEN = "hidden_groups_set"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun norm(group: String): String = group.trim().lowercase()

    fun getHiddenGroups(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_HIDDEN, emptySet())?.toSet() ?: emptySet()

    fun isHidden(context: Context, group: String): Boolean =
        getHiddenGroups(context).contains(norm(group))

    fun setHidden(context: Context, group: String, hidden: Boolean) {
        val current = getHiddenGroups(context).toMutableSet()
        val key = norm(group)
        if (hidden) current.add(key) else current.remove(key)
        prefs(context).edit().putStringSet(KEY_HIDDEN, current).apply()
    }

    fun hideAllExcept(context: Context, allGroups: Collection<String>, keepGroups: Collection<String>) {
        val keep = keepGroups.map(::norm).toSet()
        val hidden = allGroups.map(::norm).filterNot { it in keep }.toSet()
        prefs(context).edit().putStringSet(KEY_HIDDEN, hidden).apply()
    }

    fun showAll(context: Context) {
        prefs(context).edit().remove(KEY_HIDDEN).apply()
    }

    fun filterVisibleGroups(context: Context, groups: List<String>): List<String> {
        val hidden = getHiddenGroups(context)
        return groups.filterNot { norm(it) in hidden }
    }
}
