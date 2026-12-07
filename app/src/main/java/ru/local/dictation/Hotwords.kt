package ru.local.dictation

import android.content.Context
import java.io.File

object Hotwords {
    private const val KEY = "hotwords"

    private val defaults = listOf(
        "Tables for Tests",
        "UM",
        "автосрез",
        "отслеживаемость",
        "GigaAM",
        "sherpa-onnx",
        "API",
    )

    fun load(context: Context): List<String> {
        val raw = context.getSharedPreferences("dictation", Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return defaults
        return raw.split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun loadRaw(context: Context): String =
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE)
            .getString(KEY, null) ?: defaults.joinToString(", ")

    fun save(context: Context, raw: String) {
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE)
            .edit().putString(KEY, raw).apply()
    }

    fun file(context: Context): String {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val out = File(dir, "hotwords.txt")
        val text = load(context).joinToString("\n")
        if (out.exists() && out.readText() == text) return out.absolutePath
        out.writeText(text)
        return out.absolutePath
    }
}
