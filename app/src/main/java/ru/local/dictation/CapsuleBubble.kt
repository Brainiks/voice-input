package ru.local.dictation

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Плавающая капсула: в покое — полупрозрачный круг с микрофоном, при записи раскрывается
 * в пилюлю с отменой, волнами, таймером и галочкой. Одна реализация для клавиатуры
 * (TYPE_APPLICATION_OVERLAY) и для спец. возможностей (TYPE_ACCESSIBILITY_OVERLAY).
 */
class CapsuleBubble(
    private val context: Context,
    private val windowType: Int,
    private val draggable: Boolean = false,
    private val bottomAnchored: Boolean = false,
) {

    enum class Mode { IDLE, RECORDING, BUSY }

    var onStart: (() -> Unit)? = null
    var onStop: (() -> Unit)? = null
    var onCancel: (() -> Unit)? = null
    var onAccept: (() -> Unit)? = null

    /** Уровень микрофона 0..1 для волн в капсуле. */
    var levelProvider: (() -> Float)? = null

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = context.getSharedPreferences("dictation", Context.MODE_PRIVATE)
    private val circle = dp(63)
    private val capsule = dp(186)
    /** Небольшой запас, чтобы кромка не обрезалась по краю окна. */
    private val pad = dp(2)
    private var view: Surface? = null
    private var lp: WindowManager.LayoutParams? = null
    private var mode = Mode.IDLE
    private var expand = 0f
    private var anim: ValueAnimator? = null
    private val holdToTalk = prefs.getBoolean("hold_to_talk", true)

    val isShown: Boolean get() = view != null
    val currentMode: Mode get() = mode

    private fun dp(v: Int): Int = UI.dp(context, v)

    fun show(x: Int = 0, y: Int = 0) {
        if (view != null) return
        if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY && !canDraw(context)) return
        val v = Surface(context)
        val params = WindowManager.LayoutParams(
            circle + pad * 2,
            circle + pad * 2,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                (if (bottomAnchored) 0 else
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN),
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (bottomAnchored) {
                gravity = Gravity.BOTTOM or Gravity.END
                this.x = dp(16)
                this.y = dp(140)
            } else {
                gravity = Gravity.TOP or Gravity.START
                this.x = x
                this.y = y
                if (draggable && prefs.getBoolean("bubble_moved", false)) {
                    val metrics = context.resources.displayMetrics
                    this.x = prefs.getInt("bubble_x", x).coerceIn(0, (metrics.widthPixels - circle).coerceAtLeast(0))
                    this.y = prefs.getInt("bubble_y", y).coerceIn(0, (metrics.heightPixels - circle).coerceAtLeast(0))
                }
            }
        }
        if (runCatching { wm.addView(v, params) }.isFailure) return
        view = v
        lp = params
        v.alpha = 0f
        v.animate().alpha(1f).setDuration(180).start()
        sync(animate = false)
    }

    fun hide() {
        anim?.cancel()
        anim = null
        val v = view ?: return
        runCatching { wm.removeView(v) }
        view = null
        lp = null
        expand = 0f
        mode = Mode.IDLE
    }

    fun setMode(m: Mode) {
        if (m == mode && view != null) return
        mode = m
        sync(animate = true)
    }

    /** Подвинуть капсулу, если пользователь ещё не перетаскивал её сам. */
    fun reposition(x: Int, y: Int) {
        if (bottomAnchored || draggable && prefs.getBoolean("bubble_moved", false)) return
        val p = lp ?: return
        val v = view ?: return
        if (p.x == x && p.y == y) return
        p.x = x
        p.y = y
        runCatching { wm.updateViewLayout(v, p) }
    }

    private fun sync(animate: Boolean) {
        val v = view ?: return
        v.applyMode(mode)
        val target = if (mode == Mode.IDLE) 0f else 1f
        anim?.cancel()
        if (!animate) {
            expand = target
            resize()
            v.invalidate()
            return
        }
        anim = ValueAnimator.ofFloat(expand, target).apply {
            duration = if (target > expand) 375L else 275L
            interpolator = if (target > expand) DecelerateInterpolator()
            else android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener {
                expand = it.animatedValue as Float
                resize()
                bubbleView()?.invalidate()
            }
            start()
        }
    }

    private fun bubbleView(): Surface? = view

    private fun resize() {
        val v = view ?: return
        val p = lp ?: return
        val w = (circle + (capsule - circle) * expand).roundToInt().coerceIn(circle, capsule)
        if (p.width == w) return
        if (!bottomAnchored) {
            val right = p.x + p.width
            p.x = (right - w).coerceAtLeast(0)
        }
        p.width = w
        runCatching { wm.updateViewLayout(v, p) }
    }

    private fun savePosition() {
        val p = lp ?: return
        prefs.edit()
            .putBoolean("bubble_moved", true)
            .putInt("bubble_x", p.x)
            .putInt("bubble_y", p.y)
            .apply()
    }

    private inner class Surface(c: Context) : View(c) {

        private var modeNow: Mode = Mode.IDLE
        /** Последний «живой» режим: во время сворачивания капсула дорисовывается им, без рывка. */
        private var lastLiveMode: Mode = Mode.RECORDING
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tmp = RectF()
        private val path = Path()
        private var pressed = 0
        private val heights = FloatArray(9)
        private var phase = 0f

        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        private var holdPending = false
        private var holding = false
        private var holdStart = 0L
        private var cancelled = false

        private val holdRunnable = Runnable {
            holdPending = false
            holding = true
            holdStart = SystemClock.uptimeMillis()
            fire(2)
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(holdRunnable)
            super.onDetachedFromWindow()
        }

        private val dark = UI.isDark(context)
        private val micColors = if (dark) {
            intArrayOf(Color.parseColor("#8DE2FF"), Color.parseColor("#A98CFF"), Color.parseColor("#F08BFF"))
        } else {
            intArrayOf(Color.parseColor("#1E8BFF"), Color.parseColor("#6B4EE6"), Color.parseColor("#B92BD6"))
        }
        private val crossColor = if (dark) Color.parseColor("#FF8E8E") else Color.parseColor("#D9465C")
        private val checkColor = if (dark) Color.parseColor("#79E6AC") else Color.parseColor("#1E9E63")

        private val sideR = dpf(15f)
        private val sideInset = dpf(26f)

        init {
            contentDescription = "Голосовой ввод"
            isClickable = true
        }

        fun applyMode(m: Mode) {
            modeNow = m
            if (m != Mode.IDLE) lastLiveMode = m
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val k = expand.coerceIn(0f, 1f)
            val contentW = width - padf * 2
            val contentH = height - padf * 2
            if (contentW <= 0f || contentH <= 0f) return

            canvas.save()
            canvas.translate(padf, padf)

            val cy = contentH / 2f
            val live = ((k - 0.30f) / 0.70f).coerceIn(0f, 1f)
            val micK = (1f - k * 2.4f).coerceIn(0f, 1f)

            // при сворачивании дорисовываем прежний «живой» режим, чтобы не было рывка
            val visualMode = if (modeNow == Mode.IDLE && k > 0.02f) lastLiveMode else modeNow
            val recording = visualMode == Mode.RECORDING

            val radius = contentH * 0.30f + (contentH / 2f - contentH * 0.30f) * k
            drawGlass(canvas, contentW, contentH, radius, k, recording)

            if (micK > 0.01f) {
                val s = contentH / dpf(56f) * (0.88f + 0.12f * micK)
                canvas.save()
                canvas.scale(s, s, contentW / 2f, cy)
                drawMic(canvas, contentW / 2f, cy, micK)
                canvas.restore()
            }

            if (live > 0.01f) {
                drawSide(canvas, sideInset, cy, live * if (visualMode == Mode.BUSY) 0.45f else 1f, cancel = true)
                drawSide(canvas, contentW - sideInset, cy, live * if (visualMode == Mode.BUSY) 0.35f else 1f, cancel = false)
                if (recording) drawBars(canvas, contentW / 2f, cy, live) else drawSpinner(canvas, contentW / 2f, cy, live)
            }

            if (live > 0.01f) {
                if (pressed == 1) drawPress(canvas, sideInset, cy, live, sideR)
                if (pressed == 3) drawPress(canvas, contentW - sideInset, cy, live, sideR)
            } else if (pressed != 0) {
                drawPress(canvas, contentW / 2f, cy, 1f, contentH / 2f)
            }

            canvas.restore()
            if (modeNow != Mode.IDLE || pressed != 0) postInvalidateDelayed(40)
        }

        private val padf: Float get() = pad.toFloat()

        /**
         * Общий фон кнопки и капсулы: тёмная полупрозрачная основа,
         * фиолетово-розовый градиент, блик сверху и тонкая кромка.
         * Радиус плавно переходит от скруглённого квадрата к пилюле.
         */
        private fun drawGlass(canvas: Canvas, w: Float, h: Float, r: Float, k: Float, recording: Boolean) {
            tmp.set(0f, 0f, w, h)
            paint.style = Paint.Style.FILL
            paint.shader = null

            // тёмная полупрозрачная основа
            paint.color = Color.parseColor(if (dark) "#64141028" else "#75141028")
            canvas.drawRoundRect(tmp, r, r, paint)

            // фиолетово-розовый градиент поверх — вместо ореола
            paint.shader = LinearGradient(
                0f, 0f, w, h,
                if (recording) intArrayOf(Color.parseColor("#66FF5B7A"), Color.parseColor("#4AC026D3"))
                else intArrayOf(Color.parseColor("#666E5BFF"), Color.parseColor("#4AC026D3")),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(tmp, r, r, paint)
            paint.shader = null

            // блик сверху
            paint.shader = LinearGradient(
                0f, 0f, 0f, h * 0.55f,
                intArrayOf(Color.parseColor("#2CFFFFFF"), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(tmp, r, r, paint)
            paint.shader = null

            // кромка
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dpf(1f)
            paint.color = Color.parseColor(if (recording) "#A1FF8FA3" else "#4AFFFFFF")
            tmp.set(dpf(0.5f), dpf(0.5f), w - dpf(0.5f), h - dpf(0.5f))
            canvas.drawRoundRect(tmp, r, r, paint)

            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }

        private fun drawMic(canvas: Canvas, cx: Float, cy: Float, k: Float) {
            val a = (255 * k).toInt().coerceIn(0, 255)
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                cx, cy - dpf(12f), cx, cy + dpf(12f),
                micColors, null, Shader.TileMode.CLAMP,
            )
            paint.alpha = a
            tmp.set(cx - dpf(4.3f), cy - dpf(10.4f), cx + dpf(4.3f), cy + dpf(3.2f))
            canvas.drawRoundRect(tmp, dpf(4.3f), dpf(4.3f), paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dpf(2.4f)
            paint.strokeCap = Paint.Cap.ROUND
            path.reset()
            tmp.set(cx - dpf(8.4f), cy - dpf(3.6f), cx + dpf(8.4f), cy + dpf(7.8f))
            path.addArc(tmp, 14f, 152f)
            canvas.drawPath(path, paint)
            canvas.drawLine(cx, cy + dpf(7.4f), cx, cy + dpf(11.2f), paint)

            paint.shader = null
            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }

        private fun drawSide(canvas: Canvas, cx: Float, cy: Float, k: Float, cancel: Boolean) {
            if (k <= 0.01f) return
            val a = (255 * k).toInt().coerceIn(0, 255)

            paint.style = Paint.Style.FILL
            paint.shader = null
            paint.color = if (dark) Color.WHITE else Color.parseColor("#122037")
            paint.alpha = (20 * k).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, sideR, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dpf(1f)
            paint.alpha = (46 * k).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, sideR, paint)

            paint.strokeWidth = dpf(2f)
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = if (cancel) crossColor else checkColor
            paint.alpha = a
            if (cancel) {
                val d = dpf(4.2f)
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, paint)
                canvas.drawLine(cx + d, cy - d, cx - d, cy + d, paint)
            } else {
                path.reset()
                path.moveTo(cx - dpf(5.2f), cy + dpf(0.3f))
                path.lineTo(cx - dpf(1.2f), cy + dpf(4.4f))
                path.lineTo(cx + dpf(5.4f), cy - dpf(4.4f))
                canvas.drawPath(path, paint)
            }
            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }

        private fun drawBars(canvas: Canvas, cx: Float, cy: Float, k: Float) {
            if (k <= 0.01f) return
            val level = (levelProvider?.invoke() ?: 0f).coerceIn(0f, 1f)
            phase += 0.22f
            val bw = dpf(2.6f)
            val gap = dpf(2.1f)
            val total = heights.size * bw + (heights.size - 1) * gap
            var x = cx - total / 2f

            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                cx, cy - dpf(8f), cx, cy + dpf(8f),
                micColors, null, Shader.TileMode.CLAMP,
            )
            paint.alpha = (255 * k).toInt().coerceIn(0, 255)
            for (i in heights.indices) {
                val wobble = 0.35f + 0.65f * abs(sin(phase + i * 0.9f))
                val v = (0.16f + level * wobble).coerceIn(0.08f, 1f)
                heights[i] += (v - heights[i]) * 0.3f
                val bh = dpf(3.5f) + heights[i] * dpf(11f)
                tmp.set(x, cy - bh / 2f, x + bw, cy + bh / 2f)
                canvas.drawRoundRect(tmp, bw / 2f, bw / 2f, paint)
                x += bw + gap
            }
            paint.shader = null
            paint.alpha = 255
        }

        private fun drawSpinner(canvas: Canvas, cx: Float, cy: Float, k: Float) {
            if (k <= 0.01f) return
            val angle = (System.currentTimeMillis() / 4 % 360).toFloat()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dpf(2.2f)
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = if (dark) Color.WHITE else Color.parseColor("#3C4757")
            paint.alpha = (255 * k).toInt().coerceIn(0, 255)
            tmp.set(cx - dpf(7f), cy - dpf(7f), cx + dpf(7f), cy + dpf(7f))
            path.reset()
            path.addArc(tmp, angle, 250f)
            canvas.drawPath(path, paint)
            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }

        private fun drawPress(canvas: Canvas, cx: Float, cy: Float, k: Float, r: Float) {
            paint.style = Paint.Style.FILL
            paint.color = if (dark) Color.WHITE else Color.parseColor("#122037")
            paint.alpha = (44 * k).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, r - dpf(1f), paint)
            paint.alpha = 255
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val dx = (event.rawX - downX).toInt()
            val dy = (event.rawY - downY).toInt()
            val slop = dpf(6f)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val p = lp
                    downX = event.rawX
                    downY = event.rawY
                    startX = p?.x ?: 0
                    startY = p?.y ?: 0
                    dragging = false
                    cancelled = false
                    holding = false
                    holdPending = false
                    pressed = 0
                    if (modeNow == Mode.IDLE && holdToTalk) {
                        pressed = 2
                        holdPending = true
                        postDelayed(holdRunnable, 180L)
                    } else {
                        pressed = zoneAt(event.x, event.y)
                    }
                    invalidate()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (holdPending && (abs(dx) > slop || abs(dy) > slop)) {
                        removeCallbacks(holdRunnable)
                        holdPending = false
                        pressed = 0
                    }
                    if (!holdPending && !holding && modeNow == Mode.IDLE && draggable) {
                        if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                            dragging = true
                            pressed = 0
                        }
                        if (dragging) {
                            val p = lp ?: return true
                            val metrics = context.resources.displayMetrics
                            p.x = (startX + dx).coerceIn(0, (metrics.widthPixels - p.width).coerceAtLeast(0))
                            p.y = (startY + dy).coerceIn(0, (metrics.heightPixels - p.height).coerceAtLeast(0))
                            runCatching { wm.updateViewLayout(this, p) }
                        }
                        return true
                    }
                    // Свайп влево по капсуле — отмена записи.
                    if (!cancelled && modeNow == Mode.RECORDING && event.rawX - downX < -dpf(52f)) {
                        cancelled = true
                        holding = false
                        holdPending = false
                        removeCallbacks(holdRunnable)
                        pressed = 0
                        invalidate()
                        onCancel?.invoke()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    removeCallbacks(holdRunnable)
                    if (cancelled) {
                        cancelled = false
                        holding = false
                        holdPending = false
                        pressed = 0
                        invalidate()
                        return true
                    }
                    if (holdPending) {
                        holdPending = false
                        pressed = 0
                        fire(2)
                        invalidate()
                        return true
                    }
                    if (holding) {
                        val held = SystemClock.uptimeMillis() - holdStart
                        holding = false
                        pressed = 0
                        if (held >= 400L) onStop?.invoke()
                        invalidate()
                        return true
                    }
                    if (dragging) {
                        dragging = false
                        savePosition()
                    } else {
                        val z = zoneAt(event.x, event.y)
                        if (z != 0 && z == pressed) fire(z)
                    }
                    pressed = 0
                    invalidate()
                }
                MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(holdRunnable)
                    val wasHolding = holding
                    dragging = false
                    holdPending = false
                    holding = false
                    cancelled = false
                    pressed = 0
                    invalidate()
                    if (wasHolding) onStop?.invoke()
                }
            }
            return true
        }

        private fun zoneAt(x: Float, y: Float): Int {
            val contentH = height - padf * 2
            val cy = padf + contentH / 2f
            if (modeNow == Mode.IDLE) {
                return if (hypot(x - width / 2f, y - cy) <= circle / 2f + dpf(8f)) 2 else 0
            }
            if (modeNow == Mode.BUSY) return 0
            val contentW = width - padf * 2
            if (hypot(x - (padf + sideInset), y - cy) <= sideR + dpf(6f)) return 1
            if (hypot(x - (padf + contentW - sideInset), y - cy) <= sideR + dpf(6f)) return 3
            return 0
        }

        private fun fire(zone: Int) {
            Haptics.tap(context)
            when (modeNow) {
                Mode.IDLE -> onStart?.invoke()
                Mode.RECORDING -> when (zone) {
                    1 -> onCancel?.invoke()
                    2 -> onStop?.invoke()
                    3 -> onAccept?.invoke()
                }
                Mode.BUSY -> Unit
            }
        }

        private fun dpf(v: Float): Float = v * resources.displayMetrics.density

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

    companion object {
        fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)
    }
}

