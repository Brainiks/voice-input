package ru.local.dictation

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView

/**
 * Статус под клавиатурой: фиолетово-розовый градиент по тексту, мягкое свечение,
 * крупнее прежнего серого 10.5sp. Ошибки остаются красными.
 */
class GradientStatusText @JvmOverloads constructor(
    context: Context,
    private val th: UI.Th,
    attrs: AttributeSet? = null,
) : TextView(context, attrs) {

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var grayscaleLine = true

    /** Красные отказы и ошибки не перекрашиваем в градиент. */
    private fun isError(s: CharSequence?): Boolean {
        val v = s?.toString().orEmpty()
        return v.startsWith("Ошибка") || v.startsWith("Микрофон недоступен") || v.contains("молчит")
    }

    init {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setTextColor(th.ink)
        glow.maskFilter = BlurMaskFilter(UI.dp(context, 8).toFloat(), BlurMaskFilter.Blur.NORMAL)
        glow.alpha = if (th.dark) 120 else 80
    }

    private fun palette(): IntArray = intArrayOf(
        Color.parseColor("#7B6BFF"),
        Color.parseColor("#A06BFF"),
        Color.parseColor("#D167FF"),
    )

    private fun drawText(lineText: CharSequence, left: Float, baseline: Float, canvas: Canvas) {
        glow.textSize = textSize
        glow.typeface = typeface
        glow.shader = LinearGradient(left, 0f, left + width, 0f, palette(), null, Shader.TileMode.CLAMP)
        body.textSize = textSize
        body.typeface = typeface
        body.shader = LinearGradient(left, 0f, left + width, 0f, palette(), null, Shader.TileMode.CLAMP)
        body.alpha = if (th.dark) 255 else 240
        canvas.drawText(lineText, 0, lineText.length, left, baseline, glow)
        canvas.drawText(lineText, 0, lineText.length, left, baseline, body)
    }

    override fun onDraw(canvas: Canvas) {
        val lay = layout ?: run { super.onDraw(canvas); return }
        grayscaleLine = isError(text)
        if (grayscaleLine) {
            setTextColor(th.danger)
            super.onDraw(canvas)
            return
        }
        val top = totalPaddingTop + (height - totalPaddingTop - totalPaddingBottom - lay.height) / 2f
        for (i in 0 until lay.lineCount) {
            val start = lay.getLineStart(i)
            val end = lay.getLineEnd(i)
            if (end <= start) continue
            val lineText = text.subSequence(start, end)
            val left = (width - lay.getLineWidth(i)) / 2f
            val baseline = top + lay.getLineBaseline(i)
            drawText(lineText, left, baseline, canvas)
        }
    }
}
