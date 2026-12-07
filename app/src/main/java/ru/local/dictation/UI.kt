package ru.local.dictation

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Дизайн «Линза»: жидкое стекло, тёмная и полностью белая темы.
 * Один источник стилей для главного экрана, настроек и клавиатуры.
 */
object UI {
    private const val PREFS = "lens_ui"

    // ---------- темы ----------
    class Th(
        val dark: Boolean,
        val ink: Int, val ink2: Int, val ink3: Int,
        val glass: Int, val glass2: Int, val stroke: Int, val stroke2: Int,
        val accent: Int, val accent2: Int, val danger: Int,
        val screen: Int, val field: Int, val card: Int,
    )

    val DARK = Th(
        true,
        Color.parseColor("#F5F8FF"), Color.parseColor("#C6CFDF"), Color.parseColor("#8E99AC"),
        Color.parseColor("#731C212B"), Color.parseColor("#8C232A36"),
        Color.parseColor("#40FFFFFF"), Color.parseColor("#66FFFFFF"),
        Color.parseColor("#8B7BFF"), Color.parseColor("#C174FF"), Color.parseColor("#FF6B7A"),
        Color.parseColor("#FF080A10"), Color.parseColor("#B30D1119"), Color.parseColor("#731C212B"),
    )

    val LIGHT = Th(
        false,
        Color.parseColor("#0C1118"), Color.parseColor("#3C4757"), Color.parseColor("#6B7789"),
        Color.parseColor("#E6FFFFFF"), Color.parseColor("#F2FFFFFF"),
        Color.parseColor("#21122037"), Color.parseColor("#14122037"),
        Color.parseColor("#0D7EA8"), Color.parseColor("#6B4EE6"), Color.parseColor("#D9465C"),
        Color.parseColor("#CCFFFFFF"), Color.parseColor("#F2FFFFFF"), Color.parseColor("#E6FFFFFF"),
    )

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isDark(c: Context): Boolean = prefs(c).getBoolean("dark", true)
    fun setDark(c: Context, dark: Boolean) = prefs(c).edit().putBoolean("dark", dark).apply()
    fun th(c: Context): Th = if (isDark(c)) DARK else LIGHT

    /** Пересоздать экран после смены темы. */
    fun applyTheme(activity: AppCompatActivity) {
        activity.recreate()
    }

    // ---------- размеры ----------
    fun dp(c: Context, v: Number): Int = (v.toFloat() * c.resources.displayMetrics.density).roundToInt()

    // ---------- фон: чёрный, два размытых шара по углам ----------
    private class BlobsView(c: Context, private val t: Th) : View(c) {
        private val glows = if (t.dark) intArrayOf(
            Color.parseColor("#262E6BFF"), Color.parseColor("#22A04BFF"),
        ) else intArrayOf(
            Color.parseColor("#2283B6FF"), Color.parseColor("#1FE6B8FF"),
        )

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(if (t.dark) Color.BLACK else Color.parseColor("#F7F9FD"))
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val r = maxOf(w, h) * 0.48f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            fun glow(cx: Float, cy: Float, color: Int) {
                paint.shader = android.graphics.RadialGradient(
                    cx, cy, r,
                    intArrayOf(color, Color.TRANSPARENT),
                    floatArrayOf(0f, 1f), Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            glow(-w * 0.02f, -h * 0.01f, glows[0])
            glow(w * 1.02f, h * 1.01f, glows[1])
        }
    }

    /** Корневой контейнер: фон-градиент + контент */
    fun root(c: Context, content: View): FrameLayout {
        val f = FrameLayout(c)
        f.addView(BlobsView(c, th(c)), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        f.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        return f
    }

    // ---------- шейпы ----------
    fun radius(c: Context, color: Int, r: Number, stroke: Int? = null): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(c, r).toFloat()
        setColor(color)
        if (stroke != null) setStroke(dp(c, 1), stroke)
    }

