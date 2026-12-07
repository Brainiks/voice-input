package ru.local.dictation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.min

class MicOverlay(private val context: Context) {

    enum class Mode { IDLE, RECORDING, BUSY, READY }

    var onStart: (() -> Unit)? = null
    var onStop: (() -> Unit)? = null
    var onCancel: (() -> Unit)? = null
    var onAccept: (() -> Unit)? = null

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var bubble: BubbleView? = null
    private var params: WindowManager.LayoutParams? = null
    private var mode: Mode = Mode.IDLE

    private val button = dp(56)
    private val gap = dp(8)
    private val expanded = button * 3 + gap * 2

    private val prefs = context.getSharedPreferences("dictation", Context.MODE_PRIVATE)

    fun isShown(): Boolean = bubble != null

    fun setMode(m: Mode) {
        if (mode == m) {
            bubble?.mode = m
            return
        }
        mode = m
        applySize()
        bubble?.mode = m
    }

    fun showNear(anchor: Rect?) {
        if (bubble == null) create(anchor)
        place(anchor)
    }

    fun hide() {
        val view = bubble ?: return
        runCatching { wm.removeView(view) }
        bubble = null
        params = null
        handler.removeCallbacksAndMessages(null)
    }

    fun resetPosition() {
        prefs.edit().putBoolean("bubble_moved", false).apply()
        hide()
    }

    private fun create(anchor: Rect?) {
        val view = BubbleView(context).apply {
            mode = this@MicOverlay.mode
            contentDescription = "Голосовой ввод"
        }
        val lp = WindowManager.LayoutParams(
            widthForMode(),
            button,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val saved = savedPosition()
            val metrics = context.resources.displayMetrics
            if (saved != null) {
                x = saved.first
                y = saved.second
            } else {
                x = anchor?.let { a ->
                    (a.right - button / 2).coerceIn(dp(8), metrics.widthPixels - widthForMode() - dp(8))
                } ?: (metrics.widthPixels - widthForMode() - dp(8))
                y = anchor?.let { a ->
                    (a.centerY() - button / 2).coerceIn(dp(8), metrics.heightPixels - button - dp(8))
                } ?: dp(120)
            }
        }
        view.setOnTouchListener(touchListener(view))
        try {
            wm.addView(view, lp)
        } catch (_: Throwable) {
            bubble = null
            return
        }
        bubble = view
        params = lp
    }

    private fun widthForMode(): Int = if (mode == Mode.IDLE) button else expanded

    private fun applySize() {
        val view = bubble ?: return
        val lp = params ?: return
        val metrics = context.resources.displayMetrics
        lp.width = widthForMode()
        lp.x = lp.x.coerceIn(0, (metrics.widthPixels - lp.width).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(view, lp) }
    }

    private fun place(anchor: Rect?) {
        val lp = params ?: return
        val saved = savedPosition()
        val metrics = context.resources.displayMetrics
        if (saved != null) {
            lp.x = saved.first.coerceIn(0, (metrics.widthPixels - lp.width).coerceAtLeast(0))
            lp.y = saved.second
        } else if (anchor != null) {
            lp.x = (anchor.right - button / 2).coerceIn(dp(8), (metrics.widthPixels - lp.width - dp(8)).coerceAtLeast(dp(8)))
            lp.y = (anchor.centerY() - button / 2).coerceIn(dp(8), metrics.heightPixels - button - dp(8))
        }
        bubble?.let { runCatching { wm.updateViewLayout(it, lp) } }
    }

    private fun savedPosition(): Pair<Int, Int>? {
        if (!prefs.getBoolean("bubble_moved", false)) return null
        return Pair(prefs.getInt("bubble_x", 0), prefs.getInt("bubble_y", 0))
    }

    private fun savePosition(x: Int, y: Int) {
        prefs.edit()
            .putBoolean("bubble_moved", true)
            .putInt("bubble_x", x)
            .putInt("bubble_y", y)
            .apply()
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private fun touchListener(view: BubbleView): View.OnTouchListener {
        val slop = dp(6)
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        return View.OnTouchListener { _, event ->
            val lp = params ?: return@OnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    view.pressedAt = event.x
                }
                MotionEvent.ACTION_MOVE -> {
                    if (mode != Mode.IDLE) return@OnTouchListener true
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) moved = true
                    if (moved) {
                        val metrics = context.resources.displayMetrics
                        lp.x = (startX + dx).coerceIn(0, (metrics.widthPixels - lp.width).coerceAtLeast(0))
                        lp.y = (startY + dy).coerceIn(0, metrics.heightPixels - button)
                        runCatching { wm.updateViewLayout(view, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        savePosition(lp.x, lp.y)
                        view.pressedAt = -1f
                    } else {
                        handleTap(event.x)
                    }
                }
                MotionEvent.ACTION_CANCEL -> view.pressedAt = -1f
            }
            true
        }
    }

