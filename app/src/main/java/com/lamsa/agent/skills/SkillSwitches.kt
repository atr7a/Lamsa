package com.lamsa.agent.skills

import android.content.Context

/** Which installed skills the user turned off. An off skill is neither listed to the model nor loadable. */
object SkillSwitches {
    private const val PREFS = "skills_state"
    private const val KEY = "off"

    fun off(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty().toSet()

    fun set(context: Context, name: String, on: Boolean) {
        val next = off(context).toMutableSet()
        if (on) next.remove(name.lowercase()) else next.add(name.lowercase())
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, next).apply()
    }
}
