package com.dailydeutsch

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.util.Locale

data class Hit(val word: String, val meaning: String)

object DictDb {
    @Volatile
    var ready = false
    private var db: SQLiteDatabase? = null

    fun available(c: Context): Boolean =
        try { c.assets.list("")?.contains("dict.db") == true } catch (e: Exception) { false }

    // Copies the bundled database out of the APK the first time (can take a few seconds).
    @Synchronized
    fun prepare(c: Context) {
        if (db != null) { ready = true; return }
        val f = c.getDatabasePath("dict.db")
        val stamp = c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime
        val sp = c.getSharedPreferences("dd", Context.MODE_PRIVATE)
        if (!f.exists() || sp.getLong("dbstamp", 0) != stamp) {
            f.parentFile?.mkdirs()
            c.assets.open("dict.db").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            sp.edit().putLong("dbstamp", stamp).apply()
        }
        db = SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY)
        ready = true
    }

    fun search(q: String, dir: Int): List<Hit> {
        val d = db ?: return emptyList()
        val k = q.trim().lowercase(Locale.ROOT)
        if (k.isEmpty()) return emptyList()
        val out = ArrayList<Hit>()
        d.rawQuery(
            "SELECT w, m FROM d WHERE dir=? AND k>=? AND k<? ORDER BY length(k), k LIMIT 40",
            arrayOf(dir.toString(), k, k + "\uffff")
        ).use { c -> while (c.moveToNext()) out.add(Hit(c.getString(0), c.getString(1))) }
        return out
    }
}
