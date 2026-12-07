package ru.local.dictation

/** Постоянное состояние переключателя «Плавающая кнопка». */
object OverlaySettings {
    private const val KEY = "overlay_enabled"

    fun enabled(context: android.content.Context): Boolean {
        return context.getSharedPreferences("dictation", android.content.Context.MODE_PRIVATE)
            .getBoolean(KEY, false)
    }

    fun setEnabled(context: android.content.Context, v: Boolean) {
        context.getSharedPreferences("dictation", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, v).apply()
    }
}
