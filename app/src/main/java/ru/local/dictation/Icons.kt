package ru.local.dictation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/** Наборы пиктограмм, нарисованных кодом в стиле макета Liquid Glass. */
object G {
    const val HOME = 0
    const val MIC = 1
    const val CLOCK = 2
    const val SLIDERS = 3
    const val HELP = 4
    const val CHEV_R = 5
    const val CHEV_L = 6
    const val COPY = 7
    const val KEYBOARD = 8
    const val ACCESS = 9
    const val WAVE = 10
    const val TEXT = 11
    const val CHIP = 12
    const val SUN = 13
    const val INFO = 14
    const val LINK = 15
    const val SEARCH = 16
    const val CHECK = 17
    const val X = 18
    const val ARROW_R = 19
    const val SAVE = 20
    const val DOWNLOAD = 21
    const val TRASH = 22
}

/** Цвета квадратных иконок в настройках — как в макете. */
object Pal {
    const val BLUE = 0
    const val MINT = 1
    const val AMBER = 2
    const val VIOLET = 3
    const val PINK = 4
    const val CYAN = 5

    fun bg(t: UI.Th, key: Int): Int {
        val dark = t.dark
        return when (key) {
            BLUE -> if (dark) Color.parseColor("#2E78A0FF") else Color.parseColor("#213D63D9")
            MINT -> if (dark) Color.parseColor("#296EE7A8") else Color.parseColor("#21159C8A")
            AMBER -> if (dark) Color.parseColor("#29F2C27E") else Color.parseColor("#21A86A12")
            VIOLET -> if (dark) Color.parseColor("#29AA8CFF") else Color.parseColor("#1F6E4CD2")
            PINK -> if (dark) Color.parseColor("#24FF8CAA") else Color.parseColor("#1AC63B4E")
            else -> if (dark) Color.parseColor("#266ED6FF") else Color.parseColor("#1F1478AA")
        }
    }

    fun fg(t: UI.Th, key: Int): Int {
        val dark = t.dark
        return when (key) {
            BLUE -> if (dark) Color.parseColor("#A9C4FF") else Color.parseColor("#3457B5")
            MINT -> if (dark) Color.parseColor("#8EE6BB") else Color.parseColor("#0D8676")
            AMBER -> if (dark) Color.parseColor("#F2C98A") else Color.parseColor("#96600F")
            VIOLET -> if (dark) Color.parseColor("#C3B0FF") else Color.parseColor("#6848BD")
            PINK -> if (dark) Color.parseColor("#FFA8BA") else Color.parseColor("#B63A4C")
            else -> if (dark) Color.parseColor("#9ADFFF") else Color.parseColor("#126F9D")
        }
    }
}

