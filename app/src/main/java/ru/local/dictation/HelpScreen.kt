package ru.local.dictation

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Раздел «Помощь»: анимированная инструкция, настройка в три шага,
 * поиск по частым вопросам. Один экран — и во вкладке, и из настроек.
 */
object HelpScreen {

    private class Faq(val q: String, val tags: String, val a: String)

    private val faq = listOf(
        Faq(
            "Кнопка не появляется над клавиатурой",
            "кнопка клавиатура оверлей скрыта поверх не вижу",
            "На главной проверьте три вещи: включены «Специальные возможности», выдано разрешение «Поверх других приложений», разрешён микрофон. " +
                "Кнопка живёт, пока на экране открыта клавиатура: свернули клавиатуру свайпом вниз — кнопка тоже спряталась.",
        ),
        Faq(
            "Текст не вставляется в поле",
            "вставка поле текст телеграм почта банк не вставляет",
            "Банковские и платёжные поля часто запрещают программную вставку. Тогда готовый текст остаётся в буфере обмена: " +
                "удерживайте палец в поле и выберите «Вставить».",
        ),
        Faq(
            "Работает без интернета?",
            "интернет офлайн сеть вайфай не нужен",
            "Да. Модель распознавания встроена в приложение, запись и текст считаются прямо на телефоне. " +
                "Сеть нужна только чтобы скачать другую модель в настройках.",
        ),
        Faq(
            "Сколько времени уходит на распознавание",
            "скорость медленно быстро долго время замер",
            "На современном телефоне 10 секунд речи распознаются примерно за 1–3 секунды. Первый запуск дольше — " +
                "модель загружается в память. Точный замер для вашего устройства — во вкладке «Тест».",
        ),
        Faq(
            "Почему кнопки нет в Telegram или браузере",
            "телеграм телеграмм браузер хром яндекс нет кнопки приложение",
            "Проверьте разрешение «Поверх других приложений» — без него кнопку не видно ни в одном чужом приложении. " +
                "В некоторых банковских приложениях система вообще запрещает наложение окон.",
        ),
        Faq(
            "Как отменить запись",
            "отмена отменить свайп ошибка не то сказал стоп",
            "Пока идёт запись, свайпните палец влево от кнопки — запись отменится, текст никуда не попадёт. " +
                "Если текст уже вставлен, очистите поле вручную.",
        ),
        Faq(
            "Знаки препинания и команды голосом",
            "запятая точка знаки препинания абзац строка команды смайлики",
            "Скажите «запятая», «точка», «с новой строки», «с красной строки», «следующий абзац» — приложение поставит нужный знак. " +
                "Остальные знаки расставляются по паузам автоматически. Со включёнными «Смайликами» «сердечко» в конце фразы " +
                "превращается в ❤️, «обнимашки» — в 🤗.",
        ),
        Faq(
            "Что делает «Чистка текста»",
            "чистка фильтры эээ повторы лишние слова",
            "Убирает «ээ», «эм», «ну» в начале, повторы одного слова, лишние пробелы; приводит кавычки и тире к типографским. " +
                "Нужна дословная расшифровка — выключите её в настройках.",
        ),
        Faq(
            "Где хранится история и как её удалить",
            "история хранение приватность удалить записи",
            "Кнопка «История» на главной показывает 50 последних распознаваний. Хранится только текст, без аудио, " +
                "на самом телефоне. Удалить — кнопкой «Очистить», отключить запись — в настройках.",
        ),
        Faq(
            "Кнопка мешает и закрывает экран",
            "мешает перетащить двигать плавает положение",
            "Кнопку можно перетащить: удерживайте и сдвиньте в удобный угол, позиция запомнится. " +
                "Совсем не нужна — выключите её в настройках.",
        ),
        Faq(
            "Распознавание путает слова",
            "ошибки качество неточно путает акцент микрофон шум",
            "Говорите ближе к микрофону, в тихом месте, в обычном темпе. В настройках, раздел «Микрофон», включите «Шумоподавление» — " +
                "оно помогает на улице и в машине. Сильный акцент снижает точность.",
        ),
        Faq(
            "Зачем клавиатура «Голосовой ввод»",
            "клавиатура клавиатуру ввод метод ime",
            "Это необязательная клавиатура с кнопкой записи прямо в поле — удобно на маленьких экранах. " +
                "Включается в настройках, раздел «Клавиатура». Обычная клавиатура остаётся на месте.",
        ),
        Faq(
            "Пропадает первая буква при вставке",
            "первая буква съедает пропадает слово автодополнение",
            "Так ведут себя поля с автодополнением: они перезаписывают вставку. Напишите пару символов и вставьте снова " +
                "или используйте длинное нажатие → «Вставить».",
        ),
        Faq(
            "Приложение слушает меня постоянно?",
            "следит прослушивает микрофон запись постоянно приватность",
            "Нет. Микрофон включается только пока вы держите кнопку — об этом говорит раскрытая капсула и системный значок микрофона. " +
                "Отпустили кнопку — запись сразу остановилась.",
        ),
    )

