package ru.local.dictation

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

class SettingsActivity : AppCompatActivity() {

    companion object {
        private var openAfterRecreate: String? = null
    }

    private lateinit var t: UI.Th
    private lateinit var shell: FrameLayout
    private lateinit var glassRoot: FrameLayout
    private lateinit var contentHost: FrameLayout
    private lateinit var nav: BottomNav
    private var pageKey = "root"
    private val backStack = ArrayList<String>()

    private var imeStatus: TextView? = null
    private var imeDot: View? = null
    private var a11yStatus: TextView? = null
    private var a11yDot: View? = null
    private var modelsBox: LinearLayout? = null
    private var micOut: TextView? = null
    private var micBtn: LinearLayout? = null
    private var micLabel: TextView? = null

    private var micBusy = false
    private val micWorker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    private var updatePrompt: UpdatePrompt? = null
    private var updateStatusTv: TextView? = null
    private var updateProgress: ProgressBar? = null
    private var updateBtnCheck: LinearLayout? = null
    private var updateBtnDownload: LinearLayout? = null
    private var updateBtnCancel: LinearLayout? = null
    private var updateBtnInstall: LinearLayout? = null

    private val poller = object : Runnable {
        override fun run() {
            refreshModels()
            refreshUpdate()
            val updateBusy = UpdateManager.state is UpdateManager.State.Checking ||
                UpdateManager.state is UpdateManager.State.Downloading
            if (updateBusy || ModelCatalog.all().any { ModelDownloader.isRunning(this@SettingsActivity, it) }) {
                ui.postDelayed(this, 800)
            }
        }
    }

    private fun dp(v: Number): Int = UI.dp(this, v)

    private fun dictationPrefs() = getSharedPreferences("dictation", Context.MODE_PRIVATE)

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun navReserve(): Int = dp(104) + navBarHeight()

