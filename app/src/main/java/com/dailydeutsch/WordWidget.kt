package com.dailydeutsch

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class WordWidget : AppWidgetProvider() {

    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        ids.forEach { m.updateAppWidget(it, views(c)) }
    }

    companion object {
        fun views(c: Context): RemoteViews {
            val w = Words.ofTheDay(c)
            val v = RemoteViews(c.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_de, w.de)
            v.setTextViewText(R.id.w_en, w.en)
            v.setTextViewText(R.id.w_ex, w.ex)
            val pi = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.root, pi)
            return v
        }

        fun updateAll(c: Context) {
            val m = AppWidgetManager.getInstance(c)
            val ids = m.getAppWidgetIds(ComponentName(c, WordWidget::class.java))
            ids.forEach { m.updateAppWidget(it, views(c)) }
        }
    }
}
