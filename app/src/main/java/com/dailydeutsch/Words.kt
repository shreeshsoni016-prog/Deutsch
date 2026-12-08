package com.dailydeutsch

import android.content.Context
import java.time.LocalDate

data class Word(val cat: String, val de: String, val en: String, val ex: String)

object Words {
    private var cache: List<Word>? = null

    fun all(ctx: Context): List<Word> {
        cache?.let { return it }
        val list = ctx.resources.openRawResource(R.raw.words).bufferedReader().readLines()
            .filter { it.isNotBlank() }
            .map { l -> val p = l.split("|"); Word(p[0], p[1], p[2], p[3]) }
        cache = list
        return list
    }

    fun ofTheDay(ctx: Context): Word {
        val l = all(ctx)
        return l[(LocalDate.now().toEpochDay() % l.size).toInt()]
    }
}
