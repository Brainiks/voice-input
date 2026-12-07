package ru.local.dictation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Нижняя навигация из макета «A · Плавающая пилюля»: четыре раздела в стеклянной капсуле,
 * активный подсвечен акцентом.
 */
class BottomNav(
    context: Context,
    private val t: UI.Th,
    current: Section,
    private val source: () -> View?,
    private val onPick: (Section) -> Unit,
) : LinearLayout(context) {

    enum class Section(val label: String, val glyph: Int) {
        HOME("Главная", NavIcon.HOME),
        HELP("Помощь", NavIcon.HELP),
        TEST("Тест", NavIcon.MIC),
        SETTINGS("Настройки", NavIcon.SLIDERS),
    }

    private val items = LinkedHashMap<Section, LinearLayout>()
    private val icons = LinkedHashMap<Section, NavIcon>()
    private val labels = LinkedHashMap<Section, TextView>()
    private var active: Section = current
    private val glass = GlassBackdrop(this, source, t, 22)
    private val onScroll = android.view.ViewTreeObserver.OnScrollChangedListener { glass.onScroll() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(5), dp(5), dp(5), dp(5))
        minimumHeight = dp(58)
        background = glass
        elevation = dp(10).toFloat()
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(22).toFloat())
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
        val icon = NavIcon(context, s.glyph)
        val label = UI.text(context, s.label, 10f, t.ink3)
        item.addView(icon, LayoutParams(dp(22), dp(22)))
        item.addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(2)
        })
        item.setOnClickListener {
            Haptics.tap(context)
            setActive(s, true)
        }
        addView(item, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        items[s] = item
        icons[s] = icon
        labels[s] = label
    }

    fun setActive(section: Section, notify: Boolean) {
        active = section
        for (s in Section.values()) {
            val on = s == section
            items[s]?.background = if (on) activeBackground() else null
            icons[s]?.tint = if (on) t.accent else t.ink3
            labels[s]?.apply {
                setTextColor(if (on) t.ink else t.ink3)
                setTypeface(typeface, if (on) Typeface.BOLD else Typeface.NORMAL)
            }
        }
        if (notify) onPick(section)
    }

    /** Активная вкладка: панель плюс мягкое свечение вокруг иконки. */
    private fun activeBackground(): android.graphics.drawable.Drawable {
        val glow = GlowDrawable((t.accent and 0x00FFFFFF) or 0x40000000)
        return android.graphics.drawable.LayerDrawable(arrayOf(UI.panel(context, t, 16, t.glass2), glow))
    }

    private fun dp(v: Int): Int = UI.dp(context, v)
}

/** Мягкое радиальное свечение под активной вкладкой. */
private class GlowDrawable(private val color: Int) : android.graphics.drawable.Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        paint.shader = android.graphics.RadialGradient(
            w / 2f, h * 0.34f, w * 0.62f,
            intArrayOf(color, Color.TRANSPARENT),
            null, android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(bounds, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

/** Иконки нарисованы кодом, чтобы не тащить лишние ресурсы и совпадать с макетом. */
class NavIcon(context: Context, private val kind: Int) : View(context) {

    companion object {
        const val HOME = 0
        const val HELP = 1
        const val MIC = 2
        const val SLIDERS = 3
    }

    var tint: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        paint.strokeWidth = w * 0.086f
        paint.color = tint
        solid.color = tint
        when (kind) {
            HOME -> drawHome(canvas, w, h)
            HELP -> drawHelp(canvas, w, h)
            MIC -> drawMic(canvas, w, h)
            else -> drawSliders(canvas, w, h)
        }
    }

    private fun drawHome(canvas: Canvas, w: Float, h: Float) {
        path.reset()
        path.moveTo(w * 0.16f, h * 0.47f)
        path.lineTo(w * 0.50f, h * 0.16f)
        path.lineTo(w * 0.84f, h * 0.47f)
        path.lineTo(w * 0.84f, h * 0.82f)
        path.lineTo(w * 0.61f, h * 0.82f)
        path.lineTo(w * 0.61f, h * 0.60f)
        path.lineTo(w * 0.39f, h * 0.60f)
        path.lineTo(w * 0.39f, h * 0.82f)
        path.lineTo(w * 0.16f, h * 0.82f)
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawHelp(canvas: Canvas, w: Float, h: Float) {
        rect.set(w * 0.14f, h * 0.14f, w * 0.86f, h * 0.86f)
        canvas.drawOval(rect, paint)
        path.reset()
        path.moveTo(w * 0.40f, h * 0.42f)
        path.cubicTo(w * 0.40f, h * 0.28f, w * 0.62f, h * 0.28f, w * 0.62f, h * 0.42f)
        path.cubicTo(w * 0.62f, h * 0.52f, w * 0.50f, h * 0.51f, w * 0.50f, h * 0.60f)
        canvas.drawPath(path, paint)
        canvas.drawCircle(w * 0.50f, h * 0.71f, w * 0.048f, solid)
    }

    private fun drawMic(canvas: Canvas, w: Float, h: Float) {
        rect.set(w * 0.40f, h * 0.14f, w * 0.60f, h * 0.56f)
        canvas.drawRoundRect(rect, w * 0.10f, w * 0.10f, paint)
        rect.set(w * 0.29f, h * 0.30f, w * 0.71f, h * 0.68f)
        canvas.drawArc(rect, 0f, 180f, false, paint)
        canvas.drawLine(w * 0.50f, h * 0.68f, w * 0.50f, h * 0.82f, paint)
        canvas.drawLine(w * 0.39f, h * 0.82f, w * 0.61f, h * 0.82f, paint)
    }

    private fun drawSliders(canvas: Canvas, w: Float, h: Float) {
        fun row(y: Float, knob: Float) {
            canvas.drawLine(w * 0.14f, h * y, w * 0.86f, h * y, paint)
            canvas.drawCircle(w * knob, h * y, w * 0.085f, solid)
        }
        row(0.29f, 0.64f)
        row(0.50f, 0.38f)
        row(0.71f, 0.56f)
    }
}