package ru.local.dictation

import android.content.Context
import java.io.File

object TextPost {

    private const val PREF = "dictation"
    private const val PREF_CLEAN = "clean_text"
    private const val PREF_LINE_BREAKS = "line_breaks"

    fun cleaningEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(PREF_CLEAN, true)

    fun setCleaningEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_CLEAN, value).apply()
    }

    fun lineBreaksEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(PREF_LINE_BREAKS, true)

    fun setLineBreaksEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_LINE_BREAKS, value).apply()
    }

    private val speechMarks = listOf(
        "восклицательный знак" to "!",
        "вопросительный знак" to "?",
        "точка с запятой" to ";",
        "запятая" to ",",
        "двоеточие" to ":",
        "точка" to ".",
    )

    // Длинные фразы идут первыми: «следующий абзац» не должен ловиться как «абзац».
    private val lineBreakMarks = listOf(
        "со следующего абзаца" to "\n\n",
        "следующим абзацем" to "\n\n",
        "следующий абзац" to "\n\n",
        "с нового абзаца" to "\n\n",
        "с красной строки" to "\n\n",
        "новым абзацем" to "\n\n",
        "новый абзац" to "\n\n",
        "с новой строки" to "\n",
        "новую строку" to "\n",
        "новая строка" to "\n",
    )

    fun polish(
        text: String,
        commands: Boolean,
        format: Boolean = true,
        clean: Boolean = true,
        paragraphs: Boolean = true,
    ): String {
        var out = text.trim().replace(Regex("\\s+"), " ")
        if (out.isEmpty()) return out

        if (clean) out = cleanUp(out)
        if (commands) out = applySpeechMarks(out)
        if (paragraphs) out = applyLineBreaks(out)
        if (!format) return out

        out = out.replace(Regex("([.,;:!?])(?=[\\p{L}\\p{N}«\"(])"), "$1 ")
        out = out.replace(Regex("\\.{2,}"), "…")
        out = out.replace(Regex("([,!?])\\1+"), "$1")
        out = out.replace(Regex(" +([.,;:!?])"), "$1")
        out = out.trim()

        out = capitalizeSentences(out)

        return stripFinalPeriod(out)
    }

    // ---------------- чистка ----------------

    private val hesitation = Regex(
        "(?<![\\p{L}\\p{N}])(?:э|ээ+|эм+|ээм|ммм+|аа+|ыы+|мгм)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

    private val doubled = Regex(
        "(?<![\\p{L}\\p{N}])(\\p{L}{1,4})(\\s+\\1)+(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

    private val stacked = Regex(
        "(?<![\\p{L}\\p{N}])(\\p{L}+)(\\s+\\1\\b){2,}",
        RegexOption.IGNORE_CASE,
    )

    private val straightQuotes = Regex("\"([^\"\\n]{1,400})\"")

    private val dash = Regex("\\s+[-–—]+\\s+")

    private val percent = Regex("(\\d+)\\s+(?:процент(?:а|ов)?|%)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)

    private val listStart = Regex(
        "(^|[.!?…]\\s+|\\n)\\s*(во-первых|во-вторых|в-третьих|в-четвёртых|в-четвертых)\\s*,",
        RegexOption.IGNORE_CASE,
    )

    private fun cleanUp(text: String): String {
        var out = text

        for (i in 0 until 4) {
            val next = hesitation.replace(out, " ")
            if (next == out) break
            out = next
        }

        out = doubled.replace(out, "$1")
        out = stacked.replace(out, "$1")
        out = out.replace(Regex("([,;:])(?:\\s*[,;:!?…])+"), "$1")
        out = out.replace(Regex("^[\\s,;:—–-]+"), "")
        out = straightQuotes.replace(out, "«$1»")
        out = dash.replace(out, " — ")
        out = percent.replace(out, "$1%")
        out = listStart.replace(out) { m ->
            val prefix = m.groupValues[1]
            val index = when (m.groupValues[2].lowercase()) {
                "во-первых" -> "1."
                "во-вторых" -> "2."
                "в-третьих" -> "3."
                else -> "4."
            }
            "$prefix $index "
        }

        out = out.replace(Regex("\\s+"), " ")
        out = out.replace(Regex("\\s+([,.;:!?…])"), "$1")
        out = out.replace(Regex("([,;:])(?=[\\p{L}«(])"), "$1 ")
        out = out.replace(Regex("^[\\s—,;:]+"), "")
        return out.trim()
    }

    private val abbreviationEnd = Regex("[А-Яа-яЁёA-Za-z]\\.[А-Яа-яЁёA-Za-z]\\.$")

    private fun stripFinalPeriod(text: String): String {
        if (!text.endsWith(".")) return text
        if (abbreviationEnd.containsMatchIn(text)) return text
        return text.dropLast(1).trimEnd()
    }

    private fun applySpeechMarks(text: String): String {
        var out = text
        for ((word, mark) in speechMarks) {
            out = Regex("\\s+$word(?=\\s|[,.!?]|$)", RegexOption.IGNORE_CASE).replace(out, mark)
        }
        return out
    }

    private fun applyLineBreaks(text: String): String {
        var out = text
        for ((word, breakMark) in lineBreakMarks) {
            // Забираем пробел перед командой и знаки после неё: иначе в начале нового
            // абзаца остаётся пробел или висячая точка («новый абзац.» → «\n\n.»).
            val pattern = Regex(
                "(?<![\\p{L}\\p{N}])\\s*$word(?=[\\s,.!?;:…]|$)[\\s,.!?;:…]*",
                RegexOption.IGNORE_CASE,
            )
            out = pattern.replace(out, breakMark)
        }
        out = out.replace(Regex("[ \\t]*\\n[ \\t]*"), "\n")
        out = out.replace(Regex("\\n{3,}"), "\n\n")
        return out
    }

    private fun capitalizeSentences(text: String): String {
        val sb = StringBuilder(text)
        var capitalizeNext = true
        for (i in sb.indices) {
            val c = sb[i]
            if (capitalizeNext && c.isLetter()) {
                sb[i] = c.uppercaseChar()
                capitalizeNext = false
            } else if (c in ".!?…" || c == '\n') {
                capitalizeNext = true
            } else if (!c.isWhitespace() && c !in "«\"(") {
                capitalizeNext = false
            }
        }
        return sb.toString()
    }

    fun saveRecording(context: Context, samples: FloatArray, sampleRate: Int) {
        if (samples.isEmpty()) return
        Wav.writeMono16(wavFile(context), samples, sampleRate)
    }

    fun wavFile(context: Context): File = File(context.cacheDir, "last_recording.wav")
}
