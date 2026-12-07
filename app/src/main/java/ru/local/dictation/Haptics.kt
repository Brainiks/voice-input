package ru.local.dictation

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Короткий тактильный отклик: переключатели, кнопки, разделы, начало и конец записи. */
object Haptics {

    private const val PREFS = "dictation"
    private const val KEY = "haptics"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, value).apply()
    }

    /** Обычное нажатие. */
    fun tap(context: Context) = buzz(context, 9L, 90)

    /** Подтверждение: текст вставлен, запись принята. */
    fun success(context: Context) = buzz(context, 22L, 170)

    private fun buzz(context: Context, ms: Long, amplitude: Int) {
        if (!enabled(context)) return
        runCatching {
            val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(VibrationEffect.createOneShot(ms, amplitude.coerceIn(1, 255)))
        }
    }
}