    // ---------------- сборка ----------------

    fun build(activity: androidx.appcompat.app.AppCompatActivity, t: UI.Th): View {
        val w = activity
        val pad = UI.dp(w, 16)
        val box = LinearLayout(w).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
        }

        val head = LinearLayout(w).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, UI.dp(w, 6), pad, 0)
        }
        head.addView(UI.text(w, "Помощь", 10.5f, t.ink3).apply { letterSpacing = 0.14f })
        head.addView(UI.text(w, "Как это работает", 22f, t.ink, true).apply {
            setPadding(0, UI.dp(w, 3), 0, UI.dp(w, 6))
        })
        head.addView(UI.text(w, "Анимация показывает путь от клавиатуры до готового текста.", 11.5f, t.ink3))
        box.addView(head)

        box.addView(demoCard(w, t), margins(pad, UI.dp(w, 12), 0))

        box.addView(sectionLabel(w, t, "Включите три вещи", pad))
        box.addView(stepsCard(w, t), margins(pad, 0, 0))

        box.addView(sectionLabel(w, t, "Частые вопросы", pad))
        val search = searchField(w, t)
        box.addView(search, margins(pad, 0, UI.dp(w, 10)))

        val list = LinearLayout(w).apply { orientation = LinearLayout.VERTICAL }
        box.addView(list, margins(pad, UI.dp(w, 10), UI.dp(w, 10)))

        val input = search.getChildAt(1) as EditText
        fun fill(needle: String) {
            list.removeAllViews()
            val query = needle.trim().lowercase()
            val found = if (query.isEmpty()) faq else faq.filter {
                it.q.lowercase().contains(query) || it.a.lowercase().contains(query) || it.tags.contains(query)
            }
            if (found.isEmpty()) {
                list.addView(UI.text(w, "Ничего не нашлось. Попробуйте «кнопка», «вставка», «интернет».", 11.5f, t.ink3).apply {
                    setPadding(0, UI.dp(w, 6), 0, UI.dp(w, 8))
                })
                return
            }
            val card = cardLike(w, t).apply {
                setPadding(UI.dp(w, 14), UI.dp(w, 2), UI.dp(w, 14), UI.dp(w, 4))
            }
            found.forEachIndexed { i, item ->
                val (row, body) = itemRow(w, t, item)
                card.addView(row)
                card.addView(body)
                row.setOnClickListener {
                    Haptics.tap(w)
                    toggle(row, body)
                }
                if (i < found.size - 1) card.addView(divider(w, t))
            }
            list.addView(card)
        }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = fill(s?.toString().orEmpty())
        })
        fill("")

        val actions = LinearLayout(w).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, UI.dp(w, 12), pad, UI.dp(w, 100) + navbar(w))
        }
        actions.addView(UI.chip(w, "Настройки клавиатур", t) {
            runCatching { w.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        }, LinearLayout.LayoutParams(0, UI.dp(w, 44), 1f))
        actions.addView(View(w), LinearLayout.LayoutParams(UI.dp(w, 8), 1))
        actions.addView(UI.chip(w, "Написать в поддержку", t) { mail(w) },
            LinearLayout.LayoutParams(0, UI.dp(w, 44), 1f))
        box.addView(actions)
        return box
    }

    private fun demoCard(w: Context, t: UI.Th): View {
        val card = cardLike(w, t).apply {
            setPadding(UI.dp(w, 14), UI.dp(w, 13), UI.dp(w, 14), UI.dp(w, 12))
        }
        val title = UI.text(w, HelpDemo.SCENES[0].first, 13f, t.ink, true)
        val sub = UI.text(w, HelpDemo.SCENES[0].second, 10.5f, t.ink3).apply {
            setPadding(0, UI.dp(w, 2), 0, UI.dp(w, 8))
            minHeight = UI.dp(w, 44)
        }
        card.addView(title)
        card.addView(sub)

        val demo = HelpDemo(w, t, 0)
        card.addView(demo, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(w, 246),
        ))

        val dots = LinearLayout(w).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, UI.dp(w, 10), 0, 0)
        }
        val marks = ArrayList<View>()
        var current = 0

        fun select(i: Int, haptic: Boolean) {
            if (haptic) Haptics.tap(w)
            current = i
            demo.go(i)
            title.text = HelpDemo.SCENES[i].first
            sub.text = HelpDemo.SCENES[i].second
            marks.forEachIndexed { k, mark ->
                mark.background = UI.radius(w, if (k == i) t.accent else t.stroke2, 3)
                mark.layoutParams = (mark.layoutParams as LinearLayout.LayoutParams).apply {
                    width = UI.dp(w, if (k == i) 18 else 6)
                }
                mark.requestLayout()
            }
        }
        for (i in 0 until HelpDemo.SCENE_COUNT) {
            val mark = View(w)
            marks.add(mark)
            dots.addView(mark, LinearLayout.LayoutParams(
                UI.dp(w, if (i == 0) 18 else 6), UI.dp(w, 6),
            ).apply { marginStart = UI.dp(w, if (i == 0) 0 else 5) })
            mark.setOnClickListener { select(i, true) }
        }
        card.addView(dots)
        select(0, false)

        val row = LinearLayout(w).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UI.dp(w, 12), 0, 0)
        }
        row.addView(UI.chip(w, "Ещё раз", t) { select(0, true) },
            LinearLayout.LayoutParams(0, UI.dp(w, 40), 1f))
        row.addView(View(w), LinearLayout.LayoutParams(UI.dp(w, 8), 1))
        row.addView(UI.chip(w, "Дальше ›", t) { select((current + 1) % HelpDemo.SCENE_COUNT, true) },
            LinearLayout.LayoutParams(0, UI.dp(w, 40), 1f))
        card.addView(row)
        return card
    }

    private fun stepsCard(w: androidx.appcompat.app.AppCompatActivity, t: UI.Th): View {
        val card = cardLike(w, t).apply {
            setPadding(UI.dp(w, 14), UI.dp(w, 4), UI.dp(w, 14), UI.dp(w, 4))
        }
        val mic = w.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val a11y = A11y.enabled(w)
        val overlay = Settings.canDrawOverlays(w)
        card.addView(step(w, t, 1, "Специальные возможности",
            if (a11y) "включено" else "без них кнопки у клавиатуры не будет",
            if (a11y) null else "Открыть") {
            runCatching { w.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        card.addView(divider(w, t))
        card.addView(step(w, t, 2, "Микрофон",
            if (mic) "разрешено" else "нужно разрешить запись голоса",
            if (mic) null else "Разрешить") {
            w.requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 1)
        })
        card.addView(divider(w, t))
        card.addView(step(w, t, 3, "Поверх других приложений",
            if (overlay) "разрешено" else "кнопку будет видно в Telegram, почте, браузере",
            if (overlay) null else "Разрешить") {
            runCatching {
                w.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${w.packageName}")))
            }
        })
        return card
    }
    private fun searchField(w: Context, t: UI.Th): LinearLayout {
        val row = LinearLayout(w).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UI.radius(w, t.field, 14, t.stroke2)
            minimumHeight = UI.dp(w, 46)
        }
        row.addView(UI.text(w, "⌕", 15f, t.ink3).apply {
            setPadding(UI.dp(w, 12), 0, UI.dp(w, 2), 0)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val input = EditText(w).apply {
            background = null
            hint = "Найти: кнопка, вставка, интернет…"
            textSize = 12f
            setTextColor(t.ink)
            setHintTextColor(t.ink3)
            setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setPadding(UI.dp(w, 8), 0, UI.dp(w, 12), 0)
        }
        row.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        return row
    }

    private fun step(
        w: Context,
        t: UI.Th,
        n: Int,
        title: String,
        subtitle: String,
        action: String?,
        onRun: () -> Unit,
    ): LinearLayout {
        val done = action == null
        val row = LinearLayout(w).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UI.dp(w, 9), 0, UI.dp(w, 9))
        }
        val num = UI.text(w, if (done) "✓" else n.toString(), 10.5f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = if (done) UI.radius(w, Color.parseColor("#2FA36B"), 12)
            else UI.gradient(w, 12, intArrayOf(Color.parseColor("#6E5BFF"), Color.parseColor("#C026D3")))
        }
        row.addView(num, LinearLayout.LayoutParams(UI.dp(w, 24), UI.dp(w, 24)).apply {
            marginEnd = UI.dp(w, 10)
            gravity = Gravity.TOP
            topMargin = UI.dp(w, 1)
        })
        val col = LinearLayout(w).apply { orientation = LinearLayout.VERTICAL }
        col.addView(UI.text(w, title, 12.5f, t.ink, true))
        col.addView(UI.text(w, subtitle, 10.5f, t.ink3).apply { setPadding(0, UI.dp(w, 2), 0, 0) })
        if (action != null) {
            val b = UI.chip(w, action, t, onRun)
            b.textSize = 11f
            col.addView(b, LinearLayout.LayoutParams(UI.dp(w, 110), UI.dp(w, 34)).apply {
                topMargin = UI.dp(w, 7)
            })
        }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun itemRow(w: Context, t: UI.Th, item: Faq): Pair<LinearLayout, TextView> {
        val row = LinearLayout(w).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UI.dp(w, 11), 0, UI.dp(w, 11))
            minimumHeight = UI.dp(w, 44)
            isClickable = true
            contentDescription = item.q
        }
        val title = UI.text(w, item.q, 12f, t.ink)
        row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val chevron = UI.text(w, "⌄", 14f, t.ink3).apply { gravity = Gravity.CENTER }
        row.addView(chevron, LinearLayout.LayoutParams(UI.dp(w, 20), UI.dp(w, 20)))
        val body = UI.text(w, item.a, 10.5f, t.ink3).apply {
            setPadding(0, 0, 0, UI.dp(w, 11))
            visibility = View.GONE
            alpha = 1f
        }
        chevron.tag = body
        return Pair(row, body)
    }

    private fun toggle(row: View, body: TextView) {
        val open = body.visibility != View.VISIBLE
        val chevron = (row as ViewGroup).getChildAt(row.childCount - 1)
        if (open) {
            body.visibility = View.VISIBLE
            body.alpha = 0f
            body.animate().alpha(1f).setDuration(170).start()
        } else {
            body.animate().alpha(0f).setDuration(120).withEndAction {
                body.visibility = View.GONE
                body.alpha = 1f
            }.start()
        }
        chevron.animate().rotation(if (open) 180f else 0f).setDuration(170).start()
    }

    private fun mail(c: Context) {
        val i = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            putExtra(Intent.EXTRA_SUBJECT, "Голосовой ввод: вопрос")
        }
        runCatching { c.startActivity(i) }.onFailure {
            android.widget.Toast.makeText(c, "Почтового приложения нет на устройстве", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------- мелкое ----------------

    private fun cardLike(w: Context, t: UI.Th): LinearLayout = LinearLayout(w).apply {
        orientation = LinearLayout.VERTICAL
        background = UI.panel(w, t, 18, t.card)
        elevation = UI.dp(w, 2).toFloat()
    }

    private fun sectionLabel(w: Context, t: UI.Th, text: String, pad: Int): TextView =
        UI.text(w, text.uppercase(), 10.5f, t.ink3).apply {
            letterSpacing = 0.14f
            setPadding(pad, UI.dp(w, 16), pad, UI.dp(w, 7))
        }

    private fun divider(w: Context, t: UI.Th): View = View(w).apply {
        setBackgroundColor(t.stroke)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
    }

    private fun margins(pad: Int, top: Int, bottom: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply {
        leftMargin = pad
        rightMargin = pad
        topMargin = top
        bottomMargin = bottom
    }

    private fun navbar(c: Context): Int {
        val id = c.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) c.resources.getDimensionPixelSize(id) else 0
    }
}