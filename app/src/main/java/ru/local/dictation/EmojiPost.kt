package ru.local.dictation

import android.content.Context
import java.util.Locale

/**
 * Заменяет уменьшительно-ласкательные слова на смайлики — только когда слово
 * закрывает фразу. Так «у меня есть котик, а у тебя?» остаётся текстом,
 * а «спасибо, котик» превращается в «спасибо, 🐱».
 */
object EmojiPost {

    private const val PREF = "dictation"
    private const val PREF_ENABLED = "emoji"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(PREF_ENABLED, false)

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, value).apply()
    }

    // Узкий список: слова, у которых в конце фразы почти нет буквального смысла.
    private val marks: Map<String, String> = linkedMapOf(
        "сердечко" to "❤️",
        "сердечки" to "❤️",
        "поцелуйчик" to "😘",
        "поцелуйчики" to "😘",
        "обнимашки" to "🤗",
        "цветочек" to "🌸",
        "цветочки" to "🌸",
        "солнышко" to "☀️",
        "зайка" to "🐰",
        "зайчик" to "🐰",
        "котик" to "🐱",
    )

    // 1 — слово, 2 — пробелы, 3 — закрывающие кавычки и скобки, 4 — знаки конца фразы.
    private val pattern: Regex = run {
        val words = marks.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        Regex(
            "(?<![\\p{L}\\p{N}])($words)([ \\t]*)([»\")\\]]*)([.!?…]*)(?=\\s|$)",
            RegexOption.IGNORE_CASE,
        )
    }

    fun apply(text: String): String {
        if (text.isEmpty()) return text
        return pattern.replace(text) { m ->
            val emoji = marks[m.groupValues[1].lowercase(Locale.ROOT)] ?: return@replace m.value
            // В конце текста знак не нужен (эмодзи сам его заменяет), в середине — сохраняем,
            // иначе следующее предложение теряет точку: «котик. А у тебя?» → «🐱. А у тебя?».
            val atEnd = text.substring(m.range.last + 1).isBlank()
            val tail = if (atEnd) "" else m.groupValues[4]
            emoji + m.groupValues[3] + tail
        }
    }
}
