package com.dailydeutsch

import android.content.Context
import java.time.LocalDate

object Store {
    private fun p(c: Context) = c.getSharedPreferences("dd", Context.MODE_PRIVATE)

    fun set(c: Context, key: String): Set<String> = p(c).getStringSet(key, emptySet())!!.toSet()

    fun toggle(c: Context, key: String, v: String) {
        val s = set(c, key).toMutableSet()
        if (!s.remove(v)) s.add(v)
        p(c).edit().putStringSet(key, s).apply()
    }

    fun streak(c: Context): Int {
        val sp = p(c)
        val today = LocalDate.now().toEpochDay()
        val last = sp.getLong("last", -1)
        var s = sp.getInt("streak", 0)
        if (last != today) {
            s = if (last == today - 1) s + 1 else 1
            sp.edit().putLong("last", today).putInt("streak", s).apply()
        }
        return s
    }

    fun hour(c: Context) = p(c).getInt("hour", 8)
    fun setHour(c: Context, h: Int) { p(c).edit().putInt("hour", h).apply() }
    fun on(c: Context) = p(c).getBoolean("on", false)
    fun setOn(c: Context, v: Boolean) { p(c).edit().putBoolean("on", v).apply() }
}
