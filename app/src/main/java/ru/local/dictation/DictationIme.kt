package ru.local.dictation

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class DictationIme : InputMethodService() {

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())

    private var recorder: AudioRecorder? = null
    private var busy = false
    private var capsSentence = false
    private var lastVolume = -1
    private var overlay: CapsuleBubble? = null
    private var recStart = 0L

    private lateinit var capsule: UI.RecordCapsule
    private lateinit var bars: UI.Bars
    private lateinit var status: GradientStatusText
    private lateinit var t: UI.Th
    private var themeDark = true

    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else UI.dp(this, 24)
    }

    private fun dp(v: Int): Int = UI.dp(this, v)

    override fun onCreateInputView(): View {
        t = UI.th(this)
        themeDark = t.dark
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10) + navBarHeight())
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    if (t.dark) Color.parseColor("#FF0B0E14") else Color.parseColor("#FFF7F9FD"),
                    if (t.dark) Color.parseColor("#FF131822") else Color.parseColor("#FFF1F5FB"),
                ),
            ).apply { cornerRadius = dp(20).toFloat() }
        }

        // верхняя строка: вернуть клавиатуру | капсула | удалить слово
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(UI.iconBtn(this, "⌨", t, "Обычная клавиатура") { switchKeyboard() },
            LinearLayout.LayoutParams(dp(48), dp(48)))

        capsule = UI.RecordCapsule(this, t).apply { onRecord = { toggle() } }
        top.addView(capsule, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
            marginStart = dp(8); marginEnd = dp(8)
        })

        top.addView(
            HoldDeleteButton(this, t, onTap = { deleteLastWord() }, onHold = { clearAllText() }, holdMs = 1000L),
            LinearLayout.LayoutParams(dp(48), dp(48)),
        )
        root.addView(top)

        bars = UI.Bars(this, 30, t).apply {
            background = UI.panel(this@DictationIme, t, 20, t.glass)
            elevation = dp(2).toFloat()
        }
        root.addView(bars, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply {
            topMargin = dp(10)
        })

        status = GradientStatusText(this, t).apply {
            text = "Нажмите «Начать запись» и говорите"
        }
        root.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(7)
        })

        // нижний ряд — системные кнопки Android рисуются там сами
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (UI.isDark(this) != themeDark) {
            setInputView(onCreateInputView())
        }
        val flags = info?.inputType?.let { it and (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_CAP_WORDS) } ?: 0
        capsSentence = flags != 0
        showOverlay()
    }

    // ---------------- оверлей ----------------
    private fun showOverlay() {
        if (!OverlaySettings.enabled(this)) return
        if (A11y.enabled(this)) return
        if (!CapsuleBubble.canDraw(this)) return
        if (overlay != null) return
        overlay = CapsuleBubble(
            this,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            bottomAnchored = true,
        ).apply {
            onStart = { startListening() }
            onStop = { finishRecording() }
            onAccept = { finishRecording() }
            onCancel = { cancelRecording() }
            show()
        }
    }

    private fun finishRecording() {
        if (busy) return
        val rec = recorder ?: return
        stopAndTranscribe(rec)
    }

    private fun hideOverlay() {
        overlay?.hide()
        overlay = null
    }

    private fun cancelRecording() {
        recorder?.discard()
        recorder = null
        busy = false
        bars.active = false
        bars.attachDriver(null)
        restoreMedia()
        overlay?.levelProvider = null
        overlay?.setMode(CapsuleBubble.Mode.IDLE)
        resetMic()
        status.text = "Отменено"
    }

    private fun toggle() {
        if (busy) return
        val rec = recorder
        if (rec == null) startListening() else stopAndTranscribe(rec)
    }

    private fun startListening() {
        muteMedia()
        val rec = AudioRecorder(applicationContext)
        try {
            rec.start()
        } catch (e: Throwable) {
            status.text = "Микрофон недоступен: ${e.message}"
            restoreMedia()
            return
        }
        recorder = rec
        recStart = System.currentTimeMillis()
        capsule.setRecording(true)
        bars.active = true
        bars.attachDriver { ((rec.currentDbLevel + 55f) / 45f).coerceIn(0f, 1f) }
        overlay?.levelProvider = { ((rec.currentDbLevel + 55f) / 45f).coerceIn(0f, 1f) }
        overlay?.setMode(CapsuleBubble.Mode.RECORDING)
        status.text = "Слушаю…"
        tickTimer()
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (recorder == null) return
            capsule.setElapsed(System.currentTimeMillis() - recStart)
            ui.postDelayed(this, 250)
        }
    }

    private fun tickTimer() {
        ui.removeCallbacks(ticker)
        ui.post(ticker)
    }

    private fun stopAndTranscribe(rec: AudioRecorder) {
        busy = true
        overlay?.setMode(CapsuleBubble.Mode.BUSY)
        ui.removeCallbacks(ticker)
        bars.active = false
        bars.attachDriver(null)
        capsule.setRecording(false)
        capsule.isEnabled = false
        status.text = "Распознаю на устройстве…"
        restoreMedia()

        worker.execute {
            val peak = rec.peakDbLevel
            val samples = rec.stop()
            recorder = null
            if (samples.size < 4000) {
                ui.post { status.text = "Слишком короткая запись"; resetMic() }
                busy = false
                return@execute
            }
            if (peak < -75f) {
                ui.post { status.text = "Микрофон молчит — возможно, его заняло другое приложение"; resetMic() }
                busy = false
                return@execute
            }
            val res = runCatching { Transcriber.transcribe(applicationContext, samples) }
            ui.post {
                res.onSuccess { r ->
                    if (r.text.isNotEmpty()) {
                        Stats.record(applicationContext, r.text, r.audioMs)
                        insert(r.text)
                        Haptics.success(this)
                        status.text = "Готово"
                        ui.postDelayed({
                            if (status.text == "Готово") status.text = "Нажмите «Начать запись» и говорите"
                        }, 1600)
                    } else {
                        status.text = "Ничего не распознано"
                    }
                }.onFailure { e -> status.text = "Ошибка: ${e.message}" }
                resetMic()
                busy = false
            }
        }
    }

    private fun resetMic() {
        capsule.isEnabled = true
        capsule.setRecording(false)
        bars.active = false
        bars.attachDriver(null)
        overlay?.levelProvider = null
        overlay?.setMode(CapsuleBubble.Mode.IDLE)
    }

    private fun insert(text: String) {
        val ic = currentInputConnection
        if (ic == null) {
            runCatching {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("voice", text))
                Toast.makeText(this, "Поле закрылось — текст скопирован", Toast.LENGTH_LONG).show()
            }
            return
        }
        var value = text
        if (capsSentence) value = value.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val before = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val trimmedBefore = before.trimEnd()
        if (trimmedBefore.isNotEmpty() && trimmedBefore.last() in ".!?…") {
            value = " " + value.replaceFirstChar { it.uppercase() }
        } else if (before.isNotEmpty() && !before.last().isWhitespace()) {
            value = " $value"
        }
        ic.commitText(value, 1)
        ic.finishComposingText()
    }

    private fun deleteLastWord() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(60, 0)?.toString().orEmpty()
        if (before.isEmpty()) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            return
        }
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        val n = before.length - i
        if (n > 0) ic.deleteSurroundingText(n, 0)
    }

    private fun clearAllText() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(200_000, 0)?.length ?: 0
        val after = ic.getTextAfterCursor(200_000, 0)?.length ?: 0
        if (before + after > 0) {
            ic.deleteSurroundingText(before, after)
            ic.finishComposingText()
            status.text = "Поле очищено"
            ui.postDelayed({
                if (status.text == "Поле очищено") status.text = "Нажмите «Начать запись» и говорите"
            }, 1200)
        } else if (before == 0) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        }
    }

    private fun switchKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java) ?: return
        imm.switchToNextInputMethod(window?.window?.attributes?.token, false)
    }

    private fun muteMedia() {
        try {
            val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
            lastVolume = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_MUTE, 0)
        } catch (_: Throwable) {
        }
    }

    private fun restoreMedia() {
        try {
            val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
            if (lastVolume >= 0) am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, lastVolume, 0)
            lastVolume = -1
        } catch (_: Throwable) {
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onFinishInputView(finishingInput: Boolean) {
        hideOverlay()
        val rec = recorder
        if (rec != null && !busy) {
            stopAndTranscribe(rec)
        } else {
            ui.removeCallbacks(ticker)
            recorder?.discard()
            recorder = null
            bars.active = false
        bars.attachDriver(null)
            restoreMedia()
            busy = false
        }
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        worker.shutdownNow()
        ui.removeCallbacks(ticker)
        super.onDestroy()
    }
}

