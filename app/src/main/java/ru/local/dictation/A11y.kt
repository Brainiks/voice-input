package ru.local.dictation

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

/** Состояние «кнопки над клавиатурой» через специальные возможности. */
object A11y {

    private const val PREF = "a11y_bubble"

    fun enabled(context: Context): Boolean {
        val component = ComponentName(context, DictationA11y::class.java)
        val full = component.flattenToString()
        val short = component.flattenToShortString()
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull() ?: return false
        return raw.split(':').any { it.equals(full, true) || it.equals(short, true) }
    }

    fun bubbleEnabled(context: Context): Boolean =
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE).getBoolean(PREF, true)

    fun setBubbleEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE)
            .edit().putBoolean(PREF, value).apply()
    }
}
