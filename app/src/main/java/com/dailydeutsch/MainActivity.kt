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

    // Modern Indigo + Slate Palette
    private val bgPage = Color.parseColor("#F4F6FB")
    private val bgCard = Color.parseColor("#FFFFFF")
    private val borderLight = Color.parseColor("#E2E8F0")
    private val accent = Color.parseColor("#4F46E5")      // Deep Indigo
    private val accentSoft = Color.parseColor("#EEF2FF")  // Soft Indigo tint
    private val ink = Color.parseColor("#1E293B")         // Dark Slate
    private val inkMuted = Color.parseColor("#64748B")    // Muted Slate

    // Article Colors
    private val colDer = Color.parseColor("#2563EB") // Royal Blue
    private val colDie = Color.parseColor("#DC2626") // Crimson Red
    private val colDas = Color.parseColor("#059669") // Emerald Green

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = bgPage
        tts = TextToSpeech(this, this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(28))
        }
        val sv = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(bgPage)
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

    private fun roundBg(fill: Int, stroke: Int = 0, radiusDp: Int = 12) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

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

    private fun styledBtn(
        t: String,
        active: Boolean = false,
        primary: Boolean = false,
        onClick: () -> Unit
    ) = Button(this).apply {
        text = t
        isAllCaps = false
        textSize = 12f
        stateListAnimator = null
        val fill = when {
            primary -> accent
            active -> accentSoft
            else -> bgCard
        }
        val textCol = when {
            primary -> Color.WHITE
            active -> accent
            else -> ink
        }
        val stroke = when {
            primary -> accent
            active -> accent
            else -> borderLight
        }
        background = roundBg(fill, stroke, 10)
        setTextColor(textCol)
        if (primary || active) setTypeface(null, Typeface.BOLD)
        setPadding(dp(8), dp(10), dp(8), dp(10))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(4), 0, dp(4)) }
        layoutParams = lp
        setOnClickListener { onClick() }
    }

    private fun row(vararg bs: Button) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(4), 0, dp(4))
        bs.forEach {
            it.textSize = 11f
            it.setPadding(dp(2), dp(9), dp(2), dp(9))
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(3), 0, dp(3), 0) }
            addView(it, lp)
        }
    }

    private fun card(content: LinearLayout.() -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = roundBg(bgCard, borderLight, 14)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(8), 0, dp(8)) }
            layoutParams = lp
            content()
        }
    }

    private fun inputBox(hintText: String, minLineCount: Int = 1) = EditText(this).apply {
        hint = hintText
        setHintTextColor(inkMuted)
        setTextColor(ink)
        textSize = 15f
        background = roundBg(bgCard, borderLight, 10)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        minLines = minLineCount
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(6), 0, dp(6)) }
        layoutParams = lp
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

        // Top Header Bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        header.addView(
            tv("Daily Deutsch", 20f, true, ink).apply { gravity = Gravity.START },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(
            tv("\uD83D\uDD25 ${Store.streak(this)}d · $known/$total", 12.5f, true, accent).apply {
                background = roundBg(accentSoft, 0, 20)
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }
        )
        root.addView(header)

        // Navigation Tabs
        root.addView(row(
            styledBtn("Learn", active = mode == 0) { mode = 0; render() },
            styledBtn("Quiz", active = mode == 1) { mode = 1; qN = 0; qScore = 0; render() },
            styledBtn("Saved", active = mode == 2) { mode = 2; render() },
            styledBtn("Dict", active = mode == 3) { mode = 3; render() },
            styledBtn("Rules", active = mode == 4) { mode = 4; render() },
            styledBtn("AI", active = mode == 5) { mode = 5; render() }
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
            root.addView(tv("No words in this category.", 16f, false, inkMuted).apply { setPadding(0, dp(30), 0, 0) })
            return
        }
        val w = p[idx % p.size]
        root.addView(categoryPicker())
        root.addView(card {
            val a = articleOf(w.de)
            if (a != null) {
                addView(tv(
                    when (a) {
                        "der" -> "MASCULINE · der"
                        "die" -> "FEMININE · die"
                        else -> "NEUTER · das"
                    },
                    11f, true, articleColor(w.de)
                ).apply { setPadding(0, dp(4), 0, dp(2)) })
            }
            addView(tv(w.de, 34f, true, articleColor(w.de)).apply { setPadding(0, dp(10), 0, dp(4)) })
            addView(tv(w.en, 19f, false, ink))
            if (w.ex.isNotBlank()) {
                addView(tv(w.ex, 14.5f, false, inkMuted).apply { setPadding(0, dp(12), 0, dp(4)) })
            }
        })

        val isSaved = w.de in Store.set(this, "saved")
        val isKnown = w.de in Store.set(this, "known")
        root.addView(row(
            styledBtn("\uD83D\uDD0A Speak") { speak(w.de + (if (w.ex.isNotBlank()) ". " + w.ex else "")) },
            styledBtn(if (isSaved) "★ Saved" else "☆ Save", active = isSaved) { Store.toggle(this, "saved", w.de); render() },
            styledBtn(if (isKnown) "↺ Undo" else "✓ Know", active = isKnown) { Store.toggle(this, "known", w.de); render() },
            styledBtn("Next →", primary = true) { idx = (idx + 1) % pool().size; render() }
        ))
        root.addView(styledBtn("✨ Ask AI about \"${w.de}\"", active = true) {
            aiMode = 2
            aiPrefill = w.de
            aiReply = ""
            mode = 5
            render()
        })
        root.addView(reminderRow())
    }

    private fun categoryPicker(): View = Spinner(this).apply {
        background = roundBg(bgCard, borderLight, 10)
        setPadding(dp(8), dp(4), dp(8), dp(4))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(6), 0, dp(4)) }
        layoutParams = lp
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
        return card {
            val sw = Switch(a).apply {
                text = "Daily notification at ${Store.hour(a)}:00"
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
            addView(sw)
            addView(row(
                styledBtn("Change time") {
                    TimePickerDialog(a, { _, h, _ ->
                        Store.setHour(a, h)
                        if (Store.on(a)) DailyWorker.schedule(a, h)
                        render()
                    }, Store.hour(a), 0, true).show()
                },
                styledBtn("Send test now") {
                    WorkManager.getInstance(a).enqueue(OneTimeWorkRequestBuilder<DailyWorker>().build())
                }
            ))
        }
    }

    private fun quiz() {
        root.addView(row(
            styledBtn("Meaning", active = quizType == 0) { quizType = 0; qN = 0; qScore = 0; render() },
            styledBtn("der/die/das", active = quizType == 1) { quizType = 1; qN = 0; qScore = 0; render() },
            styledBtn("Saved", active = quizType == 2) { quizType = 2; qN = 0; qScore = 0; render() }
        ))

        if (qN >= 10) {
            root.addView(card {
                addView(tv("Score: $qScore / 10", 30f, true, accent).apply { setPadding(0, dp(16), 0, dp(8)) })
                addView(tv(
                    when {
                        qScore >= 9 -> "Ausgezeichnet! 🎉"
                        qScore >= 7 -> "Sehr gut! Keep going."
                        else -> "Good practice—try again!"
                    }, 15f, false, inkMuted
                ).apply { setPadding(0, 0, 0, dp(12)) })
            })
            root.addView(styledBtn("Play again", primary = true) { qN = 0; qScore = 0; render() })
            return
        }

        val all = allWords()
        val candidatePool = when (quizType) {
            1 -> all.filter { articleOf(it.de) != null }
            2 -> all.filter { it.de in Store.set(this, "saved") }
            else -> pool()
        }

        if (candidatePool.isEmpty()) {
            root.addView(card {
                addView(tv(
                    if (quizType == 2) "Save a few words first to use Saved Quiz."
                    else "No words available for this quiz mode.",
                    15f, false, inkMuted
                ))
            })
            return
        }

        val w = candidatePool.random()
        root.addView(tv("Question ${qN + 1} of 10", 13f, true, inkMuted).apply { setPadding(0, dp(12), 0, 0) })

        if (quizType == 1) {
            val correctArt = articleOf(w.de)!!
            val noun = nounWithoutArticle(w.de)
            root.addView(card {
                addView(tv("___ $noun", 32f, true, ink).apply { setPadding(0, dp(10), 0, dp(4)) })
                addView(tv(w.en, 15f, false, inkMuted).apply { setPadding(0, 0, 0, dp(6)) })
            })
            val arts = listOf("der" to colDer, "die" to colDie, "das" to colDas)
            val bs = mutableListOf<Button>()
            var answered = false
            arts.forEach { (art, col) ->
                val b = styledBtn(art) {}
                b.setOnClickListener {
                    if (answered) return@setOnClickListener
                    answered = true
                    if (art == correctArt) qScore++
                    bs.forEach { x ->
                        if (x.text.toString() == correctArt) {
                            x.background = roundBg(col, col, 10)
                            x.setTextColor(Color.WHITE)
                        } else if (x === b) {
                            x.background = roundBg(Color.parseColor("#CBD5E1"), 0, 10)
                            x.setTextColor(inkMuted)
                        }
                    }
                    speak("$correctArt $noun")
                    qN++
                    root.addView(styledBtn(if (qN >= 10) "See score" else "Next →", primary = true) { render() })
                }
                bs.add(b)
                root.addView(b)
            }
        } else {
            val distractorSource = if (all.size >= 4) all else candidatePool
            val opts = (distractorSource.filter { it.en != w.en }.shuffled().take(3) + w).shuffled()
            root.addView(card {
                addView(tv(w.de, 32f, true, articleColor(w.de)).apply { setPadding(0, dp(10), 0, dp(4)) })
            })
            root.addView(styledBtn("\uD83D\uDD0A Listen", active = true) { speak(w.de) })
            val bs = mutableListOf<Button>()
            var answered = false
            opts.forEach { o ->
                val b = styledBtn(o.en) {}
                b.setOnClickListener {
                    if (answered) return@setOnClickListener
                    answered = true
                    if (o == w) qScore++
                    bs.forEach { x ->
                        if (x.text.toString() == w.en) {
                            x.background = roundBg(colDas, colDas, 10)
                            x.setTextColor(Color.WHITE)
                        } else if (x === b) {
                            x.background = roundBg(colDie, colDie, 10)
                            x.setTextColor(Color.WHITE)
                        }
                    }
                    qN++
                    root.addView(styledBtn(if (qN >= 10) "See score" else "Next →", primary = true) { render() })
                }
                bs.add(b)
                root.addView(b)
            }
        }
    }

    private fun dictTab() {
        if (!DictDb.available(this)) {
            root.addView(card {
                addView(tv(
                    "The full dictionary is not included in this build. Build the app with the GitHub workflow described in the README to include it.",
                    14.5f, false, inkMuted
                ))
            })
            return
        }
        val toggle = styledBtn(
            if (dictDir == 0) "German → English  ⇄" else "English → German  ⇄",
            active = true
        ) {
            dictDir = 1 - dictDir
            render()
        }
        val input = inputBox(if (dictDir == 0) "Type a German word..." else "Type an English word...")
        input.setSingleLine(true)
        val status = tv("Preparing dictionary (first time only)…", 13.5f, false, inkMuted)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(toggle)
        root.addView(input)
        root.addView(status)
        root.addView(results)

        fun doSearch() {
            results.removeAllViews()
            val q = input.text.toString()
            val hits = DictDb.search(q, dictDir)
            if (hits.isEmpty() && q.isNotBlank()) results.addView(tv("No results", 14f, false, inkMuted))
            hits.forEach { h ->
                results.addView(card {
                    val rowBox = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val textCol = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                    val t = tv(h.word, 16.5f, true, articleColor(h.word)).apply { gravity = Gravity.START }
                    if (dictDir == 0) t.setOnClickListener { speak(h.word) }
                    textCol.addView(t)
                    textCol.addView(tv(h.meaning, 13.5f, false, inkMuted).apply { gravity = Gravity.START })

                    val saveBtn = styledBtn("+ Save", active = true) {
                        if (dictDir == 0) addCustomWord(h.word, h.meaning)
                        else addCustomWord(h.meaning, h.word)
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                        setPadding(dp(12), dp(6), dp(12), dp(6))
                    }

                    rowBox.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    rowBox.addView(saveBtn)
                    addView(rowBox)
                })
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
            root.addView(card {
                addView(tv("No saved words yet. Star words in Learn or tap + Save in Dict!", 14.5f, false, inkMuted))
            })
            return
        }
        savedList.forEach { w ->
            root.addView(card {
                val r = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                r.addView(
                    tv("${w.de} — ${w.en}", 15f, false, articleColor(w.de)).apply { gravity = Gravity.START },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
                r.addView(styledBtn("\uD83D\uDD0A") { speak(w.de) }.apply {
                    layoutParams = LinearLayout.LayoutParams(dp(44), dp(38)).apply { setMargins(dp(4), 0, 0, 0) }
                })
                r.addView(styledBtn("✕") {
                    Store.toggle(this@MainActivity, "saved", w.de)
                    removeCustomWord(w.de)
                    render()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(dp(44), dp(38)).apply { setMargins(dp(4), 0, 0, 0) }
                })
                addView(r)
            })
        }
    }

    private fun grammarTab() {
        root.addView(card {
            addView(tv("Articles: der / die / das", 16.5f, true, ink).apply { gravity = Gravity.START })
            addView(tv("• Nominativ (subject): der | die | das | die (pl)", 14f, false, colDer).apply { gravity = Gravity.START })
            addView(tv("• Akkusativ (direct obj): den | die | das | die (pl)", 14f, false, colDie).apply { gravity = Gravity.START })
            addView(tv("• Dativ (indirect obj): dem | der | dem | den+n (pl)", 14f, false, colDas).apply { gravity = Gravity.START })
        })
        root.addView(card {
            addView(tv("Present Tense Verb Endings", 16.5f, true, ink).apply { gravity = Gravity.START })
            addView(tv("ich → -e   |   du → -st   |   er/sie/es → -t", 14f, false, inkMuted).apply { gravity = Gravity.START })
            addView(tv("wir → -en  |   ihr → -t   |   sie/Sie → -en", 14f, false, inkMuted).apply { gravity = Gravity.START })
        })
        root.addView(card {
            addView(tv("Word Order Cheat Sheet", 16.5f, true, ink).apply { gravity = Gravity.START })
            addView(tv("• Normal sentence: Verb in position 2.", 14f, false, inkMuted).apply { gravity = Gravity.START })
            addView(tv("• Modal verbs (können/müssen): Modal pos 2, infinitive at end.", 14f, false, inkMuted).apply { gravity = Gravity.START })
            addView(tv("• weil / dass / wenn: Conjugated verb at the very end.", 14f, false, inkMuted).apply { gravity = Gravity.START })
        })
        root.addView(card {
            addView(tv("Common Prepositions", 16.5f, true, ink).apply { gravity = Gravity.START })
            addView(tv("• Akkusativ: für, ohne, gegen, um, durch", 14f, false, colDie).apply { gravity = Gravity.START })
            addView(tv("• Dativ: aus, bei, mit, nach, seit, von, zu", 14f, false, colDas).apply { gravity = Gravity.START })
        })
    }

    private fun aiTab() {
        val hasKey = AiClient.getKey(this).isNotBlank()
        if (!hasKey || aiShowKey) {
            root.addView(card {
                addView(tv("Gemini API Key (saved privately on phone)", 13.5f, true, ink).apply { gravity = Gravity.START })
                val keyInput = inputBox("Paste AIza... key here").apply {
                    setText(AiClient.getKey(this@MainActivity))
                    setSingleLine(true)
                }
                addView(keyInput)
                addView(styledBtn("Save Key", primary = true) {
                    AiClient.setKey(this@MainActivity, keyInput.text.toString())
                    aiShowKey = false
                    render()
                })
            })
        } else {
            root.addView(styledBtn("⚙ Change API Key") { aiShowKey = true; render() })
        }

        root.addView(row(
            styledBtn("Check", active = aiMode == 0) { aiMode = 0; aiPrefill = ""; render() },
            styledBtn("Chat", active = aiMode == 1) { aiMode = 1; aiPrefill = ""; render() },
            styledBtn("Word", active = aiMode == 2) { aiMode = 2; render() },
            styledBtn("Quiz", active = aiMode == 3) { aiMode = 3; aiPrefill = ""; render() }
        ))

        val input = inputBox(
            when (aiMode) {
                0 -> "Type a German sentence to check..."
                1 -> "Say something in German..."
                2 -> "Enter a German word to explain..."
                else -> "Topic (e.g. Akkusativ, Perfekt)"
            },
            minLineCount = 2
        )
        if (aiPrefill.isNotBlank()) {
            input.setText(aiPrefill)
            aiPrefill = ""
        }
        root.addView(input)

        val askBtn = styledBtn(if (aiBusy) "Thinking..." else "Ask AI Tutor", primary = true) {
            val q = input.text.toString().trim()
            if (q.isBlank() || aiBusy) return@styledBtn
            val prompt = when (aiMode) {
                0 -> "A1-A2 German tutor. Be very brief (max 4 short lines). Check: \"$q\". Give: 1) Corrected sentence, 2) Short English reason for any fix."
                1 -> "A1-A2 German chat partner. Reply in 1-2 short German sentences to: \"$q\". Add 1 short English line correcting any mistake."
                2 -> "A1-A2 German tutor. Very briefly explain \"$q\": meaning, article & plural (if noun), 2 short example sentences with English."
                else -> "Short 5-question A1-A2 multiple-choice German quiz on: \"$q\". Put answers on 1 line at the bottom."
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
                addView(tv(aiReply, 14.5f, false, ink).apply {
                    gravity = Gravity.START
                    setTextIsSelectable(true)
                })
                if (!aiBusy && aiReply.isNotBlank()) {
                    addView(styledBtn("\uD83D\uDD0A Read aloud", active = true) { speak(aiReply.take(250)) })
                }
            })
        }
    }
}