    private fun handleTap(x: Float) {
        when (mode) {
            Mode.IDLE -> onStart?.invoke()
            Mode.RECORDING -> when {
                x < button + gap / 2f -> onCancel?.invoke()
                x > button * 2 + gap * 1.5f -> Unit
                else -> onStop?.invoke()
            }
            Mode.BUSY -> if (x < button + gap / 2f) onCancel?.invoke()
            Mode.READY -> when {
                x < button + gap / 2f -> onCancel?.invoke()
                x > button * 2 + gap * 1.5f -> onAccept?.invoke()
                else -> Unit
            }
        }
    }

    private inner class BubbleView(context: Context) : View(context) {
        var pressedAt = -1f

        var mode: Mode = Mode.IDLE
            set(value) {
                field = value
                invalidate()
            }

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(2.6f)
            strokeCap = Paint.Cap.ROUND
            color = Color.WHITE
        }
        private val arcPath = Path()
        private val tmp = RectF()

        override fun onDraw(canvas: Canvas) {
            val cy = height / 2f
            when (mode) {
                Mode.IDLE -> drawCircleButton(canvas, button / 2f, cy, Color.parseColor("#2F6FED")) {
                    drawMic(canvas, button / 2f, cy)
                }
                else -> {
                    val leftCx = button / 2f
                    val midCx = width / 2f
                    val rightCx = width - button / 2f

                    drawCircleButton(canvas, leftCx, cy, Color.parseColor("#D9483F")) {
                        drawCross(canvas, leftCx, cy)
                    }
                    drawCircleButton(
                        canvas,
                        midCx,
                        cy,
                        when (mode) {
                            Mode.RECORDING -> Color.parseColor("#D9483F")
                            else -> Color.parseColor("#2B3442")
                        },
                    ) {
                        when (mode) {
                            Mode.RECORDING -> canvas.drawRoundRect(
                                RectF(midCx - dpF(6f), cy - dpF(6f), midCx + dpF(6f), cy + dpF(6f)),
                                dpF(2.5f), dpF(2.5f), lineFill(),
                            )
                            Mode.BUSY -> {
                                val angle = (System.currentTimeMillis() / 3 % 360).toFloat()
                                tmp.set(midCx - dpF(9f), cy - dpF(9f), midCx + dpF(9f), cy + dpF(9f))
                                arcPath.reset()
                                arcPath.addArc(tmp, angle, 260f)
                                canvas.drawPath(arcPath, line)
                                postInvalidateOnAnimation()
                            }
                            else -> drawMic(canvas, midCx, cy)
                        }
                    }
                    drawCircleButton(
                        canvas,
                        rightCx,
                        cy,
                        if (mode == Mode.READY) Color.parseColor("#2FA36B") else Color.parseColor("#2B3442"),
                    ) {
                        drawCheck(canvas, rightCx, cy, mode == Mode.READY)
                    }
                }
            }
        }

        private fun lineFill() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }

        private fun drawCircleButton(canvas: Canvas, cx: Float, cy: Float, color: Int, glyph: () -> Unit) {
            val r = button / 2f - dpF(3f)
            fill.color = Color.parseColor("#33000000")
            canvas.drawCircle(cx, cy + dpF(2f), r, fill)
            fill.color = color
            canvas.drawCircle(cx, cy, r, fill)
            glyph()
        }

        private fun drawMic(canvas: Canvas, cx: Float, cy: Float) {
            val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.WHITE
            }
            canvas.drawRoundRect(
                RectF(cx - dpF(3.8f), cy - dpF(9.5f), cx + dpF(3.8f), cy + dpF(2.5f)),
                dpF(3.8f), dpF(3.8f), body,
            )
            tmp.set(cx - dpF(7.6f), cy - dpF(4.5f), cx + dpF(7.6f), cy + dpF(7.5f))
            arcPath.reset()
            arcPath.addArc(tmp, 15f, 150f)
            canvas.drawPath(arcPath, line)
            canvas.drawLine(cx, cy + dpF(7.2f), cx, cy + dpF(10.5f), line)
        }

        private fun drawCross(canvas: Canvas, cx: Float, cy: Float) {
            val d = dpF(6f)
            canvas.drawLine(cx - d, cy - d, cx + d, cy + d, line)
            canvas.drawLine(cx + d, cy - d, cx - d, cy + d, line)
        }

        private fun drawCheck(canvas: Canvas, cx: Float, cy: Float, active: Boolean) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = dpF(2.8f)
                strokeCap = Paint.Cap.ROUND
                color = if (active) Color.WHITE else Color.parseColor("#66707E")
            }
            val path = Path().apply {
                moveTo(cx - dpF(7f), cy + dpF(0.5f))
                lineTo(cx - dpF(1.5f), cy + dpF(6f))
                lineTo(cx + dpF(7.5f), cy - dpF(6f))
            }
            canvas.drawPath(path, paint)
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

    private fun dpF(v: Float): Float = v * context.resources.displayMetrics.density

    private val buttonF: Float = button.toFloat()
    private val unused = min(1, 1)
}