    /** Стеклянная панель с бликом сверху и чёткой кромкой — для объёма. */
    fun panel(c: Context, t: Th, r: Number, fill: Int = t.glass): LayerDrawable {
        val radiusPx = dp(c, r).toFloat()
        val base = GradientDrawable().apply {
            cornerRadius = radiusPx
            setColor(fill)
            setStroke(dp(c, 1), t.stroke)
        }
        val shine = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                if (t.dark) Color.parseColor("#1CFFFFFF") else Color.parseColor("#16FFFFFF"),
                Color.TRANSPARENT,
            ),
        ).apply { cornerRadius = radiusPx }
        return LayerDrawable(arrayOf(base, shine)).apply {
            setLayerInset(1, dp(c, 1), dp(c, 1), dp(c, 1), dp(c, 1))
        }
    }

    fun gradient(c: Context, r: Number, colors: IntArray): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, colors,
    ).apply { cornerRadius = dp(c, r).toFloat() }

    fun capsuleBg(c: Context): GradientDrawable = gradient(
        c, 30,
        intArrayOf(Color.parseColor("#6E5BFF"), Color.parseColor("#9B5BFF"), Color.parseColor("#C026D3")),
    )

    fun text(c: Context, s: CharSequence, size: Float, color: Int, bold: Boolean = false): TextView = TextView(c).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.12f)
    }

    /** Маленькая «стеклянная» кнопка */
    fun chip(c: Context, label: CharSequence, t: Th, action: () -> Unit): Button = Button(c).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(t.ink)
        setTypeface(typeface, Typeface.NORMAL)
        stateListAnimator = null
        background = panel(c, t, 12, t.glass)
        elevation = dp(c, 2).toFloat()
        setPadding(dp(c, 10), 0, dp(c, 10), 0)
        minWidth = 0
        minHeight = 0
        setOnClickListener { Haptics.tap(c); action() }
    }

    /** Тумблер как в макете: маленький белый кружок внутри капсулы. */
    class Toggle(private val c: Context, private val th: Th, initial: Boolean, private val onChange: (Boolean) -> Unit) : FrameLayout(c) {
        private val track = View(c)
        private val thumb = View(c)
        var checked = initial
            private set

        init {
            layoutParams = LayoutParams(dp(c, 46), dp(c, 26))
            isClickable = true
            contentDescription = "Переключатель"
            track.background = radius(c, Color.TRANSPARENT, 13, th.stroke)
            addView(track, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            thumb.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            thumb.elevation = dp(c, 2).toFloat()
            addView(thumb, LayoutParams(dp(c, 18), dp(c, 18)).apply {
                leftMargin = dp(c, 4)
                topMargin = dp(c, 4)
            })
            setChecked(initial, false)
            setOnClickListener { Haptics.tap(c); setChecked(!checked, true) }
        }

        fun setChecked(v: Boolean, notify: Boolean) {
            checked = v
            val off = if (th.dark) Color.parseColor("#33FFFFFF") else Color.parseColor("#33607080")
            track.background = radius(c, if (v) th.accent else off, 13, th.stroke)
            thumb.animate().translationX(if (v) dp(c, 20).toFloat() else 0f).setDuration(150).start()
            if (notify) onChange(v)
        }
    }

    fun iconBtn(c: Context, glyph: String, t: Th, desc: String, action: () -> Unit): TextView = TextView(c).apply {
        text = glyph
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(t.ink2)
        contentDescription = desc
        background = panel(c, t, 12, t.glass)
        elevation = dp(c, 2).toFloat()
        setOnClickListener { Haptics.tap(c); action() }
    }

    /** Капсула записи: превращается в «Остановить» с таймером и полосами */
    class RecordCapsule(private val c: Context, private val t: Th) : FrameLayout(c) {
        private val pill = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(c, 16), 0, dp(c, 18), 0)
        }
        private val dot = View(c)
        private val label = TextView(c)
        private val time = TextView(c)
        var onRecord: (() -> Unit)? = null
        private var recording = false

        init {
            background = capsuleBg(c)
            clipToOutline = true
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                outlineSpotShadowColor = Color.parseColor("#B25BFF")
                outlineAmbientShadowColor = Color.parseColor("#7A4BFF")
            }
            elevation = dp(c, 10).toFloat()
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(c, 48))
            pill.addView(dot, LinearLayout.LayoutParams(dp(c, 9), dp(c, 9)).apply { marginEnd = dp(c, 10) })
            dot.background = android.graphics.drawable.GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            label.text = "Начать запись"
            label.textSize = 14f
            label.setTextColor(Color.WHITE)
            label.setTypeface(label.typeface, Typeface.BOLD)
            pill.addView(label)
            time.text = "0:00"
            time.textSize = 12f
            time.setTextColor(Color.WHITE)
            time.alpha = 0.9f
            time.visibility = View.GONE
            pill.addView(time, LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(c, 10) })
            addView(pill)
            setOnClickListener { Haptics.tap(c); onRecord?.invoke() }
        }

        fun setRecording(on: Boolean) {
            recording = on
            if (on) {
                background = radius(c, if (t.dark) Color.parseColor("#1A1F2B") else Color.parseColor("#1E2430"), 30, t.stroke2)
                dot.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(c, 2).toFloat()
                    setColor(Color.parseColor("#FF5B6E"))
                }
                label.text = "Остановить"
                time.visibility = View.VISIBLE
            } else {
                background = capsuleBg(c)
                dot.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.WHITE)
                }
                label.text = "Начать запись"
                time.visibility = View.GONE
            }
        }

        fun setElapsed(ms: Long) {
            val s = ms / 1000
            time.text = "%d:%02d".format(s / 60, s % 60)
        }
    }

    /**
     * Полосы громкости. level — 0..1. idle не рисует оживления.
     */
    class Bars(c: Context, var count: Int = 21, private val t: Th?) : View(c) {
        var level = 0f
        var active = false
        private var phase = 0f
        private var provider: (() -> Float)? = null
        private val heights = FloatArray(count)
        private val safeT: Th = t ?: th(c)

        private val ticker = object : Runnable {
            override fun run() {
                val target = provider?.invoke() ?: 0f
                step(if (active || target > 0f) target else 0f)
                invalidate()
                postDelayed(this, 60)
            }
        }

        fun attachDriver(fn: (() -> Float)?) { provider = fn }

        fun start() { active = true }

        fun stop() { active = false }

        fun detach() { provider = null }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            removeCallbacks(ticker)
            post(ticker)
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(ticker)
            super.onDetachedFromWindow()
        }

        private fun step(target: Float) {
            phase += 0.9f
            for (i in 0 until count) {
                val v = if (active || target > 0f) {
                    val wob = 0.55f + 0.45f * abs(sin((phase + i * 0.7f)))
                    maxOf(0.08f, target.coerceIn(0f, 1f) * wob)
                } else 0.06f
                heights[i] += (v - heights[i]) * 0.35f
            }
        }

        fun push(levelNow: Float) {
            step(levelNow)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val gap = w * 0.012f
            val bw = (w - gap * (count - 1)) / count
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(
                Color.parseColor("#6FC7FF"), Color.parseColor("#8B7BFF"), Color.parseColor("#D174FF"),
            ), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            paint.alpha = if (safeT.dark) 235 else 230
            val cy = h / 2f
            if (!active && provider == null) {
                val inset = w * 0.03f
                val avail = w - inset * 2
                val step = avail / (count - 1).coerceAtLeast(1)
                val r = minOf(step * 0.22f, h * 0.16f)
                for (i in 0 until count) {
                    canvas.drawCircle(inset + i * step, cy, r, paint)
                }
                return
            }
            for (i in 0 until count) {
                val v = heights.getOrElse(i) { 0.06f }
                val bh = (h * 0.92f * v).coerceAtLeast(h * 0.10f)
                val x = i * (bw + gap)
                val rr = minOf(bw / 2f, h * 0.5f)
                canvas.drawRoundRect(x, cy - bh / 2f, x + bw, cy + bh / 2f, rr, rr, paint)
            }
        }
    }

    /** Стеклянный контейнер с «линзой»: блик сверху, утолщение по краю */
    fun glassField(c: Context, t: Th, child: View, minH: Int): FrameLayout {
        val f = FrameLayout(c)
        f.background = radius(c, t.field, 26, t.stroke2)
        val shine = View(c).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
                if (t.dark) Color.parseColor("#33FFFFFF") else Color.parseColor("#22FFFFFF"),
                Color.TRANSPARENT,
            )).apply { cornerRadius = dp(c, 26).toFloat() }
            isClickable = false
            isFocusable = false
        }
        f.addView(child)
        f.minimumHeight = minH
        return f
    }

    fun divider(c: Context, t: Th): View = View(c).apply {
        setBackgroundColor(t.stroke)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
    }

    fun sectionLabel(c: Context, s: String, t: Th): TextView = text(c, s.uppercase(), 10.5f, t.ink3).apply {
        letterSpacing = 0.14f
        setPadding(dp(c, 4), dp(c, 14), 0, dp(c, 6))
    }
}

