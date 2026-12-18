package com.dailydeutsch
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private lateinit var root: LinearLayout
    private val baseCats = listOf(
        "All", "Due today", "Basics", "Daily life", "Study & work", "Food",
        "Travel", "Verbs", "Family", "Time & numbers", "Adjectives",
        "Health", "Housing", "Weather & Hobbies", "Connectors", "AI Pack", "Saved (Dict)"
    )
    private var cat = "All"
    private var idx = 0
    private var cardRevealed = false

    private var mode = 0 // 0 learn, 1 quiz, 2 saved, 3 dict, 4 rules, 5 AI
    private var quizType = 0 // 0 meaning, 1 der/die/das, 2 saved, 3 type, 4 listen, 5 mistakes
    private var qN = 0
    private var qScore = 0
    private var currentQWord: Word? = null
    private var qAnswered = false
    private var dictDir = 0

    // AI Tutor state
    private var aiMode = 0 // 0 check, 1 chat, 2 word, 3 quiz, 4 pack, 5 verb
    private var aiPrefill = ""
    private var aiReply = ""
    private var aiBusy = false
    private var aiShowKey = false
    private val chatHistory = mutableListOf<Pair<String, String>>() // ("You"/"AI", text)

    // Modern Indigo + Slate Palette
    private val bgPage = Color.parseColor("#F4F6FB")
    private val bgCard = Color.parseColor("#FFFFFF")
    private val borderLight = Color.parseColor("#E2E8F0")
    private val accent = Color.parseColor("#4F46E5")
    private val accentSoft = Color.parseColor("#EEF2FF")
    private val ink = Color.parseColor("#1E293B")
    private val inkMuted = Color.parseColor("#64748B")

    // Article Colors
    private val colDer = Color.parseColor("#2563EB") // Blue
    private val colDie = Color.parseColor("#DC2626") // Red
    private val colDas = Color.parseColor("#059669") // Green
    private val colWarn = Color.parseColor("#D97706") // Amber

    private val dailyGoal = 10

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
            it.textSize = 10.5f
            it.setPadding(dp(2), dp(9), dp(2), dp(9))
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(2), 0, dp(2), 0) }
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

    // --- Persistence helpers (Custom Words, SM-2 SRS, Daily Goal, Mistakes) ---
    private fun prefs() = getSharedPreferences("dd_extra", Context.MODE_PRIVATE)
    private fun todayKey() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun reviewedToday(): Int = prefs().getInt("rev_${todayKey()}", 0)
    private fun bumpReviewed() {
        val k = "rev_${todayKey()}"
        prefs().edit().putInt(k, prefs().getInt(k, 0) + 1).apply()
    }

    private fun srsKey(de: String) = "srs_${de.trim().lowercase()}"
    private fun scheduleWord(de: String, days: Int) {
        val due = System.currentTimeMillis() + days * 86_400_000L
        prefs().edit().putLong(srsKey(de), due).apply()
        bumpReviewed()
        if (days >= 7 && de !in Store.set(this, "known")) Store.toggle(this, "known", de)
        if (days <= 1 && de in Store.set(this, "known")) Store.toggle(this, "known", de)
    }
    private fun isDue(de: String): Boolean {
        val due = prefs().getLong(srsKey(de), 0L)
        return due == 0L || due <= System.currentTimeMillis()
    }

    private fun mistakes(): MutableSet<String> {
        return (prefs().getStringSet("mistakes", emptySet()) ?: emptySet()).toMutableSet()
    }
    private fun recordMistake(de: String) {
        val m = mistakes()
        m.add(de)
        prefs().edit().putStringSet("mistakes", m).apply()
    }
    private fun clearMistake(de: String) {
        val m = mistakes()
        if (m.remove(de)) prefs().edit().putStringSet("mistakes", m).apply()
    }

    private fun customWords(): List<Word> {
        val raw = prefs().getStringSet("custom_words", emptySet()) ?: emptySet()
        return raw.mapNotNull { line ->
            val parts = line.split("|||")
            when {
                parts.size >= 4 -> Word(parts[0], parts[1], parts[2], parts[3])
                parts.size == 2 -> Word("Saved (Dict)", parts[0], parts[1], "")
                else -> null
            }
        }
    }

    private fun addCustomWord(de: String, en: String, ex: String = "", category: String = "Saved (Dict)") {
        val cur = (prefs().getStringSet("custom_words", emptySet()) ?: emptySet()).toMutableSet()
        cur.removeAll { it.contains("|||${de.trim()}|||") || it.startsWith("${de.trim()}|||") }
        cur.add("${category.trim()}|||${de.trim()}|||${en.trim()}|||${ex.trim()}")
        prefs().edit().putStringSet("custom_words", cur).apply()
        if (de.trim() !in Store.set(this, "saved")) Store.toggle(this, "saved", de.trim())
    }

    private fun removeCustomWord(de: String) {
        val cur = (prefs().getStringSet("custom_words", emptySet()) ?: emptySet()).toMutableSet()
        cur.removeAll { it.contains("|||${de.trim()}|||") || it.startsWith("${de.trim()}|||") }
        prefs().edit().putStringSet("custom_words", cur).apply()
    }
