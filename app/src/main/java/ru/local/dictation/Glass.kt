package ru.local.dictation

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View

/**
 * Размытие фона под плавающей панелью.
 *
 * На Android 12+ фон записывается в RenderNode и размывается RenderEffect прямо при отрисовке —
 * размытие живое, обновляется каждый кадр вместе с содержимым.
 * На более старых версиях остаётся снимок через PixelCopy.
 */
class GlassBackdrop(
    private val owner: View,
    private val source: () -> View?,
    private val t: UI.Th,
    private val cornerDp: Number = 22,
) : android.graphics.drawable.Drawable() {

    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val rect = RectF()
    private val path = Path()
    private val handler = Handler(Looper.getMainLooper())

    private val node: RenderNode? =
        if (Build.VERSION.SDK_INT >= 31) RenderNode("glassPanel") else null
    private var effectRadius = 0f

    private var shot: Bitmap? = null
    private var capturing = false
    private var lastGrab = 0L

    private val downscale = 3

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

    fun refresh() {
        if (node == null) {
            handler.removeCallbacks(captureRunnable)
            handler.postDelayed(captureRunnable, 90)
        }
        owner.invalidate()
    }

    fun onScroll() {
        owner.invalidate()
        if (node == null) {
            handler.removeCallbacks(captureRunnable)
            handler.postDelayed(captureRunnable, 110)
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        owner.invalidate()
    }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return

        val radius = UI.dp(owner.context, cornerDp).toFloat()
        rect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
        path.reset()
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(path)

        val live = drawLiveBlur(canvas)
        if (!live) drawSnapshot(canvas)

        // лёгкая синеватая подложка, чтобы текст читался поверх размытого фона
        tintPaint.shader = null
        tintPaint.color = if (t.dark) Color.argb(0x4D, 0x08, 0x0E, 0x1E) else Color.argb(0x59, 0xFF, 0xFF, 0xFF)
        canvas.drawRect(rect, tintPaint)

        // диагональный стеклянный блик (как linear-gradient(150deg, white .15 → .03))
        val sheen = if (t.dark) 0x30 else 0x8C
        tintPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(Color.argb(sheen, 255, 255, 255), Color.argb(0x0A, 255, 255, 255)),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(rect, tintPaint)

        // внутренний блик по верхней кромке
        val hiH = minOf(rect.height() * 0.45f, UI.dp(owner.context, 26).toFloat())
        tintPaint.shader = LinearGradient(
            0f, rect.top, 0f, rect.top + hiH,
            intArrayOf(t.glassHi, 0x00FFFFFF), null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(rect.left, rect.top, rect.right, rect.top + hiH, tintPaint)

        canvas.restore()

        strokePaint.shader = null
        strokePaint.strokeWidth = UI.dp(owner.context, 1).toFloat()
        strokePaint.color = t.glassBrd
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        canvas.save()
        canvas.clipRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.top + radius * 0.6f + UI.dp(owner.context, 2))
        strokePaint.color = t.glassHi
        strokePaint.strokeWidth = UI.dp(owner.context, 1.1f).toFloat()
        val edge = RectF(rect)
        val inset = UI.dp(owner.context, 0.6f).toFloat()
        edge.inset(inset, inset)
        canvas.drawRoundRect(edge, radius - inset, radius - inset, strokePaint)
        canvas.restore()
    }

    /** Живое размытие: содержимое записывается в RenderNode и размывается на GPU. */
    private fun drawLiveBlur(canvas: Canvas): Boolean {
        val n = node ?: return false
        if (!canvas.isHardwareAccelerated) return false
        val root = source() ?: return false
        if (!root.isAttachedToWindow || root.width <= 0 || root.height <= 0) return false
        val w = owner.width
        val h = owner.height
        if (w <= 0 || h <= 0) return false

        val ownerPos = IntArray(2)
        val srcPos = IntArray(2)
        owner.getLocationOnScreen(ownerPos)
        root.getLocationOnScreen(srcPos)
        val dx = (srcPos[0] - ownerPos[0]).toFloat()
        val dy = (srcPos[1] - ownerPos[1]).toFloat()

        val ok = runCatching {
            n.setPosition(0, 0, w, h)
            val rec = n.beginRecording(w, h)
            rec.translate(dx, dy)
            root.draw(rec)
            n.endRecording()

            val r = UI.dp(owner.context, 19).toFloat()
            if (r != effectRadius) {
                effectRadius = r
                n.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
            }
            canvas.drawRenderNode(n)
            true
        }.getOrDefault(false)
        return ok
    }

    // ---------------- запасной путь для Android 11 и ниже ----------------

    private val captureRunnable = Runnable { capture() }

    private fun drawSnapshot(canvas: Canvas) {
        val bmp = shot
        if (bmp != null) {
            canvas.drawBitmap(bmp, null, rect, imagePaint)
        } else {
            tintPaint.shader = null
            tintPaint.color = if (t.dark) Color.parseColor("#E6141820") else Color.parseColor("#EEF4F6FB")
            canvas.drawRect(rect, tintPaint)
            capture()
        }
    }

    private fun capture() {
        if (capturing) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastGrab < 60) return
        val act = owner.context as? Activity ?: return
        val window = act.window ?: return
        val vw = owner.width
        val vh = owner.height
        if (vw <= 0 || vh <= 0) return

        val loc = IntArray(2)
        owner.getLocationInWindow(loc)

        val decor = window.decorView
        val left = loc[0].coerceIn(0, maxOf(0, decor.width - 1))
        val top = loc[1].coerceIn(0, maxOf(0, decor.height - 1))
        val right = (loc[0] + vw).coerceIn(left + 1, decor.width)
        val bottom = (loc[1] + vh).coerceIn(top + 1, decor.height)

        val bmp = runCatching {
            Bitmap.createBitmap(
                maxOf(1, (right - left) / downscale),
                maxOf(1, (bottom - top) / downscale),
                Bitmap.Config.ARGB_8888,
            )
        }.getOrNull() ?: return

        capturing = true
        lastGrab = now
        val prevAlpha = owner.alpha
        owner.alpha = 0f
        handler.postDelayed({
            runCatching {
                PixelCopy.request(window, Rect(left, top, right, bottom), bmp, { result ->
                    owner.alpha = prevAlpha
                    capturing = false
                    if (result == PixelCopy.SUCCESS) {
                        blur(bmp, 3, 7)
                        shot?.recycle()
                        shot = bmp
                        owner.invalidate()
                    } else {
                        bmp.recycle()
                        handler.postDelayed({ owner.invalidate() }, 200)
                    }
                }, handler)
            }.onFailure {
                owner.alpha = prevAlpha
                capturing = false
                bmp.recycle()
            }
        }, 24)
    }

    private fun blur(bmp: Bitmap, passes: Int, radius: Int) {
        if (bmp.width < 3 || bmp.height < 3) return
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        repeat(passes) {
            val tmp = IntArray(px.size)
            pass(px, tmp, w, h, radius, true)
            pass(tmp, px, w, h, radius, false)
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val len = if (horizontal) w else h
        val lines = if (horizontal) h else w
        val win = 2 * r + 1
        for (line in 0 until lines) {
            var a = 0
            var red = 0
            var green = 0
            var blue = 0
            for (k in -r..r) {
                val i = k.coerceIn(0, len - 1)
                val p = if (horizontal) src[line * w + i] else src[i * w + line]
                a += (p ushr 24) and 0xFF
                red += (p ushr 16) and 0xFF
                green += (p ushr 8) and 0xFF
                blue += p and 0xFF
            }
            for (x in 0 until len) {
                val idx = if (horizontal) line * w + x else x * w + line
                dst[idx] = ((a / win) shl 24) or ((red / win) shl 16) or ((green / win) shl 8) or (blue / win)
                val add = (x + r + 1).coerceAtMost(len - 1)
                val sub = (x - r).coerceAtLeast(0)
                val pAdd = if (horizontal) src[line * w + add] else src[add * w + line]
                val pSub = if (horizontal) src[line * w + sub] else src[sub * w + line]
                a += ((pAdd ushr 24) and 0xFF) - ((pSub ushr 24) and 0xFF)
                red += ((pAdd ushr 16) and 0xFF) - ((pSub ushr 16) and 0xFF)
                green += ((pAdd ushr 8) and 0xFF) - ((pSub ushr 8) and 0xFF)
                blue += (pAdd and 0xFF) - (pSub and 0xFF)
            }
        }
    }
}
