package ru.local.dictation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Обучение при первом запуске: три экрана по макету — что это, разрешения, мини-тест.
 * Показывается один раз; главная у всех одна и та же.
 */
class Onboarding(
    private val activity: AppCompatActivity,
    private val t: UI.Th,
    private val onFinished: () -> Unit,
) : FrameLayout(activity) {

    companion object {
        private const val PREF = "onboarding_done"
        private const val PERM = 41

        fun pending(c: Context): Boolean =
            !c.getSharedPreferences("dictation", Context.MODE_PRIVATE).getBoolean(PREF, false)

        fun markDone(c: Context) =
            c.getSharedPreferences("dictation", Context.MODE_PRIVATE).edit().putBoolean(PREF, true).apply()

        /** Открыть обучение заново — из настроек. */
        fun reset(c: Context) =
            c.getSharedPreferences("dictation", Context.MODE_PRIVATE).edit().putBoolean(PREF, false).apply()
    }

    private val dp: (Int) -> Int = { UI.dp(activity, it) }
    private var step = 0
    private lateinit var dots: LinearLayout
    private lateinit var micHint: TextView
    private lateinit var micButton: TextView

    private var recorder: AudioRecorder? = null
    private var busy = false
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private var testOut: EditText? = null
    private var testBars: UI.Bars? = null
    private var testBtn: TextView? = null
    private var testStatus: TextView? = null

    init {
        isClickable = true
        isFocusable = true
        elevation = dp(24).toFloat()
        background = buildBackground()
        setPadding(dp(16), 0, dp(16), dp(18))
        visibility = GONE
    }

    fun show(onDone: () -> Unit) {
        onFinish = onDone
        step = 0
        render()
        visibility = VISIBLE
        alpha = 0f
        animate().alpha(1f).setDuration(180).start()
    }

    private var onFinish: () -> Unit = onFinished

    // ---------------- экраны ----------------

    private fun render() {
        removeAllViews()
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(34), 0, 0)
        }
        addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val kicker = UI.text(activity, "ШАГ ${step + 1} ИЗ 3", 10f, t.ink3)
        kicker.letterSpacing = 0.14f
        head.addView(kicker, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (step != 1) {
            head.addView(UI.text(activity, "Пропустить", 11f, t.ink3).apply {
                setPadding(dp(10), dp(6), 0, dp(6))
                setOnClickListener {
                    Haptics.tap(activity)
                    finish()
                }
            })
        }
        column.addView(head)

        when (step) {
            0 -> stepWhat(column)
            1 -> stepPermissions(column)
            else -> stepTest(column)
        }
    }

    private fun stepWhat(c: LinearLayout) {
        c.addView(title("Пишите голосом\nв любом приложении"))
        c.addView(body("Над клавиатурой появляется кнопка микрофона — в Telegram, почте, браузере, заметках. Скажите фразу, текст окажется в поле."))

        c.addView(card {
            addView(UI.text(activity, "Или голосовая клавиатура", 12.5f, t.ink, bold = true))
            addView(UI.text(activity,
                "Включите её в настройках приложения, потом удерживайте клавишу смены языка — клавиатура переключится на голосовую.",
                10f, t.ink3).apply { setPadding(0, dp(3), 0, 0) })
        })

        val demo = HelpDemo(activity, t, 0).apply {
            background = UI.radius(activity, if (t.dark) 0x00000000 else 0x00000000, 14)
        }
        c.addView(demo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210)).apply {
            topMargin = dp(12)
        })

        c.addView(UI.text(activity, "Запись и распознавание — на телефоне. Интернет не нужен.", 9.5f, t.ink3).apply {
            setPadding(0, dp(8), 0, 0)
        })

        addSpacer(c)
        addDots(c)
        addPrimary(c, "Дальше") { go(1) }
    }

    private fun stepPermissions(c: LinearLayout) {
        c.addView(title("Три разрешения"))
        c.addView(body("Микрофон обязателен: без него приложение не работает. Остальные два можно выдать позже."))

        val box = card {
            setPadding(dp(13), 0, dp(13), 0)
            background = UI.panel(activity, t, 17, t.glass)
        }
        box.addView(permRow(1, "Микрофон", "обязательно · без него никак", "Разрешить", accent = true) {
            activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERM)
        })
        box.addView(divider())
        box.addView(permRow(2, "Специальные возможности", "можно позже · чтобы понимать, где поле ввода", "Открыть") {
            openSettingsScreen(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
        })
        box.addView(divider())
        box.addView(permRow(3, "Поверх других приложений", "можно позже · чтобы кнопка была видна в Telegram", "Разрешить") {
            openSettingsScreen(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        })
        box.addView(divider())
        box.addView(permRow(4, "Голосовая клавиатура",
            if (imeEnabled()) "включена — видна как отдельный язык клавиатуры"
            else "потом её можно выбрать как язык прямо в клавиатуре",
            if (imeEnabled()) "Выбрать" else "Включить") {
            if (imeEnabled()) showKeyboardPicker()
            else openSettingsScreen(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)
        })
        c.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(11)
        })

        micHint = UI.text(activity, "", 9.5f, t.ink3).apply { setPadding(dp(3), dp(9), dp(3), 0) }
        c.addView(micHint)

        addSpacer(c)
        addDots(c)
        micButton = addPrimary(c, "", micAction())

        refreshMic()
    }

    private fun stepTest(c: LinearLayout) {
        c.addView(title("Проверьте на себе"))
        c.addView(body("Скажите короткую фразу: поле, полосы уровня и кнопка — как в разделе «Тест», только компактнее."))

        val field = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(11), dp(13), dp(11))
            background = UI.panel(activity, t, 18, t.field)
        }
        field.addView(UI.text(activity, "РАСПОЗНАНО · МОЖНО ПРАВИТЬ", 9f, t.ink3).apply { letterSpacing = 0.08f })
        val edit = EditText(activity).apply {
            hint = "Скажите фразу — здесь появится текст, его можно поправить."
            setHintTextColor(t.ink3)
            setTextColor(t.ink)
            textSize = 12.5f
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(0, dp(8), 0, 0)
            gravity = Gravity.TOP
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 4
        }
        testOut = edit
        field.addView(edit, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        c.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(11)
        })

        val meter = UI.Bars(activity, 21, t).apply {
            background = UI.panel(activity, t, 14, t.card)
        }
        testBars = meter
        c.addView(meter, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)).apply {
            topMargin = dp(10)
        })

        val capsule = UI.text(activity, "●  Начать запись", 12f, Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#6E5BFF"), Color.parseColor("#9B5BFF"), Color.parseColor("#C026D3")),
            ).apply { cornerRadius = dp(21).toFloat() }
            elevation = dp(6).toFloat()
            setOnClickListener { toggleTest() }
        }
        testBtn = capsule
        c.addView(capsule, LinearLayout.LayoutParams(dp(190), dp(42)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(13)
        })

        testStatus = UI.text(activity, "", 9.5f, t.ink3).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, 0)
        }
        c.addView(testStatus)

        addSpacer(c)
        addDots(c)
        addPrimary(c, "Готово, на главную") { finish() }
    }

    // ---------------- управление ----------------

    private fun go(step: Int) {
        this.step = step
        render()
        if (alpha == 0f) animate().alpha(1f).setDuration(120).start()
    }

    private fun finish() {
        runCatching { recorder?.stop() }
        recorder = null
        busy = false
        animate().alpha(0f).setDuration(160).withEndAction {
            visibility = GONE
            onFinish()
        }.start()
    }

    private fun micAction(): () -> Unit = {
        if (granted()) go(2)
        else activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERM)
    }

    private fun granted(): Boolean =
        activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun onPermissionResult() {
        if (step != 1) return
        refreshMic()
    }

    private fun refreshMic() {
        if (!::micHint.isInitialized) return
        val ok = granted()
        micButton?.text = if (ok) "Дальше" else "Разрешить микрофон"
        micHint.text = if (ok) "Микрофон разрешён — можно идти дальше."
        else "Пока микрофон не разрешён, шаг не пропускается."
        micButton?.setOnClickListener {
            Haptics.tap(activity)
            if (granted()) go(2)
            else {
                micHint.text = "Если окно больше не появляется — разрешите микрофон в настройках Android."
                activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERM)
            }
        }
        micHint.setTextColor(if (ok) Color.parseColor("#5BD49A") else t.ink3)
    }

    private fun openSettingsScreen(action: String) {
        Haptics.tap(activity)
        runCatching {
            val intent = android.content.Intent(action)
            if (action == android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION) {
                intent.data = android.net.Uri.parse("package:" + activity.packageName)
            }
            activity.startActivity(intent)
        }
    }

    // ---------------- элементы ----------------

    private fun title(s: String) = UI.text(activity, s, 21f, t.ink).apply {
        setPadding(0, dp(10), 0, dp(6))
    }

    private fun body(s: String) = UI.text(activity, s, 11f, t.ink3).apply {
        setPadding(0, 0, 0, dp(4))
    }

    private fun card(fill: LinearLayout.() -> Unit): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = UI.panel(activity, t, 17, t.glass)
        fill()
    }

    private fun divider() = View(activity).apply {
        setBackgroundColor(t.stroke)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(1) / 2))
    }

    private fun permRow(n: Int, name: String, sub: String, action: String, accent: Boolean = false, onClick: () -> Unit): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
        }
        val mark = UI.text(activity, n.toString(), 10.5f, if (accent) Color.WHITE else t.ink3, bold = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (accent) {
                    colors = intArrayOf(Color.parseColor("#6E5BFF"), Color.parseColor("#C026D3"))
                    gradientType = GradientDrawable.LINEAR_GRADIENT
                    orientation = GradientDrawable.Orientation.TL_BR
                } else setColor(Color.parseColor("#2F3540"))
            }
        }
        row.addView(mark, LinearLayout.LayoutParams(dp(22), dp(22)))
        row.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(8), 0)
            addView(UI.text(activity, name, 12f, t.ink, bold = true))
            addView(UI.text(activity, sub, 10f, t.ink3))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(UI.chip(activity, action, t, onClick))
        return row
    }

    private fun addSpacer(c: LinearLayout) {
        c.addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))
    }

    private fun addDots(c: LinearLayout) {
        dots = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        for (i in 0..2) {
            dots.addView(View(activity).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(if (i == step) t.accent else t.stroke2)
                }
                layoutParams = LinearLayout.LayoutParams(dp(if (i == step) 16 else 5), dp(5)).apply {
                    leftMargin = dp(3); rightMargin = dp(3)
                }
            })
        }
        c.addView(dots, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun addPrimary(c: LinearLayout, label: String, action: () -> Unit): TextView {
        val b = UI.text(activity, label, 13f, Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#6E5BFF"), Color.parseColor("#9B5BFF"), Color.parseColor("#C026D3")),
            ).apply { cornerRadius = dp(23).toFloat() }
            setOnClickListener {
                Haptics.tap(activity)
                action()
            }
        }
        c.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply {
            topMargin = dp(12)
        })
        return b
    }

    // ---------------- мини-тест ----------------

    private fun toggleTest() {
        if (busy) return
        val rec = recorder
        if (rec == null) startTest() else stopTest(rec)
    }

    private fun startTest() {
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            testStatus?.text = "Сначала разрешите микрофон"
            activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERM)
            return
        }
        val rec = AudioRecorder(activity.applicationContext)
        try {
            rec.start()
        } catch (e: Throwable) {
            testStatus?.text = "Не удалось включить микрофон: ${e.message}"
            return
        }
        recorder = rec
        testBtn?.text = "■  Остановить"
        testStatus?.text = "Слушаю… скажите фразу"
        testBars?.active = true
        testBars?.attachDriver { ((rec.currentDbLevel + 55f) / 45f).coerceIn(0f, 1f) }
    }

    private fun stopTest(rec: AudioRecorder) {
        busy = true
        testBtn?.text = "Распознаю…"
        testBtn?.isEnabled = false
        testBars?.active = false
        testBars?.attachDriver(null)
        worker.execute {
            val peak = rec.peakDbLevel
            val samples = rec.stop()
            recorder = null
            if (samples.size < 4000) {
                ui.post {
                    testStatus?.text = "Слишком короткая запись"
                    resetTest()
                }
                return@execute
            }
            if (peak < -75f) {
                ui.post {
                    testStatus?.text = "Микрофон молчит — возможно, его заняло другое приложение"
                    resetTest()
                }
                return@execute
            }
            val result = runCatching { Transcriber.transcribe(activity.applicationContext, samples) }
            ui.post {
                result.onSuccess { r ->
                    if (r.text.isNotEmpty()) {
                        testOut?.setText(r.text)
                        testOut?.setSelection(testOut?.text?.length ?: 0)
                        testStatus?.text = "Готово · %.1f с речи".format(r.audioMs / 1000f)
                    } else {
                        testStatus?.text = "Не расслышал — попробуйте ещё раз"
                    }
                }.onFailure { e ->
                    testStatus?.text = "Ошибка распознавания: ${e.message}"
                }
                resetTest()
            }
        }
    }

    private fun resetTest() {
        busy = false
        testBtn?.text = "●  Начать запись"
        testBtn?.isEnabled = true
        testBtn?.alpha = 1f
    }

    private fun imeEnabled(): Boolean = runCatching {
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.enabledInputMethodList?.any { it.packageName == activity.packageName } ?: false
    }.getOrDefault(false)

    private fun showKeyboardPicker() {
        Haptics.tap(activity)
        runCatching {
            (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showInputMethodPicker()
        }
    }

    /** Уходим с обучения — запись не должна остаться висеть. */
    override fun onDetachedFromWindow() {
        runCatching { recorder?.stop() }
        recorder = null
        super.onDetachedFromWindow()
    }
    private fun buildBackground(): android.graphics.drawable.Drawable {
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (t.dark) intArrayOf(Color.parseColor("#06080C"), Color.parseColor("#080A10"))
            else intArrayOf(Color.parseColor("#F7F9FD"), Color.parseColor("#FFFFFF")),
        )
        return object : android.graphics.drawable.Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            override fun draw(canvas: Canvas) {
                base.setBounds(bounds)
                base.draw(canvas)
                val w = bounds.width().toFloat()
                val h = bounds.height().toFloat()
                val a = if (t.dark) 0x2E else 0x22
                paint.shader = android.graphics.RadialGradient(
                    0f, 0f, w * 0.95f,
                    intArrayOf(Color.argb(a, 0x2E, 0x6B, 0xFF), Color.TRANSPARENT),
                    null, android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawRect(bounds, paint)
                paint.shader = android.graphics.RadialGradient(
                    w, h, w * 0.95f,
                    intArrayOf(Color.argb(a, 0xA0, 0x4B, 0xFF), Color.TRANSPARENT),
                    null, android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawRect(bounds, paint)
            }

            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
        }
    }
}
