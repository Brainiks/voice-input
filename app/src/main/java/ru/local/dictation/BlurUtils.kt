package ru.local.dictation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RenderNode
import android.view.View

/**
 * Снимок содержимого под панелью. Дальше GlassBackdrop размывает его и кладёт под тонировку.
 */
object ScreenShot {

    private var cached: Bitmap? = null
    private var node: RenderNode? = null

    /** current — содержимое, которое нельзя снимать на себя же (сам оверлей). */
    fun of(view: View, current: View): Bitmap? {
        val root = view.rootView ?: return null
        val w = root.width / 4
        val h = root.height / 4
        if (w <= 0 || h <= 0) return null
        val bmp = cached?.takeIf { it.width == w && it.height == h && !it.isRecycled }
            ?: runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull()
            ?: return null
        val ok = runCatching {
            bmp.eraseColor(0)
            val n = node?.also { it.discardDisplayList() } ?: RenderNode("glass").also { node = it }
            n.setPosition(0, 0, w, h)
            val c = n.beginRecording(w, h)
            c.scale(w.toFloat() / root.width, h.toFloat() / root.height)
            // Панель поверх снимка не должна попадать в него самого.
            val wasShown = current.isShown
            current.visibility = View.INVISIBLE
            root.draw(c)
            if (wasShown) current.visibility = View.VISIBLE
            n.endRecording()
            val canvas = Canvas(bmp)
            canvas.drawRenderNode(n)
            true
        }.getOrDefault(false)
        if (!ok) return null
        cached = bmp
        return bmp
    }

    /**
     * Пиксели экрана под областью панели. Синхронно: содержимое экрана под панелью
     * уже нарисовано к этому моменту, поэтому результат приходит сразу.
     */
    fun crop(x: Int, y: Int, w: Int, h: Int): Bitmap? {
        if (w <= 0 || h <= 0) return null
        val bmp = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        val root = try {
            val c = Class.forName("android.view.WindowManagerGlobal")
            val inst = c.getMethod("getInstance").invoke(null)
            val views = c.getField("mViews").get(inst) as? List<*>
            views?.firstOrNull() as? View
        } catch (_: Throwable) {
            null
        } ?: return null
        val loc = IntArray(2)
        root.getLocationOnScreen(loc)
        val ok = runCatching {
            val c = Canvas(bmp)
            c.translate((loc[0] - x).toFloat(), (loc[1] - y).toFloat())
            root.draw(c)
            true
        }.getOrDefault(false)
        if (!ok) return null
        return bmp
    }
}