package com.dailydeutsch

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private lateinit var root: LinearLayout
    private val cats = listOf("All", "Basics", "Daily life", "Study & work", "Food", "Travel", "Verbs", "Family", "Time & numbers", "Adjectives")
    private var cat = "All"
    private var idx = 0
    private var mode = 0 // 0 learn, 1 quiz, 2 saved
    private var qN = 0
    private var qScore = 0
    private var dictDir = 0
    private val ink = Color.parseColor("#3B2D28")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        tts = TextToSpeech(this, this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(24))
        }
        val sv = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#F0A070"), Color.parseColor("#FDE3B8"))
            )
            addView(root)
        }
        setContentView(sv)
        idx = pool().indexOf(Words.ofTheDay(this)).coerceAtLeast(0)
        render()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts.language = Locale.GERMAN
    }

    override fun onDestroy() {
        tts.shutdown()
        super.onDestroy()
    }

    private fun speak(t: String) {
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u")
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(ink)
        gravity = Gravity.CENTER
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun btn(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun row(vararg bs: Button) = LinearLayout(this).apply {
        bs.forEach {
            it.textSize = 12f
            addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun pool(): List<Word> {
        val base = Words.all(this).filter { cat == "All" || it.cat == cat }
        val known = Store.set(this, "known")
        val unknown = base.filter { it.de !in known }
        return if (unknown.size >= 5) unknown else base
    }

    private fun render() {
        root.removeAllViews()
        val known = Store.set(this, "known").size
        root.addView(tv("\uD83D\uDD25 ${Store.streak(this)} day streak · $known/${Words.all(this).size} learned", 14f))
        root.addView(row(
            btn("Learn") { mode = 0; render() },
            btn("Quiz") { mode = 1; qN = 0; qScore = 0; render() },
            btn("Saved") { mode = 2; render() },
            btn("Dict") { mode = 3; render() }
        ))
        when (mode) {
            0 -> learn()
            1 -> quiz()
            2 -> saved()
            else -> dictTab()
        }
    }

    private fun learn() {
        val p = pool()
        val w = p[idx % p.size]
        root.addView(categoryPicker())
        root.addView(tv(w.de, 38f, true).apply { setPadding(0, dp(28), 0, dp(4)) })
        root.addView(tv(w.en, 20f))
        root.addView(tv(w.ex, 16f).apply { setPadding(0, dp(8), 0, dp(20)) })
        val isSaved = w.de in Store.set(this, "saved")
        val isKnown = w.de in Store.set(this, "known")
        root.addView(row(
            btn("\uD83D\uDD0A") { speak(w.de + ". " + w.ex) },
            btn(if (isSaved) "★ Saved" else "☆ Save") { Store.toggle(this, "saved", w.de); render() },
            btn(if (isKnown) "↺ Undo" else "✓ Know it") { Store.toggle(this, "known", w.de); render() },
            btn("Next →") { idx = (idx + 1) % pool().size; render() }
        ))
        root.addView(reminderRow())
    }

    private fun categoryPicker(): View = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, cats)
        setSelection(cats.indexOf(cat))
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (cats[pos] != cat) { cat = cats[pos]; idx = 0; render() }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun reminderRow(): View {
        val a = this
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(30), 0, 0)
        }
        val sw = Switch(a).apply {
            text = "Daily word notification at ${Store.hour(a)}:00"
            setTextColor(ink)
            isChecked = Store.on(a)
            setOnCheckedChangeListener { _, on ->
                Store.setOn(a, on)
                if (on) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                    }
                    DailyWorker.schedule(a, Store.hour(a))
                } else {
                    DailyWorker.cancel(a)
                }
            }
        }
        box.addView(sw)
        box.addView(row(
            btn("Change time") {
                TimePickerDialog(a, { _, h, _ ->
                    Store.setHour(a, h)
                    if (Store.on(a)) DailyWorker.schedule(a, h)
                    render()
                }, Store.hour(a), 0, true).show()
            },
            btn("Send test now") {
                WorkManager.getInstance(a).enqueue(OneTimeWorkRequestBuilder<DailyWorker>().build())
            }
        ))
        return box
    }

    private fun quiz() {
        if (qN >= 10) {
            root.addView(tv("Score: $qScore / 10", 32f, true).apply { setPadding(0, dp(40), 0, dp(20)) })
            root.addView(btn("Play again") { qN = 0; qScore = 0; render() })
            return
        }
        val w = pool().random()
        val opts = (Words.all(this).filter { it.en != w.en }.shuffled().take(3) + w).shuffled()
        root.addView(tv("Question ${qN + 1} of 10", 14f).apply { setPadding(0, dp(24), 0, 0) })
        root.addView(tv(w.de, 34f, true).apply { setPadding(0, dp(8), 0, dp(8)) })
        root.addView(btn("\uD83D\uDD0A") { speak(w.de) })
        val bs = mutableListOf<Button>()
        var answered = false
        opts.forEach { o ->
            val b = btn(o.en) {}
            b.setOnClickListener {
                if (answered) return@setOnClickListener
                answered = true
                if (o == w) qScore++
                bs.forEach { x ->
                    if (x.text.toString() == w.en) x.setBackgroundColor(Color.parseColor("#2E9E5B"))
                    else if (x === b) x.setBackgroundColor(Color.parseColor("#D64545"))
                }
                qN++
                root.addView(btn(if (qN >= 10) "See score" else "Next") { render() })
            }
            bs.add(b)
            root.addView(b)
        }
    }

    private fun dictTab() {
        if (!DictDb.available(this)) {
            root.addView(tv("The full dictionary is not included in this build. Build the app with the GitHub workflow described in the README to include it.", 15f).apply { setPadding(0, dp(40), 0, 0) })
            return
        }
        val toggle = btn(if (dictDir == 0) "German → English (tap to switch)" else "English → German (tap to switch)") {
            dictDir = 1 - dictDir
            render()
        }
        val input = EditText(this).apply {
            hint = if (dictDir == 0) "Type a German word" else "Type an English word"
            setSingleLine(true)
            setTextColor(ink)
        }
        val status = tv("Preparing dictionary (first time only)…", 14f)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(toggle)
        root.addView(input)
        root.addView(status)
        root.addView(results)

        fun doSearch() {
            results.removeAllViews()
            val q = input.text.toString()
            val hits = DictDb.search(q, dictDir)
            if (hits.isEmpty() && q.isNotBlank()) results.addView(tv("No results", 14f))
            hits.forEach { h ->
                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                }
                val t = tv(h.word, 18f, true).apply { gravity = Gravity.START }
                if (dictDir == 0) t.setOnClickListener { speak(h.word) }
                box.addView(t)
                box.addView(tv(h.meaning, 14f).apply { gravity = Gravity.START })
                results.addView(box)
            }
        }

        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { if (DictDb.ready) doSearch() }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        })
        Thread {
            DictDb.prepare(this)
            runOnUiThread { status.visibility = View.GONE; doSearch() }
        }.start()
    }

    private fun saved() {
        val s = Store.set(this, "saved")
        if (s.isEmpty()) root.addView(tv("No saved words yet.", 16f).apply { setPadding(0, dp(40), 0, 0) })
        Words.all(this).filter { it.de in s }.forEach { w ->
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            r.addView(
                tv(w.de + " — " + w.en, 16f).apply { gravity = Gravity.START },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            r.addView(btn("\uD83D\uDD0A") { speak(w.de) })
            r.addView(btn("✕") { Store.toggle(this, "saved", w.de); render() })
            root.addView(r)
        }
    }
}
