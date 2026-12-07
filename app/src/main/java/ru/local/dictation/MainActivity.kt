package ru.local.dictation

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Environment
import java.io.File
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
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
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TAB = "tab"
    }

    private lateinit var t: UI.Th
    private lateinit var backdrop: FrameLayout
    private lateinit var glassRoot: FrameLayout
    private lateinit var onboarding: Onboarding
    private lateinit var nav: BottomNav
    private val panels = LinkedHashMap<BottomNav.Section, View>()
    private var section = BottomNav.Section.HOME

    private lateinit var homeBox: LinearLayout
    private lateinit var out: EditText
    private lateinit var bars: UI.Bars
    private lateinit var capsule: UI.RecordCapsule
    private lateinit var status: TextView
    private lateinit var metrics: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var recorder: AudioRecorder? = null
    private var busy = false
    private var recStart = 0L

    private fun dp(v: Int): Int = UI.dp(this, v)

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = UI.th(this)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        if (!t.dark) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        window.decorView.systemUiVisibility = flags
        buildUi()
        if (KeepAliveService.enabled(this)) runCatching { KeepAliveService.start(this) }
        warmUp()
        show(tabFromIntent(intent))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41) onboarding.onPermissionResult()
    }
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) show(tabFromIntent(intent))
    }

    private fun tabFromIntent(intent: Intent?): BottomNav.Section {
        val name = intent?.getStringExtra(EXTRA_TAB) ?: return section
        return runCatching { BottomNav.Section.valueOf(name) }.getOrDefault(section)
    }

    // ---------------- каркас ----------------
    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), statusBarHeight() + dp(6), dp(16), 0)
            clipChildren = false
            clipToPadding = false
        }

        backdrop = FrameLayout(this)
        root.addView(backdrop, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val home = page()
        homeBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, navReserve())
        }
        home.addView(homeBox, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        panels[BottomNav.Section.HOME] = home
        onboarding = buildOnboarding()

        val help = page()
        help.addView(buildHelp(), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        panels[BottomNav.Section.HELP] = help

        panels[BottomNav.Section.TEST] = buildTestPanel()

        panels.forEach { (_, v) ->
            v.visibility = View.GONE
            backdrop.addView(v, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }

        glassRoot = UI.root(this, root)
        nav = BottomNav(this, t, section, { glassRoot }) { picked -> show(picked) }
        val shell = FrameLayout(this)
        shell.addView(glassRoot, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        shell.addView(nav, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            leftMargin = dp(12)
            rightMargin = dp(12)
            bottomMargin = dp(10) + navBarHeight()
            gravity = Gravity.BOTTOM
        })
        shell.addView(onboarding, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        setContentView(shell)
        ui.post { maybeOnboard() }
    }

    private fun buildOnboarding(): Onboarding = Onboarding(this, t) { nav.refresh() }

    /** Обучение новичка — один раз, до первого входа на главный экран. */
    private fun maybeOnboard() {
        if (!Onboarding.pending(this)) return
        onboarding.show {
            Onboarding.markDone(this)
            ui.postDelayed({ nav.refresh() }, 120)
        }
    }

    /** Страница-прокрутка без полосы прокрутки: содержимое уходит под плавающее меню. */
    private fun page(): ScrollView = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
        setPadding(0, 0, 0, 0)
    }

    private fun navReserve(): Int = dp(84) + navBarHeight()

    private fun show(target: BottomNav.Section) {
        if (target == BottomNav.Section.SETTINGS) {
            openSettings()
            return
        }
        if (target == section && panels[target]?.visibility == View.VISIBLE) return
        val from = section
        val old = panels[from]
        if (target == BottomNav.Section.HOME) fillHome()
        section = target
        val next = panels[target] ?: return
        val direction = if (target.ordinal >= from.ordinal) 1 else -1

        next.animate().cancel()
        next.visibility = View.VISIBLE
        next.alpha = 0f
        next.translationX = direction * dp(32).toFloat()
        next.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(240)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()

        if (old != null && old !== next) {
            old.animate().cancel()
            old.animate()
                .alpha(0f)
                .translationX(-direction * dp(20).toFloat())
                .setDuration(180)
                .withEndAction {
                    old.visibility = View.GONE
                    old.alpha = 1f
                    old.translationX = 0f
                }
                .start()
        }
        nav.setActive(target, false)
        nav.refresh()
    }

    /** Настройки — отдельный экран: открываем без стандартной анимации перехода. */
    private fun openSettings() {
        nav.setActive(section, false)
        startActivity(Intent(this, SettingsActivity::class.java))
        overridePendingTransition(0, 0)
    }
    override fun onBackPressed() {
        if (section != BottomNav.Section.HOME) {
            show(BottomNav.Section.HOME)
            return
        }
        super.onBackPressed()
    }

    // ---------------- главная ----------------
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(13), dp(14), dp(13))
        background = UI.panel(this@MainActivity, t, 18, t.card)
        elevation = dp(2).toFloat()
    }

    /** Включена ли наша клавиатура в системе. */
    private fun imeEnabled(): Boolean = runCatching {
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.enabledInputMethodList?.any { it.packageName == packageName } ?: false
    }.getOrDefault(false)

    private fun fillHome() {
        homeBox.removeAllViews()

        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val a11y = A11y.enabled(this)
        val overlay = Settings.canDrawOverlays(this)
        val ime = imeEnabled()
        val done = listOf(mic, a11y, overlay, ime).count { it }

        // шапка
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(10))
        }
        head.addView(UI.text(this, "Голосовой ввод", 10.5f, t.ink3).apply { letterSpacing = 0.14f })
        head.addView(UI.text(
            this,
            if (done == 4) "Готово к работе" else "Почти всё готово",
            22f, t.ink, true,
        ).apply { setPadding(0, dp(3), 0, dp(7)) })
        head.addView(statusChip())
        homeBox.addView(head)

        // чек-лист
        val setup = card()
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(UI.text(this, "Включите четыре вещи", 13f, t.ink, true))
        titles.addView(UI.text(this, "Без них кнопка не появится над клавиатурой", 10.5f, t.ink3).apply {
            setPadding(0, dp(2), 0, 0)
        })
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(RingView(this, t, done, 4), LinearLayout.LayoutParams(dp(46), dp(46)))
        setup.addView(top)

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        list.addView(stepRow(
            done = mic,
            title = "Микрофон",
            subtitle = if (mic) "разрешён приложению" else "нужно разрешить доступ к микрофону",
            action = if (mic) null else "Разрешить",
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        })
        list.addView(stepRow(
            done = a11y,
            title = "Специальные возможности",
            subtitle = if (a11y) "кнопка появляется у клавиатуры" else "без них кнопки у клавиатуры не будет",
            action = if (a11y) null else "Открыть",
        ) {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        list.addView(stepRow(
            done = overlay,
            title = "Поверх других приложений",
            subtitle = if (overlay) "кнопка видна над любой клавиатурой" else "чтобы кнопка микрофона была видна над любой клавиатурой",
            action = if (overlay) null else "Разрешить",
        ) {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        })
        list.addView(stepRow(
            done = ime,
            title = "Голосовая клавиатура",
            subtitle = if (ime) "выбрана в системе — есть как отдельный язык"
            else "чтобы писать голосом прямо с клавиатуры",
            action = if (ime) null else "Включить",
        ) {
            runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        })
        setup.addView(list)
        homeBox.addView(setup, blockParams())

        // статистика
        homeBox.addView(statsCard(), blockParams())

        // примеры
        homeBox.addView(UI.sectionLabel(this, "Где это экономит время", t))
        homeBox.addView(exampleCard(
            "Ответ в Telegram",
            "«скинул макет, посмотри до вечера»",
            "2 секунды вместо 20",
        ), blockParams())
        homeBox.addView(exampleCard(
            "Заметка на ходу",
            "«купить фильтр, позвонить в сервис»",
            "руки заняты — говорите",
        ), blockParams())

        // история
        val histRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(4))
        }
        histRow.addView(UI.chip(this, "История", t) { showHistory() },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        histRow.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
        histRow.addView(UI.chip(this, "Тест голоса", t) { show(BottomNav.Section.TEST) },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        homeBox.addView(histRow)
        homeBox.addView(helpBanner(), blockParams())

        homeBox.addView(UI.text(this, footerText(), 10f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(4))
        })
    }

    private fun blockParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = dp(10) }

    private fun statusChip(): TextView {
        val loaded = AsrEngine.isLoaded()
        return UI.text(
            this,
            if (loaded) "●  Офлайн · модель загружена" else "○  Модель загружается…",
            10.5f,
            if (loaded) Color.parseColor("#5BD49A") else t.ink3,
        ).apply {
            background = UI.radius(this@MainActivity, t.glass, 12, t.stroke)
            setPadding(dp(11), dp(5), dp(11), dp(5))
        }
    }

    private fun stepRow(done: Boolean, title: String, subtitle: String, action: String?, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(UI.text(this, if (done) "✓" else "!", 10f,
            if (done) Color.parseColor("#5BD49A") else Color.parseColor("#F0B15C"), true).apply {
            gravity = Gravity.CENTER
            background = UI.radius(
                this@MainActivity,
                if (done) Color.parseColor("#245BD49A") else Color.parseColor("#24F0B15C"),
                10,
                if (done) Color.parseColor("#665BD49A") else Color.parseColor("#66F0B15C"),
            )
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) }
        })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.text(this, title, 12f, t.ink, true))
        col.addView(UI.text(this, subtitle, 10f, t.ink3).apply { setPadding(0, dp(2), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) {
            val b = UI.chip(this, action, t, onClick)
            b.textSize = 11f
            row.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply {
                marginStart = dp(8)
            })
        }
        return row
    }

    private fun statsCard(): LinearLayout {
        val box = card()
        val s = Stats.snapshot(this)
        box.addView(UI.text(this, "Вы говорите быстрее, чем печатаете", 13f, t.ink, true))

        if (!s.hasData) {
            box.addView(UI.text(
                this,
                "Пока нет данных — надиктуйте первую фразу, и здесь появятся цифры.",
                10.5f, t.ink3,
            ).apply { setPadding(0, dp(3), 0, dp(9)) })
            box.addView(UI.chip(this, "Попробовать", t) { show(BottomNav.Section.TEST) },
                LinearLayout.LayoutParams(dp(150), dp(40)))
            return box
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(7), 0, 0)
        }
        row.addView(metric(s.wpm.toString(), "слова в минуту"))
        row.addView(UI.text(this, "  против  ", 10f, t.ink3).apply {
            setPadding(dp(8), 0, dp(8), dp(16))
        })
        row.addView(metric(Stats.TYPING_WPM.toString(), "на клавиатуре"))
        box.addView(row)

        box.addView(weekBars(s.week), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46),
        ).apply { topMargin = dp(10) })

        val foot = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        foot.addView(UI.text(this, "За неделю: ≈ ${minutes(s.savedMs)} мин", 10f, t.ink3).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        foot.addView(UI.text(this, "${s.dictations} диктовок", 10f, t.ink3))
        box.addView(foot)
        return box
    }

    private fun metric(value: String, label: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(UI.text(this@MainActivity, value, 26f, t.ink, true))
        addView(UI.text(this@MainActivity, label, 9.5f, t.ink3).apply { setPadding(0, dp(3), 0, 0) })
    }

    private fun weekBars(week: IntArray): LinearLayout {
        val max = (week.maxOrNull() ?: 0).coerceAtLeast(1)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        for (value in week) {
            val h = (dp(46) * value.toFloat() / max).roundToInt().coerceAtLeast(dp(4))
            val bar = View(this).apply {
                background = UI.gradient(
                    this@MainActivity, 5,
                    if (value == max && value > 0) intArrayOf(t.accent, Color.parseColor("#59C9F5"))
                    else intArrayOf(Color.parseColor("#8B7BFF"), Color.parseColor("#B46BD8")),
                )
            }
            row.addView(bar, LinearLayout.LayoutParams(0, h, 1f).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            })
        }
        return row
    }

    private fun exampleCard(title: String, quote: String, note: String): LinearLayout {
        val box = card()
        box.addView(UI.text(this, title, 12f, t.ink, true))
        box.addView(UI.text(this, quote, 10.5f, t.ink2).apply {
            setPadding(0, dp(3), 0, 0)
            setTypeface(typeface, Typeface.ITALIC)
        })
        box.addView(UI.text(this, note, 10f, t.ink3).apply { setPadding(0, dp(3), 0, 0) })
        return box
    }

    private fun footerText(): String {
        val model = ModelCatalog.selected(this)
        return (if (model.builtIn) "GigaAM v4" else "GigaAM Multilingual") + " · всё работает офлайн"
    }

    private fun minutes(ms: Long): Int = (ms / 60000L).toInt()

    // ---------------- история ----------------
    private fun showHistory() {
        val items = HistoryStore.all(this)
        if (items.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("История")
                .setMessage("Пока пусто. Надиктуйте что-нибудь — расшифровки появятся здесь.")
                .setPositiveButton("Понятно", null)
                .show()
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
        }
        val fmt = SimpleDateFormat("d MMM, HH:mm", Locale("ru", "RU"))
        items.forEach { e ->
            box.addView(UI.text(this, fmt.format(Date(e.time)), 9f, t.ink3))
            box.addView(UI.text(this, e.text, 12.5f, t.ink2).apply {
                setPadding(0, dp(2), 0, 0)
                isClickable = true
                setOnClickListener {
                    copyText(e.text)
                    Haptics.tap(this@MainActivity)
                }
            })
            box.addView(View(this).apply { setBackgroundColor(t.stroke) }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1,
            ).apply { topMargin = dp(8); bottomMargin = dp(8) })
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        scroll.addView(box)
        AlertDialog.Builder(this)
            .setTitle("Последние диктовки")
            .setView(scroll)
            .setPositiveButton("Закрыть", null)
            .setNegativeButton("Очистить") { _, _ -> HistoryStore.clear(this) }
            .show()
    }

    // ---------------- помощь ----------------
    private fun buildHelp(): View = HelpScreen.build(this, t)

    private fun helpBanner(): View {
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = UI.panel(this@MainActivity, t, 18, t.card)
            elevation = dp(2).toFloat()
            isClickable = true
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.text(this, "Помощь", 13f, t.ink, true))
        col.addView(UI.text(this, "Анимированная инструкция и частые вопросы", 10.5f, t.ink3).apply {
            setPadding(0, dp(2), 0, 0)
        })
        banner.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        banner.addView(UI.text(this, "›", 20f, t.ink3).apply { gravity = Gravity.CENTER })
        banner.setOnClickListener {
            Haptics.tap(this)
            show(BottomNav.Section.HELP)
        }
        return banner
    }

    // ---------------- тест ----------------
    private fun buildTestPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, navReserve())
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(4))
        }
        head.addView(UI.text(this, "Тест", 10.5f, t.ink3).apply { letterSpacing = 0.14f })
        head.addView(UI.text(this, "Проверьте микрофон", 22f, t.ink, true).apply {
            setPadding(0, dp(3), 0, dp(2))
        })
        panel.addView(head)
        panel.addView(UI.text(this, "Скажите фразу ниже и посмотрите скорость.", 11f, t.ink3).apply {
            setPadding(0, 0, 0, dp(2))
        })
        panel.addView(UI.text(this, "«Добрый день! Подтверждаю встречу в четверг в одиннадцать.»", 11f, t.ink3))

        out = EditText(this).apply {
            setTextColor(t.ink)
            textSize = 15.5f
            hint = "Здесь появится распознанный текст — его можно править вручную."
            setHintTextColor(t.ink3)
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(18), dp(14), dp(18), dp(16))
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setTextIsSelectable(true)
            setLineSpacing(dp(5).toFloat(), 1f)
            minLines = 3
        }
        val fieldFrame = FrameLayout(this).apply {
            background = UI.panel(this@MainActivity, t, 28, t.field)
            elevation = dp(4).toFloat()
        }
        fieldFrame.addView(out, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ).apply { topMargin = dp(34) })
        fieldFrame.addView(UI.text(this, "РАСПОЗНАНО · можно править", 10.5f, t.ink3).apply {
            letterSpacing = 0.06f
            setPadding(dp(20), dp(14), 0, 0)
        })
        panel.addView(fieldFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ).apply { topMargin = dp(12) })

        bars = UI.Bars(this, 21, t).apply {
            background = UI.panel(this@MainActivity, t, 18, t.glass)
            elevation = dp(3).toFloat()
        }
        panel.addView(bars, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply {
            topMargin = dp(12)
        })

        capsule = UI.RecordCapsule(this, t).apply { onRecord = { toggleRecording() } }
        panel.addView(capsule, LinearLayout.LayoutParams(dp(220), dp(58)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(14)
        })

        status = UI.text(this, "", 10.5f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
            visibility = View.GONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    visibility = if (s.isNullOrBlank()) View.GONE else View.VISIBLE
                }
            })
        }
        panel.addView(status)

        metrics = UI.text(this, "", 11f, t.accent, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
            visibility = View.GONE
        }
        panel.addView(metrics)

        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        tools.addView(UI.chip(this, "Очистить", t) { out.setText("") },
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        tools.addView(UI.chip(this, "Скопировать", t) { copyOut() },
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        tools.addView(UI.chip(this, "Файл записи", t) { saveRecordingFile() },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        panel.addView(tools)
        return panel
    }

    // ---------------- запись ----------------
    private fun warmUp() {
        capsule.isEnabled = false
        worker.execute {
            val ok = runCatching { AsrEngine.recognizer(applicationContext) }.isSuccess
            ui.post {
                capsule.isEnabled = true
                if (!ok) status.text = "Не удалось загрузить модель — посмотрите лог приложения."
            }
        }
    }

    private fun toggleRecording() {
        if (busy) return
        val rec = recorder
        if (rec == null) startRecording() else stopAndTranscribe(rec)
    }

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        val rec = AudioRecorder(applicationContext)
        try {
            rec.start()
        } catch (e: Throwable) {
            status.text = "Не удалось включить микрофон: ${e.message}"
            return
        }
        recorder = rec
        recStart = System.currentTimeMillis()
        capsule.setRecording(true)
        bars.active = true
        bars.attachDriver { ((rec.currentDbLevel + 55f) / 45f).coerceIn(0f, 1f) }
        metrics.visibility = View.GONE
        status.text = "Слушаю…"
        ui.post(levelTicker)
    }

    private val levelTicker = object : Runnable {
        override fun run() {
            if (recorder == null) return
            capsule.setElapsed(System.currentTimeMillis() - recStart)
            ui.postDelayed(this, 250)
        }
    }

    private fun stopAndTranscribe(rec: AudioRecorder) {
        busy = true
        capsule.isEnabled = false
        capsule.setRecording(false)
        bars.active = false
        bars.attachDriver(null)
        status.text = "Распознаю на телефоне…"
        ui.removeCallbacks(levelTicker)
        worker.execute {
            val peak = rec.peakDbLevel
            val samples = rec.stop()
            recorder = null
            if (samples.size < 4000) {
                ui.post { status.text = "Слишком короткая запись"; resetUI() }
                busy = false
                return@execute
            }
            if (peak < -75f) {
                ui.post { status.text = "Микрофон молчит — возможно, его заняло другое приложение"; resetUI() }
                busy = false
                return@execute
            }
            TextPost.saveRecording(applicationContext, samples, 16000)
            val result = runCatching { Transcriber.transcribe(applicationContext, samples) }
            ui.post {
                result.onSuccess { r ->
                    if (r.text.isNotEmpty()) {
                        out.setText(r.text)
                        out.setSelection(out.text.length)
                        HistoryStore.add(applicationContext, r.text)
                        Stats.record(applicationContext, r.text, r.audioMs)
                        showMetrics(r)
                        Haptics.success(this)
                        status.text = ""
                    } else {
                        status.text = "Не расслышал — было %.1f с речи".format(r.audioMs / 1000f)
                    }
                }.onFailure { e -> status.text = "Ошибка распознавания: ${e.message}" }
                resetUI()
                busy = false
            }
        }
    }

    private fun showMetrics(r: Transcriber.Result) {
        val words = r.text.split(Regex("\\s+")).count { it.any { ch -> ch.isLetterOrDigit() } }
        val seconds = r.audioMs / 1000f
        if (words <= 0 || seconds < 0.4f) {
            metrics.visibility = View.GONE
            return
        }
        val wpm = (words / seconds * 60).roundToInt()
        val faster = (wpm.toFloat() / Stats.TYPING_WPM).coerceAtLeast(1f)
        metrics.text = "%d слов/мин · в %.1f раза быстрее клавиатуры".format(wpm, faster)
        if (Transcriber.lastInfo.isNotEmpty()) status.text = Transcriber.lastInfo
        metrics.visibility = View.VISIBLE
    }

    /** Кладёт последнюю запись в папку Music приложения, чтобы её можно было послушать и прислать. */
    private fun saveRecordingFile() {
        val src = TextPost.wavFile(this)
        if (!src.exists()) {
            status.text = "Сначала запишите фразу"
            return
        }
        val dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: filesDir
        dir.mkdirs()
        val name = "dictation-" + SimpleDateFormat("HH-mm-ss", Locale.US).format(Date()) + ".wav"
        val dst = File(dir, name)
        runCatching { src.copyTo(dst, overwrite = true) }
            .onSuccess {
                Haptics.success(this)
                status.text = "Запись: ${dst.absolutePath}"
            }
            .onFailure { status.text = "Не удалось сохранить: ${it.message}" }
    }

    private fun resetUI() {
        capsule.isEnabled = true
        capsule.setRecording(false)
        bars.active = false
        bars.attachDriver(null)
    }

    private fun copyOut() = copyText(out.text.toString())

    private fun copyText(text: String) {
        val clip = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clip.setPrimaryClip(ClipData.newPlainText("text", text))
        status.text = if (text.isBlank()) "Нечего копировать" else "Скопировано — вставьте в любое поле"
        if (text.isNotBlank()) {
            Haptics.success(this)
            ui.postDelayed({ if (status.text == "Скопировано — вставьте в любое поле") status.text = "" }, 1800)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::t.isInitialized && UI.isDark(this) != t.dark) {
            recreate()
            return
        }
        if (section == BottomNav.Section.HOME) fillHome()
        nav.setActive(section, false)
    }

    override fun onDestroy() {
        val rec = recorder
        if (rec != null) {
            val samples = runCatching { rec.stop() }.getOrDefault(FloatArray(0))
            if (samples.isNotEmpty()) TextPost.saveRecording(applicationContext, samples, 16000)
            recorder = null
        }
        worker.shutdownNow()
        ui.removeCallbacks(levelTicker)
        bars.active = false
        bars.attachDriver(null)
        super.onDestroy()
    }
}

/** Кольцо прогресса «2 из 3» на главной. */
private class RingView(
    context: android.content.Context,
    private val t: UI.Th,
    private val done: Int,
    private val total: Int,
) : View(context) {

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = t.stroke
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = t.accent
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = t.ink
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return
        val stroke = w * 0.075f
        track.strokeWidth = stroke
        arc.strokeWidth = stroke
        val pad = stroke
        rect.set(pad, pad, w - pad, h - pad)
        canvas.drawOval(rect, track)
        val sweep = 360f * done / total.coerceAtLeast(1)
        canvas.drawArc(rect, -90f, sweep, false, arc)
        label.textSize = w * 0.26f
        val baseline = h / 2f - (label.descent() + label.ascent()) / 2f
        canvas.drawText("$done/$total", w / 2f, baseline, label)
    }
}