/** Иконка-глиф, нарисованная по сетке 24×24. */
class GlyphView(context: Context, val kind: Int) : View(context) {
    var tint: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val u = s / 24f
        canvas.save()
        canvas.translate((width - s) / 2f, (height - s) / 2f)
        canvas.scale(u, u)
        stroke.strokeWidth = 1.8f
        stroke.color = tint
        fill.color = tint
        drawGlyph(canvas)
        canvas.restore()
    }

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float, canvas: Canvas, p: Paint = stroke) {
        canvas.drawLine(x1, y1, x2, y2, p)
    }

    private fun rr(l: Float, t: Float, r: Float, b: Float, rad: Float, canvas: Canvas, p: Paint = stroke) {
        rect.set(l, t, r, b)
        canvas.drawRoundRect(rect, rad, rad, p)
    }

    private fun circle(cx: Float, cy: Float, r: Float, canvas: Canvas, p: Paint = stroke) {
        canvas.drawCircle(cx, cy, r, p)
    }

    private fun arc(l: Float, t: Float, r: Float, b: Float, start: Float, sweep: Float, canvas: Canvas, p: Paint = stroke) {
        rect.set(l, t, r, b)
        canvas.drawArc(rect, start, sweep, false, p)
    }

    private fun drawGlyph(canvas: Canvas) {
        when (kind) {
            G.HOME -> {
                path.reset()
                path.moveTo(3f, 10.5f); path.lineTo(12f, 3f); path.lineTo(21f, 10.5f)
                canvas.drawPath(path, stroke)
                path.reset()
                path.moveTo(5.2f, 9.4f); path.lineTo(5.2f, 20.6f)
                path.quadTo(5.2f, 21.6f, 6.2f, 21.6f)
                path.lineTo(17.8f, 21.6f)
                path.quadTo(18.8f, 21.6f, 18.8f, 20.6f)
                path.lineTo(18.8f, 9.4f)
                canvas.drawPath(path, stroke)
                path.reset()
                path.moveTo(9.5f, 21f); path.lineTo(9.5f, 15f); path.lineTo(14.5f, 15f); path.lineTo(14.5f, 21f)
                canvas.drawPath(path, stroke)
            }
            G.MIC -> {
                rr(9f, 3f, 15f, 14f, 3f, canvas)
                arc(5.2f, 4.2f, 18.8f, 17.8f, 0f, 180f, canvas)
                line(12f, 17.8f, 12f, 21f, canvas)
                line(8.8f, 21f, 15.2f, 21f, canvas)
            }
            G.CLOCK -> {
                circle(12f, 12f, 9f, canvas)
                path.reset()
                path.moveTo(12f, 7.2f); path.lineTo(12f, 12f); path.lineTo(15.2f, 14f)
                canvas.drawPath(path, stroke)
            }
            G.SLIDERS -> {
                line(4f, 7f, 13f, 7f, canvas)
                line(19f, 7f, 20f, 7f, canvas)
                circle(16f, 7f, 2.2f, canvas)
                line(4f, 17f, 5f, 17f, canvas)
                line(11f, 17f, 20f, 17f, canvas)
                circle(8f, 17f, 2.2f, canvas)
            }
            G.HELP -> {
                circle(12f, 12f, 9f, canvas)
                path.reset()
                path.moveTo(9.4f, 9.3f)
                path.cubicTo(9.4f, 6f, 14.9f, 6f, 14.3f, 9.4f)
                path.cubicTo(13.9f, 10.9f, 12f, 10.8f, 12f, 12.9f)
                canvas.drawPath(path, stroke)
                circle(12f, 17f, 0.9f, canvas, fill)
            }
            G.CHEV_R -> {
                path.reset()
                path.moveTo(9f, 5.5f); path.lineTo(15.5f, 12f); path.lineTo(9f, 18.5f)
                canvas.drawPath(path, stroke)
            }
            G.CHEV_L -> {
                path.reset()
                path.moveTo(15f, 5.5f); path.lineTo(8.5f, 12f); path.lineTo(15f, 18.5f)
                canvas.drawPath(path, stroke)
            }
            G.COPY -> {
                rr(8.5f, 8.5f, 20f, 20f, 2.6f, canvas)
                path.reset()
                path.moveTo(15.5f, 8.5f); path.lineTo(15.5f, 6.4f)
                path.quadTo(15.5f, 4.4f, 13.5f, 4.4f)
                path.lineTo(6.4f, 4.4f)
                path.quadTo(4.4f, 4.4f, 4.4f, 6.4f)
                path.lineTo(4.4f, 13.5f)
                path.quadTo(4.4f, 15.5f, 6.4f, 15.5f)
                path.lineTo(8.5f, 15.5f)
                canvas.drawPath(path, stroke)
            }
            G.KEYBOARD -> {
                rr(2.8f, 6f, 21.2f, 18f, 3f, canvas)
                for (x in floatArrayOf(6.3f, 9.6f, 12.9f, 16.2f)) circle(x, 10f, 0.55f, canvas, fill)
                line(7.2f, 14f, 16.8f, 14f, canvas)
            }
            G.ACCESS -> {
                circle(12f, 4.6f, 1.9f, canvas)
                path.reset()
                path.moveTo(4.6f, 8.4f)
                path.cubicTo(7f, 9.4f, 9.5f, 9.6f, 12f, 9.6f)
                path.cubicTo(14.5f, 9.6f, 17f, 9.4f, 19.4f, 8.4f)
                canvas.drawPath(path, stroke)
                line(12f, 9.6f, 12f, 14.8f, canvas)
                line(8.6f, 20f, 12f, 15f, canvas)
                line(15.4f, 20f, 12f, 15f, canvas)
            }
            G.WAVE -> {
                line(4f, 10f, 4f, 14f, canvas)
                line(8f, 7f, 8f, 17f, canvas)
                line(12f, 4f, 12f, 20f, canvas)
                line(16f, 8f, 16f, 16f, canvas)
                line(20f, 10f, 20f, 14f, canvas)
            }
            G.TEXT -> {
                line(4.5f, 6f, 19.5f, 6f, canvas)
                line(4.5f, 11.5f, 14.5f, 11.5f, canvas)
                line(4.5f, 17f, 16.5f, 17f, canvas)
                path.reset()
                path.moveTo(18.5f, 14.2f); path.lineTo(19.4f, 16.8f); path.lineTo(22f, 17.7f)
                path.lineTo(19.4f, 18.6f); path.lineTo(18.5f, 21.2f); path.lineTo(17.6f, 18.6f)
                path.lineTo(15f, 17.7f); path.lineTo(17.6f, 16.8f); path.close()
                canvas.drawPath(path, stroke)
            }
            G.CHIP -> {
                rr(6f, 6f, 18f, 18f, 3f, canvas)
                rr(10f, 10f, 14f, 14f, 1f, canvas)
                line(9.5f, 2.8f, 9.5f, 6f, canvas)
                line(14.5f, 2.8f, 14.5f, 6f, canvas)
                line(9.5f, 18f, 9.5f, 21.2f, canvas)
                line(14.5f, 18f, 14.5f, 21.2f, canvas)
                line(2.8f, 9.5f, 6f, 9.5f, canvas)
                line(2.8f, 14.5f, 6f, 14.5f, canvas)
                line(18f, 9.5f, 21.2f, 9.5f, canvas)
                line(18f, 14.5f, 21.2f, 14.5f, canvas)
            }
            G.SUN -> {
                circle(12f, 12f, 4f, canvas)
                for (deg in 0 until 360 step 45) {
                    val rad = Math.toRadians(deg.toDouble())
                    val c = kotlin.math.cos(rad).toFloat()
                    val s = kotlin.math.sin(rad).toFloat()
                    line(12f + c * 6.5f, 12f + s * 6.5f, 12f + c * 9.8f, 12f + s * 9.8f, canvas)
                }
            }
            G.INFO -> {
                circle(12f, 12f, 9f, canvas)
                line(12f, 11f, 12f, 16.2f, canvas)
                circle(12f, 7.8f, 0.9f, canvas, fill)
            }
            G.LINK -> {
                canvas.save()
                canvas.rotate(-45f, 12f, 12f)
                rr(2.8f, 9.2f, 13f, 14.8f, 2.8f, canvas)
                rr(11f, 9.2f, 21.2f, 14.8f, 2.8f, canvas)
                canvas.restore()
            }
            G.SEARCH -> {
                circle(11f, 11f, 6.6f, canvas)
                line(16f, 16f, 20.6f, 20.6f, canvas)
            }
            G.CHECK -> {
                path.reset()
                path.moveTo(5f, 12.6f); path.lineTo(9.4f, 17f); path.lineTo(19f, 7.2f)
                canvas.drawPath(path, stroke)
            }
            G.X -> {
                line(6f, 6f, 18f, 18f, canvas)
                line(18f, 6f, 6f, 18f, canvas)
            }
            G.ARROW_R -> {
                line(4f, 12f, 19f, 12f, canvas)
                path.reset()
                path.moveTo(13f, 6f); path.lineTo(19f, 12f); path.lineTo(13f, 18f)
                canvas.drawPath(path, stroke)
            }
            G.SAVE -> {
                path.reset()
                path.moveTo(4f, 7.2f)
                path.quadTo(4f, 5f, 6.2f, 5f)
                path.lineTo(9.8f, 5f)
                path.lineTo(11.8f, 7f)
                path.lineTo(17.8f, 7f)
                path.quadTo(20f, 7f, 20f, 9.2f)
                path.lineTo(20f, 16.8f)
                path.quadTo(20f, 19f, 17.8f, 19f)
                path.lineTo(6.2f, 19f)
                path.quadTo(4f, 19f, 4f, 16.8f)
                path.close()
                canvas.drawPath(path, stroke)
            }
            G.DOWNLOAD -> {
                line(12f, 4f, 12f, 15f, canvas)
                path.reset()
                path.moveTo(7.5f, 11f); path.lineTo(12f, 15.5f); path.lineTo(16.5f, 11f)
                canvas.drawPath(path, stroke)
                line(5f, 20f, 19f, 20f, canvas)
            }
            G.TRASH -> {
                line(4.5f, 7f, 19.5f, 7f, canvas)
                path.reset()
                path.moveTo(9.5f, 7f); path.lineTo(9.5f, 4.5f); path.lineTo(14.5f, 4.5f); path.lineTo(14.5f, 7f)
                canvas.drawPath(path, stroke)
                path.reset()
                path.moveTo(6.8f, 7f); path.lineTo(7.7f, 19.5f); path.lineTo(16.3f, 19.5f); path.lineTo(17.2f, 7f)
                canvas.drawPath(path, stroke)
            }
        }
    }
}

