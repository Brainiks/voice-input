package ru.local.dictation

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Живые цифры для главного экрана: сколько надиктовано, с какой скоростью речи
 * и сколько времени это сэкономило по сравнению с набором на клавиатуре.
 */
object Stats {

    private const val PREFS = "dictation"
    private const val K_DICTATIONS = "stats_dictations"
    private const val K_WORDS = "stats_words"
    private const val K_SPEECH_MS = "stats_speech_ms"
    private const val K_DAY = "stats_day_"

    /** Средняя скорость набора на телефоне, слов в минуту. */
    const val TYPING_WPM = 38

    data class Snapshot(
        val dictations: Int,
        val words: Int,
        val speechMs: Long,
        val week: IntArray,
    ) {
        val hasData: Boolean get() = words > 0 && speechMs > 0

        val wpm: Int
            get() = if (!hasData) 0 else (words * 60000.0 / speechMs).roundToInt().coerceIn(1, 400)

        val savedMs: Long
            get() = if (!hasData) 0L else (words * 60000L / TYPING_WPM - speechMs).coerceAtLeast(0L)

        val weekWords: Int get() = week.sum()
    }

    fun record(context: Context, text: String, audioMs: Int) {
        val words = text.split(Regex("\\s+")).count { w -> w.any { it.isLetterOrDigit() } }
        if (words <= 0) return
        val p = prefs(context)
        val day = dayFormat().format(Date())
        p.edit()
            .putInt(K_DICTATIONS, p.getInt(K_DICTATIONS, 0) + 1)
            .putInt(K_WORDS, p.getInt(K_WORDS, 0) + words)
            .putLong(K_SPEECH_MS, p.getLong(K_SPEECH_MS, 0) + audioMs.coerceAtLeast(0))
            .putInt(K_DAY + day, p.getInt(K_DAY + day, 0) + words)
            .apply()
        prune(context)
    }

    fun snapshot(context: Context): Snapshot {
        val p = prefs(context)
        val week = IntArray(7)
        val cal = Calendar.getInstance()
        for (i in 6 downTo 0) {
            cal.time = Date()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            week[6 - i] = p.getInt(K_DAY + dayFormat().format(cal.time), 0)
        }
        return Snapshot(
            dictations = p.getInt(K_DICTATIONS, 0),
            words = p.getInt(K_WORDS, 0),
            speechMs = p.getLong(K_SPEECH_MS, 0),
            week = week,
        )
    }

    fun clear(context: Context) {
        val p = prefs(context)
        val editor = p.edit()
        editor.remove(K_DICTATIONS)
        editor.remove(K_WORDS)
        editor.remove(K_SPEECH_MS)
        for (key in p.all.keys) if (key.startsWith(K_DAY)) editor.remove(key)
        editor.apply()
    }

    private fun prune(context: Context) {
        val p = prefs(context)
        val fmt = dayFormat()
        val limit = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val editor = p.edit()
        var changed = false
        for (key in p.all.keys) {
            if (!key.startsWith(K_DAY)) continue
            val date = runCatching { fmt.parse(key.removePrefix(K_DAY)) }.getOrNull() ?: continue
            if (date.time < limit) {
                editor.remove(key)
                changed = true
            }
        }
        if (changed) editor.apply()
    }

    private fun dayFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