    private fun versionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.45"
    }.getOrDefault("1.45")

    private fun imeEnabled(): Boolean = runCatching {
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.enabledInputMethodList?.any { it.packageName == packageName } ?: false
    }.getOrDefault(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = UI.th(this)
        window.statusBarColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                (if (t.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        }

        contentHost = FrameLayout(this)
        glassRoot = UI.root(this, contentHost)
        nav = BottomNav(this, t, BottomNav.Section.SETTINGS, { glassRoot }) { picked -> openSection(picked) }
        shell = FrameLayout(this)
        shell.addView(glassRoot, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        shell.addView(nav, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            leftMargin = dp(18)
            rightMargin = dp(18)
            bottomMargin = dp(16) + navBarHeight()
            gravity = Gravity.BOTTOM
        })
        setContentView(shell)
        val start = openAfterRecreate ?: "root"
        openAfterRecreate = null
        backStack.clear()
        showPage(start, false)
    }

    private fun showPage(key: String, push: Boolean = true, slide: Boolean = true) {
        if (push && key != "root" && pageKey != key) backStack.add(pageKey)
        if (key == "root") backStack.clear()
        pageKey = key
        imeStatus = null
        imeDot = null
        a11yStatus = null
        a11yDot = null
        modelsBox = null
        micOut = null
        micBtn = null
        micLabel = null
        updateStatusTv = null
        updateProgress = null
        updateBtnCheck = null
        updateBtnDownload = null
        updateBtnCancel = null
        updateBtnInstall = null

        contentHost.removeAllViews()
        val page = buildPage(key)
        contentHost.addView(page, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        if (slide) {
            page.alpha = 0f
            page.translationX = dp(20).toFloat()
            page.animate().alpha(1f).translationX(0f)
                .setDuration(260).setInterpolator(DecelerateInterpolator()).start()
        }
        refreshStatuses()
        if (key == "models") {
            refreshModels()
            ui.removeCallbacks(poller)
            ui.post(poller)
        } else if (key == "update") {
            refreshUpdate()
            ui.removeCallbacks(poller)
            ui.post(poller)
        } else {
            ui.removeCallbacks(poller)
        }
        nav.setActive(BottomNav.Section.SETTINGS, false)
        nav.refresh()
    }

    private fun goBack() {
        ui.removeCallbacks(poller)
        val prev = if (backStack.isNotEmpty()) backStack.removeAt(backStack.size - 1) else "root"
        showPage(prev, false)
    }

    override fun onBackPressed() {
        if (pageKey != "root" || backStack.isNotEmpty()) {
            goBack()
            return
        }
        super.onBackPressed()
    }

    private fun buildPage(key: String): View = when (key) {
        "keyboard" -> buildKeyboardPage()
        "mic" -> buildMicPage()
        "text" -> buildTextPage()
        "models" -> buildModelsPage()
        "look" -> buildLookPage()
        "update" -> buildUpdatePage()
        "about" -> buildAboutPage()
        else -> buildRootPage()
    }

    private fun openSection(section: BottomNav.Section) {
        if (section == BottomNav.Section.SETTINGS) return
        startActivity(Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_TAB, section.name)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        })
        finish()
        overridePendingTransition(0, 0)
    }

    // ---------------- общие элементы ----------------
    private fun page(): ScrollView = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
    }

    private fun pageBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), statusBarHeight() + dp(10), dp(16), navReserve())
    }

    private fun glassCard(radius: Number = 24, padH: Int = 15, padV: Int = 14, fill: Int = t.glass): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
            background = UI.panel(this@SettingsActivity, t, radius, fill)
        }

    private fun listCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(2), dp(15), dp(2))
        background = UI.panel(this@SettingsActivity, t, 24, t.glass)
    }

    private fun groupLabel(text: String): TextView = UI.mono(this, text.uppercase(), 9f, t.ink3).apply {
        letterSpacing = 0.15f
        setPadding(dp(4), dp(18), 0, dp(7))
    }

    private fun rootHeader(): View {
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.eyebrow(this, "Всё под рукой", t.ink3))
        col.addView(UI.text(this, "Настройки", 29f, t.ink, true).apply {
            setPadding(0, dp(7), 0, 0)
            letterSpacing = -0.02f
        })
        head.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val chip = LinearLayout(this).apply {
            setPadding(dp(10), 0, dp(10), 0)
            minimumHeight = dp(26)
            background = UI.panel(this@SettingsActivity, t, 13, t.chipBg)
        }
        chip.addView(UI.mono(this, "v" + versionName(), 9.5f, t.ink2))
        head.addView(chip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(8) })
        return head
    }

    private fun detailHeader(eyebrow: String, title: String): View {
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = roundIconButton(this, t, G.CHEV_L, 34, "Назад") { goBack() }
        head.addView(back, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(11) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.eyebrow(this, eyebrow, t.ink3))
        col.addView(UI.text(this, title, 21f, t.ink, true).apply {
            setPadding(0, dp(4), 0, 0)
            letterSpacing = -0.02f
        })
        head.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(14) }
        return head
    }

    private fun settingsRow(
        glyph: Int, colorKey: Int,
        title: String, subtitle: String,
        value: String? = null,
        action: () -> Unit,
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
            isClickable = true
        }
        row.addView(settingIcon(this, t, glyph, colorKey), LinearLayout.LayoutParams(dp(34), dp(34)).apply {
            marginEnd = dp(11)
        })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.medium(this, title, 12.8f, t.ink))
        col.addView(UI.text(this, subtitle, 10.5f, t.ink3).apply {
            setPadding(0, dp(2), 0, 0)
            setLineSpacing(0f, 1.14f)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value != null) {
            row.addView(UI.text(this, value, 10f, t.ink3).apply {
                maxLines = 1
                setPadding(dp(6), 0, dp(4), 0)
            })
        }
        val chev = GlyphView(this, G.CHEV_R).apply { tint = t.ink3 }
        row.addView(chev, LinearLayout.LayoutParams(dp(15), dp(15)))
        row.setOnClickListener {
            Haptics.tap(this@SettingsActivity)
            action()
        }
        return row
    }

    private fun toggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.medium(this, title, 12.5f, t.ink))
        col.addView(UI.text(this, desc, 10.5f, t.ink3).apply {
            setPadding(0, dp(3), 0, 0)
            setLineSpacing(0f, 1.2f)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(12)
        })
        row.addView(UI.Toggle(this, t, checked) { v -> onChange(v) })
        return row
    }

    private fun statusLine(textColor: Int): Pair<LinearLayout, TextView> {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        val dot = View(this).apply { background = circleDrawable(textColor) }
        line.addView(dot, LinearLayout.LayoutParams(dp(5), dp(5)).apply { marginEnd = dp(6) })
        val tv = UI.medium(this, "", 9.5f, textColor)
        line.addView(tv)
        return Pair(line, tv)
    }

    private fun buttonsRow(vararg buttons: Pair<LinearLayout, Float>): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(9), 0, 0)
        }
        for ((i, pair) in buttons.withIndex()) {
            val (b, weight) = pair
            row.addView(b, LinearLayout.LayoutParams(0, dp(42), weight).apply {
                if (i < buttons.size - 1) marginEnd = dp(8)
            })
        }
        return row
    }

    // ---------------- корень настроек ----------------
    private fun buildRootPage(): View {
        val scroll = page()
        val box = pageBox()
        box.addView(rootHeader(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(14) })

        val ime = imeEnabled()
        val textOn = listOf(
            TextPost.cleaningEnabled(this), AutoCorrect.enabled(this), AsrEngine.settings(this).format,
            TextPost.lineBreaksEnabled(this), EmojiPost.enabled(this), HistoryStore.enabled(this),
        ).count { it }

        box.addView(groupLabel("Ввод"))
        val inputCard = listCard()
        inputCard.addView(settingsRow(G.KEYBOARD, Pal.BLUE, "Клавиатура и кнопка", "Голосовая клавиатура, кнопка у поля ввода",
            if (ime) "включена" else "выключена") { showPage("keyboard") })
        inputCard.addView(UI.divider(this, t))
        inputCard.addView(settingsRow(G.WAVE, Pal.MINT, "Микрофон и отклик", "Удержание, вибрация, работа в фоне, диагностика") {
            showPage("mic")
        })
        box.addView(inputCard)

        box.addView(groupLabel("Текст и голос"))
        val textCard = listCard()
        textCard.addView(settingsRow(G.TEXT, Pal.AMBER, "Постобработка текста", "Чистка, названия, абзацы, смайлики, история",
            "$textOn из 6") { showPage("text") })
        textCard.addView(UI.divider(this, t))
        textCard.addView(settingsRow(G.CHIP, Pal.VIOLET, "Модели распознавания", "Встроенная и мультиязычная на 21 язык",
            null) { showPage("models") })
        box.addView(textCard)

        box.addView(groupLabel("Приложение"))
        val appCard = listCard()
        appCard.addView(settingsRow(G.SUN, Pal.CYAN, "Оформление", "Тема: тёмная или светлая",
            if (UI.isDark(this)) "тёмная" else "светлая") { showPage("look") })
        appCard.addView(UI.divider(this, t))
        appCard.addView(settingsRow(G.HELP, Pal.PINK, "Помощь", "Инструкция и 14 частых вопросов") {
            runCatching {
                startActivity(Intent(this, HelpActivity::class.java))
                overridePendingTransition(0, 0)
            }
        })
        appCard.addView(UI.divider(this, t))
        appCard.addView(settingsRow(G.LINK, Pal.BLUE, "Ярлык на главный экран", "быстрый переход к настройкам") {
            ShortcutHelper.add(this)
            Toast.makeText(this, "Ярлык добавлен или уже есть на главном экране", Toast.LENGTH_SHORT).show()
        })
        appCard.addView(UI.divider(this, t))
        appCard.addView(settingsRow(G.DOWNLOAD, Pal.CYAN, "Обновление приложения", "Проверить наличие новой версии", versionName()) {
            showPage("update")
        })
        appCard.addView(UI.divider(this, t))
        appCard.addView(settingsRow(G.INFO, Pal.MINT, "О приложении", "Версия ${versionName()} · GigaAM · sherpa-onnx") {
            showPage("about")
        })
        box.addView(appCard)

        box.addView(UI.text(this, "Никаких аккаунтов · всё считается на телефоне", 10f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(4))
        })
        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    // ---------------- клавиатура ----------------
    private fun buildKeyboardPage(): View {
        val scroll = page()
        val box = pageBox()
        box.addView(detailHeader("Настройки / Ввод", "Клавиатура и кнопка"))

        box.addView(groupLabel("Клавиатура GigaAM"))
        val kbCard = listCard()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.medium(this, "Голосовая клавиатура", 12.5f, t.ink))
        val (line, tv) = statusLine(t.ok)
        imeStatus = tv
        imeDot = line.getChildAt(0) as View
        col.addView(line)
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val chip = LinearLayout(this).apply {
            setPadding(dp(8), 0, dp(8), 0)
            minimumHeight = dp(24)
            background = UI.panel(this@SettingsActivity, t, 8, t.chipBg)
        }
        chip.addView(UI.mono(this, "IME", 8.5f, t.ink2))
        row.addView(chip)
        kbCard.addView(row)
        box.addView(kbCard)

        val kbButtons = buttonsRow(
            UI.button(this, "Настроить клавиатуру", t, false, null, 42) {
                runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
            } to 1f,
            UI.button(this, "Выбрать сейчас", t, true, null, 42) {
                runCatching { startActivity(Intent("android.settings.INPUT_METHOD_PICKER")) }
                    .onFailure { runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) } }
            } to 1f,
        )
        box.addView(kbButtons)

        box.addView(groupLabel("Кнопка от клавиатуры"))
        val overlayCard = listCard()
        overlayCard.addView(toggleRow(
            "Кнопка от клавиатуры",
            "работает, только когда выбрана клавиатура GigaAM",
            OverlaySettings.enabled(this),
        ) { v ->
            OverlaySettings.setEnabled(this, v)
            if (v && !CapsuleBubble.canDraw(this)) {
                runCatching {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")))
                }
            }
        })
        box.addView(overlayCard)

        box.addView(groupLabel("Кнопка у поля ввода"))
        val a11yCard = listCard()
        val a11yRow = toggleRow(
            "Кнопка у поля ввода",
            "над клавиатурой, в любом приложении",
            A11y.bubbleEnabled(this),
        ) { v ->
            A11y.setBubbleEnabled(this, v)
            if (v && !A11y.enabled(this)) {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }
            refreshStatuses()
        }
        val acol = a11yRow.getChildAt(0) as LinearLayout
        val (aline, atv) = statusLine(t.ok)
        a11yStatus = atv
        a11yDot = aline.getChildAt(0) as View
        acol.addView(aline)
        a11yCard.addView(a11yRow)
        box.addView(a11yCard)

        box.addView(buttonsRow(
            UI.button(this, "Открыть специальные возможности", t, false, null, 42) {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            } to 1f,
        ))
        box.addView(UI.text(
            this,
            "Путь: Настройки → Специальные возможности → «Голосовой ввод» → «Кнопка у поля ввода». Если система не даёт включить: «О приложении» → ⋮ → «Разрешить ограниченные настройки».",
            9.5f, t.ink3,
        ).apply {
            setPadding(dp(3), dp(9), dp(3), 0)
            setLineSpacing(0f, 1.22f)
        })
        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    // ---------------- микрофон ----------------
    private fun buildMicPage(): View {
        val scroll = page()
        val box = pageBox()
        box.addView(detailHeader("Настройки / Микрофон", "Микрофон и отклик"))

        val card = listCard()
        card.addView(toggleRow(
            "Шумоподавление",
            "шумодав и АРУ телефона. Включайте только на шумной улице — на тихой речи они съедают слова",
            AudioRecorder.sourceMode(this) == AudioRecorder.SOURCE_PROCESSED,
        ) { v ->
            AudioRecorder.setSourceMode(this, if (v) AudioRecorder.SOURCE_PROCESSED else AudioRecorder.SOURCE_RAW)
        })
        card.addView(UI.divider(this, t))
        card.addView(toggleRow(
            "Удержание для записи",
            "держите кнопку, пока говорите; отпустили — вставилось",
            dictationPrefs().getBoolean("hold_to_talk", true),
        ) { v ->
            dictationPrefs().edit().putBoolean("hold_to_talk", v).apply()
        })
        card.addView(UI.divider(this, t))
        card.addView(toggleRow(
            "Тактильный отклик",
            "короткая вибрация при переключениях, кнопках и записи",
            Haptics.enabled(this),
        ) { v -> Haptics.setEnabled(this, v) })
        card.addView(UI.divider(this, t))
        card.addView(toggleRow(
            "Работать в фоне",
            "держит приложение живым, пока Gboard открыт — кнопка появляется всегда",
            KeepAliveService.enabled(this),
        ) { v -> KeepAliveService.setEnabled(this, v) })
        box.addView(card)

        box.addView(groupLabel("Диагностика"))
        val diag = glassCard(24, 15, 14)
        diag.addView(UI.text(
            this,
            "Приложение запишет 3 секунды и покажет уровень звука и результат распознавания.",
            10.5f, t.ink3,
        ).apply { setLineSpacing(0f, 1.2f) })
        val btn = UI.button(this, "Проверить микрофон (3 с)", t, true, null, 42) { runMicTest() }
        micBtn = btn
        micLabel = btn.getChildAt(btn.childCount - 1) as TextView
        diag.addView(btn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(42),
        ).apply { topMargin = dp(11) })
        val res = TextView(this).apply {
            textSize = 10.5f
            setTextColor(t.ink2)
            background = UI.panel(this@SettingsActivity, t, 16, t.field)
            setPadding(dp(12), dp(11), dp(12), dp(11))
            setLineSpacing(0f, 1.25f)
            visibility = View.GONE
        }
        micOut = res
        diag.addView(res, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) })
        val logBtn = UI.button(this, "Журнал ошибок", t, false, null, 42) { showLogDialog() }
        diag.addView(logBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(42),
        ).apply { topMargin = dp(10) })
        box.addView(diag, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { })

        box.addView(UI.text(
            this,
            "Нормальная речь — от −45 до −25 дБ. Пик ниже −60 дБ означает, что микрофон не пишет звук: проверьте разрешение и закройте приложения, которые его занимают.",
            9.5f, t.ink3,
        ).apply {
            setPadding(dp(3), dp(10), dp(3), 0)
            setLineSpacing(0f, 1.22f)
        })
        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    // ---------------- текст ----------------
    private fun buildTextPage(): View {
        val scroll = page()
        val box = pageBox()
        box.addView(detailHeader("Настройки / Текст", "Постобработка"))

        val card = listCard()
        card.addView(toggleRow(
            "Чистка текста",
            "убирает «ээ», «ну-ну», двойные слова, поправляет тире и кавычки",
            TextPost.cleaningEnabled(this),
        ) { v -> TextPost.setCleaningEnabled(this, v) })
        card.addView(UI.divider(this, t))
        card.addView(toggleRow(
            "Английские названия",
            "Docker, GitHub, Telegram — пишутся правильно сами",
            AutoCorrect.enabled(this),
        ) { v -> AutoCorrect.setEnabled(this, v) })
        card.addView(UI.divider(this, t))
        card.addView(toggleRow(
            "Оформление",
            "заглавные, пробелы, без точки в конце",
            AsrEngine.settings(this).format,
        ) { v -> AsrEngine.update(this, reload = false) { it.putBoolean("format", v) } })
        card.addView(UI.divider(this, t))
        card.addView(toggleRow(
            "Абзацы голосом",
            "«следующий абзац», «с новой строки», «с красной строки» — переносят текст",
            TextPost.lineBreaksEnabled(this),
        ) { v -> TextPost.setLineBreaksEnabled(this, v) })
        card.addView(UI.divider(this, t))
        card.addView(toggleRow(
            "Смайлики голосом",
            "«сердечко» → ❤️, «обнимашки» → 🤗 — только в конце фразы",
            EmojiPost.enabled(this),
        ) { v -> EmojiPost.setEnabled(this, v) })
        card.addView(UI.divider(this, t))
        card.addView(toggleRow(
            "Сохранять историю",
            "последние 50 расшифровок — в разделе «История»",
            HistoryStore.enabled(this),
        ) { v -> HistoryStore.setEnabled(this, v) })
        box.addView(card)

        box.addView(UI.text(
            this,
            "Всё это работает офлайн и применяется сразу после распознавания. Выключите лишнее, если нужен «сырой» текст.",
            9.5f, t.ink3,
        ).apply {
            setPadding(dp(3), dp(10), dp(3), 0)
            setLineSpacing(0f, 1.22f)
        })
        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    // ---------------- модели ----------------
    private fun buildModelsPage(): View {
        val scroll = page()
        val box = pageBox()
        box.addView(detailHeader("Настройки / Модели", "Распознавание"))

        val boxModels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        modelsBox = boxModels
        box.addView(boxModels)

        box.addView(UI.text(
            this,
            "Мультиязычная по-русски слабее встроенной и грузится дольше — её смысл в других языках. При обрыве скачивание продолжается с того же места.",
            9.5f, t.ink3,
        ).apply {
            setPadding(dp(3), dp(10), dp(3), 0)
            setLineSpacing(0f, 1.22f)
        })
        box.addView(UI.text(this, "Сейчас выбрана: " + modelShortName(this), 9.5f, t.ink2).apply {
            setPadding(dp(3), dp(8), dp(3), 0)
        })
        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    private fun refreshModels() {
        val box = modelsBox ?: return
        val selected = ModelCatalog.selected(this)
        box.removeAllViews()
        for (spec in ModelCatalog.all()) {
            box.addView(modelCard(spec, selected), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) })
        }
    }

    private fun modelCard(spec: ModelCatalog.Spec, selected: ModelCatalog.Spec): View {
        val card = glassCard(24, 15, 14)
        val ready = ModelCatalog.isAvailable(this, spec)
        val running = !spec.builtIn && ModelDownloader.isRunning(this, spec)
        val isSelected = selected.id == spec.id

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.medium(this, spec.title, 13.5f, t.ink))
        col.addView(UI.text(this, spec.subtitle, 10.5f, t.ink3).apply { setPadding(0, dp(3), 0, 0) })
        head.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })

        val chip = LinearLayout(this).apply {
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val chipText: String
        val chipBg: Int
        val chipFg: Int
        when {
            isSelected -> { chipText = "выбрана"; chipBg = t.softAccent; chipFg = t.accent }
            running -> { chipText = "скачивается"; chipBg = t.chipBg; chipFg = t.ink2 }
            spec.builtIn -> { chipText = "встроена"; chipBg = t.chipBg; chipFg = t.ink2 }
            ready -> { chipText = "скачана"; chipBg = t.okSoft; chipFg = t.ok }
            else -> { chipText = "не скачана"; chipBg = t.track; chipFg = t.ink3 }
        }
        chip.setBackgroundColor(Color.TRANSPARENT)
        chip.background = UI.radius(this, chipBg, 9)
        chip.addView(UI.mono(this, chipText.uppercase(), 8f, chipFg))
        head.addView(chip)
        card.addView(head)

        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val langs = UI.text(this, spec.languages, 10f, t.ink3).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        meta.addView(langs, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        meta.addView(UI.mono(this, if (spec.builtIn) "~${spec.sizeMb} МБ" else "${spec.sizeMb} МБ", 9f, t.ink3))
        card.addView(meta)

        if (running) {
            val done = ModelDownloader.progress(this, spec)
            val pct = if (spec.totalBytes > 0) ((done * 100 / spec.totalBytes).toInt()).coerceIn(0, 100) else 0
            val progHead = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(11), 0, dp(6))
            }
            progHead.addView(UI.text(this, "Скачивание…", 10f, t.ink3), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            progHead.addView(UI.mono(this, "$pct%", 9f, t.ink3))
            card.addView(progHead)
            val track = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = UI.radius(this@SettingsActivity, t.track, 3)
                minimumHeight = dp(4)
            }
            if (pct > 0) {
                val bar = View(this).apply {
                    background = GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(t.accent, t.accent2),
                    ).apply { cornerRadius = dp(2).toFloat() }
                }
                track.addView(bar, LinearLayout.LayoutParams(0, dp(4), pct.toFloat()))
            }
            if (pct < 100) {
                track.addView(View(this), LinearLayout.LayoutParams(0, dp(4), (100 - pct).coerceAtLeast(1).toFloat()))
            }
            card.addView(track)
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(11), 0, 0)
        }
        fun actionButton(label: String, primary: Boolean, enabled: Boolean = true, action: () -> Unit): LinearLayout {
            val b = UI.button(this, label, t, primary, null, 36) { if (enabled) action() }
            if (!enabled) {
                b.alpha = 0.55f
                b.isClickable = false
            }
            return b
        }
        when {
            running -> {
                actions.addView(actionButton("Отменить", false) {
                    ModelDownloader.cancel(this, spec)
                    refreshModels()
                }, LinearLayout.LayoutParams(0, dp(36), 1f))
            }
            spec.builtIn || ready -> {
                if (isSelected) {
                    actions.addView(actionButton("Выбрана", false, false) {}, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                        marginEnd = dp(8)
                    })
                } else {
                    actions.addView(actionButton("Выбрать", true) {
                        AsrEngine.selectModel(this, spec)
                        Toast.makeText(this, "Модель: ${spec.title}", Toast.LENGTH_SHORT).show()
                        refreshModels()
                    }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(8) })
                }
                if (!spec.builtIn) {
                    actions.addView(actionButton("Удалить", false) {
                        ModelDownloader.clean(this, spec)
                        ModelCatalog.delete(this, spec)
                        AsrEngine.release()
                        refreshModels()
                    }, LinearLayout.LayoutParams(0, dp(36), 1f))
                }
            }
            else -> {
                val failed = ModelDownloader.failed(this, spec)
                actions.addView(actionButton(if (failed) "Повторить" else "Скачать · ${spec.sizeMb} МБ", true) {
                    val free = ModelDownloader.freeSpaceMb(this)
                    if (free < spec.sizeMb + 100) {
                        Toast.makeText(this, "Мало места: свободно $free МБ", Toast.LENGTH_LONG).show()
                    } else {
                        ModelDownloader.start(this, spec)
                        ui.removeCallbacks(poller)
                        ui.post(poller)
                        refreshModels()
                    }
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(36),
                ))
                if (failed) {
                    val err = ModelDownloader.lastError(this, spec)
                    card.addView(UI.text(this, if (err.isEmpty()) "Скачивание прервалось" else "Ошибка: $err", 10f, t.danger).apply {
                        setPadding(0, dp(7), 0, 0)
                    })
                }
            }
        }
        card.addView(actions)
        return card
    }

    // ---------------- оформление ----------------
    private fun buildLookPage(): View {
        val scroll = page()
        val box = pageBox()
        box.addView(detailHeader("Настройки / Вид", "Оформление"))

        val card = listCard()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.medium(this, "Тема", 12.5f, t.ink))
        col.addView(UI.text(this, "Тёмная или светлая", 10.5f, t.ink3).apply { setPadding(0, dp(3), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = UI.radius(this@SettingsActivity, t.track, 11)
        }
        val dark = UI.isDark(this)
        fun segBtn(label: String, active: Boolean, darkChoice: Boolean): TextView = TextView(this).apply {
            text = label
            textSize = 10.5f
            typeface = Typeface.create("sans-serif-medium", if (active) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (active) t.ink else t.ink3)
            gravity = Gravity.CENTER
            setPadding(dp(11), dp(7), dp(11), dp(7))
            if (active) {
                background = UI.radius(this@SettingsActivity, if (t.dark) t.glass2 else Color.WHITE, 9,
                    if (t.dark) t.chipBrd else null)
            }
            isClickable = true
            setOnClickListener {
                Haptics.tap(this@SettingsActivity)
                if (UI.isDark(this@SettingsActivity) == darkChoice) return@setOnClickListener
                openAfterRecreate = "look"
                UI.setDark(this@SettingsActivity, darkChoice)
                UI.applyTheme(this@SettingsActivity)
            }
        }
        seg.addView(segBtn("Тёмная", dark, true))
        seg.addView(segBtn("Светлая", !dark, false))
        row.addView(seg)
        card.addView(row)
        box.addView(card)

        val palette = glassCard(24, 16, 15)
        palette.addView(UI.eyebrow(this, "Палитра Liquid Glass", t.ink3))
        val sw = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(11), 0, 0)
        }
        fun swatch(color: Int, label: String) {
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(5), dp(11), dp(5))
                background = UI.panel(this@SettingsActivity, t, 14, t.chipBg)
            }
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(1), t.chipBrd)
                }
            }
            pill.addView(dot, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(7) })
            pill.addView(UI.mono(this, label, 9f, t.ink2))
            sw.addView(pill, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(6) })
        }
        swatch(Color.parseColor("#070B16"), "Глубина")
        swatch(Color.parseColor("#A9C1FF"), "Иней")
        swatch(Color.parseColor("#7EE0D2"), "Мята")
        palette.addView(sw)
        palette.addView(UI.text(this, "Тёмная тема — основная: приглушённый синий фон, полупрозрачные панели, акценты только на действиях.", 10f, t.ink3).apply {
            setPadding(0, dp(11), 0, 0)
            setLineSpacing(0f, 1.22f)
        })
        box.addView(palette, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) })

        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    // ---------------- обновление приложения ----------------
    private fun buildUpdatePage(): View {
        val scroll = page()
        val box = pageBox()
        box.addView(detailHeader("Настройки / Система", "Обновление приложения"))

        val hero = glassCard(24, 15, 16)
        hero.addView(UI.medium(this, "Голосовой ввод", 15f, t.ink))
        hero.addView(UI.text(this, "Установлена версия ${versionName()}", 11f, t.ink3).apply {
            setPadding(0, dp(4), 0, 0)
        })
        val status = UI.text(this, "", 10.5f, t.ink2).apply {
            setPadding(0, dp(10), 0, 0)
            setLineSpacing(0f, 1.22f)
        }
        updateStatusTv = status
        hero.addView(status)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        updateProgress = bar
        hero.addView(bar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) })
        box.addView(hero)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun addBtn(btn: LinearLayout) {
            actions.addView(btn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44),
            ).apply { topMargin = dp(8) })
        }

        val check = UI.button(this, "Проверить обновление", t, true, G.DOWNLOAD, 44) {
            UpdateManager.check(this)
            refreshUpdate()
        }
        updateBtnCheck = check
        addBtn(check)

        val download = UI.button(this, "Обновить", t, true, G.DOWNLOAD, 44) {
            when (val st = UpdateManager.state) {
                is UpdateManager.State.Available -> UpdateManager.download(this, st.info)
                is UpdateManager.State.Failed -> st.info?.let { UpdateManager.download(this, it) }
                else -> {}
            }
            refreshUpdate()
        }
        updateBtnDownload = download
        addBtn(download)

        val cancel = UI.button(this, "Отменить загрузку", t, false, null, 44) {
            UpdateManager.cancel(this)
            refreshUpdate()
        }
        updateBtnCancel = cancel
        addBtn(cancel)

        val install = UI.button(this, "Установить обновление", t, true, G.DOWNLOAD, 44) {
            (UpdateManager.state as? UpdateManager.State.Ready)?.let { UpdateManager.install(this, it.info) }
            refreshUpdate()
        }
        updateBtnInstall = install
        addBtn(install)

        box.addView(actions)
        box.addView(UI.text(
            this,
            "Приложение проверяет обновления на сервере vvodgolosa.ru при запуске и по кнопке. Загрузка идёт с проверкой контрольной суммы, затем открывается системный установщик Android.",
            9.5f, t.ink3,
        ).apply {
            setPadding(dp(3), dp(10), dp(3), 0)
            setLineSpacing(0f, 1.22f)
        })

        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        if (UpdateManager.state is UpdateManager.State.Idle) UpdateManager.check(this)
        return scroll
    }

    private fun setUpdateButtonVisible(btn: LinearLayout?, visible: Boolean) {
        btn?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun refreshUpdate() {
        val status = updateStatusTv ?: return
        val bar = updateProgress
        val st = UpdateManager.state
        setUpdateButtonVisible(updateBtnCheck, false)
        setUpdateButtonVisible(updateBtnDownload, false)
        setUpdateButtonVisible(updateBtnCancel, false)
        setUpdateButtonVisible(updateBtnInstall, false)
        bar?.visibility = View.GONE
        when (st) {
            is UpdateManager.State.Idle -> {
                status.text = "Нажмите «Проверить обновление», чтобы узнать о новой версии."
                status.setTextColor(t.ink2)
                setUpdateButtonVisible(updateBtnCheck, true)
            }
            is UpdateManager.State.Checking -> {
                status.text = "Проверяю наличие обновлений…"
                status.setTextColor(t.ink2)
            }
            is UpdateManager.State.UpToDate -> {
                status.text = "У вас последняя версия (${st.latest?.versionName ?: versionName()})."
                status.setTextColor(t.ok)
                setUpdateButtonVisible(updateBtnCheck, true)
            }
            is UpdateManager.State.Available -> {
                status.text = buildString {
                    append("Доступна версия ").append(st.info.versionName).append(".")
                    if (st.info.size > 0) append(" Размер: ").append(UpdateManager.sizeMb(st.info.size)).append(".")
                    if (st.info.notes.isNotBlank()) append("\n").append(st.info.notes)
                }
                status.setTextColor(t.ink)
                setUpdateButtonVisible(updateBtnCheck, true)
                setUpdateButtonVisible(updateBtnDownload, true)
                (updateBtnDownload?.getChildAt(updateBtnDownload!!.childCount - 1) as? TextView)?.text =
                    if (st.info.size > 0) "Скачать и установить · ${UpdateManager.sizeMb(st.info.size)}" else "Скачать и установить"
            }
            is UpdateManager.State.Downloading -> {
                val total = if (st.total > 0) st.total else 1L
                val pct = (st.done * 100L / total).toInt().coerceIn(0, 100)
                status.text = "Загрузка версии ${st.info.versionName}: $pct% · " +
                    UpdateManager.sizeMb(st.done) + (if (st.total > 0) " из ${UpdateManager.sizeMb(st.total)}" else "")
                status.setTextColor(t.ink)
                bar?.visibility = View.VISIBLE
                bar?.progress = pct
                setUpdateButtonVisible(updateBtnCancel, true)
            }
            is UpdateManager.State.Ready -> {
                status.text = "Версия ${st.info.versionName} загружена и проверена. Нажмите «Установить обновление»."
                status.setTextColor(t.ok)
                setUpdateButtonVisible(updateBtnInstall, true)
            }
            is UpdateManager.State.Failed -> {
                status.text = st.message
                status.setTextColor(t.danger)
                setUpdateButtonVisible(updateBtnCheck, true)
                if (st.info != null) {
                    setUpdateButtonVisible(updateBtnDownload, true)
                    (updateBtnDownload?.getChildAt(updateBtnDownload!!.childCount - 1) as? TextView)?.text = "Повторить загрузку"
                }
            }
        }
    }

    // ---------------- о приложении ----------------
    private fun buildAboutPage(): View {
        val scroll = page()
        val box = pageBox()
        box.addView(detailHeader("Настройки / Система", "О приложении"))

        val hero = glassCard(26, 18, 22)
        hero.gravity = Gravity.CENTER_HORIZONTAL
        val mark = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR, intArrayOf(t.gradStart, t.gradEnd),
            ).apply { cornerRadius = dp(18).toFloat() }
            elevation = dp(4).toFloat()
        }
        val wg = GlyphView(this, G.WAVE).apply { tint = t.gradInk }
        mark.addView(wg, FrameLayout.LayoutParams(dp(28), dp(28)).apply { gravity = Gravity.CENTER })
        hero.addView(mark, LinearLayout.LayoutParams(dp(58), dp(58)).apply { bottomMargin = dp(12) })
        hero.addView(UI.medium(this, "Голосовой ввод", 17f, t.ink).apply { gravity = Gravity.CENTER })
        hero.addView(UI.text(this, "Версия ${versionName()} · вариант дизайна «Liquid Glass»", 11f, t.ink3).apply {
            setPadding(0, dp(6), 0, 0)
            gravity = Gravity.CENTER
        })
        box.addView(hero)

        val info = listCard()
        fun infoRow(title: String, value: String, last: Boolean = false) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(12), 0, dp(12))
            }
            col.addView(UI.medium(this, title, 12.5f, t.ink))
            col.addView(UI.text(this, value, 10.5f, t.ink3).apply {
                setPadding(0, dp(3), 0, 0)
                setLineSpacing(0f, 1.2f)
            })
            info.addView(col)
            if (!last) info.addView(UI.divider(this, t))
        }
        infoRow("Распознавание", "GigaAM v4 встроена · Multilingual v2 скачивается")
        infoRow("Движок", "sherpa-onnx · ONNX Runtime на CPU")
        infoRow("Интернет и аккаунты", "не нужны · всё считается на телефоне")
        infoRow("Лицензии", "GigaAM — MIT · sherpa-onnx — Apache 2.0 · Silero VAD — MIT", last = true)
        box.addView(info, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) })

        box.addView(buttonsRow(
            UI.button(this, "Ярлык на главный экран", t, false, G.LINK, 42) {
                ShortcutHelper.add(this)
                Toast.makeText(this, "Ярлык добавлен или уже есть на главном экране", Toast.LENGTH_SHORT).show()
            } to 1f,
        ))
        box.addView(UI.text(this, "Быстрый переход к настройкам, чтобы включить «поверх всех приложений».", 9.5f, t.ink3).apply {
            setPadding(dp(3), dp(9), dp(3), 0)
            setLineSpacing(0f, 1.22f)
        })
        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    private fun showLogDialog() {
        val text = (AppLog.deviceInfo(this) + "\n\n" + AppLog.read(this)).takeLast(60000)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(4))
        }
        val tv = UI.mono(this, text, 9.5f, t.ink2).apply {
            setTextIsSelectable(true)
            setLineSpacing(0f, 1.25f)
        }
        val scroll = ScrollView(this).apply { addView(tv) }
        box.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(300),
        ))
        AlertDialog.Builder(this)
            .setTitle("Журнал ошибок")
            .setView(box)
            .setPositiveButton("Скопировать") { _, _ ->
                AppLog.copyToClipboard(this, text)
                Toast.makeText(this, "Журнал скопирован в буфер обмена", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Очистить") { _, _ ->
                AppLog.clear(this)
                Toast.makeText(this, "Журнал очищен", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    // ---------------- статусы ----------------
    private fun refreshStatuses() {
        val ime = imeEnabled()
        imeStatus?.let {
            it.text = if (ime) "включена в системе" else "в системе пока не включена"
            it.setTextColor(if (ime) t.ok else t.ink3)
        }
        imeDot?.background = circleDrawable(if (ime) t.ok else t.ink3)
        val a11y = A11y.enabled(this)
        a11yStatus?.let {
            it.text = if (a11y) "включена — кнопка появляется у поля в любом приложении"
            else "выключена — включите в специальных возможностях"
            it.setTextColor(if (a11y) t.ok else t.ink3)
        }
        a11yDot?.background = circleDrawable(if (a11y) t.ok else t.ink3)
    }

    // ---------------- диагностика ----------------
    private fun runMicTest() {
        if (micBusy) return
        micBusy = true
        val out = micOut ?: return
        out.visibility = View.VISIBLE
        out.text = "Записываю 3 секунды — говорите…"
        micBtn?.alpha = 0.6f
        micBtn?.isClickable = false
        micLabel?.text = "Слушаю…"
        val rec = AudioRecorder(applicationContext)
        try {
            rec.start()
        } catch (e: Throwable) {
            out.text = "Микрофон недоступен: ${e.message}"
            micBusy = false
            micBtn?.alpha = 1f
            micBtn?.isClickable = true
            micLabel?.text = "Проверить микрофон (3 с)"
            return
        }
        ui.postDelayed({
            runCatching {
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
                        micOut?.let { tv ->
                            tv.visibility = View.VISIBLE
                            tv.text = "Пик: %.0f дБ · средний: %.0f дБ · %.1f с\nМодель: %s\nРаспознано: %s".format(
                                peak,
                                rmsDb,
                                samples.size / 16000f,
                                model,
                                if (text.isBlank()) "ничего (тишина или шум)" else "«$text»",
                            )
                        }
                        micLabel?.text = "Проверить ещё раз"
                        micBtn?.alpha = 1f
                        micBtn?.isClickable = true
                        micBusy = false
                    }
                }
            }.onFailure {
                micBusy = false
                micBtn?.alpha = 1f
                micBtn?.isClickable = true
            }
        }, 3000)
    }

    override fun onResume() {
        super.onResume()
        if (!::t.isInitialized) return
        if (UI.isDark(this) != t.dark) {
            recreate()
            return
        }
        if (pageKey == "root") showPage("root", false, slide = false)
        else refreshStatuses()
        if (pageKey == "models") {
            refreshModels()
            ui.removeCallbacks(poller)
            ui.post(poller)
        }
        if (pageKey == "update") {
            refreshUpdate()
            ui.removeCallbacks(poller)
            ui.post(poller)
        }
        val prompt = updatePrompt ?: UpdatePrompt(this).also { updatePrompt = it }
        UpdateManager.onChange = {
            prompt.sync()
            refreshUpdate()
        }
        prompt.sync()
        UpdateManager.resumeInstallIfNeeded(this)
    }

    override fun onPause() {
        super.onPause()
        UpdateManager.onChange = null
        ui.removeCallbacks(poller)
    }

    override fun onDestroy() {
        runCatching { micWorker.shutdownNow() }
        super.onDestroy()
    }
}
