package ru.local.dictation

import android.content.ClipData
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import java.util.concurrent.Executors

/** Плавающая кнопка голосового ввода поверх экрана. */
class FloatingButton(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var lastText: String = ""

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var recorder: AudioRecorder? = null
    private var busy = false

    private var bar: LinearLayout? = null
    private var showing = false
    private var recording = false

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private fun btn(text: String, color: String, action: () -> Unit): Button {
        return Button(context).apply {
            this.text = text
            textSize = 18f
            setTextColor(Color.WHITE)
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor(color))
            }
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginEnd = dp(6) }
        }
    }

    fun show() {
        if (showing) return
        val barView = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = 0.95f
        }
        barView.addView(btn("\u2715", "#B03030", { cancel() }))      // крестик — отмена (слева)
        barView.addView(btn("\u25CF", "#2F6FED", { toggle() }))       // кнопка записи (центр)
        barView.addView(btn("\u2713", "#2EA043", { finish() }))       // галочка — завершить (справа)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            y = dp(100)
            x = dp(18)
        }
        wm.addView(barView, params)
        bar = barView
        showing = true
    }

    fun hide() {
        val b = bar ?: return
        runCatching { wm.removeView(b) }
        bar = null
        showing = false
        recorder?.discard()
        recorder = null
        recording = false
    }

    private fun toggle() {
        if (busy) return
        if (recording) stopAndTranscribe() else start()
    }

    private fun start() {
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, "Нет разрешения на микрофон", Toast.LENGTH_SHORT).show()
            return
        }
        val rec = AudioRecorder(context)
        try {
            rec.start()
        } catch (e: Throwable) {
            Toast.makeText(context, "Микрофон: ", Toast.LENGTH_SHORT).show()
            return
        }
        recorder = rec
        recording = true
        val b = bar ?: return
        b.getChildAt(1).also { (it as? Button)?.text = "\u23F8" }
    }

    private fun stopAndTranscribe() {
        busy = true
        val rec = recorder
        recorder = null
        recording = false
        val b = bar ?: return
        b.getChildAt(1).also { (it as? Button)?.text = "\u25CF" }
        if (rec == null) { busy = false; return }
        worker.execute {
            val samples = rec.stop()
            if (samples.size <4000) { busy = false; return@execute }
            val r = runCatching { Transcriber.transcribe(context.applicationContext, samples) }
            ui.post {
                if (r.isSuccess && r.getOrNull()?.text?.isNotEmpty() == true) {
                    lastText = r.getOrNull()!!.text
                    Toast.makeText(context, "Нажмите галочку, чтобы сохранить", Toast.LENGTH_SHORT).show()
                } else {
                    lastText = ""
                    Toast.makeText(context, "Не расслышал", Toast.LENGTH_SHORT).show()
                }
                busy = false
            }
        }
    }

    private fun finish() {
        val text = lastText
        lastText = ""
        hide()
        if (!text.isNullOrEmpty()) {
            try {
                val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText("voice", text))
                Toast.makeText(context, "Скопировано: ", Toast.LENGTH_LONG).show()
            } catch (_: Throwable) {}
        }
    }

    private fun cancel() {
        lastText = ""
        recorder?.discard()
        recorder = null
        recording = false
        hide()
        Toast.makeText(context, "Отменено", Toast.LENGTH_SHORT).show()
    }

companion object {
        fun canDraw(context: Context): Boolean {
            return android.provider.Settings.canDrawOverlays(context)
        }
    }
}