private fun exportProgress(): String {
        val sb = StringBuilder()
        sb.appendLine("DD_BACKUP_V1")
        sb.appendLine("STREAK=${Store.streak(this)}")
        sb.appendLine("KNOWN=${Store.set(this, "known").joinToString(";;")}")
        sb.appendLine("SAVED=${Store.set(this, "saved").joinToString(";;")}")
        sb.appendLine("MISTAKES=${mistakes().joinToString(";;")}")
        val custom = prefs().getStringSet("custom_words", emptySet()) ?: emptySet()
        sb.appendLine("CUSTOM=${custom.joinToString("@@")}")
        return sb.toString()
    }

    private fun importProgress(raw: String): Boolean {
        if (!raw.startsWith("DD_BACKUP_V1")) return false
        val lines = raw.lines().associate { line ->
            val idx = line.indexOf('=')
            if (idx > 0) line.substring(0, idx) to line.substring(idx + 1) else line to ""
        }
        val knownSet = lines["KNOWN"]?.split(";;")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        val savedSet = lines["SAVED"]?.split(";;")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        val mistakeSet = lines["MISTAKES"]?.split(";;")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        val customSet = lines["CUSTOM"]?.split("@@")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

        prefs().edit()
            .putStringSet("mistakes", mistakeSet)
            .putStringSet("custom_words", customSet)
            .apply()
        val storePrefs = getSharedPreferences("dd", Context.MODE_PRIVATE)
        storePrefs.edit()
            .putStringSet("known", knownSet)
            .putStringSet("saved", savedSet)
            .apply()
        return true
    }
    private fun allWords(): List<Word> = Words.all(this) + customWords()

    private fun pool(): List<Word> {
        val all = allWords()
        return when (cat) {
            "Due today" -> all.filter { isDue(it.de) }.ifEmpty { all }
            "All" -> {
                val unknown = all.filter { it.de !in Store.set(this, "known") }
                if (unknown.size >= 5) unknown else all
            }
            else -> all.filter { it.cat == cat }.ifEmpty { all }
        }
    }

    private fun render() {
        root.removeAllViews()
        val known = Store.set(this, "known").size
        val total = allWords().size
        val rev = reviewedToday()

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(4))
        }
        header.addView(
            tv("Daily Deutsch", 20f, true, ink).apply { gravity = Gravity.START },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(
            tv("\uD83D\uDD25 ${Store.streak(this)}d · $known/$total", 12f, true, accent).apply {
                background = roundBg(accentSoft, 0, 20)
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }
        )
        root.addView(header)

        // Daily Goal Progress Bar
        val pct = (rev.toFloat() / dailyGoal).coerceIn(0f, 1f)
        val barWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        barWrap.addView(
            tv("Today's goal: $rev / $dailyGoal words ${if (rev >= dailyGoal) "✓" else ""}", 11.5f, false, inkMuted)
                .apply { gravity = Gravity.START }
        )
        val track = LinearLayout(this).apply {
            background = roundBg(borderLight, 0, 4)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(6)).apply {
                setMargins(0, dp(3), 0, 0)
            }
        }
        if (pct > 0f) {
            track.addView(View(this).apply {
                background = roundBg(if (rev >= dailyGoal) colDas else accent, 0, 4)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, pct)
            })
            if (pct < 1f) {
                track.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f - pct)
                })
            }
        }
        barWrap.addView(track)
        root.addView(barWrap)

        // Nav Tabs
        root.addView(row(
            styledBtn("Learn", active = mode == 0) { mode = 0; cardRevealed = false; render() },
            styledBtn("Quiz", active = mode == 1) { mode = 1; qN = 0; qScore = 0; currentQWord = null; qAnswered = false; render() },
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

        // Flip-Card Flashcard
        val flashcard = card {
            setOnClickListener {
                cardRevealed = !cardRevealed
                render()
            }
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
            addView(tv(w.de, 34f, true, articleColor(w.de)).apply { setPadding(0, dp(12), 0, dp(8)) })
            if (cardRevealed) {
                addView(tv(w.en, 20f, true, ink).apply { setPadding(0, dp(4), 0, dp(4)) })
                if (w.ex.isNotBlank()) {
                    addView(tv(w.ex, 14.5f, false, inkMuted).apply { setPadding(0, dp(8), 0, dp(4)) })
                }
            } else {
                addView(tv("Tap card to reveal meaning", 13f, false, inkMuted).apply { setPadding(0, dp(8), 0, dp(6)) })
            }
        }
        root.addView(flashcard)

        val isSaved = w.de in Store.set(this, "saved")
        root.addView(row(
            styledBtn("\uD83D\uDD0A Speak") { speak(w.de + (if (cardRevealed && w.ex.isNotBlank()) ". " + w.ex else "")) },
            styledBtn(if (isSaved) "★ Saved" else "☆ Save", active = isSaved) { Store.toggle(this, "saved", w.de); render() },
            styledBtn("✨ Explain", active = true) {
                aiMode = 2
                aiPrefill = w.de
                aiReply = ""
                mode = 5
                render()
            }
        ))

        // Spaced Repetition (SM-2 Style) Rating Row
        if (cardRevealed) {
            root.addView(tv("How well did you know this?", 12f, false, inkMuted).apply { setPadding(0, dp(6), 0, 0) })
            root.addView(row(
                styledBtn("Again\n(1d)") { scheduleWord(w.de, 1); idx = (idx + 1) % pool().size; cardRevealed = false; render() }.apply { setTextColor(colDie) },
                styledBtn("Hard\n(3d)") { scheduleWord(w.de, 3); idx = (idx + 1) % pool().size; cardRevealed = false; render() }.apply { setTextColor(colWarn) },
                styledBtn("Good\n(7d)", active = true) { scheduleWord(w.de, 7); idx = (idx + 1) % pool().size; cardRevealed = false; render() },
                styledBtn("Easy\n(14d)", primary = true) { scheduleWord(w.de, 14); idx = (idx + 1) % pool().size; cardRevealed = false; render() }
            ))
        } else {
            root.addView(styledBtn("Show Answer", primary = true) { cardRevealed = true; render() })
        }
        root.addView(reminderRow())
    }

    private fun categoryPicker(): View = Spinner(this).apply {
        background = roundBg(bgCard, borderLight, 10)
        setPadding(dp(8), dp(4), dp(8), dp(4))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(6), 0, dp(4)) }
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, baseCats)
        setSelection(baseCats.indexOf(cat).coerceAtLeast(0))
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (baseCats[pos] != cat) { cat = baseCats[pos]; idx = 0; cardRevealed = false; render() }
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
            styledBtn("Meaning", active = quizType == 0) { quizType = 0; qN = 0; qScore = 0; currentQWord = null; qAnswered = false; render() },
            styledBtn("der/die/das", active = quizType == 1) { quizType = 1; qN = 0; qScore = 0; currentQWord = null; qAnswered = false; render() },
            styledBtn("Saved", active = quizType == 2) { quizType = 2; qN = 0; qScore = 0; currentQWord = null; qAnswered = false; render() }
        ))
        root.addView(row(
            styledBtn("Type it", active = quizType == 3) { quizType = 3; qN = 0; qScore = 0; currentQWord = null; qAnswered = false; render() },
            styledBtn("Listen", active = quizType == 4) { quizType = 4; qN = 0; qScore = 0; currentQWord = null; qAnswered = false; render() },
            styledBtn("Mistakes (${mistakes().size})", active = quizType == 5) { quizType = 5; qN = 0; qScore = 0; currentQWord = null; qAnswered = false; render() }
        ))

        if (qN >= 10) {
            root.addView(card {
                addView(tv("Score: $qScore / 10", 30f, true, accent).apply { setPadding(0, dp(16), 0, dp(8)) })
                addView(tv(
                    when {
                        qScore >= 9 -> "Ausgezeichnet! 🎉"
                        qScore >= 7 -> "Sehr gut! Keep going."
                        else -> "Good practice—try Mistakes mode!"
                    }, 15f, false, inkMuted
                ).apply { setPadding(0, 0, 0, dp(12)) })
            })
            root.addView(styledBtn("Play again", primary = true) { qN = 0; qScore = 0; currentQWord = null; qAnswered = false; render() })
            return
        }

        val all = allWords()
        val candidatePool = when (quizType) {
            1 -> all.filter { articleOf(it.de) != null }
            2 -> all.filter { it.de in Store.set(this, "saved") }
            5 -> all.filter { it.de in mistakes() }
            else -> pool()
        }

        if (candidatePool.isEmpty()) {
            root.addView(card {
                addView(tv(
                    when (quizType) {
                        2 -> "Save a few words first to use Saved Quiz."
                        5 -> "No mistakes recorded yet—great job!"
                        else -> "No words available for this quiz mode."
                    }, 15f, false, inkMuted
                ))
            })
            return
        }

        if (currentQWord == null || currentQWord !in candidatePool) {
            currentQWord = candidatePool.random()
            qAnswered = false
        }
        val w = currentQWord!!
        root.addView(tv("Question ${qN + 1} of 10", 13f, true, inkMuted).apply { setPadding(0, dp(10), 0, 0) })

        if (quizType == 1) {
            // der/die/das drill
            val correctArt = articleOf(w.de)!!
            val noun = nounWithoutArticle(w.de)
            root.addView(card {
                addView(tv("___ $noun", 32f, true, ink).apply { setPadding(0, dp(10), 0, dp(4)) })
                addView(tv(w.en, 15f, false, inkMuted))
            })
            val arts = listOf("der" to colDer, "die" to colDie, "das" to colDas)
            val bs = mutableListOf<Button>()
            arts.forEach { (art, col) ->
                val b = styledBtn(art) {}
                b.setOnClickListener {
                    if (qAnswered) return@setOnClickListener
                    qAnswered = true
                    if (art == correctArt) { qScore++; clearMistake(w.de) } else recordMistake(w.de)
                    bumpReviewed()
                    bs.forEach { x ->
                        if (x.text.toString() == correctArt) {
                            x.background = roundBg(col, col, 10); x.setTextColor(Color.WHITE)
                        } else if (x === b) {
                            x.background = roundBg(Color.parseColor("#CBD5E1"), 0, 10); x.setTextColor(inkMuted)
                        }
                    }
                    speak("$correctArt $noun")
                    qN++
                    root.addView(styledBtn(if (qN >= 10) "See score" else "Next →", primary = true) { currentQWord = null; render() })
                }
                bs.add(b)
                root.addView(b)
            }
        } else if (quizType == 3) {
            // Type it mode with ä ö ü ß quick buttons
            root.addView(card {
                addView(tv("Translate to German:", 12f, false, inkMuted))
                addView(tv(w.en, 24f, true, ink).apply { setPadding(0, dp(6), 0, dp(4)) })
            })
            val input = inputBox("Type German word (article optional)...")
            input.setSingleLine(true)
            root.addView(input)
            root.addView(row(
                styledBtn("ä") { input.append("ä") },
                styledBtn("ö") { input.append("ö") },
                styledBtn("ü") { input.append("ü") },
                styledBtn("ß") { input.append("ß") }
            ))
            val feedback = tv("", 14f, true, ink).apply { setPadding(0, dp(6), 0, dp(6)) }
            root.addView(styledBtn("Check Answer", primary = true) {
                if (qAnswered) return@styledBtn
                qAnswered = true
                val ans = input.text.toString().trim().lowercase()
                val target = w.de.trim().lowercase()
                val targetNoArt = nounWithoutArticle(w.de).lowercase()
                val ok = ans == target || ans == targetNoArt
                if (ok) {
                    qScore++; clearMistake(w.de)
                    feedback.text = "✓ Correct! ${w.de}"
                    feedback.setTextColor(colDas)
                } else {
                    recordMistake(w.de)
                    feedback.text = "✕ Answer: ${w.de}"
                    feedback.setTextColor(colDie)
                }
                bumpReviewed()
                speak(w.de)
                qN++
                root.addView(styledBtn(if (qN >= 10) "See score" else "Next →", primary = true) { currentQWord = null; render() })
            })
            root.addView(feedback)
        } else {
            // Meaning (0), Saved (2), Mistakes (5), or Listen/Dictation (4)
            val distractorSource = if (all.size >= 4) all else candidatePool
            val opts = (distractorSource.filter { it.en != w.en }.shuffled().take(3) + w).shuffled()
            root.addView(card {
                if (quizType == 4) {
                    addView(tv("Tap Listen and choose the meaning", 14f, false, inkMuted).apply { setPadding(0, dp(6), 0, dp(6)) })
                } else {
                    addView(tv(w.de, 32f, true, articleColor(w.de)).apply { setPadding(0, dp(10), 0, dp(4)) })
                }
            })
            root.addView(styledBtn("\uD83D\uDD0A Listen", active = true) { speak(w.de) })
            val bs = mutableListOf<Button>()
            opts.forEach { o ->
                val b = styledBtn(o.en) {}
                b.setOnClickListener {
                    if (qAnswered) return@setOnClickListener
                    qAnswered = true
                    if (o == w) { qScore++; clearMistake(w.de) } else recordMistake(w.de)
                    bumpReviewed()
                    bs.forEach { x ->
                        if (x.text.toString() == w.en) {
                            x.background = roundBg(colDas, colDas, 10); x.setTextColor(Color.WHITE)
                        } else if (x === b) {
                            x.background = roundBg(colDie, colDie, 10); x.setTextColor(Color.WHITE)
                        }
                    }
                    qN++
                    root.addView(styledBtn(if (qN >= 10) "See score" else "Next →", primary = true) { currentQWord = null; render() })
                }
                bs.add(b)
                root.addView(b)
            }
        }
    }

    private fun dictTab() {
        if (!DictDb.available(this)) {
            root.addView(card {
                addView(tv("The full dictionary is not included in this build.", 14.5f, false, inkMuted))
            })
            return
        }
        val toggle = styledBtn(
            if (dictDir == 0) "German → English  ⇄" else "English → German  ⇄",
            active = true
        ) { dictDir = 1 - dictDir; render() }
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
                        val de = if (dictDir == 0) h.word else h.meaning
                        val en = if (dictDir == 0) h.meaning else h.word
                        addCustomWord(de, en)
                        if (AiClient.getKey(this@MainActivity).isNotBlank()) {
                            AiClient.ask(
                                this@MainActivity,
                                "Give ONE very short natural A1-A2 German example sentence using \"$de\". Output ONLY the German sentence, nothing else."
                            ) { ex ->
                                runOnUiThread {
                                    if (!ex.startsWith("Error:") && !ex.startsWith("Connection")) {
                                        addCustomWord(de, en, ex.trim())
                                    }
                                }
                            }
                        }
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
        // Backup & Restore Card
        root.addView(card {
            addView(tv("Backup & Restore Progress", 14.5f, true, ink).apply { gravity = Gravity.START })
            addView(row(
                styledBtn("Copy Backup", active = true) {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("DailyDeutschBackup", exportProgress()))
                    Toast.makeText(this@MainActivity, "Backup copied to clipboard!", Toast.LENGTH_SHORT).show()
                },
                styledBtn("Restore Backup") {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                    val ok = importProgress(clip)
                    Toast.makeText(
                        this@MainActivity,
                        if (ok) "Progress restored!" else "No valid backup found in clipboard.",
                        Toast.LENGTH_SHORT
                    ).show()
                    if (ok) render()
                }
            ))
        })

        val s = Store.set(this, "saved")
        val savedList = allWords().filter { it.de in s }
        if (savedList.isEmpty()) {
            root.addView(card {
                addView(tv("No saved words yet. Star words in Learn, tap + Save in Dict, or generate an AI Pack!", 14.5f, false, inkMuted))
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
            styledBtn("Word", active = aiMode == 2) { aiMode = 2; render() }
        ))
        root.addView(row(
            styledBtn("Quiz", active = aiMode == 3) { aiMode = 3; aiPrefill = ""; render() },
            styledBtn("Gen Pack", active = aiMode == 4) { aiMode = 4; aiPrefill = ""; render() },
            styledBtn("Verb", active = aiMode == 5) { aiMode = 5; aiPrefill = ""; render() }
        ))

        val chatBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val replyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun refreshChat() {
            chatBox.removeAllViews()
            if (aiMode == 1 && chatHistory.isNotEmpty()) {
                chatBox.addView(card {
                    chatHistory.takeLast(8).forEach { (who, msg) ->
                        addView(tv(
                            "$who: $msg", 13.5f, who == "You", if (who == "You") accent else ink
                        ).apply { gravity = Gravity.START; setPadding(0, dp(3), 0, dp(3)) })
                    }
                    addView(styledBtn("Clear chat") {
                        chatHistory.clear()
                        aiReply = ""
                        refreshChat()
                    })
                })
            }
        }

        fun refreshReply() {
            replyBox.removeAllViews()
            if (aiReply.isNotBlank() && aiMode != 1) {
                replyBox.addView(card {
                    addView(tv(aiReply, 14.5f, false, ink).apply {
                        gravity = Gravity.START
                        setTextIsSelectable(true)
                    })
                    if (!aiBusy) {
                        addView(styledBtn("\uD83D\uDD0A Read aloud", active = true) { speak(aiReply.take(250)) })
                    }
                })
            }
        }

        refreshChat()
        root.addView(chatBox)

        val input = inputBox(
            when (aiMode) {
                0 -> "Type a German sentence to check..."
                1 -> "Reply in German..."
                2 -> "Enter a German word to explain..."
                3 -> "Quiz topic (e.g. Akkusativ, Perfekt)"
                4 -> "Pack topic (e.g. Doctor visit A2, Gym, Airport)"
                else -> "Enter a German verb (e.g. gehen, fahren)"
            },
            minLineCount = 2
        )
        if (aiPrefill.isNotBlank()) {
            input.setText(aiPrefill)
            aiPrefill = ""
        }
        root.addView(input)

        val defaultBtnLabel = when (aiMode) {
            4 -> "Generate & Save 10 Words"
            5 -> "Conjugate Verb"
            else -> "Ask AI Tutor"
        }

        val submitBtn = styledBtn(if (aiBusy) "Thinking..." else defaultBtnLabel, primary = true) {}
        submitBtn.setOnClickListener {
            val q = input.text.toString().trim()
            if (q.isBlank() || aiBusy) return@setOnClickListener
            val prompt = when (aiMode) {
                0 -> "A1-A2 German tutor. Be very brief (max 4 short lines). Check: \"$q\". Give: 1) Corrected sentence, 2) Short English reason."
                1 -> {
                    val hist = chatHistory.takeLast(4).joinToString("\n") { "${it.first}: ${it.second}" }
                    "A1-A2 German roleplay partner. Recent chat:\n$hist\nYou: $q\nReply in 1-2 short German sentences, then 1 short English line correcting any mistake."
                }
                2 -> "A1-A2 German tutor. Briefly explain \"$q\": meaning, article & plural (if noun), 2 short example sentences with English."
                3 -> "Short 5-question A1-A2 multiple-choice German quiz on: \"$q\". Put answers on 1 line at the bottom."
                4 -> "Generate 10 useful A1-A2 German words for the topic \"$q\". Format STRICTLY one per line as: GermanWithArticle|English|ShortGermanExample. No numbering, no extra text."
                else -> "A1-A2 German verb helper for \"$q\". Show: Präsens (ich/du/er/wir/ihr/sie), Präteritum (ich/er), Perfekt (with haben or sein). Keep it compact."
            }
            if (aiMode == 1) {
                chatHistory.add("You" to q)
                input.setText("")
                refreshChat()
            }
            aiBusy = true
            submitBtn.text = "Thinking..."
            aiReply = "Thinking..."
            refreshReply()
            AiClient.ask(this, prompt) { res ->
                runOnUiThread {
                    aiBusy = false
                    submitBtn.text = defaultBtnLabel
                    if (aiMode == 1) {
                        chatHistory.add("AI" to res)
                        aiReply = res
                        refreshChat()
                    } else if (aiMode == 4) {
                        var added = 0
                        res.lines().forEach { line ->
                            val parts = line.split("|").map { it.trim() }
                            if (parts.size >= 3 && parts[0].isNotBlank()) {
                                addCustomWord(parts[0], parts[1], parts[2], "AI Pack")
                                added++
                            }
                        }
                        aiReply = if (added > 0) "Saved $added new words to \"AI Pack\" in your Learn tab!\n\n$res" else res
                        refreshReply()
                    } else {
                        aiReply = res
                        refreshReply()
                    }
                }
            }
        }
        root.addView(submitBtn)
        refreshReply()
        root.addView(replyBox)
    }
}
