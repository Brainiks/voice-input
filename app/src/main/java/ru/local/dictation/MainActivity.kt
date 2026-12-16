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
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal fun modelShortName(c: android.content.Context): String =
    if (ModelCatalog.selected(c).builtIn) "GigaAM v4" else "GigaAM Multilingual v2"

internal fun circleDrawable(color: Int): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
}

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TAB = "tab"
    }

    private lateinit var t: UI.Th
    private lateinit var shell: FrameLayout
    private lateinit var glassRoot: FrameLayout
    private lateinit var onboarding: Onboarding
    private lateinit var nav: BottomNav
    private val panels = LinkedHashMap<String, View>()
    private var viewKey = "home"
    private var activeTab = BottomNav.Section.HOME

    private lateinit var homeBox: LinearLayout
    private lateinit var out: EditText
    private lateinit var bars: UI.Bars
    private lateinit var orb: UI.RecordOrb
    private lateinit var status: TextView
    private lateinit var metrics: TextView
    private lateinit var metricsWrap: View
    private lateinit var timer: TextView
    private lateinit var recHint: TextView
    private lateinit var modelChipDict: TextView

    private lateinit var histList: LinearLayout
    private lateinit var histEmpty: View
    private lateinit var histFoot: TextView
    private lateinit var histSearch: EditText
    private lateinit var histClear: TextView
    private var historyQuery = ""

    private var sheet: View? = null
    private var updatePrompt: UpdatePrompt? = null
    private var autoUpdateChecked = false

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var recorder: AudioRecorder? = null
    private var busy = false
    private var recStart = 0L

    private fun dp(v: Number): Int = UI.dp(this, v)

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun navReserve(): Int = dp(104) + navBarHeight()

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
        applyIntent(intent)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41) onboarding.onPermissionResult()
        if (viewKey == "home") fillHome()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) applyIntent(intent)
    }

    private fun applyIntent(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA_TAB)
        val target = when (name) {
            "TEST", "DICT" -> BottomNav.Section.DICT
            "HISTORY" -> BottomNav.Section.HISTORY
            "HOME", "HELP" -> BottomNav.Section.HOME
            else -> runCatching { BottomNav.Section.valueOf(name ?: "") }.getOrNull() ?: activeTab
        }
        if (target == BottomNav.Section.SETTINGS) return
        activeTab = target
        showView(keyFor(target))
        nav.setActive(target, false)
    }

    private fun keyFor(section: BottomNav.Section): String = when (section) {
        BottomNav.Section.DICT -> "dict"
        BottomNav.Section.HISTORY -> "history"
        else -> "home"
    }

    // ---------------- каркас ----------------
    private fun buildUi() {
        val host = FrameLayout(this)

        val homeScroll = page()
        homeBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), statusBarHeight() + dp(8), dp(16), navReserve())
        }
        homeScroll.addView(homeBox, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        panels["home"] = homeScroll
        panels["dict"] = buildDictPage()
        panels["history"] = buildHistoryPage()

        val helpScroll = page()
        helpScroll.setPadding(0, statusBarHeight() + dp(4), 0, 0)
        helpScroll.addView(HelpScreen.build(this, t), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        panels["help"] = helpScroll

        panels.forEach { (key, v) ->
            v.visibility = if (key == viewKey) View.VISIBLE else View.GONE
            host.addView(v, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
        }

        glassRoot = UI.root(this, host)
        nav = BottomNav(this, t, activeTab, { glassRoot }) { picked -> onTab(picked) }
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
        onboarding = Onboarding(this, t) { nav.refresh() }
        shell.addView(onboarding, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        setContentView(shell)
        ui.post { maybeOnboard() }
        fillHome()
    }

    /** Обучение новичка — один раз, до первого входа на главный экран. */
    private fun maybeOnboard() {
        if (!Onboarding.pending(this)) return
        onboarding.show {
            Onboarding.markDone(this)
            ui.postDelayed({ nav.refresh() }, 120)
            ui.postDelayed({ UpdateManager.autoCheck(this) }, 600)
        }
    }

    private fun page(): ScrollView = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
    }

    private fun showView(key: String, animate: Boolean = true) {
        val next = panels[key] ?: return
        if (viewKey == key && next.visibility == View.VISIBLE) {
            if (key == "home") fillHome()
            return
        }
        val old = panels[viewKey]
        if (key == "home") fillHome()
        if (key == "history") renderHistory()
        if (key == "dict") updateModelChip()
        viewKey = key

        next.animate().cancel()
        next.visibility = View.VISIBLE
        next.alpha = if (animate) 0f else 1f
        next.translationY = if (animate) dp(12).toFloat() else 0f
        if (animate) {
            next.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(280)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        if (old != null && old !== next) {
            old.animate().cancel()
            old.animate()
                .alpha(0f)
                .translationY(dp(8).toFloat())
                .setDuration(150)
                .withEndAction {
                    old.visibility = View.GONE
                    old.alpha = 1f
                    old.translationY = 0f
                }
                .start()
        }
        nav.refresh()
    }

    private fun onTab(target: BottomNav.Section) {
        if (target == BottomNav.Section.SETTINGS) {
            nav.setActive(activeTab, false)
            startActivity(Intent(this, SettingsActivity::class.java))
            overridePendingTransition(0, 0)
            return
        }
        activeTab = target
        showView(keyFor(target))
        nav.setActive(target, false)
    }

    private fun openHelp() {
        if (viewKey != "help") showView("help")
    }

    override fun onBackPressed() {
        if (sheet != null) {
            closeA11ySheet()
            return
        }
        if (viewKey == "help") {
            showView(keyFor(activeTab), false)
            return
        }
        if (activeTab != BottomNav.Section.HOME || viewKey != "home") {
            activeTab = BottomNav.Section.HOME
            showView("home")
            nav.setActive(BottomNav.Section.HOME, false)
            return
        }
        super.onBackPressed()
    }

    // ---------------- общие виджеты ----------------
    private fun glassCard(radius: Number = 26, padH: Int = 16, padV: Int = 15, fill: Int = t.glass): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
            background = UI.panel(this@MainActivity, t, radius, fill)
        }

    private fun blockParams(bottom: Int = 12): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(bottom) }

    private fun chipView(text: String, mono: Boolean = false, dotColor: Int? = null): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            background = UI.panel(this@MainActivity, t, 13, t.chipBg)
            minimumHeight = dp(26)
        }
        if (dotColor != null) {
            val dot = View(this).apply { background = circleDrawable(dotColor) }
            row.addView(dot, LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(6) })
        }
        val tv = if (mono) UI.mono(this, text, 9.5f, t.ink2) else UI.medium(this, text, 10.5f, t.ink2)
        if (mono) { tv.maxLines = 1; tv.ellipsize = android.text.TextUtils.TruncateAt.END; tv.maxWidth = dp(118) }
        row.addView(tv)
        return row
    }

    private fun modelChip(): LinearLayout = chipView(modelShortName(this), mono = true, dotColor = t.ok).also {
        modelChipDict = it.getChildAt(it.childCount - 1) as TextView
    }

    private fun updateModelChip() {
        if (::modelChipDict.isInitialized) modelChipDict.text = modelShortName(this)
    }

    private fun circleIconButton(kind: Int, sizeDp: Int, tintColor: Int, desc: String, action: () -> Unit): FrameLayout {
        val box = FrameLayout(this)
        box.background = UI.panel(this, t, sizeDp / 2, t.chipBg)
        box.isClickable = true
        box.contentDescription = desc
        val g = GlyphView(this, kind).apply { tint = tintColor }
        box.addView(g, FrameLayout.LayoutParams(dp(15), dp(15)).apply { gravity = Gravity.CENTER })
        box.setOnClickListener { Haptics.tap(this); action() }
        return box
    }

    // ---------------- главная ----------------
    private fun imeEnabled(): Boolean = runCatching {
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.enabledInputMethodList?.any { it.packageName == packageName } ?: false
    }.getOrDefault(false)

    private fun fillHome() {
        if (!::homeBox.isInitialized) return
        homeBox.removeAllViews()

        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val a11y = A11y.enabled(this)
        val overlay = Settings.canDrawOverlays(this)
        val ime = imeEnabled()
        val done = listOf(mic, a11y, overlay, ime).count { it }

        // шапка
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val hcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hcol.addView(UI.eyebrow(this, "GigaAM · офлайн", t.ink3))
        hcol.addView(UI.text(this, if (done == 4) "Готово к работе" else "Почти всё готово", 29f, t.ink, true).apply {
            setPadding(0, dp(7), 0, 0)
            letterSpacing = -0.02f
        })
        head.addView(hcol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(roundIconButton(this, t, G.HELP, 42, "Как это работает") { openHelp() },
            LinearLayout.LayoutParams(dp(42), dp(42)))
        homeBox.addView(head, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(14) })

        // герой-карточка со статистикой
        homeBox.addView(buildHeroCard(), blockParams())

        // чек-лист
        homeBox.addView(buildSetupCard(mic, a11y, overlay, ime, done), blockParams())

        // примеры
        homeBox.addView(UI.sectionLabel(this, "Где это экономит время", t))
        homeBox.addView(buildExamples(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(14) })

        // баннер помощи
        homeBox.addView(buildHelpBanner(), blockParams())

        homeBox.addView(UI.text(this, modelShortName(this) + " · всё работает офлайн", 10f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(4))
        })
    }

    private fun buildHeroCard(): LinearLayout {
        val s = Stats.snapshot(this)
        val card = glassCard(26, 17, 16)

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val loaded = AsrEngine.isLoaded()
        val statusChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            background = UI.panel(this@MainActivity, t, 13, t.chipBg)
            minimumHeight = dp(26)
        }
        val dot = View(this).apply { background = circleDrawable(if (loaded) t.ok else t.ink3) }
        statusChip.addView(dot, LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(6) })
        statusChip.addView(UI.medium(this, if (loaded) "модель загружена" else "модель загружается…", 10.5f, t.ink2))
        top.addView(statusChip)
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(chipView(modelShortName(this), mono = true))
        card.addView(top)

        val mainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(13), 0, 0)
        }
        val big = UI.gradText(this, if (s.hasData) s.wpm.toString() else "0", 50f, intArrayOf(t.ink, t.accent))
        mainRow.addView(big)
        val cap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        cap.addView(UI.medium(this, if (s.hasData) "слова в минуту" else "слов в минуту", 12.5f, t.ink))
        cap.addView(UI.text(this, "против ${Stats.TYPING_WPM} на клавиатуре", 10.5f, t.ink3).apply {
            setPadding(0, dp(3), 0, 0)
        })
        mainRow.addView(cap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = dp(12); bottomMargin = dp(4) })
        card.addView(mainRow)

        val footWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(13), 0, 0)
        }
        footWrap.addView(UI.divider(this, t))
        val foot = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(11), 0, 0)
        }
        val saved = if (s.hasData) (s.savedMs / 60000L).toInt() else 0
        val c1 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c1.addView(UI.text(this@MainActivity, if (s.hasData) "≈ $saved мин" else "0 мин", 15f, t.ink, true))
        c1.addView(UI.text(this@MainActivity, "сэкономлено за неделю", 10f, t.ink3).apply { setPadding(0, dp(3), 0, 0) })
        val c2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c2.addView(UI.text(this@MainActivity, s.dictations.toString(), 15f, t.ink, true))
        c2.addView(UI.text(this@MainActivity, "диктовок за неделю", 10f, t.ink3).apply { setPadding(0, dp(3), 0, 0) })
        foot.addView(c1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        foot.addView(c2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        footWrap.addView(foot)
        card.addView(footWrap)

        val week = UI.WeekBars(this, t, if (s.hasData) s.week else IntArray(7))
        card.addView(week, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56),
        ).apply { topMargin = dp(14) })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        val b1 = UI.button(this, "Попробовать", t, true, G.MIC) { onTab(BottomNav.Section.DICT) }
        val b2 = UI.button(this, "История", t, false, G.CLOCK) { onTab(BottomNav.Section.HISTORY) }
        actions.addView(b1, LinearLayout.LayoutParams(0, dp(44), 1.25f).apply { marginEnd = dp(8) })
        actions.addView(b2, LinearLayout.LayoutParams(0, dp(44), 1f))
        card.addView(actions)
        return card
    }

    private fun buildSetupCard(mic: Boolean, a11y: Boolean, overlay: Boolean, ime: Boolean, done: Int): LinearLayout {
        val card = glassCard(26, 16, 14)
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(UI.medium(this, "Включите четыре вещи", 14f, t.ink))
        titles.addView(UI.text(this, "Без них кнопка не появится над клавиатурой", 11f, t.ink3).apply {
            setPadding(0, dp(3), 0, 0)
        })
        top.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(RingView(this, t, done, 4), LinearLayout.LayoutParams(dp(46), dp(46)))
        card.addView(top)

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        fun addSeparator() {
            val sep = UI.divider(this, t)
            list.addView(sep)
        }
        list.addView(stepRow(
            done = mic,
            title = "Микрофон",
            subtitle = if (mic) "разрешён приложению" else "нужно разрешить доступ к микрофону",
            action = if (mic) null else "Разрешить",
        ) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) })
        addSeparator()
        list.addView(stepRow(
            done = a11y,
            title = "Специальные возможности",
            subtitle = if (a11y) "кнопка появляется у клавиатуры" else "кнопка появляется у клавиатуры",
            action = if (a11y) null else "Открыть",
        ) { openA11ySheet() })
        addSeparator()
        list.addView(stepRow(
            done = overlay,
            title = "Поверх других приложений",
            subtitle = if (overlay) "кнопка видна над любой клавиатурой" else "чтобы кнопка была видна над любой клавиатурой",
            action = if (overlay) null else "Разрешить",
        ) {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        })
        addSeparator()
        list.addView(stepRow(
            done = ime,
            title = "Голосовая клавиатура",
            subtitle = if (ime) "выбрана в системе — есть как отдельный язык" else "чтобы писать голосом прямо с клавиатуры",
            action = if (ime) null else "Включить",
        ) {
            runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        })
        card.addView(list)
        return card
    }

    private fun stepRow(done: Boolean, title: String, subtitle: String, action: String?, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val dot = FrameLayout(this).apply {
            background = circleDrawable(if (done) t.okSoft else t.warnSoft)
        }
        if (done) {
            val g = GlyphView(this, G.CHECK).apply { tint = t.ok }
            dot.addView(g, FrameLayout.LayoutParams(dp(13), dp(13)).apply { gravity = Gravity.CENTER })
        } else {
            dot.addView(UI.text(this@MainActivity, "!", 11.5f, t.warn, true).apply { gravity = Gravity.CENTER })
        }
        row.addView(dot, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(10) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.medium(this, title, 12.5f, t.ink))
        col.addView(UI.text(this, subtitle, 10.5f, t.ink3).apply { setPadding(0, dp(2), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) {
            val b = UI.miniButton(this, action, t) { onClick() }
            row.addView(b, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30),
            ).apply { marginStart = dp(8) })
        }
        return row
    }

    private fun buildExamples(): View {
        val h = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun example(title: String, quote: String, note: String) {
            val c = glassCard(24, 15, 15)
            c.layoutParams = LinearLayout.LayoutParams(dp(216), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(10)
            }
            c.addView(UI.medium(this, title, 12.5f, t.ink))
            c.addView(UI.text(this, quote, 12f, t.ink2).apply {
                setPadding(0, dp(6), 0, 0)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                setLineSpacing(0f, 1.12f)
            })
            c.addView(UI.text(this, note, 10f, t.ink3).apply { setPadding(0, dp(9), 0, 0) })
            row.addView(c)
        }
        example("Ответ в Telegram", "«скинул макет, посмотри до вечера»", "2 секунды вместо 20")
        example("Заметка на ходу", "«купить фильтр, позвонить в сервис»", "руки заняты — говорите")
        example("Письмо коллеге", "«привет, скинь финальную версию до шести»", "одна фраза — готовый текст")
        h.addView(row, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return h
    }

    private fun buildHelpBanner(): LinearLayout {
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = UI.panel(this@MainActivity, t, 22, t.glass)
            elevation = dp(2).toFloat()
            isClickable = true
        }
        val ico = FrameLayout(this).apply { background = UI.radius(this@MainActivity, t.softAccent, 12) }
        val g = GlyphView(this, G.HELP).apply { tint = t.accent }
        ico.addView(g, FrameLayout.LayoutParams(dp(17), dp(17)).apply { gravity = Gravity.CENTER })
        banner.addView(ico, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(12) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.medium(this, "Как это работает", 12.5f, t.ink))
        col.addView(UI.text(this, "Анимированная инструкция и 14 частых вопросов", 10.5f, t.ink3).apply {
            setPadding(0, dp(2), 0, 0)
        })
        banner.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val chev = GlyphView(this, G.CHEV_R).apply { tint = t.ink3 }
        banner.addView(chev, LinearLayout.LayoutParams(dp(15), dp(15)))
        banner.setOnClickListener {
            Haptics.tap(this)
            openHelp()
        }
        return banner
    }

    // ---------------- шторка «Кнопка у поля ввода» ----------------
    private fun openA11ySheet() {
        if (sheet != null) return
        val overlay = FrameLayout(this).apply { elevation = dp(32).toFloat() }
        val scrim = View(this).apply {
            setBackgroundColor(t.scrim)
            alpha = 0f
            setOnClickListener { closeA11ySheet() }
        }
        overlay.addView(scrim, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(20))
            background = UI.panel(this@MainActivity, t, 30, if (t.dark) Color.parseColor("#FF0E1526") else Color.parseColor("#FFFFFFFF"))
        }
        val grab = View(this).apply { background = UI.radius(this@MainActivity, t.stroke2, 2) }
        card.addView(grab, LinearLayout.LayoutParams(dp(38), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(14)
        })
        card.addView(UI.text(this, "Кнопка у поля ввода", 17f, t.ink, true))
        card.addView(UI.text(
            this,
            "Откройте «Настройки → Специальные возможности → „Голосовой ввод“» и включите переключатель «Кнопка у поля ввода».",
            12f, t.ink2,
        ).apply {
            setPadding(0, dp(9), 0, 0)
            setLineSpacing(0f, 1.22f)
        })
        val note = TextView(this).apply {
            text = "Если система не даёт включить: «О приложении» → ⋮ → «Разрешить ограниченные настройки»."
            textSize = 10.5f
            setTextColor(t.ink3)
            background = UI.panel(this@MainActivity, t, 14, t.field)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setLineSpacing(0f, 1.2f)
        }
        card.addView(note, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(11) })
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16), 0, 0)
        }
        val later = UI.button(this, "Позже", t, false, null, 44) { closeA11ySheet() }
        val open = UI.button(this, "Открыть настройки", t, true, null, 44) {
            closeA11ySheet()
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        actions.addView(later, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        actions.addView(open, LinearLayout.LayoutParams(0, dp(44), 1.35f))
        card.addView(actions)

        overlay.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.BOTTOM
            leftMargin = dp(12)
            rightMargin = dp(12)
            bottomMargin = dp(12) + navBarHeight()
        })
        shell.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        sheet = overlay
        card.translationY = dp(420).toFloat()
        card.animate().translationY(0f).setDuration(380).setInterpolator(DecelerateInterpolator()).start()
        scrim.animate().alpha(1f).setDuration(260).start()
    }

    private fun closeA11ySheet() {
        val v = sheet ?: return
        sheet = null
        v.animate().alpha(0f).setDuration(180).withEndAction {
            shell.removeView(v)
            if (viewKey == "home") fillHome()
        }.start()
    }

    // ---------------- диктовка ----------------
    private fun buildDictPage(): View {
        val scroll = page()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), statusBarHeight() + dp(8), dp(16), navReserve())
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val hcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hcol.addView(UI.eyebrow(this, "Тест голоса", t.ink3))
        hcol.addView(UI.text(this, "Проверьте микрофон", 22f, t.ink, true).apply {
            setPadding(0, dp(7), 0, 0)
            letterSpacing = -0.02f
        })
        head.addView(hcol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val mChip = modelChip()
        head.addView(mChip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(8) })
        box.addView(head, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(14) })

        box.addView(UI.text(
            this,
            "Скажите фразу: «Добрый день! Подтверждаю встречу в четверг в одиннадцать.»",
            11.5f, t.ink3,
        ).apply {
            setLineSpacing(0f, 1.25f)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(12) })

        val field = glassCard(26, 15, 13)
        val frow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        frow.addView(UI.eyebrow(this, "Распознано · можно править", t.ink3).apply {
            textSize = 8.5f
            letterSpacing = 0.12f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        frow.addView(circleIconButton(G.COPY, 30, t.ink2, "Скопировать") { copyOut() })
        field.addView(frow)
        out = EditText(this).apply {
            setTextColor(t.ink)
            textSize = 16f
            hint = "Здесь появится распознанный текст — его можно править вручную."
            setHintTextColor(t.ink3)
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(0, dp(10), 0, dp(6))
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setTextIsSelectable(true)
            setLineSpacing(dp(3).toFloat(), 1.08f)
            includeFontPadding = false
            minLines = 4
        }
        field.addView(out, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        box.addView(field, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(11) })

        val wave = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = UI.panel(this@MainActivity, t, 22, t.glass)
            minimumHeight = dp(62)
            elevation = dp(2).toFloat()
        }
        bars = UI.Bars(this, 24, t)
        wave.addView(bars, LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(12) })
        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        timer = UI.mono(this, "0:00", 12f, t.ink, true)
        meta.addView(timer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = Gravity.END })
        status = UI.text(this, "Нажмите и говорите", 10f, t.ink3).apply {
            setPadding(0, dp(3), 0, 0)
            gravity = Gravity.END
        }
        meta.addView(status, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = Gravity.END })
        wave.addView(meta, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        box.addView(wave, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(18) })

        orb = UI.RecordOrb(this, t).apply { onRecord = { toggleRecording() } }
        val orbWrap = FrameLayout(this)
        orbWrap.addView(orb, FrameLayout.LayoutParams(dp(90), dp(90)).apply { gravity = Gravity.CENTER })
        box.addView(orbWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(90),
        ))

        recHint = UI.text(this, "Нажмите, чтобы начать", 11f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        box.addView(recHint)

        val mWrap = FrameLayout(this)
        metrics = UI.medium(this, "", 11f, t.accent).apply {
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(7), dp(13), dp(7))
            background = UI.radius(this@MainActivity, t.softAccent, 16, t.softAccentBrd)
            textSize = 11f
        }
        mWrap.addView(metrics, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = Gravity.CENTER })
        metricsWrap = mWrap
        mWrap.visibility = View.GONE
        box.addView(mWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(12) })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        val clear = UI.button(this, "Очистить", t, false, null, 44) { clearOut() }
        val copy = UI.button(this, "Скопировать", t, false, null, 44) { copyOut() }
        val file = UI.button(this, "Файл записи", t, false, null, 44) { saveRecordingFile() }
        actions.addView(clear, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        actions.addView(copy, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        actions.addView(file, LinearLayout.LayoutParams(0, dp(44), 1f))
        box.addView(actions)

        box.addView(UI.text(this, modelShortName(this) + " · черновик остаётся на телефоне", 10f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(4))
        })

        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    // ---------------- запись ----------------
    private fun warmUp() {
        orb.isEnabled = false
        worker.execute {
            val ok = runCatching { AsrEngine.recognizer(applicationContext) }.isSuccess
            ui.post {
                if (::orb.isInitialized) orb.isEnabled = true
                if (!ok && ::status.isInitialized) status.text = "Не удалось загрузить модель — посмотрите лог приложения."
                if (viewKey == "home") fillHome()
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
        orb.setRecording(true)
        bars.active = true
        bars.attachDriver { ((rec.currentDbLevel + 55f) / 45f).coerceIn(0f, 1f) }
        metricsWrap.visibility = View.GONE
        status.text = "Слушаю…"
        recHint.text = "Идёт запись — нажмите, чтобы остановить"
        timer.text = "0:00"
        ui.post(levelTicker)
    }

    private val levelTicker = object : Runnable {
        override fun run() {
            if (recorder == null) return
            val elapsed = System.currentTimeMillis() - recStart
            val s = elapsed / 1000
            if (::timer.isInitialized) timer.text = "%d:%02d".format(s / 60, s % 60)
            ui.postDelayed(this, 250)
        }
    }

    private fun stopAndTranscribe(rec: AudioRecorder) {
        busy = true
        orb.isEnabled = false
        orb.setRecording(false)
        bars.active = false
        bars.attachDriver(null)
        status.text = "Распознаю на телефоне…"
        ui.removeCallbacks(levelTicker)
        worker.execute {
            val peak = rec.peakDbLevel
            val samples = rec.stop()
            recorder = null
            if (samples.size < 4000) {
                ui.post { status.text = "Слишком короткая запись"; resetUI(); busy = false }
                return@execute
            }
            if (peak < -75f) {
                ui.post { status.text = "Микрофон молчит — возможно, его заняло другое приложение"; resetUI(); busy = false }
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
                        status.text = "Готово"
                        if (viewKey == "history") renderHistory()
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
        val words = r.text.split(Regex("\\s+")).count { ch -> ch.any { it.isLetterOrDigit() } }
        val seconds = r.audioMs / 1000f
        if (words <= 0 || seconds < 0.4f) {
            metricsWrap.visibility = View.GONE
            return
        }
        val wpm = (words / seconds * 60).roundToInt()
        val faster = (wpm.toFloat() / Stats.TYPING_WPM).coerceAtLeast(1f)
        metrics.text = "%d слов/мин · в %.1f раза быстрее клавиатуры".format(wpm, faster)
        metricsWrap.visibility = View.VISIBLE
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
                Toast.makeText(this, "Запись сохранена: ${dst.name}", Toast.LENGTH_SHORT).show()
                status.text = "Файл сохранён"
            }
            .onFailure { status.text = "Не удалось сохранить: ${it.message}" }
    }

    private fun resetUI() {
        orb.isEnabled = true
        orb.setRecording(false)
        bars.active = false
        bars.attachDriver(null)
        timer.text = "0:00"
        if (::recHint.isInitialized) recHint.text = "Нажмите, чтобы начать"
    }

    private fun clearOut() {
        out.setText("")
        metricsWrap.visibility = View.GONE
        status.text = "Поле очищено"
        timer.text = "0:00"
        Toast.makeText(this, "Поле очищено", Toast.LENGTH_SHORT).show()
    }

    private fun copyOut() = copyText(out.text.toString(), quiet = false)

    private fun copyText(text: String, quiet: Boolean = true) {
        if (text.isBlank()) {
            if (::status.isInitialized && !quiet) status.text = "Нечего копировать"
            Toast.makeText(this, "Нечего копировать", Toast.LENGTH_SHORT).show()
            return
        }
        val clip = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clip.setPrimaryClip(ClipData.newPlainText("text", text))
        Haptics.success(this)
        if (::status.isInitialized && !quiet) status.text = "Скопировано"
        Toast.makeText(this, "Скопировано — вставьте в любое поле", Toast.LENGTH_SHORT).show()
    }

    // ---------------- история ----------------
    private fun buildHistoryPage(): View {
        val scroll = page()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), statusBarHeight() + dp(8), dp(16), navReserve())
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        val hcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hcol.addView(UI.eyebrow(this, "Последние 50 расшифровок", t.ink3))
        hcol.addView(UI.text(this, "История", 29f, t.ink, true).apply {
            setPadding(0, dp(7), 0, 0)
            letterSpacing = -0.02f
        })
        head.addView(hcol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        histClear = UI.miniButton(this, "Очистить", t, danger = true) { clearHistory() }
        head.addView(histClear, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(30),
        ).apply { bottomMargin = dp(4) })
        box.addView(head, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(14) })

        val search = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), 0, dp(13), 0)
            minimumHeight = dp(44)
            background = UI.panel(this@MainActivity, t, 16, t.field)
        }
        val searchIcon = GlyphView(this, G.SEARCH).apply { tint = t.ink3 }
        search.addView(searchIcon, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(9) })
        histSearch = EditText(this).apply {
            setTextColor(t.ink)
            textSize = 12.5f
            hint = "Поиск по диктовкам"
            setHintTextColor(t.ink3)
            setBackgroundColor(Color.TRANSPARENT)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            includeFontPadding = false
            setPadding(0, 0, 0, 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    historyQuery = s?.toString().orEmpty()
                    renderHistory()
                }
            })
        }
        search.addView(histSearch, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(search, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44),
        ).apply { bottomMargin = dp(11) })

        histList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(4), dp(15), dp(4))
            background = UI.panel(this@MainActivity, t, 24, t.glass)
            elevation = dp(2).toFloat()
        }
        box.addView(histList, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))

        val empty = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(30), dp(22), dp(30))
            background = UI.panel(this@MainActivity, t, 24, t.glass)
            visibility = View.GONE
        }
        val eIco = FrameLayout(this).apply {
            background = UI.radius(this@MainActivity, t.chipBg, 16, t.chipBrd)
        }
        val eg = GlyphView(this, G.CLOCK).apply { tint = t.ink3 }
        eIco.addView(eg, FrameLayout.LayoutParams(dp(22), dp(22)).apply { gravity = Gravity.CENTER })
        empty.addView(eIco, LinearLayout.LayoutParams(dp(46), dp(46)).apply { bottomMargin = dp(10) })
        empty.addView(UI.medium(this, "Пока пусто", 14f, t.ink).apply { gravity = Gravity.CENTER })
        empty.addView(UI.text(this, "Надиктуйте что-нибудь — расшифровки появятся здесь.", 12f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, 0)
        })
        histEmpty = empty
        box.addView(empty, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))

        histFoot = UI.text(this, "Нажмите на строку, чтобы скопировать текст", 10f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(4))
        }
        box.addView(histFoot)

        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return scroll
    }

    private fun formatHistoryTime(ms: Long): String =
        SimpleDateFormat("d MMM, HH:mm", Locale("ru", "RU")).format(Date(ms)).uppercase(Locale("ru"))

    private fun renderHistory() {
        if (!::histList.isInitialized) return
        val all = HistoryStore.all(this)
        val q = historyQuery.trim().lowercase()
        val list = if (q.isEmpty()) all else all.filter {
            it.text.lowercase().contains(q) || formatHistoryTime(it.time).lowercase().contains(q)
        }
        histList.removeAllViews()
        val isEmpty = all.isEmpty()
        histEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        histList.visibility = if (isEmpty) View.GONE else View.VISIBLE
        histClear.isEnabled = !isEmpty
        histClear.alpha = if (isEmpty) 0.45f else 1f
        histFoot.visibility = if (isEmpty) View.GONE else View.VISIBLE
        if (isEmpty) return

        if (list.isEmpty()) {
            histList.addView(UI.text(this, "По запросу ничего не найдено", 12f, t.ink3).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(20), 0, dp(20))
            })
            histFoot.text = "Нажмите на строку, чтобы скопировать текст"
            return
        }
        histFoot.text = "Нажмите на строку, чтобы скопировать текст"
        for ((i, e) in list.withIndex()) {
            if (i > 0) histList.addView(UI.divider(this, t))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(12))
                isClickable = true
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(UI.mono(this, formatHistoryTime(e.time), 8.5f, t.ink3))
            col.addView(UI.text(this, e.text, 12.8f, t.ink2).apply {
                setPadding(0, dp(4), 0, 0)
                setLineSpacing(0f, 1.18f)
            })
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val copy = FrameLayout(this).apply {
                background = UI.radius(this@MainActivity, t.chipBg, 15, t.chipBrd)
            }
            val cg = GlyphView(this, G.COPY).apply { tint = t.ink2 }
            copy.addView(cg, FrameLayout.LayoutParams(dp(14), dp(14)).apply { gravity = Gravity.CENTER })
            row.addView(copy, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(10) })
            row.setOnClickListener {
                Haptics.tap(this)
                copyText(e.text)
            }
            histList.addView(row)
        }
    }

    private fun clearHistory() {
        HistoryStore.clear(this)
        historyQuery = ""
        histSearch.setText("")
        renderHistory()
        Toast.makeText(this, "История очищена", Toast.LENGTH_SHORT).show()
    }

    // ---------------- жизненный цикл ----------------
    override fun onResume() {
        super.onResume()
        if (::t.isInitialized && UI.isDark(this) != t.dark) {
            recreate()
            return
        }
        if (!::nav.isInitialized) return
        nav.setActive(activeTab, false)
        if (viewKey == "home") fillHome()
        if (viewKey == "history") renderHistory()
        if (viewKey == "dict") updateModelChip()
        nav.refresh()
        val prompt = updatePrompt ?: UpdatePrompt(this).also { updatePrompt = it }
        UpdateManager.onChange = { prompt.sync() }
        prompt.sync()
        UpdateManager.resumeInstallIfNeeded(this)
        if (!autoUpdateChecked && !Onboarding.pending(this)) {
            autoUpdateChecked = true
            UpdateManager.autoCheck(this)
        }
    }

    override fun onPause() {
        UpdateManager.onChange = null
        super.onPause()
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
        if (::bars.isInitialized) {
            bars.active = false
            bars.attachDriver(null)
        }
        super.onDestroy()
    }
}

/** Кольцо прогресса «3 из 4» на главной. */
private class RingView(
    context: android.content.Context,
    private val t: UI.Th,
    private val done: Int,
    private val total: Int,
) : View(context) {

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = t.track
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
        val stroke = w * 0.085f
        track.strokeWidth = stroke
        arc.strokeWidth = stroke
        val pad = stroke
        rect.set(pad, pad, w - pad, h - pad)
        canvas.drawOval(rect, track)
        val sweep = 360f * done / total.coerceAtLeast(1)
        canvas.drawArc(rect, -90f, sweep, false, arc)
        label.textSize = w * 0.25f
        val baseline = h / 2f - (label.descent() + label.ascent()) / 2f
        canvas.drawText("$done/$total", w / 2f, baseline, label)
    }
}
