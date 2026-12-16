package ru.local.dictation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.widget.TextView
import kotlin.math.hypot

/**
 * Кнопка «⌫» в верхней строке клавиатуры.
 * Короткое нажатие — удалить слово сразу, как раньше.
 * Удержание [holdMs] — очистить всё поле; снизу растёт полоса прогресса.
 */
class HoldDeleteButton(
    private val ctx: Context,
    private val t: UI.Th,
    private val onTap: () -> Unit,
    private val onHold: () -> Unit,
    private val holdMs: Long = 2000L,
) : TextView(ctx) {

    private var pressedAt = 0L
    private var holding = false
    private var consumed = false
    private val slop = UI.dp(ctx, 10).toFloat()
    private val density = resources.displayMetrics.density

    private val progress = Paint(Paint.ANTI_ALIAS_FLAG)
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)

    private val step = object : Runnable {
        override fun run() {
            if (!holding) return
            val p = ((System.currentTimeMillis() - pressedAt).toFloat() / holdMs).coerceIn(0f, 1f)
            if (p >= 1f) {
                holding = false
                consumed = true
                Haptics.success(ctx)
                onHold()
                invalidate()
            } else {
                invalidate()
                postDelayed(this, 16)
            }
        }
    }

    init {
        text = "⌫"
        textSize = 21f
        gravity = Gravity.CENTER
        setTextColor(t.ink2)
        setTypeface(typeface, Typeface.NORMAL)
        contentDescription = "Удалить слово. Удерживайте, чтобы очистить всё"
        background = UI.panel(ctx, t, 12, t.glass)
        elevation = UI.dp(ctx, 2).toFloat()
        minWidth = 0
        minHeight = 0
        isClickable = true
        isFocusable = true
    }

    private fun progressColors(): IntArray = intArrayOf(
        Color.parseColor("#6E5BFF"), Color.parseColor("#9B5BFF"), Color.parseColor("#C026D3"),
    )

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedAt = System.currentTimeMillis()
                holding = true
                consumed = false
                isPressed = true
                removeCallbacks(step)
                post(step)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (holding) {
                    val dx = ev.x - width / 2f
                    val dy = ev.y - height / 2f
                    if (hypot(dx.toDouble(), dy.toDouble()) > width / 2.0 + slop) abort()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val quick = System.currentTimeMillis() - pressedAt < holdMs
                val tap = holding && !consumed && quick
                abort()
                isPressed = false
                if (tap) {
                    Haptics.tap(ctx)
                    onTap()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                abort()
                isPressed = false
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun abort() {
        holding = false
        removeCallbacks(step)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(step)
        holding = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!holding && !consumed) return
        val p = if (holding) {
            ((System.currentTimeMillis() - pressedAt).toFloat() / holdMs).coerceIn(0f, 1f)
        } else 1f
        val h = 3f * density
        val inset = 8f * density
        val bottom = height - 5f * density
        track.color = if (t.dark) Color.parseColor("#33FFFFFF") else Color.parseColor("#33607080")
        canvas.drawRoundRect(inset, bottom - h, width - inset, bottom, h / 2f, h / 2f, track)
        progress.shader = LinearGradient(
            inset, 0f, width - inset, 0f, progressColors(), null, Shader.TileMode.CLAMP,
        )
        val right = inset + (width - inset * 2) * p
        canvas.drawRoundRect(inset, bottom - h, right, bottom, h / 2f, h / 2f, progress)
        if (holding) postInvalidateOnAnimation() else consumed = false
    }
}
