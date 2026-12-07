package ru.local.dictation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

object IconFactory {

    private val cache = HashMap<Int, Bitmap>()

    fun icon(context: Context, size: Int): Bitmap {
        cache[size]?.let { return it }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val u = size / 108f
        val cx = size / 2f

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, size.toFloat(),
                Color.parseColor("#20242E"),
                Color.parseColor("#0C0F15"),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), 24f * u, 24f * u, bg)

        val mic = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 29f * u, 0f, 79f * u,
                intArrayOf(
                    Color.parseColor("#8DE2FF"),
                    Color.parseColor("#A98CFF"),
                    Color.parseColor("#F08BFF"),
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            strokeWidth = 4.6f * u
            strokeCap = Paint.Cap.ROUND
        }

        mic.style = Paint.Style.FILL
        c.drawRoundRect(
            cx - 10f * u, 29f * u, cx + 10f * u, 56f * u,
            10f * u, 10f * u, mic,
        )

        mic.style = Paint.Style.STROKE
        val arc = Path().apply {
            addArc(
                RectF(cx - 19f * u, 31f * u, cx + 19f * u, 69f * u),
                0f, 180f,
            )
        }
        c.drawPath(arc, mic)
        c.drawLine(cx, 69f * u, cx, 77f * u, mic)

        cache[size] = bmp
        return bmp
    }

    fun adaptive(context: Context): android.graphics.drawable.Drawable {
        val w = (108 * context.resources.displayMetrics.density).toInt()
        return android.graphics.drawable.BitmapDrawable(context.resources, icon(context, w))
    }
}
