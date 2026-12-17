package com.dailydeutsch

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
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
    private val cats = listOf(
        "All", "Basics", "Daily life", "Study & work", "Food",
        "Travel", "Verbs", "Family", "Time & numbers", "Adjectives"
    )
    private var cat = "All"
    private var idx = 0
    private var mode = 0 // 0 learn, 1 quiz, 2 saved, 3 dict, 4 rules, 5 AI
    private var quizType = 0 // 0 meaning, 1 der/die/das, 2 saved only
    private var qN = 0
    private var qScore = 0
    private var dictDir = 0

    // AI Tutor state
    private var aiMode = 0 // 0 check sentence, 1 roleplay, 2 explain word, 3 quiz me
    private var aiPrefill = ""
    private var aiReply = ""
    private var aiBusy = false
    private var aiShowKey = false

    private val ink = Color.parseColor("#3B2D28")
    private val colDer = Color.parseColor("#1D5B9E") // Blue
    private val colDie = Color.parseColor("#B5332A") // Red
    private val colDas = Color.parseColor("#2A7B4C") // Green

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        tts = TextToSpeech(this, this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(24))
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

    private fun articleColor(word: String): Int {
        val low = word.trim().lowercase()
        return when {
            low.startsWith("der ") -> colDer
            low.startsWith("die ") -> colDie
            low.startsWith("das ") -> colDas
            else -> ink
        }
    }

    private fun articleOf(word: String): String? {
        val low = word.trim().lowercase()
        return when {
            low.startsWith("der ") -> "der"
            low.startsWith("die ") -> "die"
            low.startsWith("das ") -> "das"
            else -> null
        }
    }

    private fun nounWithoutArticle(word: String): String {
        return word.trim().substringAfter(" ", word.trim())
    }

    private fun tv(t: String, size: Float, bold: Boolean = false, color: Int = ink) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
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
            it.textSize = 10.5f
            it.setPadding(dp(1), dp(8), dp(1), dp(8))
            addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun card(content: LinearLayout.() -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#55FFFFFF"))
                cornerRadius = dp(12).toFloat()
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(8), 0, dp(8)) }
            layoutParams = lp
            content()
        }
    }

    private fun prefs() = getSharedPreferences("dd_extra", Context.MODE_PRIVATE)

    private fun customWords(): List<Word> {
        val raw = prefs().getStringSet("custom_words", emptySet()) ?: emptySet()
        return raw.mapNotNull { line ->
            val parts = line.split("|||")
            if (parts.size >= 2) Word("Saved (Dict)", parts[0], parts[1], "") else null
        }
    }

    private fun addCustomWord(de: String, en: String) {
        val cur = (prefs().getStringSet("custom_words", emptySet()) ?: emptySet()).toMutableSet()
        cur.add("${de.trim()}|||${en.trim()}")
        prefs().edit().putStringSet("custom_words", cur).apply()
        if (de.trim() !in Store.set(this, "saved")) {
            Store.toggle(this, "saved", de.trim())
        }
    }

    private fun removeCustomWord(de: String) {
        val cur = (prefs().getStringSet("custom_words", emptySet()) ?: emptySet()).toMutableSet()
        cur.removeAll { it.startsWith("${de.trim()}|||") }
        prefs().edit().putStringSet("custom_words", cur).apply()
    }

    private fun allWords(): List<Word> = Words.all(this) + customWords()

    private fun pool(): List<Word> {
        val base = allWords().filter { cat == "All" || it.cat == cat }
        val known = Store.set(this, "known")
        val unknown = base.filter { it.de !in known }
        return if (unknown.size >= 5) unknown else base
    }

    private fun render() {
        root.removeAllViews()
        val known = Store.set(this, "known").size
        val total = allWords().size
        root.addView(tv("\uD83D\uDD25 ${Store.streak(this)} day streak · $known/$total learned", 13f))
        root.addView(row(
            btn("Learn") { mode = 0; render() },
            btn("Quiz") { mode = 1; qN = 0; qScore = 0; render() },
            btn("Saved") { mode = 2; render() },
            btn("Dict") { mode = 3; render() },
            btn("Rules") { mode = 4; render() },
            btn("AI") { mode = 5; render() }
        ))
        when (mode) {
            0 -> learn()
            1 -> quiz()
            2 -> saved()
            3 -> dictTab()
            4 -> grammarTab()
            else -> aiTab()
        }
    }

    private fun learn() {
        val p = pool()
        if (p.isEmpty()) {
            root.addView(tv("No words in this category.", 16f).apply { setPadding(0, dp(30), 0, 0) })
            return
        }
        val w = p[idx % p.size]
        root.addView(categoryPicker())
        root.addView(card {
            val a = articleOf(w.de)
            if (a != null) {
                addView(tv(
                    when (a) {
                        "der" -> "MASCULINE (der)"
                        "die" -> "FEMININE (die)"
                        else -> "NEUTER (das)"
                    },
                    11f, true, articleColor(w.de)
                ))
            }
            addView(tv(w.de, 36f, true, articleColor(w.de)).apply { setPadding(0, dp(10), 0, dp(4)) })
            addView(tv(w.en, 20f))
            if (w.ex.isNotBlank()) {
                addView(tv(w.ex, 15f).apply { setPadding(0, dp(10), 0, dp(6)) })
            }
        })

        val isSaved = w.de in Store.set(this, "saved")
        val isKnown = w.de in Store.set(this, "known")
        root.addView(row(
            btn("\uD83D\uDD0A Speak") { speak(w.de + (if (w.ex.isNotBlank()) ". " + w.ex else "")) },
            btn(if (isSaved) "★ Saved" else "☆ Save") { Store.toggle(this, "saved", w.de); render() },
            btn(if (isKnown) "↺ Undo" else "✓ Know it") { Store.toggle(this, "known", w.de); render() },
            btn("Next →") { idx = (idx + 1) % pool().size; render() }
        ))
        root.addView(btn("✨ Ask AI about \"${w.de}\"") {
            aiMode = 2
            aiPrefill = w.de
            aiReply = ""
            mode = 5
            render()
        })
        root.addView(reminderRow())
    }

    private fun categoryPicker(): View = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, cats)
        setSelection(cats.indexOf(cat).coerceAtLeast(0))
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
            setPadding(0, dp(24), 0, 0)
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
        root.addView(row(
            btn(if (quizType == 0) "• Meaning" else "Meaning") { quizType = 0; qN = 0; qScore = 0; render() },
            btn(if (quizType == 1) "• der/die/das" else "der/die/das") { quizType = 1; qN = 0; qScore = 0; render() },
            btn(if (quizType == 2) "• Saved" else "Saved") { quizType = 2; qN = 0; qScore = 0; render() }
        ))

        if (qN >= 10) {
            root.addView(card {
                addView(tv("Score: $qScore / 10", 32f, true).apply { setPadding(0, dp(24), 0, dp(12)) })
                addView(tv(
                    when {
                        qScore >= 9 -> "Ausgezeichnet! 🎉"
                        qScore >= 7 -> "Sehr gut! Keep going."
                        else -> "Good practice—try again!"
                    }, 16f
                ).apply { setPadding(0, 0, 0, dp(16)) })
            })
            root.addView(btn("Play again") { qN = 0; qScore = 0; render() })
            return
        }

        val all = allWords()
        val candidatePool = when (quizType) {
            1 -> all.filter { articleOf(it.de) != null }
            2 -> all.filter { it.de in Store.set(this, "saved") }
            else -> pool()
        }

        if (candidatePool.isEmpty()) {
            root.addView(tv(
                if (quizType == 2) "Save a few words first to use Saved Quiz."
                else "No words available for this quiz mode.",
                16f
            ).apply { setPadding(0, dp(32), 0, 0) })
            return
        }

        val w = candidatePool.random()
        root.addView(tv("Question ${qN + 1} of 10", 14f).apply { setPadding(0, dp(16), 0, 0) })

        if (quizType == 1) {
            val correctArt = articleOf(w.de)!!
            val noun = nounWithoutArticle(w.de)
            root.addView(card {
                addView(tv("___ $noun", 34f, true).apply { setPadding(0, dp(12), 0, dp(4)) })
                addView(tv(w.en, 16f).apply { setPadding(0, 0, 0, dp(8)) })
            })
            val arts = listOf("der" to colDer, "die" to colDie, "das" to colDas)
            val bs = mutableListOf<Button>()
            var answered = false
            arts.forEach { (art, col) ->
                val b = btn(art) {}
                b.setOnClickListener {
                    if (answered) return@setOnClickListener
                    answered = true
                    if (art == correctArt) qScore++
                    bs.forEach { x ->
                        if (x.text.toString() == correctArt) x.setBackgroundColor(col)
                        else if (x === b) x.setBackgroundColor(Color.parseColor("#888888"))
                    }
                    speak("$correctArt $noun")
                    qN++
                    root.addView(btn(if (qN >= 10) "See score" else "Next →") { render() })
                }
                bs.add(b)
                root.addView(b)
            }
        } else {
            val distractorSource = if (all.size >= 4) all else candidatePool
            val opts = (distractorSource.filter { it.en != w.en }.shuffled().take(3) + w).shuffled()
            root.addView(card {
                addView(tv(w.de, 34f, true, articleColor(w.de)).apply { setPadding(0, dp(12), 0, dp(6)) })
            })
            root.addView(btn("\uD83D\uDD0A Listen") { speak(w.de) })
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
                    root.addView(btn(if (qN >= 10) "See score" else "Next →") { render() })
                }
                bs.add(b)
                root.addView(b)
            }
        }
    }

    private fun dictTab() {
        if (!DictDb.available(this)) {
            root.addView(tv(
                "The full dictionary is not included in this build. Build the app with the GitHub workflow described in the README to include it.",
                15f
            ).apply { setPadding(0, dp(40), 0, 0) })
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
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(6), 0, dp(6))
                }
                val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val t = tv(h.word, 17f, true, articleColor(h.word)).apply { gravity = Gravity.START }
                if (dictDir == 0) t.setOnClickListener { speak(h.word) }
                textCol.addView(t)
                textCol.addView(tv(h.meaning, 13f).apply { gravity = Gravity.START })

                val saveBtn = btn("+ Save") {
                    if (dictDir == 0) addCustomWord(h.word, h.meaning)
                    else addCustomWord(h.meaning, h.word)
                }.apply { textSize = 11f }

                box.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                box.addView(saveBtn)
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
        val savedList = allWords().filter { it.de in s }
        if (savedList.isEmpty()) {
            root.addView(tv("No saved words yet. Star words in Learn or tap + Save in Dict!", 15f).apply {
                setPadding(0, dp(40), 0, 0)
            })
            return
        }
        savedList.forEach { w ->
            val r = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            r.addView(
                tv("${w.de} — ${w.en}", 15f, false, articleColor(w.de)).apply { gravity = Gravity.START },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            r.addView(btn("\uD83D\uDD0A") { speak(w.de) })
            r.addView(btn("✕") {
                Store.toggle(this, "saved", w.de)
                removeCustomWord(w.de)
                render()
            })
            root.addView(r)
        }
    }

    private fun grammarTab() {
        root.addView(card {
            addView(tv("Articles: der / die / das", 18f, true).apply { gravity = Gravity.START })
            addView(tv("• Nominativ (subject): der | die | das | die (pl)", 14f, false, colDer).apply { gravity = Gravity.START })
            addView(tv("• Akkusativ (direct obj): den | die | das | die (pl)", 14f, false, colDie).apply { gravity = Gravity.START })
            addView(tv("• Dativ (indirect obj): dem | der | dem | den+n (pl)", 14f, false, colDas).apply { gravity = Gravity.START })
        })
        root.addView(card {
            addView(tv("Present Tense Verb Endings", 18f, true).apply { gravity = Gravity.START })
            addView(tv("ich → -e   |   du → -st   |   er/sie/es → -t", 14f).apply { gravity = Gravity.START })
            addView(tv("wir → -en  |   ihr → -t   |   sie/Sie → -en", 14f).apply { gravity = Gravity.START })
        })
        root.addView(card {
            addView(tv("Word Order Cheat Sheet", 18f, true).apply { gravity = Gravity.START })
            addView(tv("• Normal sentence: Verb is in position 2.", 14f).apply { gravity = Gravity.START })
            addView(tv("• With modal verb (können/müssen): Modal in pos 2, infinitive at the very end.", 14f).apply { gravity = Gravity.START })
            addView(tv("• With weil / dass / wenn: Conjugated verb goes to the very end.", 14f).apply { gravity = Gravity.START })
        })
        root.addView(card {
            addView(tv("Common Prepositions", 18f, true).apply { gravity = Gravity.START })
            addView(tv("• Akkusativ: für, ohne, gegen, um, durch", 14f, false, colDie).apply { gravity = Gravity.START })
            addView(tv("• Dativ: aus, bei, mit, nach, seit, von, zu", 14f, false, colDas).apply { gravity = Gravity.START })
        })
    }

    private fun aiTab() {
        val hasKey = AiClient.getKey(this).isNotBlank()
        if (!hasKey || aiShowKey) {
            root.addView(card {
                addView(tv("Gemini API Key (stored privately on your phone)", 14f, true).apply { gravity = Gravity.START })
                val keyInput = EditText(this@MainActivity).apply {
                    hint = "Paste AIza... key here"
                    setText(AiClient.getKey(this@MainActivity))
                    setSingleLine(true)
                    setTextColor(ink)
                }
                addView(keyInput)
                addView(btn("Save Key") {
                    AiClient.setKey(this@MainActivity, keyInput.text.toString())
                    aiShowKey = false
                    render()
                })
            })
        } else {
            root.addView(btn("⚙ Change API Key") { aiShowKey = true; render() })
        }

        root.addView(row(
            btn(if (aiMode == 0) "• Check" else "Check") { aiMode = 0; aiPrefill = ""; render() },
            btn(if (aiMode == 1) "• Chat" else "Chat") { aiMode = 1; aiPrefill = ""; render() },
            btn(if (aiMode == 2) "• Word" else "Word") { aiMode = 2; render() },
            btn(if (aiMode == 3) "• Quiz" else "Quiz") { aiMode = 3; aiPrefill = ""; render() }
        ))

        val input = EditText(this).apply {
            hint = when (aiMode) {
                0 -> "Type a German sentence to check..."
                1 -> "Say something in German (e.g. Einen Kaffee, bitte)"
                2 -> "Enter a German word to explain..."
                else -> "Topic (e.g. Akkusativ prepositions, Perfekt)"
            }
            if (aiPrefill.isNotBlank()) {
                setText(aiPrefill)
                aiPrefill = ""
            }
            setTextColor(ink)
            minLines = 2
        }
        root.addView(input)

        val askBtn = btn(if (aiBusy) "Thinking..." else "Ask AI Tutor") {
            val q = input.text.toString().trim()
            if (q.isBlank() || aiBusy) return@btn
            val prompt = when (aiMode) {
                0 -> "You are a helpful German tutor for an A1-A2 learner. Check this German sentence: \"$q\". Provide: 1) Corrected sentence, 2) Short, simple English explanation of any mistakes (articles, cases, word order, verbs). Keep it brief."
                1 -> "You are a friendly German conversation partner for an A1-A2 learner. Reply briefly in simple German to: \"$q\". Then add one short line in English correcting any mistake they made (if any)."
                2 -> "You are a German tutor for an A1-A2 learner. Explain the German word \"$q\" briefly: meaning, article & plural (if noun), 3 short example sentences with English translations, and one quick usage tip."
                else -> "Create a short 5-question multiple-choice German quiz for an A1-A2 learner about: \"$q\". Show the questions clearly and put the answer key at the very bottom."
            }
            aiBusy = true
            aiReply = "Thinking..."
            render()
            AiClient.ask(this, prompt) { res ->
                runOnUiThread {
                    aiBusy = false
                    aiReply = res
                    render()
                }
            }
        }
        root.addView(askBtn)

        if (aiReply.isNotBlank()) {
            root.addView(card {
                addView(tv(aiReply, 14.5f).apply {
                    gravity = Gravity.START
                    setTextIsSelectable(true)
                })
                if (!aiBusy && aiReply.isNotBlank()) {
                    addView(btn("\uD83D\uDD0A Read German aloud") { speak(aiReply.take(250)) })
                }
            })
        }
    }
}
