package ru.local.dictation

import android.content.Context

/** Последние расшифровки: хранятся на телефоне, без сети. */
object HistoryStore {
    private const val PREFS = "dictation"
    private const val KEY = "history_v1"
    private const val ENABLED = "save_history"
    private const val LIMIT = 50

    data class Entry(val time: Long, val text: String)

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(c: Context): Boolean = prefs(c).getBoolean(ENABLED, true)

    fun setEnabled(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean(ENABLED, v).apply()
    }

    fun all(c: Context): List<Entry> {
        val raw = prefs(c).getString(KEY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) return@mapNotNull null
            val time = line.substring(0, i).toLongOrNull() ?: return@mapNotNull null
            Entry(time, line.substring(i + 1))
        }
    }

    fun add(c: Context, text: String) {
        if (!enabled(c)) return
        val clean = text.replace('\n', ' ').replace('\t', ' ').trim()
        if (clean.isEmpty()) return
        val list = ArrayList(all(c))
        list.add(0, Entry(System.currentTimeMillis(), clean))
        save(c, list.take(LIMIT))
    }

    fun clear(c: Context) {
        prefs(c).edit().remove(KEY).apply()
    }

    private fun save(c: Context, list: List<Entry>) {
        val raw = list.joinToString("\n") { "${it.time}\t${it.text}" }
        prefs(c).edit().putString(KEY, raw).apply()
    }
}
