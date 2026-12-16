package ru.local.dictation

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Нижняя навигация Liquid Glass: плавающая стеклянная капсула с живым размытием фона,
 * четыре раздела и подсвеченная активная вкладка.
 */
class BottomNav(
    context: Context,
    private val t: UI.Th,
    current: Section,
    private val source: () -> View?,
    private val onPick: (Section) -> Unit,
) : LinearLayout(context) {

    enum class Section(val label: String, val glyph: Int) {
        HOME("Главная", G.HOME),
        DICT("Диктовка", G.MIC),
        HISTORY("История", G.CLOCK),
        SETTINGS("Настройки", G.SLIDERS),
    }

    private val items = LinkedHashMap<Section, LinearLayout>()
    private val icons = LinkedHashMap<Section, GlyphView>()
    private val labels = LinkedHashMap<Section, TextView>()
    private var active: Section = current
    private val glass = GlassBackdrop(this, source, t, 32)
    private val onScroll = android.view.ViewTreeObserver.OnScrollChangedListener { glass.onScroll() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(5), dp(5), dp(5), dp(5))
        minimumHeight = dp(64)
        background = glass
        elevation = dp(10).toFloat()
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(32).toFloat())
            }
        }
        for (s in Section.values()) addItem(s)
        setActive(current, false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(onScroll)
        glass.refresh()
    }

    override fun onDetachedFromWindow() {
        runCatching { viewTreeObserver.removeOnScrollChangedListener(onScroll) }
        super.onDetachedFromWindow()
    }

    val current: Section get() = active

    /** Пересобрать размытие фона — после смены экрана или темы. */
    fun refresh() = glass.refresh()

    private fun addItem(s: Section) {
        val item = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(4))
            isClickable = true
            contentDescription = s.label
        }
        val icon = GlyphView(context, s.glyph)
        val label = UI.medium(context, s.label, 9.5f, t.ink3).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.01f
        }
        item.addView(icon, LayoutParams(dp(21), dp(21)))
        item.addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(3)
        })
        item.setOnClickListener {
            Haptics.tap(context)
            setActive(s, true)
        }
        addView(item, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        items[s] = item
        icons[s] = icon
        labels[s] = label
    }

    fun setActive(section: Section, notify: Boolean) {
        active = section
        for (s in Section.values()) {
            val on = s == section
            items[s]?.background = if (on) UI.panel(context, t, 26, t.tabActive) else null
            icons[s]?.tint = if (on) t.accent else t.ink3
            labels[s]?.apply {
                setTextColor(if (on) t.ink else t.ink3)
                typeface = Typeface.create("sans-serif-medium", if (on) Typeface.BOLD else Typeface.NORMAL)
            }
        }
        if (notify) onPick(section)
    }

    private fun dp(v: Int): Int = UI.dp(context, v)
}
