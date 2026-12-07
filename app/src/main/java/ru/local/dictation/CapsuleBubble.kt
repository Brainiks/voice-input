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
    private val circle = dp(56)
    private val capsule = dp(196)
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
            circle,
            circle,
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
            duration = 210
            interpolator = DecelerateInterpolator()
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
        private val glassTop = if (dark) Color.parseColor("#B81B2231") else Color.parseColor("#E6FFFFFF")
        private val glassBottom = if (dark) Color.parseColor("#7A0B0F17") else Color.parseColor("#B8E9EEF8")
        private val rim = if (dark) Color.parseColor("#38FFFFFF") else Color.parseColor("#29122037")
        private val micColors = if (dark) {
            intArrayOf(Color.parseColor("#8DE2FF"), Color.parseColor("#A98CFF"), Color.parseColor("#F08BFF"))
        } else {
            intArrayOf(Color.parseColor("#1E8BFF"), Color.parseColor("#6B4EE6"), Color.parseColor("#B92BD6"))
        }
        private val crossColor = if (dark) Color.parseColor("#FF8E8E") else Color.parseColor("#D9465C")
        private val checkColor = if (dark) Color.parseColor("#79E6AC") else Color.parseColor("#1E9E63")

        private val sideR = dpf(18f)
        private val sideInset = dpf(28f)

        init {
            contentDescription = "Голосовой ввод"
            isClickable = true
        }

        fun applyMode(m: Mode) {
            modeNow = m
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            val cy = h / 2f
            val k = expand.coerceIn(0f, 1f)
            val w = width.toFloat()

            if (modeNow == Mode.IDLE) {
                drawShell(canvas, 0f, w, h, 1f, recording = false)
                drawMic(canvas, w / 2f, cy, 1f)
                if (pressed != 0) drawPress(canvas, w / 2f, cy, 1f, dpf(24f))
                return
            }

            val live = ((k - 0.45f) / 0.55f).coerceIn(0f, 1f)
            drawShell(canvas, 0f, w, h, k, recording = modeNow == Mode.RECORDING)

            val leftCx = sideInset
            val rightCx = w - sideInset
            drawSide(canvas, leftCx, cy, live * if (modeNow == Mode.BUSY) 0.45f else 1f, cancel = true)
            drawSide(canvas, rightCx, cy, live * if (modeNow == Mode.BUSY) 0.4f else 1f, cancel = false)

            if (modeNow == Mode.RECORDING) {
                drawBars(canvas, w / 2f, cy, live)
            } else {
                drawSpinner(canvas, w / 2f, cy, live)
            }

            if (pressed == 1) drawPress(canvas, leftCx, cy, live, sideR)
            if (pressed == 3) drawPress(canvas, rightCx, cy, live, sideR)
            postInvalidateDelayed(50)
        }

        private fun drawShell(canvas: Canvas, left: Float, right: Float, h: Float, k: Float, recording: Boolean) {
            if (k <= 0.01f) return
            val a = (255 * k).toInt().coerceIn(0, 255)
            val r = h / 2f

            paint.style = Paint.Style.FILL
            paint.shader = null
            paint.color = Color.parseColor("#33000000")
            paint.alpha = (70 * k).toInt().coerceIn(0, 255)
            tmp.set(left, dpf(3f), right, h + dpf(3f))
            canvas.drawRoundRect(tmp, r, r, paint)

            paint.shader = LinearGradient(
                left, 0f, right, h,
                if (recording) intArrayOf(Color.parseColor("#9E2B2430"), Color.parseColor("#7A141820"))
                else intArrayOf(glassTop, glassBottom),
                null, Shader.TileMode.CLAMP,
            )
            paint.alpha = a
            tmp.set(left, 0f, right, h)
            canvas.drawRoundRect(tmp, r, r, paint)

            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dpf(1f)
            paint.color = if (recording) Color.parseColor("#73FF5B6E") else rim
            paint.alpha = a
            tmp.set(left + dpf(0.5f), dpf(0.5f), right - dpf(0.5f), h - dpf(0.5f))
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
            tmp.set(cx - dpf(3.9f), cy - dpf(9.8f), cx + dpf(3.9f), cy + dpf(2.8f))
            canvas.drawRoundRect(tmp, dpf(3.9f), dpf(3.9f), paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dpf(2.2f)
            paint.strokeCap = Paint.Cap.ROUND
            path.reset()
            tmp.set(cx - dpf(7.2f), cy - dpf(3.2f), cx + dpf(7.2f), cy + dpf(7.4f))
            path.addArc(tmp, 14f, 152f)
            canvas.drawPath(path, paint)
            canvas.drawLine(cx, cy + dpf(7f), cx, cy + dpf(10.6f), paint)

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

            paint.strokeWidth = dpf(2.2f)
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = if (cancel) crossColor else checkColor
            paint.alpha = a
            if (cancel) {
                val d = dpf(5.2f)
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, paint)
                canvas.drawLine(cx + d, cy - d, cx - d, cy + d, paint)
            } else {
                path.reset()
                path.moveTo(cx - dpf(6.2f), cy + dpf(0.4f))
                path.lineTo(cx - dpf(1.4f), cy + dpf(5.2f))
                path.lineTo(cx + dpf(6.4f), cy - dpf(5.2f))
                canvas.drawPath(path, paint)
            }
            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }

        private fun drawBars(canvas: Canvas, cx: Float, cy: Float, k: Float) {
            if (k <= 0.01f) return
            val level = (levelProvider?.invoke() ?: 0f).coerceIn(0f, 1f)
            phase += 0.22f
            val bw = dpf(2.8f)
            val gap = dpf(2.4f)
            val total = heights.size * bw + (heights.size - 1) * gap
            var x = cx - total / 2f

            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                cx, cy - dpf(9f), cx, cy + dpf(9f),
                micColors, null, Shader.TileMode.CLAMP,
            )
            paint.alpha = (255 * k).toInt().coerceIn(0, 255)
            for (i in heights.indices) {
                val wobble = 0.35f + 0.65f * abs(sin(phase + i * 0.9f))
                val v = (0.16f + level * wobble).coerceIn(0.08f, 1f)
                heights[i] += (v - heights[i]) * 0.3f
                val bh = dpf(4f) + heights[i] * dpf(14f)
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
            paint.strokeWidth = dpf(2.4f)
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = if (dark) Color.WHITE else Color.parseColor("#3C4757")
            paint.alpha = (255 * k).toInt().coerceIn(0, 255)
            tmp.set(cx - dpf(8f), cy - dpf(8f), cx + dpf(8f), cy + dpf(8f))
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
            val cy = height / 2f
            if (modeNow == Mode.IDLE) {
                return if (hypot(x - width / 2f, y - cy) <= circle / 2f + dpf(6f)) 2 else 0
            }
            if (modeNow == Mode.BUSY) return 0
            if (hypot(x - sideInset, y - cy) <= sideR + dpf(6f)) return 1
            if (hypot(x - (width - sideInset), y - cy) <= sideR + dpf(6f)) return 3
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
