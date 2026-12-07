package ru.local.dictation

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var modelsBox: LinearLayout
    private lateinit var micOut: TextView
    private lateinit var overlayStatus: TextView
    private lateinit var a11yStatus: TextView
    private lateinit var imeStatus: TextView
    private lateinit var t: UI.Th
    private var micBusy = false
    private val micWorker = java.util.concurrent.Executors.newSingleThreadExecutor()

    private val ui = Handler(Looper.getMainLooper())
    private val poller = object : Runnable {
        override fun run() {
            refreshModels()
            if (ModelCatalog.all().any { ModelDownloader.isRunning(this@SettingsActivity, it) }) {
                ui.postDelayed(this, 800)
            }
        }
    }

    private fun dp(v: Int): Int = UI.dp(this, v)

    private fun dictationPrefs() = getSharedPreferences("dictation", Context.MODE_PRIVATE)

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(13), dp(16), dp(13))
        background = UI.panel(this@SettingsActivity, t, 20, t.glass)
        elevation = dp(3).toFloat()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = UI.th(this)
        window.statusBarColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                (if (t.dark) 0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), statusBarHeight() + dp(8), dp(18), dp(84) + navBarHeight())
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        scroll.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))

        val screen = FrameLayout(this)
        val content = UI.root(this, scroll)
        screen.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        val nav = BottomNav(this, t, BottomNav.Section.SETTINGS, { content }) { picked -> openSection(picked) }
        screen.addView(nav, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            leftMargin = dp(12)
            rightMargin = dp(12)
            bottomMargin = dp(10) + navBarHeight()
            gravity = Gravity.BOTTOM
        })

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(UI.text(this, "Настройки", 21f, t.ink, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        head.addView(UI.iconBtn(this, "‹", t, "Назад") { finish() }, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(head)

        // ---------------- оформление ----------------
        root.addView(UI.sectionLabel(this, "Оформление", t))
        val themeCard = card()
        val themeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val themeCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        themeCol.addView(UI.text(this, "Тема", 13f, t.ink, true))
        themeCol.addView(UI.text(this, "Тёмная или полностью белая", 10.5f, t.ink3))
        themeRow.addView(themeCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = UI.radius(this@SettingsActivity, t.glass2, 10, t.stroke)
        }
        fun segBtn(label: String, active: Boolean, action: () -> Unit): Button = Button(this).apply {
            text = label; isAllCaps = false; textSize = 11f
            stateListAnimator = null
            setTextColor(if (active) t.ink else t.ink3)
            background = UI.radius(this@SettingsActivity, if (active) t.glass2 else Color.TRANSPARENT, 8)
            minWidth = 0; minHeight = 0
            setPadding(dp(9), dp(4), dp(9), dp(4))
            setOnClickListener { action() }
        }
        val dark = UI.isDark(this)
        seg.addView(segBtn("Тём.", dark) { UI.setDark(this, true); UI.applyTheme(this) })
        seg.addView(segBtn("Свет.", !dark) { UI.setDark(this, false); UI.applyTheme(this) })
        themeRow.addView(seg)
        themeCard.addView(themeRow)
        root.addView(themeCard)

        // ---------------- клавиатура ----------------
        root.addView(UI.sectionLabel(this, "Клавиатура", t))
        val kbCard = card()
        val kbRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val kbCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        kbCol.addView(UI.text(this, "Голосовая клавиатура", 13f, t.ink, true))
        imeStatus = UI.text(this, "", 10.5f, t.ink3)
        kbCol.addView(imeStatus)
        kbRow.addView(kbCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(kbCard)
        kbCard.addView(kbRow)

        root.addView(UI.chip(this, "Настроить клавиатуру Android", t) {
            runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46),
        ).apply { topMargin = dp(8) })

        val overlayCard = toggle("Кнопка от клавиатуры", "работает, только когда выбрана клавиатура GigaAM", OverlaySettings.enabled(this)) { v ->
            OverlaySettings.setEnabled(this, v)
            if (v && !CapsuleBubble.canDraw(this)) startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"),
            ))
            updateOverlayStatus()
        }
        root.addView(overlayCard)

        // ---------------- кнопка у поля ввода ----------------
        root.addView(UI.sectionLabel(this, "Кнопка у поля ввода", t))
        val a11yCard = card()
        val a11yRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val a11yCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        a11yCol.addView(UI.text(this, "Над клавиатурой, в любом приложении", 13f, t.ink, true))
        a11yStatus = UI.text(this, "", 10.5f, t.ink3)
        a11yCol.addView(a11yStatus)
        a11yRow.addView(a11yCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        a11yRow.addView(UI.Toggle(this, t, A11y.bubbleEnabled(this)) { on ->
            A11y.setBubbleEnabled(this, on)
            if (on && !A11y.enabled(this)) {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }
            updateA11yStatus()
        })
        a11yCard.addView(a11yRow)
        root.addView(a11yCard)

        root.addView(UI.chip(this, "Открыть специальные возможности", t) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42),
            ).apply { topMargin = dp(8) }
        })
        root.addView(UI.text(
            this,
            "Настройки → Специальные возможности → «Голосовой ввод» → «Кнопка у поля ввода». " +
                "Если система не даёт включить: «О приложении» → ⋮ → «Разрешить ограниченные настройки».",
            10f, t.ink3,
        ).apply { setPadding(dp(2), dp(6), 0, 0) })

        // ---------------- постобработка ----------------
        root.addView(UI.sectionLabel(this, "Постобработка текста", t))
        root.addView(toggle("Чистка текста", "убирает «ээ», «ну-ну», двойные слова, поправляет тире и кавычки", TextPost.cleaningEnabled(this)) { v ->
            TextPost.setCleaningEnabled(this, v)
        })
        root.addView(toggle("Английские названия", "Docker, GitHub, Telegram — пишутся правильно сами", AutoCorrect.enabled(this)) {
            AutoCorrect.setEnabled(this, it)
        })
        root.addView(toggle("Оформление", "заглавные, пробелы, без точки в конце", AsrEngine.settings(this).format) { v ->
            AsrEngine.update(this, reload = false) { it.putBoolean("format", v) }
        })
        root.addView(toggle(
            "Абзацы голосом",
            "«следующий абзац», «с новой строки», «с красной строки» — переносят текст",
            TextPost.lineBreaksEnabled(this),
        ) { v ->
            TextPost.setLineBreaksEnabled(this, v)
        })
        root.addView(toggle(
            "Смайлики голосом",
            "«сердечко» → ❤️, «обнимашки» → 🤗 — только в конце фразы",
            EmojiPost.enabled(this),
        ) { v ->
            EmojiPost.setEnabled(this, v)
        })
        root.addView(toggle("Сохранять историю", "последние 50 расшифровок — во вкладке «История»", HistoryStore.enabled(this)) { v ->
            HistoryStore.setEnabled(this, v)
        })

        // ---------------- микрофон ----------------
        root.addView(UI.sectionLabel(this, "Микрофон", t))
        root.addView(toggle(
            "Шумоподавление",
            "шумодав и АРУ телефона. Включайте только на шумной улице — на тихой речи они съедают слова",
            AudioRecorder.sourceMode(this) == AudioRecorder.SOURCE_PROCESSED,
        ) { v ->
            AudioRecorder.setSourceMode(this, if (v) AudioRecorder.SOURCE_PROCESSED else AudioRecorder.SOURCE_RAW)
        })
        root.addView(toggle(
            "Удержание для записи",
            "держите кнопку, пока говорите; отпустили — вставилось",
            dictationPrefs().getBoolean("hold_to_talk", true),
        ) { v ->
            dictationPrefs().edit().putBoolean("hold_to_talk", v).apply()
        })
        root.addView(toggle(
            "Тактильный отклик",
            "короткая вибрация при переключениях, кнопках и записи",
            Haptics.enabled(this),
        ) { v ->
            Haptics.setEnabled(this, v)
        })
        root.addView(toggle(
            "Работать в фоне",
            "держит приложение живым, пока Gboard открыт — кнопка появляется всегда",
            KeepAliveService.enabled(this),
        ) { v ->
            KeepAliveService.setEnabled(this, v)
        })

        // ---------------- модели ----------------
        root.addView(UI.sectionLabel(this, "Модели", t))
        modelsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(modelsBox)

        // ---------------- диагностика ----------------
        root.addView(UI.sectionLabel(this, "Диагностика", t))
        root.addView(UI.text(this, "Приложение запишет 3 секунды и покажет уровень звука и результат.", 11f, t.ink3).apply {
            setPadding(dp(2), 0, 0, dp(6))
        })
        val diagRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        diagRow.addView(UI.chip(this, "Проверить микрофон (3 с)", t) { runMicTest() },
            LinearLayout.LayoutParams(0, dp(42), 1f))
        root.addView(diagRow)
        micOut = UI.text(this, "", 11.5f, t.ink2).apply { setPadding(dp(2), dp(8), 0, 0) }
        root.addView(micOut)

        // ---------------- помощь ----------------
        root.addView(UI.sectionLabel(this, "Помощь", t))
        val helpCard = card()
        val helpRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val helpCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        helpCol.addView(UI.text(this, "Как это работает", 13f, t.ink, true))
        helpCol.addView(UI.text(this, "Анимированная инструкция и 14 частых вопросов", 10.5f, t.ink3).apply {
            setPadding(0, dp(2), 0, 0)
        })
        helpRow.addView(helpCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        helpRow.addView(UI.text(this, "›", 20f, t.ink3).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(24), dp(40)))
        helpCard.addView(helpRow)
        helpRow.setOnClickListener {
            Haptics.tap(this)
            startActivity(Intent(this, HelpActivity::class.java))
            overridePendingTransition(0, 0)
        }
        helpCard.setOnClickListener {
            Haptics.tap(this)
            startActivity(Intent(this, HelpActivity::class.java))
            overridePendingTransition(0, 0)
        }
        root.addView(helpCard)

        val linkCard = card()
        val linkRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val linkCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        linkCol.addView(UI.text(this, "Ярлык на главный экран", 13f, t.ink, true))
        linkCol.addView(UI.text(this, "быстрый переход сюда, чтобы включить «поверх всех приложений»", 10.5f, t.ink3).apply {
            setPadding(0, dp(2), 0, 0)
        })
        linkRow.addView(linkCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        linkRow.addView(UI.text(this, "›", 20f, t.ink3).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(24), dp(40)))
        linkCard.addView(linkRow)
        linkRow.setOnClickListener {
            Haptics.tap(this)
            ShortcutHelper.add(this)
            Toast.makeText(this, "Ярлык добавлен или уже есть на главном экране", Toast.LENGTH_SHORT).show()
        }
        linkCard.setOnClickListener {
            Haptics.tap(this)
            ShortcutHelper.add(this)
            Toast.makeText(this, "Ярлык добавлен или уже есть на главном экране", Toast.LENGTH_SHORT).show()
        }
        root.addView(linkCard)

        // ---------------- о приложении ----------------
        root.addView(UI.sectionLabel(this, "О приложении", t))
        root.addView(UI.text(this, "GigaAM v4 / Multilingual v2 · sherpa-onnx · офлайн\nВерсия 1.36 · дизайн «Линза»", 11f, t.ink3).apply {
            setPadding(dp(4), 0, 0, 0)
        })

        setContentView(UI.root(this, screen))
        refreshModels()
        updateImeStatus()
        updateA11yStatus()
    }

    // ---------------- клавиатура ----------------
    private fun openSection(section: BottomNav.Section) {
        if (section == BottomNav.Section.SETTINGS) return
        startActivity(Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_TAB, section.name)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        })
        finish()
        overridePendingTransition(0, 0)
    }

    private fun updateImeStatus() {
        if (!::imeStatus.isInitialized) return
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val enabled = runCatching {
            imm?.enabledInputMethodList?.any { it.packageName == packageName } ?: false
        }.getOrDefault(false)
        imeStatus.text = if (enabled) "включена в системе" else "в системе пока не включена"
        imeStatus.setTextColor(if (enabled) t.accent else t.ink3)
    }

    // ---------------- модели ----------------
    private fun refreshModels() {
        if (!::modelsBox.isInitialized) return
        val selected = ModelCatalog.selected(this)
        modelsBox.removeAllViews()
        for (spec in ModelCatalog.all()) {
            modelsBox.addView(modelCard(spec, selected))
        }
    }

    private fun modelCard(spec: ModelCatalog.Spec, selected: ModelCatalog.Spec): View {
        val box = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(UI.text(this, spec.title, 13f, t.ink, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val ready = ModelCatalog.isAvailable(this, spec)
        head.addView(UI.text(this, when {
            spec.builtIn -> "встроена"
            ready -> "скачана"
            else -> "${spec.sizeMb} МБ"
        }, 10.5f, if (spec.builtIn || ready) t.accent else t.ink3).apply {
            background = UI.radius(this@SettingsActivity, t.glass, 9, t.stroke)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        })
        box.addView(head)

        box.addView(UI.text(this, spec.subtitle, 10.5f, t.ink3).apply { setPadding(0, dp(2), 0, 0) })
        box.addView(UI.text(this, spec.languages, 9.5f, t.ink3).apply { setPadding(0, dp(2), 0, 0) })

        val running = !spec.builtIn && ModelDownloader.isRunning(this, spec)
        if (running) {
            val done = ModelDownloader.progress(this, spec)
            val pct = if (spec.totalBytes > 0) (done * 100 / spec.totalBytes).toInt() else 0
            box.addView(UI.text(this, "Скачивается: $pct%  (${done / (1024 * 1024)} из ${spec.sizeMb} МБ)",
                10.5f, t.ink2).apply { setPadding(0, dp(8), 0, 0) })
        }

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        when {
            running -> actions.addView(smallKey("Отменить", t.ink3) {
                ModelDownloader.cancel(this, spec)
                refreshModels()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)))
            spec.builtIn || ready -> {
                if (selected.id == spec.id) {
                    actions.addView(smallKey("Выбрана", t.accent) {}, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { marginEnd = dp(6) })
                } else {
                    actions.addView(smallKey("Выбрать", t.ink) {
                        AsrEngine.selectModel(this, spec)
                        Toast.makeText(this, "Модель: ${spec.title}", Toast.LENGTH_SHORT).show()
                        refreshModels()
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { marginEnd = dp(6) })
                }
                if (!spec.builtIn) {
                    actions.addView(smallKey("Удалить", t.danger) {
                        ModelDownloader.clean(this, spec)
                        ModelCatalog.delete(this, spec)
                        AsrEngine.release()
                        refreshModels()
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)))
                }
            }
            else -> {
                val failed = ModelDownloader.failed(this, spec)
                actions.addView(smallKey(if (failed) "Повторить" else "Скачать ${spec.sizeMb} МБ", t.ink) {
                    val free = ModelDownloader.freeSpaceMb(this)
                    if (free < spec.sizeMb + 100) {
                        Toast.makeText(this, "Мало места: свободно $free МБ", Toast.LENGTH_LONG).show()
                    } else {
                        ModelDownloader.start(this, spec)
                        ui.removeCallbacks(poller)
                        ui.post(poller)
                        refreshModels()
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)))
                if (failed) {
                    val err = ModelDownloader.lastError(this, spec)
                    box.addView(UI.text(this, if (err.isEmpty()) "Скачивание прервалось" else "Ошибка: $err", 10.5f, t.danger).apply {
                        setPadding(0, dp(6), 0, 0)
                    })
                }
            }
        }
        box.addView(actions)
        return box
    }

    private fun smallKey(label: String, color: Int, action: () -> Unit): Button = Button(this).apply {
        text = label; isAllCaps = false; textSize = 11.5f
        stateListAnimator = null
        setTextColor(color)
        background = UI.radius(this@SettingsActivity, t.glass, 11, t.stroke)
        minWidth = 0; minHeight = 0
        setPadding(dp(6), 0, dp(6), 0)
        setOnClickListener { action() }
    }

    private fun toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(UI.text(this, title, 13f, t.ink, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        head.addView(UI.Toggle(this, t, checked) { v -> onChange(v) })
        row.addView(head)
        row.addView(UI.text(this, subtitle, 10.5f, t.ink3).apply { setPadding(0, dp(2), 0, 0) })
        return row
    }

    // ---------------- диагностика ----------------
    private fun runMicTest() {
        if (micBusy) return
        micBusy = true
        micOut.text = "Записываю 3 секунды — говорите…"
        val rec = AudioRecorder(applicationContext)
        try {
            rec.start()
        } catch (e: Throwable) {
            micOut.text = "Микрофон недоступен: ${e.message}"
            micBusy = false
            return
        }
        ui.postDelayed({
            micWorker.execute {
                val peak = rec.peakDbLevel
                val samples = rec.stop()
                var acc = 0.0
                for (s in samples) acc += s.toDouble() * s
                val rms = kotlin.math.sqrt(acc / samples.size.coerceAtLeast(1))
                val rmsDb = if (samples.isEmpty()) -90.0 else 20 * kotlin.math.log10(rms.coerceAtLeast(1e-9))
                val text = runCatching { Transcriber.transcribe(applicationContext, samples).text }
                    .getOrElse { "ошибка: ${it.message}" }
                val model = ModelCatalog.selected(this).title
                ui.post {
                    micOut.text = "Пик: %.0f дБ · средний: %.0f дБ · %.1f с\nМодель: %s\nРаспознано: %s".format(
                        peak,
                        rmsDb,
                        samples.size / 16000f,
                        model,
                        if (text.isBlank()) "ничего (тишина или шум)" else "«$text»",
                    )
                    micBusy = false
                }
            }
        }, 3000)
    }

    override fun onDestroy() {
        micWorker.shutdownNow()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        refreshModels()
        updateOverlayStatus()
        updateImeStatus()
        updateA11yStatus()
        ui.removeCallbacks(poller)
        ui.post(poller)
    }

    private fun updateOverlayStatus() {
        if (!::overlayStatus.isInitialized) return
        val on = OverlaySettings.enabled(this) && CapsuleBubble.canDraw(this)
        overlayStatus.text = if (on) "Кнопка включена и может показываться поверх приложений"
        else "Кнопка выключена или нет разрешения «поверх других приложений»"
        overlayStatus.setTextColor(if (on) t.accent else t.ink3)
    }

    private fun updateA11yStatus() {
        if (!::a11yStatus.isInitialized) return
        val on = A11y.enabled(this)
        a11yStatus.text = if (on) "включена — кнопка появляется у поля в любом приложении"
        else "выключена — включите в специальных возможностях"
        a11yStatus.setTextColor(if (on) t.accent else t.ink3)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(poller)
    }
}