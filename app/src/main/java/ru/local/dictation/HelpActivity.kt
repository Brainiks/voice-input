package ru.local.dictation

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity

/** Отдельный экран «Помощь» — открывается из настроек, содержит ту же анимированную инструкцию. */
class HelpActivity : AppCompatActivity() {

    private lateinit var t: UI.Th
    private val ui = Handler(Looper.getMainLooper())

    private fun dp(v: Int): Int = UI.dp(this, v)

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = UI.th(this)
        window.statusBarColor = Color.TRANSPARENT
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        if (!t.dark) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        window.decorView.systemUiVisibility = flags
        render()
        ui.postDelayed({ if (!isFinishing) render() }, 600)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
        }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(0, statusBarHeight() + dp(46), 0, 0)
        }
        val body = HelpScreen.build(this, t)
        box.addView(body, android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        scroll.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))

        val screen = FrameLayout(this)
        screen.addView(UI.root(this, scroll), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))

        val back = UI.iconBtn(this, "‹", t, "Назад") { finish() }
        screen.addView(back, FrameLayout.LayoutParams(dp(40), dp(40)).apply {
            leftMargin = dp(14)
            topMargin = statusBarHeight() + dp(8)
            gravity = Gravity.TOP or Gravity.START
        })
        setContentView(screen)
    }
}
