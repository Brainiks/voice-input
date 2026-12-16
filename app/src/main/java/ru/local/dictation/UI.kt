package ru.local.dictation

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Дизайн «Liquid Glass»: глубокий синий фон с цветными пятнами, многослойное стекло,
 * полупрозрачные панели с бликом по верхней кромке и мягкими акцентами.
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
        val glassBrd: Int, val glassHi: Int,
        val gradStart: Int, val gradEnd: Int, val gradInk: Int,
        val ok: Int, val warn: Int,
        val track: Int, val scrim: Int, val tabActive: Int,
        val softAccent: Int, val softAccentBrd: Int,
        val okSoft: Int, val warnSoft: Int, val dangerSoft: Int,
        val chipBg: Int, val chipBrd: Int,
    )

    val DARK = Th(
        true,
        Color.parseColor("#F2F6FF"), Color.parseColor("#B6C2DA"), Color.parseColor("#7E8BA5"),
        Color.parseColor("#26FFFFFF"), Color.parseColor("#33FFFFFF"),
        Color.parseColor("#17FFFFFF"), Color.parseColor("#57FFFFFF"),
        Color.parseColor("#A9C1FF"), Color.parseColor("#7EE0D2"), Color.parseColor("#FF8695"),
        Color.parseColor("#FF070B16"), Color.parseColor("#52060A16"), Color.parseColor("#24FFFFFF"),
        Color.parseColor("#2BFFFFFF"), Color.parseColor("#57FFFFFF"),
        Color.parseColor("#C8D6FF"), Color.parseColor("#8FE6DA"), Color.parseColor("#071022"),
        Color.parseColor("#6EE7A8"), Color.parseColor("#F2C27E"),
        Color.parseColor("#1FFFFFFF"), Color.parseColor("#8502050C"), Color.parseColor("#29FFFFFF"),
        Color.parseColor("#29A9C1FF"), Color.parseColor("#4DA9C1FF"),
        Color.parseColor("#296EE7A8"), Color.parseColor("#29F2C27E"), Color.parseColor("#26FF8695"),
        Color.parseColor("#14FFFFFF"), Color.parseColor("#21FFFFFF"),
    )

    val LIGHT = Th(
        false,
        Color.parseColor("#0F172A"), Color.parseColor("#46536B"), Color.parseColor("#7A869C"),
        Color.parseColor("#DBFFFFFF"), Color.parseColor("#F2FFFFFF"),
        Color.parseColor("#1A122037"), Color.parseColor("#33122037"),
        Color.parseColor("#3D63D9"), Color.parseColor("#0F9C8A"), Color.parseColor("#C63B4E"),
        Color.parseColor("#FFEEF2F9"), Color.parseColor("#8CFFFFFF"), Color.parseColor("#D9FFFFFF"),
        Color.parseColor("#F2FFFFFF"), Color.parseColor("#FFFFFFFF"),
        Color.parseColor("#3D63D9"), Color.parseColor("#0F9C8A"), Color.parseColor("#FFFFFF"),
        Color.parseColor("#16865A"), Color.parseColor("#A86A12"),
        Color.parseColor("#1F142346"), Color.parseColor("#571E2A46"), Color.parseColor("#E6FFFFFF"),
        Color.parseColor("#1A3D63D9"), Color.parseColor("#473D63D9"),
        Color.parseColor("#1F16865A"), Color.parseColor("#21A86A12"), Color.parseColor("#1CC63B4E"),
        Color.parseColor("#B3FFFFFF"), Color.parseColor("#1A142037"),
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

    // ---------- фон: глубокий синий и четыре мягких цветных пятна ----------
    private class BlobsView(c: Context, private val t: Th) : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        private fun blob(canvas: Canvas, w: Float, h: Float, cx: Float, cy: Float, r: Float, color: Int, alpha: Float) {
            val a = (alpha * 255f).toInt().coerceIn(0, 255)
            paint.shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    Color.argb(a, Color.red(color), Color.green(color), Color.blue(color)),
                    Color.argb((a * 0.55f).toInt(), Color.red(color), Color.green(color), Color.blue(color)),
                    Color.argb(0, Color.red(color), Color.green(color), Color.blue(color)),
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, paint)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(t.screen)
            val ww = width.toFloat()
            val hh = height.toFloat()
            if (ww <= 0f || hh <= 0f) return
            val k = if (t.dark) 1f else 0.3f
            blob(canvas, ww, hh, ww * 0.14f, hh * 0.09f, ww * 0.50f, Color.parseColor("#4C6DFF"), 0.52f * k)
            blob(canvas, ww, hh, ww * 0.94f, hh * 0.385f, ww * 0.45f, Color.parseColor("#17B8A2"), 0.40f * k)
            blob(canvas, ww, hh, ww * 0.28f, hh * 0.95f, ww * 0.56f, Color.parseColor("#8B6BFF"), 0.46f * k)
            blob(canvas, ww, hh, ww * 0.87f, hh * 0.73f, ww * 0.36f, Color.parseColor("#FF9A6B"), 0.14f * k)
            paint.shader = null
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

    fun gradient(c: Context, r: Number, colors: IntArray): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, colors,
    ).apply { cornerRadius = dp(c, r).toFloat() }

    /** Стеклянная панель Liquid Glass: градиент, блик по верхней кромке, тонкая светлая рамка. */
    class GlassDrawable(
        private val c: Context,
        private val t: Th,
        private val radiusPx: Float,
        fill: Int,
    ) : Drawable() {
        private val density = c.resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val rect = RectF()
        private val topColor: Int
        private val bottomColor: Int
        private val sheenColors: IntArray

        init {
            val isWhite = Color.red(fill) > 235 && Color.green(fill) > 235 && Color.blue(fill) > 235
            val a = Color.alpha(fill)
            topColor = if (isWhite) {
                if (t.dark) withAlpha(fill, (a * 1.12f).toInt().coerceIn(0, 255).coerceAtLeast(a + 4))
                else withAlpha(fill, a)
            } else {
                blendColors(fill, Color.WHITE, if (t.dark) 0.10f else 0.35f)
            }
            bottomColor = if (isWhite) {
                if (t.dark) withAlpha(fill, (a * 0.36f).toInt().coerceAtLeast(8))
                else withAlpha(fill, (a * 0.86f).toInt())
            } else {
                if (t.dark) withAlpha(fill, (a * 0.95f).toInt()) else fill
            }
            val s = if (t.dark) 0x24 else 0x8C
            sheenColors = intArrayOf(
                Color.argb(s, 255, 255, 255), 0x00FFFFFF, 0x00FFFFFF, 0x0FFFFFFF,
            )
        }

        override fun draw(canvas: Canvas) {
            val r = RectF(bounds)
            if (r.width() <= 0f || r.height() <= 0f) return
            path.reset()
            path.addRoundRect(r, radiusPx, radiusPx, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(path)

            // сбрасываем альфу: paint переиспользуется между кадрами (рамка выставляет свою)
            paint.alpha = 255
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                r.left, r.top, r.right, r.bottom,
                intArrayOf(topColor, bottomColor), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawRect(r, paint)

            paint.shader = LinearGradient(
                r.left, r.top, r.left + r.width() * 0.85f, r.top + r.height() * 0.85f,
                sheenColors, floatArrayOf(0f, 0.28f, 0.72f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawRect(r, paint)

            val hiH = minOf(r.height() * 0.35f, 28f * density)
            paint.shader = LinearGradient(
                0f, r.top, 0f, r.top + hiH,
                intArrayOf(t.glassHi, 0x00FFFFFF), null, Shader.TileMode.CLAMP,
            )
            canvas.drawRect(r.left, r.top, r.right, r.top + hiH, paint)
            canvas.restore()

            val inset = 0.5f * density
            r.inset(inset, inset)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = density
            paint.color = t.glassBrd
            canvas.drawRoundRect(r, radiusPx - inset, radiusPx - inset, paint)

            canvas.save()
            canvas.clipRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.top + radiusPx * 0.6f + 2f * density)
            paint.color = t.glassHi
            paint.strokeWidth = 1.1f * density
            val r2 = RectF(bounds)
            r2.inset(inset * 1.1f, inset * 1.1f)
            canvas.drawRoundRect(r2, radiusPx - inset, radiusPx - inset, paint)
            canvas.restore()
            paint.style = Paint.Style.FILL
        }

        override fun getOutline(outline: Outline) {
            outline.setRoundRect(bounds, radiusPx)
        }

        override fun onBoundsChange(bounds: android.graphics.Rect) {
            invalidateSelf()
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    fun panel(c: Context, t: Th, r: Number, fill: Int = t.glass): Drawable =
        GlassDrawable(c, t, dp(c, r).toFloat(), fill)

    fun capsuleBg(c: Context): GradientDrawable = gradient(
        c, 26,
        intArrayOf(Color.parseColor("#C8D6FF"), Color.parseColor("#8FE6DA")),
    )

    // ---------- текст ----------
    fun text(c: Context, s: CharSequence, size: Float, color: Int, bold: Boolean = false): TextView = TextView(c).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
        setLineSpacing(0f, 1.14f)
        includeFontPadding = false
    }

    fun medium(c: Context, s: CharSequence, size: Float, color: Int): TextView = TextView(c).apply {
        text = s
        textSize = size
        setTextColor(color)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setLineSpacing(0f, 1.14f)
        includeFontPadding = false
    }

    fun mono(c: Context, s: CharSequence, size: Float, color: Int, bold: Boolean = false): TextView = TextView(c).apply {
        text = s
        textSize = size
        setTextColor(color)
        typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
        letterSpacing = 0.04f
        includeFontPadding = false
    }

    fun eyebrow(c: Context, s: CharSequence, color: Int): TextView = mono(c, s.toString().uppercase(), 9.5f, color).apply {
        letterSpacing = 0.16f
    }

    /** Крупное число с градиентной заливкой, как «132» на главной. */
    class GradText(c: Context, s: CharSequence, sizeSp: Float, private val colors: IntArray) : TextView(c) {
        init {
            text = s
            textSize = sizeSp
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            includeFontPadding = false
            setLineSpacing(0f, 1f)
        }

        override fun onDraw(canvas: Canvas) {
            if (width > 0 && height > 0) {
                paint.shader = LinearGradient(
                    0f, 0f, width.toFloat(), height * 0.7f,
                    colors, null, Shader.TileMode.CLAMP,
                )
            }
            super.onDraw(canvas)
        }
    }

    fun gradText(c: Context, s: CharSequence, sizeSp: Float, colors: IntArray): TextView =
        GradText(c, s, sizeSp, colors)

    // ---------- кнопки ----------
    /** Маленькая «стеклянная» кнопка (используется в помощи и онбординге). */
    fun chip(c: Context, label: CharSequence, t: Th, action: () -> Unit): Button = Button(c).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        setTextColor(t.ink)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        stateListAnimator = null
        background = panel(c, t, 12, t.glass)
        elevation = 0f
        setPadding(dp(c, 10), 0, dp(c, 10), 0)
        minWidth = 0
        minHeight = 0
        setOnClickListener { Haptics.tap(c); action() }
    }

    /** Кнопка действия: основная с градиентом и иконкой или стеклянная. */
    fun button(c: Context, label: String, t: Th, primary: Boolean, glyph: Int? = null, heightDp: Int = 44, action: () -> Unit): LinearLayout {
        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(c, 10), 0, dp(c, 10), 0)
            isClickable = true
            minimumHeight = dp(c, heightDp)
            if (primary) {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, intArrayOf(t.gradStart, t.gradEnd),
                ).apply { cornerRadius = dp(c, 16).toFloat() }
                elevation = dp(c, 3).toFloat()
            } else {
                background = panel(c, t, 16, t.chipBg)
            }
        }
        val fg = if (primary) t.gradInk else t.ink
        if (glyph != null) {
            val g = GlyphView(c, glyph).apply { tint = fg }
            row.addView(g, LinearLayout.LayoutParams(dp(c, 17), dp(c, 17)).apply { marginEnd = dp(c, 7) })
        }
        val tv = medium(c, label, 12f, fg)
        tv.gravity = Gravity.CENTER
        row.addView(tv)
        row.setOnClickListener {
            Haptics.tap(c)
            action()
        }
        return row
    }

    /** Небольшая кнопка-пилюля для строк чек-листа и очистки. */
    fun miniButton(c: Context, label: String, t: Th, danger: Boolean = false, action: () -> Unit): TextView = TextView(c).apply {
        text = label
        textSize = 11f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(if (danger) t.danger else t.accent)
        gravity = Gravity.CENTER
        background = if (danger) radius(c, t.dangerSoft, 15, null)
        else radius(c, t.softAccent, 15, t.softAccentBrd)
        setPadding(dp(c, 12), 0, dp(c, 12), 0)
        minimumHeight = dp(c, 30)
        isClickable = true
        setOnClickListener {
            Haptics.tap(c)
            action()
        }
    }

    /** Тумблер как в макете: капсула с градиентом и белым кружком. */
    class Toggle(private val c: Context, private val th: Th, initial: Boolean, private val onChange: (Boolean) -> Unit) : FrameLayout(c) {
        private val track = View(c)
        private val thumb = View(c).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            elevation = dp(c, 2).toFloat()
        }
        var checked = initial
            private set

        init {
            layoutParams = LayoutParams(dp(c, 46), dp(c, 27))
            isClickable = true
            contentDescription = "Переключатель"
            addView(track, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(thumb, LayoutParams(dp(c, 21), dp(c, 21)).apply {
                leftMargin = dp(c, 3)
                topMargin = dp(c, 3)
            })
            setChecked(initial, false)
            setOnClickListener { Haptics.tap(c); setChecked(!checked, true) }
        }

        fun setChecked(v: Boolean, notify: Boolean) {
            checked = v
            track.background = if (v) {
                GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(th.accent, th.accent2)).apply {
                    cornerRadius = dp(c, 13.5f).toFloat()
                }
            } else {
                radius(c, th.track, 13.5f, th.chipBrd)
            }
            thumb.animate().translationX(if (v) dp(c, 19).toFloat() else 0f).setDuration(170).start()
            if (notify) onChange(v)
        }
    }

    fun iconBtn(c: Context, glyph: String, t: Th, desc: String, action: () -> Unit): TextView = TextView(c).apply {
        text = glyph
        textSize = 16f
        gravity = Gravity.CENTER
        setTextColor(t.ink)
        contentDescription = desc
        background = panel(c, t, 21, t.glass)
        elevation = 0f
        setOnClickListener { Haptics.tap(c); action() }
    }

    /** Капсула записи для клавиатуры и онбординга. */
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
        private fun cDp(v: Number) = dp(c, v)

        init {
            background = gradient(c, 24, intArrayOf(t.gradStart, t.gradEnd))
            clipToOutline = true
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                outlineSpotShadowColor = Color.parseColor("#8FA9C1FF")
                outlineAmbientShadowColor = Color.parseColor("#667EE0D2")
            }
            elevation = dp(c, 6).toFloat()
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(c, 48))
            pill.addView(dot, LinearLayout.LayoutParams(cDp(9), cDp(9)).apply { marginEnd = cDp(10) })
            dot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(t.gradInk) }
            label.text = "Начать запись"
            label.textSize = 14f
            label.setTextColor(t.gradInk)
            label.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            pill.addView(label)
            time.text = "0:00"
            time.textSize = 12f
            time.setTextColor(t.gradInk)
            time.alpha = 0.9f
            time.visibility = View.GONE
            pill.addView(time, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = cDp(10)
            })
            addView(pill)
            setOnClickListener { Haptics.tap(c); onRecord?.invoke() }
        }

        fun setRecording(on: Boolean) {
            recording = on
            if (on) {
                background = gradient(c, 24, intArrayOf(Color.parseColor("#FFB0BA"), Color.parseColor("#FF7C8D")))
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(c, 2).toFloat()
                    setColor(Color.parseColor("#31060D"))
                }
                label.setTextColor(Color.parseColor("#31060D"))
                time.setTextColor(Color.parseColor("#31060D"))
                label.text = "Остановить"
                time.visibility = View.VISIBLE
            } else {
                background = gradient(c, 24, intArrayOf(t.gradStart, t.gradEnd))
                dot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(t.gradInk) }
                label.setTextColor(t.gradInk)
                time.setTextColor(t.gradInk)
                label.text = "Начать запись"
                time.visibility = View.GONE
            }
        }

        fun setElapsed(ms: Long) {
            val s = ms / 1000
            time.text = "%d:%02d".format(s / 60, s % 60)
        }
    }

    /** Большая круглая кнопка записи на экране «Диктовка». */
    class RecordOrb(private val c: Context, private val t: Th) : FrameLayout(c) {
        private val ring = View(c)
        private val core = FrameLayout(c)
        private val glyph = GlyphView(c, G.MIC)
        private var recording = false
        var onRecord: (() -> Unit)? = null

        init {
            layoutParams = LayoutParams(dp(c, 90), dp(c, 90))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                if (t.dark) Color.parseColor("#38FFFFFF") else Color.parseColor("#E6FFFFFF"),
                if (t.dark) Color.parseColor("#0DFFFFFF") else Color.parseColor("#99FFFFFF"),
            )).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(c, 1), t.glassBrd)
            }
            elevation = dp(c, 4).toFloat()
            isClickable = true
            contentDescription = "Начать запись"

            ring.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(c, 2), t.danger)
            }
            ring.visibility = View.INVISIBLE
            addView(ring, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

            core.background = coreBg(false)
            core.elevation = dp(c, 4).toFloat()
            glyph.tint = t.gradInk
            core.addView(glyph, LayoutParams(dp(c, 28), dp(c, 28)).apply { gravity = Gravity.CENTER })
            addView(core, LayoutParams(dp(c, 66), dp(c, 66)).apply { gravity = Gravity.CENTER })

            setOnClickListener {
                Haptics.tap(c)
                onRecord?.invoke()
            }
        }

        private fun coreBg(red: Boolean): GradientDrawable = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (red) intArrayOf(Color.parseColor("#FFB0BA"), Color.parseColor("#FF7C8D"))
            else intArrayOf(t.gradStart, t.gradEnd),
        ).apply { shape = GradientDrawable.OVAL }

        fun setRecording(on: Boolean) {
            recording = on
            core.background = coreBg(on)
            glyph.tint = if (on) Color.parseColor("#31060D") else t.gradInk
            contentDescription = if (on) "Остановить запись" else "Начать запись"
            ring.animate().cancel()
            if (on) {
                ring.visibility = View.VISIBLE
                pulse()
            } else {
                ring.visibility = View.INVISIBLE
                ring.scaleX = 1f
                ring.scaleY = 1f
                ring.alpha = 0f
            }
        }

        private val pulser = object : Runnable {
            override fun run() {
                if (!recording) return
                ring.scaleX = 1f
                ring.scaleY = 1f
                ring.alpha = 0.75f
                ring.animate()
                    .scaleX(1.26f).scaleY(1.26f).alpha(0f)
                    .setDuration(1300)
                    .withEndAction { if (recording) run() }
                    .start()
            }
        }

        private fun pulse() = post(pulser)

        override fun onDetachedFromWindow() {
            removeCallbacks(pulser)
            super.onDetachedFromWindow()
        }
    }

    /** Полосы громкости. level — 0..1. */
    class Bars(c: Context, var count: Int = 21, private val t: Th?) : View(c) {
        var level = 0f
        var active = false
        private var phase = 0f
        private var provider: (() -> Float)? = null
        private val heights = FloatArray(count)
        private val base = FloatArray(count)
        private val safeT: Th = t ?: th(c)

        init {
            for (i in 0 until count) {
                base[i] = 0.16f + abs(sin(i * 0.55f)) * 0.34f
                heights[i] = base[i]
            }
        }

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
                    val amp = maxOf(0.24f, target.coerceIn(0f, 1f))
                    val wob = 0.55f + 0.45f * abs(sin((phase + i * 0.7f)))
                    maxOf(0.10f, amp * wob)
                } else base[i]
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
            val gap = w * 0.024f
            val bw = (w - gap * (count - 1)) / count
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(safeT.accent, safeT.accent2), null, Shader.TileMode.CLAMP)
            paint.alpha = if (active || provider != null) 235 else 185
            val cy = h / 2f
            for (i in 0 until count) {
                val v = heights.getOrElse(i) { base.getOrElse(i) { 0.2f } }
                val bh = (h * 0.94f * v).coerceAtLeast(h * 0.10f)
                val x = i * (bw + gap)
                val rr = minOf(bw / 2f, h * 0.5f)
                canvas.drawRoundRect(x, cy - bh / 2f, x + bw, cy + bh / 2f, rr, rr, paint)
            }
        }
    }

    /** Недельный график из стеклянной карточки на главной. */
    class WeekBars(c: Context, private val t: Th, private var data: IntArray) : View(c) {
        fun update(d: IntArray) {
            data = d
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val n = 7
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val gap = dp(context, 6).toFloat()
            val bw = (w - gap * (n - 1)) / n
            val max = data.maxOrNull() ?: 0
            val has = max > 0
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val radius = dp(context, 7).toFloat()
            val placeholder = floatArrayOf(0.34f, 0.56f, 0.44f, 0.72f, 0.50f, 0.92f, 0.66f)
            for (i in 0 until n) {
                val frac = if (!has) placeholder[i] else data.getOrElse(i) { 0 } / max.toFloat()
                val bh = (h * frac).coerceAtLeast(dp(context, 5).toFloat())
                val x = i * (bw + gap)
                val top = h - bh
                paint.shader = LinearGradient(0f, top, 0f, h, intArrayOf(t.accent, t.accent2), null, Shader.TileMode.CLAMP)
                paint.alpha = if (!has) 150 else if (i == n - 1) 255 else 185
                canvas.drawRoundRect(RectF(x, top, x + bw, h), radius, radius, paint)
            }
        }
    }

    /** Стеклянный контейнер с «линзой». */
    fun glassField(c: Context, t: Th, child: View, minH: Int): FrameLayout {
        val f = FrameLayout(c)
        f.background = panel(c, t, 26, t.field)
        f.addView(child)
        f.minimumHeight = minH
        return f
    }

    fun divider(c: Context, t: Th): View = View(c).apply {
        setBackgroundColor(t.stroke)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
    }

    fun sectionLabel(c: Context, s: String, t: Th): TextView = mono(c, s.toString().uppercase(), 9f, t.ink3).apply {
        letterSpacing = 0.16f
        setPadding(dp(c, 4), dp(c, 18), 0, dp(c, 9))
    }
}

internal fun withAlpha(color: Int, alpha: Int): Int =
    (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

internal fun blendColors(a: Int, b: Int, k: Float): Int {
    fun mix(x: Int, y: Int) = (x + (y - x) * k).roundToInt().coerceIn(0, 255)
    return Color.argb(
        mix(Color.alpha(a), Color.alpha(b)),
        mix(Color.red(a), Color.red(b)),
        mix(Color.green(a), Color.green(b)),
        mix(Color.blue(a), Color.blue(b)),
    )
}
