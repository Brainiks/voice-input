package ru.local.dictation

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

/**
 * Кнопка над клавиатурой в любом приложении. Работает через специальные возможности:
 * ловит фокус в поле ввода, показывает капсулу у клавиатуры и вставляет распознанный текст.
 */
class DictationA11y : AccessibilityService() {

    private var bubble: CapsuleBubble? = null
    private var target: AccessibilityNodeInfo? = null
    private var targetDirty = true
    private var recording = false
    private var attempts = 0
    private var lastRefreshAt = 0L

    private var recorder: AudioRecorder? = null
    private var direct = false
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    private val ui = Handler(Looper.getMainLooper())

    private val refreshRunnable = Runnable { refresh() }

    private val receiver = object : ResultReceiver(ui) {
        override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
            if (!recording) return
            recording = false
            runCatching {
                val text = resultData?.getString(RecordingService.EXTRA_TEXT).orEmpty()
                bubble?.setMode(CapsuleBubble.Mode.IDLE)
                if (resultCode == RecordingService.RESULT_OK && text.isNotBlank()) {
                    insert(text)
                } else if (text.isNotBlank()) {
                    toast(text)
                }
                scheduleRefresh(400)
            }
        }
    }

    override fun onServiceConnected() {
        bubble?.hide()
        bubble = null
        target = null
        targetDirty = true
        recording = false
        attempts = 0
        scheduleRefresh(300)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        runCatching { handleEvent(event) }
    }

    private fun handleEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                targetDirty = true
                scheduleRefresh(120)
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                if (SystemClock.uptimeMillis() - lastRefreshAt >= 250L) {
                    lastRefreshAt = SystemClock.uptimeMillis()
                    scheduleRefresh(120)
                }
            }
        }
    }

    override fun onInterrupt() {
        hideBubble()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        ui.removeCallbacksAndMessages(null)
        bubble?.hide()
        bubble = null
        target = null
        recording = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        bubble?.hide()
        bubble = null
        super.onDestroy()
    }

    private fun scheduleRefresh(delay: Long) {
        attempts = 0
        ui.removeCallbacks(refreshRunnable)
        ui.postDelayed(refreshRunnable, delay)
    }

    /**
     * Клавиатура появляется через 100–400 мс после тапа по полю, а событие о фокусе приходит
     * раньше. Поэтому, если клавиатуры ещё нет, проверяем несколько раз подряд — иначе кнопка
     * показывается только со второго тапа.
     */
    private fun retrySoon() {
        if (attempts >= 10) return
        attempts++
        ui.removeCallbacks(refreshRunnable)
        ui.postDelayed(refreshRunnable, 180)
    }

    private fun refresh() {
        if (recording) return
        if (!A11y.bubbleEnabled(this)) {
            hideBubble()
            return
        }
        val ok = runCatching { updateBubble() }.getOrDefault(false)
        if (!ok) retrySoon()
    }

    /** @return true, если кнопка стоит на месте; false — стоит попробовать ещё раз. */
    private fun updateBubble(): Boolean {
        // Кнопка нужна только над клавиатурой: на одном фокусе поля её не показываем.
        val keyboard = keyboardTop()
        if (keyboard == null) {
            hideBubble()
            return false
        }
        // Дерево окна тяжёлое: обходим его только когда сменился фокус или кнопки ещё нет.
        if (targetDirty || target == null) {
            target = inputField()
            targetDirty = false
        }
        val size = UI.dp(this, 63) + UI.dp(this, 4)
        val metrics = resources.displayMetrics
        val x = (metrics.widthPixels - size - UI.dp(this, 12)).coerceAtLeast(0)
        var y = keyboard - size - UI.dp(this, 12)
        y = y.coerceIn(UI.dp(this, 8), (metrics.heightPixels - size - UI.dp(this, 8)).coerceAtLeast(UI.dp(this, 8)))
        val b = bubble
        if (b != null && b.isShown) {
            b.reposition(x, y)
        } else {
            val created = b ?: createBubble()
            created.show(x, y)
        }
        // Страховка на случай, если система не пришлёт событие о закрытии клавиатуры.
        // Проверка редкая и дешёвая: полный обход дерева не повторяется.
        ui.removeCallbacks(refreshRunnable)
        ui.postDelayed(refreshRunnable, 1200)
        return true
    }
    private fun createBubble(): CapsuleBubble {
        val b = CapsuleBubble(
            this,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            draggable = true,
        )
        b.onStart = { startRecording() }
        b.onStop = { stopRecording() }
        b.onAccept = { stopRecording() }
        b.onCancel = { cancelRecording() }
        b.levelProvider = { RecordingService.level }
        bubble = b
        return b
    }

    private fun hideBubble() {
        bubble?.hide()
        target = null
        targetDirty = true
    }

    /** Поле для вставки. Может быть null — тогда текст уйдёт в буфер обмена с подсказкой. */
    private fun inputField(): AccessibilityNodeInfo? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        val focused = runCatching { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            ?: return null
        var node: AccessibilityNodeInfo? = focused
        var depth = 0
        while (node != null && depth < 5) {
            if (isEditable(node)) return node
            node = runCatching { node?.parent }.getOrNull()
            depth++
        }
        // Нестандартные редакторы (таблицы, канвасы, Compose) не помечены editable,
        // но принимают ACTION_SET_TEXT. Всё остальное полем не считаем, иначе кнопка
        // вылезает на обычных сфокусированных элементах.
        val canSetText = runCatching {
            focused.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
        }.getOrDefault(false)
        return if (canSetText) focused else null
    }

    private fun isEditable(node: AccessibilityNodeInfo): Boolean {
        if (node.isEditable) return true
        val cls = node.className?.toString().orEmpty()
        return cls.contains("EditText") || cls.contains("AutoComplete")
    }

    private fun keyboardTop(): Int? {
        var top: Int? = null
        runCatching {
            for (w in windows) {
                if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    val r = Rect()
                    w.getBoundsInScreen(r)
                    // Высоту не проверяем: у плавающих и раздвижных клавиатур окно бывает небольшим,
                    // а верхнюю кромку берём самую высокую.
                    if (r.height() > 0 && (top == null || r.top < top!!)) top = r.top
                }
            }
        }
        return top
    }

    // ---------------- запись ----------------

    private fun startRecording() {
        if (recording) return
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Разрешите микрофон в приложении «Голосовой ввод»")
            return
        }
        recording = true
        bubble?.setMode(CapsuleBubble.Mode.RECORDING)
        val started = runCatching { RecordingService.start(this, receiver) }.isSuccess
        if (!started) startDirect()
    }

    private fun stopRecording() {
        if (!recording) return
        if (direct) {
            direct = false
            stopDirect()
        } else {
            RecordingService.stop(this)
            bubble?.setMode(CapsuleBubble.Mode.BUSY)
        }
    }

    private fun cancelRecording() {
        if (!recording) return
        recording = false
        if (direct) {
            direct = false
            recorder?.discard()
            recorder = null
            bubble?.levelProvider = { RecordingService.level }
        } else {
            RecordingService.cancel(this)
        }
        bubble?.setMode(CapsuleBubble.Mode.IDLE)
        scheduleRefresh(250)
    }

    // Резервный путь: пишем прямо в сервисе, если система не дала запустить запись через
    // foreground-сервис.
    private fun startDirect() {
        val rec = AudioRecorder(applicationContext)
        try {
            rec.start()
        } catch (e: Throwable) {
            recording = false
            bubble?.setMode(CapsuleBubble.Mode.IDLE)
            toast("Микрофон недоступен")
            return
        }
        recorder = rec
        direct = true
        bubble?.levelProvider = { ((rec.currentDbLevel + 55f) / 45f).coerceIn(0f, 1f) }
    }

    private fun stopDirect() {
        val rec = recorder ?: run {
            recording = false
            bubble?.setMode(CapsuleBubble.Mode.IDLE)
            return
        }
        recorder = null
        bubble?.setMode(CapsuleBubble.Mode.BUSY)
        worker.execute {
            val text = try {
                val samples = rec.stop()
                val res = runCatching { Transcriber.transcribe(applicationContext, samples) }.getOrNull()
                val value = res?.text.orEmpty()
                if (res != null && value.isNotBlank()) {
                    runCatching { Stats.record(applicationContext, value, res.audioMs) }
                }
                value
            } catch (_: Throwable) {
                ""
            }
            ui.post {
                runCatching {
                    recording = false
                    bubble?.setMode(CapsuleBubble.Mode.IDLE)
                    bubble?.levelProvider = { RecordingService.level }
                    if (text.isNotBlank()) insert(text) else toast("Не расслышал")
                    scheduleRefresh(300)
                }
            }
        }
    }

    // ---------------- вставка ----------------

    private fun insert(text: String) {
        val node = target
        if (node == null) {
            copy(text)
            toast("Скопировано — вставьте вручную")
            return
        }
        runCatching { node.refresh() }

        // Сначала вставляем через буфер. Так текст не смешивается с подсказкой поля:
        // в Compose-приложениях (Telegram) «Message» иногда приходит как обычный text,
        // и прежняя склейка «text + распознанное» добавляла это слово в результат.
        copy(leadingSpace(node) + text)
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        val pasted = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)
        if (pasted) {
            Haptics.success(this)
            return
        }

        // Резерв, если приложение не умеет вставку: заменить текст поля, сохранив содержимое.
        val hint = runCatching { node.hintText?.toString() }.getOrNull()
        var value = node.text?.toString().orEmpty()
        if (!hint.isNullOrBlank() && value.trim().equals(hint.trim(), ignoreCase = true)) value = ""
        val selStart = node.textSelectionStart
        val selEnd = node.textSelectionEnd
        val start = if (selStart in 0..value.length) selStart else value.length
        val end = if (selEnd in start..value.length) selEnd else start

        val before = value.substring(0, start)
        val grown = (if (needsSpace(before)) " " else "") + text
        val merged = before + grown + value.substring(end)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, merged)
        }
        val ok = runCatching {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }.getOrDefault(false)
        if (ok) {
            setCursor(node, start + grown.length)
            Haptics.success(this)
            return
        }

        toast("Скопировано — вставьте вручную")
    }

    private fun leadingSpace(node: AccessibilityNodeInfo): String {
        val start = node.textSelectionStart
        if (start <= 0) return ""
        val value = node.text?.toString().orEmpty()
        val before = if (start <= value.length) value.substring(0, start) else value
        return if (needsSpace(before)) " " else ""
    }

    private fun setCursor(node: AccessibilityNodeInfo, pos: Int) {
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos)
        }
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args) }
    }

    private fun needsSpace(before: String): Boolean {
        if (before.isEmpty()) return false
        val c = before.last()
        if (c.isWhitespace()) return false
        if (c in "([{«\"'—–-") return false
        return true
    }

    private fun copy(text: String) {
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("voice", text))
        }
    }

    private fun toast(message: String) {
        ui.post { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
    }
}