package ru.local.dictation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/**
 * Анимированная инструкция: «телефон» с интерфейсом, палец-призрак, клавиатура,
 * появление кнопки и вставка текста. Пять сцен по ~4,2 с, повтор по кругу.
 */
class HelpDemo(
    context: Context,
    private val t: UI.Th,
    private val scene: Int,
) : View(context) {

    companion object {
        const val SCENE_COUNT = 5

        val SCENES = listOf(
            "Клавиатура" to "Откройте любое поле ввода — например, в Telegram. Под клавиатурой появится круглая кнопка с микрофоном.",
            "Запись" to "Держите кнопку и говорите. Капсула раскрывается, волны показывают, что микрофон слушает.",
            "Распознавание" to "Отпустите кнопку — текст распознаётся на телефоне, без интернета.",
            "Вставка" to "Готовый текст появляется в поле. Остаётся нажать «Отправить».",
            "Свайп" to "Нажали по ошибке? Свайпните влево — запись отменится без вставки.",
        )
    }

    private var current = scene.coerceIn(0, SCENE_COUNT - 1)
    private var base = SystemClock.uptimeMillis()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val type = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }

    fun go(index: Int) {
        current = index.coerceIn(0, SCENE_COUNT - 1)
        base = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        base = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cycle = 4200f
        val p = ((SystemClock.uptimeMillis() - base) % cycle.toLong()) / cycle

        val pad = w * 0.13f
        val phone = RectF(pad, h * 0.06f, w - pad, h * 0.96f)

        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = if (t.dark) Color.parseColor("#0E1219") else Color.parseColor("#EEF2FA")
        canvas.drawRoundRect(phone, dp(16f), dp(16f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = t.stroke2
        canvas.drawRoundRect(phone, dp(16f), dp(16f), paint)
        paint.style = Paint.Style.FILL

        paint.color = t.ink3
        canvas.drawRoundRect(phone.left + dp(12f), phone.top + dp(10f),
            phone.left + dp(54f), phone.top + dp(13f), dp(2f), dp(2f), paint)

        when (current) {
            0 -> sceneKeyboard(canvas, phone, p)
            1 -> sceneRecord(canvas, phone, p)
            2 -> sceneRecognize(canvas, phone, p)
            3 -> sceneInsert(canvas, phone, p)
            else -> sceneSwipe(canvas, phone, p)
        }
        postInvalidateOnAnimation()
    }

    private fun dp(v: Float): Float = UI.dp(context, v).toFloat()

    private fun phoneRect(phone: RectF, cx: Float, cy: Float, halfW: Float, halfH: Float) =
        RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

    private fun fieldRect(phone: RectF) = RectF(
        phone.left + dp(10f), phone.top + dp(22f), phone.right - dp(10f), phone.top + dp(26f) + phone.height() * 0.10f,
    )

    private fun keyboardRect(phone: RectF) = RectF(
        phone.left + dp(4f), phone.bottom - phone.height() * 0.40f, phone.right - dp(4f), phone.bottom - dp(4f),
    )

    private fun capsuleCenter(kb: RectF) = Pair(kb.centerX(), kb.top - dp(16f))

    private fun drawKeyboard(canvas: Canvas, kb: RectF, alpha: Float) {
        paint.color = if (t.dark) Color.argb((alpha * 46).toInt(), 255, 255, 255)
        else Color.argb((alpha * 200).toInt(), 255, 255, 255)
        canvas.drawRoundRect(kb, dp(10f), dp(10f), paint)
        val keyH = kb.height() / 4.4f
        val gap = kb.width() * 0.016f
        val keyW = (kb.width() - gap * 11) / 10f
        for (row in 0 until 3) {
            val y = kb.top + keyH * 0.45f + row * keyH
            val count = if (row == 2) 7 else 10
            val offset = (kb.width() - (count * keyW + (count - 1) * gap)) / 2f
            for (c in 0 until count) {
                val x = kb.left + offset + c * (keyW + gap)
                paint.color = if (t.dark) Color.argb((alpha * 34).toInt(), 255, 255, 255)
                else Color.argb((alpha * 80).toInt(), 30, 40, 70)
                canvas.drawRoundRect(x, y, x + keyW, y + keyH * 0.60f, dp(4f), dp(4f), paint)
            }
        }
    }

    private fun drawField(canvas: Canvas, field: RectF, text: String, caret: Boolean) {
        paint.color = t.field
        canvas.drawRoundRect(field, dp(7f), dp(7f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = t.stroke2
        canvas.drawRoundRect(field, dp(7f), dp(7f), paint)
        paint.style = Paint.Style.FILL

        type.textSize = field.height() * 0.34f
        type.color = t.ink
        val baseline = field.centerY() + type.textSize * 0.36f
        if (text.isNotEmpty()) {
            canvas.drawText(text, field.left + dp(8f), baseline, type)
        } else if (caret) {
            paint.color = t.accent
            val cw = maxOf(dp(1.5f), type.textSize * 0.08f)
            canvas.drawRect(field.left + dp(8f), field.centerY() - type.textSize * 0.5f,
                field.left + dp(8f) + cw, field.centerY() + type.textSize * 0.5f, paint)
        }
    }

    private fun drawFinger(canvas: Canvas, x: Float, y: Float, alpha: Float) {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        paint.style = Paint.Style.FILL
        paint.color = Color.argb((a * 0.20f).toInt(), 90, 120, 255)
        canvas.drawCircle(x, y, dp(15f), paint)
        paint.color = Color.argb((a * 0.85f).toInt(), 255, 255, 255)
        canvas.drawCircle(x, y, dp(8.5f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.2f)
        paint.color = Color.argb((a * 0.7f).toInt(), 30, 40, 60)
        canvas.drawCircle(x, y, dp(8.5f), paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawMic(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        paint.color = color
        val hw = dp(2.2f)
        val hh = dp(4.4f)
        canvas.drawRoundRect(cx - hw, cy - hh - dp(1f), cx + hw, cy + dp(1.2f), hw, hw, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.4f)
        canvas.drawArc(cx - hw * 1.9f, cy - hh * 0.9f, cx + hw * 1.9f, cy + dp(3f), 0f, 180f, false, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy + dp(4.6f), dp(1.2f), paint)
    }

    private fun sceneKeyboard(canvas: Canvas, phone: RectF, p: Float) {
        val kb = keyboardRect(phone)
        val field = fieldRect(phone)
        drawKeyboard(canvas, kb, 0.35f + 0.65f * p)
        drawField(canvas, field, "", p > 0.55f)
        val (cx, cy) = capsuleCenter(kb)
        if (p > 0.42f) {
            val k = ((p - 0.42f) / 0.58f).coerceIn(0f, 1f)
            val pop = 1f + 0.3f * sin(k * Math.PI.toFloat())
            paint.color = t.accent
            canvas.drawCircle(cx, cy, dp(11f) * pop, paint)
            drawMic(canvas, cx, cy, Color.WHITE)
        }
        val fx = cx + (1f - p) * phone.width() * 0.62f
        val fy = cy + (1f - p) * phone.height() * 0.30f
        drawFinger(canvas, fx, fy, p)
    }

    private fun sceneRecord(canvas: Canvas, phone: RectF, p: Float) {
        val kb = keyboardRect(phone)
        drawKeyboard(canvas, kb, 0.5f)
        drawField(canvas, fieldRect(phone), "", false)
        val (cx, cy) = capsuleCenter(kb)
        val grow = minOf(1f, p * 2.4f)
        val half = dp(11f) + (phone.width() * 0.26f - dp(11f)) * grow
        val r = phoneRect(phone, cx, cy, half, dp(12f))
        paint.color = if (t.dark) Color.parseColor("#1A1F2B") else Color.parseColor("#1E2430")
        canvas.drawRoundRect(r, dp(12f), dp(12f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.4f)
        paint.color = t.danger
        canvas.drawRoundRect(r, dp(12f), dp(12f), paint)
        paint.style = Paint.Style.FILL

        paint.shader = LinearGradient(
            r.left, 0f, r.right, 0f,
            intArrayOf(Color.parseColor("#6FC7FF"), Color.parseColor("#8B7BFF"), Color.parseColor("#D174FF")),
            null, Shader.TileMode.CLAMP,
        )
        val n = 13
        val step = (r.width() * 0.40f) / (n - 1)
        for (i in 0 until n) {
            val x = r.centerX() - step * (n - 1) / 2f + i * step
            val wob = 0.35f + 0.65f * abs(sin(p * 10f + i * 0.85f))
            val bh = r.height() * 0.6f * wob
            canvas.drawRoundRect(x, r.centerY() - bh / 2f, x + dp(3f), r.centerY() + bh / 2f, dp(1.5f), dp(1.5f), paint)
        }
        paint.shader = null
        drawMic(canvas, r.right - dp(13f), r.centerY(), Color.WHITE)
        drawFinger(canvas, r.centerX(), r.centerY(), 1f)
    }

    private fun sceneRecognize(canvas: Canvas, phone: RectF, p: Float) {
        val kb = keyboardRect(phone)
        drawKeyboard(canvas, kb, 0.55f)
        val field = fieldRect(phone)
        drawField(canvas, field, "", false)

        val cy = field.bottom + phone.height() * 0.14f
        type.textSize = dp(11f)
        type.color = t.ink2
        val dots = (p * 4f).toInt() % 4
        val label = "Распознаём" + ".".repeat(dots)
        val tw = type.measureText(label)
        canvas.drawText(label, phone.centerX() - tw / 2f, cy, type)

        val barW = phone.width() * 0.58f
        val left = phone.centerX() - barW / 2f
        val top = cy + dp(10f)
        paint.color = t.stroke
        canvas.drawRoundRect(left, top, left + barW, top + dp(5f), dp(2.5f), dp(2.5f), paint)
        paint.color = t.accent
        canvas.drawRoundRect(left, top, left + barW * (0.08f + 0.92f * p), top + dp(5f), dp(2.5f), dp(2.5f), paint)
    }

    private fun sceneInsert(canvas: Canvas, phone: RectF, p: Float) {
        val kb = keyboardRect(phone)
        val field = fieldRect(phone)
        val full = "Привет, скинь макет до вечера"
        val shown = full.substring(0, (full.length * minOf(1f, p * 1.3f)).toInt())
        drawKeyboard(canvas, kb, 0.55f)
        drawField(canvas, field, shown, shown.length < full.length)
        val rp = ((p - 0.75f) / 0.25f).coerceIn(0f, 1f)
        if (rp > 0f && rp < 1f) {
            paint.color = Color.argb((120 * (1f - rp)).toInt(), 139, 123, 255)
            canvas.drawCircle(field.centerX(), field.centerY(), dp(16f) * (1f + rp), paint)
        }
        val (cx, cy) = capsuleCenter(kb)
        paint.color = Color.argb(60, 139, 123, 255)
        canvas.drawCircle(cx, cy, dp(11f), paint)
    }

    private fun sceneSwipe(canvas: Canvas, phone: RectF, p: Float) {
        val kb = keyboardRect(phone)
        drawKeyboard(canvas, kb, 0.5f)
        drawField(canvas, fieldRect(phone), "", false)
        val (cx, cy) = capsuleCenter(kb)
        val shift = -phone.width() * 0.30f * p
        val x = cx + shift
        val r = phoneRect(phone, x, cy, dp(12f), dp(12f))
        paint.color = if (t.dark) Color.parseColor("#1A1F2B") else Color.parseColor("#1E2430")
        canvas.drawRoundRect(r, dp(12f), dp(12f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.4f)
        paint.color = t.danger
        canvas.drawRoundRect(r, dp(12f), dp(12f), paint)
        val half = dp(3f)
        canvas.drawLine(r.centerX() - half, r.centerY() - half, r.centerX() + half, r.centerY() + half, paint)
        canvas.drawLine(r.centerX() + half, r.centerY() - half, r.centerX() - half, r.centerY() + half, paint)
        paint.style = Paint.Style.FILL

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.2f)
        paint.color = t.ink3
        val trail = Path().apply {
            moveTo(cx + dp(16f), cy)
            lineTo(x - dp(12f), cy)
        }
        canvas.drawPath(trail, paint)
        paint.style = Paint.Style.FILL

        if (p > 0.55f) {
            type.textSize = dp(11f)
            type.color = t.danger
            val label = "Запись отменена"
            canvas.drawText(label, phone.centerX() - type.measureText(label) / 2f, cy - dp(24f), type)
        }
        drawFinger(canvas, x, cy, 1f)
    }
}