/** Цветной квадрат с иконкой для строк настроек. */
fun settingIcon(c: Context, t: UI.Th, kind: Int, colorKey: Int): FrameLayout {
    val box = FrameLayout(c)
    box.background = UI.radius(c, Pal.bg(t, colorKey), 11)
    val g = GlyphView(c, kind).apply { tint = Pal.fg(t, colorKey) }
    box.addView(g, FrameLayout.LayoutParams(UI.dp(c, 18), UI.dp(c, 18)).apply { gravity = Gravity.CENTER })
    return box
}

/** Круглая стеклянная кнопка с иконкой. */
fun roundIconButton(c: Context, t: UI.Th, kind: Int, sizeDp: Int = 42, desc: String = "", action: () -> Unit): FrameLayout {
    val box = FrameLayout(c)
    box.background = UI.panel(c, t, sizeDp / 2, t.glass)
    box.isClickable = true
    box.contentDescription = desc
    val g = GlyphView(c, kind).apply { tint = t.ink }
    val isz = UI.dp(c, (sizeDp * 0.46f).toInt())
    box.addView(g, FrameLayout.LayoutParams(isz, isz).apply { gravity = Gravity.CENTER })
    box.setOnClickListener {
        Haptics.tap(c)
        action()
    }
    return box
}
