package ru.local.dictation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Файловый журнал ошибок приложения: последние ~128 КБ в files/logs/app.log. */
object AppLog {

    private const val MAX_BYTES = 128L * 1024
    private const val DIR = "logs"
    private const val NAME = "app.log"
    private const val PREV = "app.prev.log"

    @Volatile
    private var installed = false

    fun init(context: Context) {
        val app = context.applicationContext
        if (installed) return
        installed = true
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { log(app, "CRASH", "Необработанное исключение в потоке ${thread.name}", e) }
            prev?.uncaughtException(thread, e)
        }
        log(app, "APP", "Запуск ${deviceInfo(app).replace("\n", " · ")}")
    }

    private fun dir(context: Context): File =
        File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    private fun file(context: Context): File = File(dir(context), NAME)

    @Synchronized
    fun log(context: Context, tag: String, message: String, t: Throwable? = null) {
        val app = context.applicationContext
        runCatching {
            val f = file(app)
            if (f.exists() && f.length() > MAX_BYTES) {
                val old = File(f.parentFile, PREV)
                if (old.exists()) old.delete()
                f.renameTo(old)
            }
            val ts = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.US).format(Date())
            val sb = StringBuilder()
            sb.append(ts).append(" [").append(tag).append("] ").append(message)
            if (t != null) {
                sb.append("\n").append(t.javaClass.name).append(": ").append(t.message)
                sb.append("\n").append(t.stackTraceToString().take(3000))
            }
            sb.append("\n")
            f.appendText(sb.toString())
        }
    }

    fun read(context: Context): String {
        val app = context.applicationContext
        val cur = runCatching { file(app).readText() }.getOrDefault("")
        val prev = runCatching { File(dir(app), PREV).readText() }.getOrDefault("")
        val all = (prev + cur).trim()
        return all.ifBlank { "Журнал пуст — ошибок пока не было." }
    }

    fun clear(context: Context) {
        val app = context.applicationContext
        runCatching { File(dir(app), NAME).delete() }
        runCatching { File(dir(app), PREV).delete() }
        log(app, "APP", "Журнал очищен")
    }

    fun copyToClipboard(context: Context, text: String) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Журнал ошибок", text))
        }
    }

    fun deviceInfo(context: Context): String {
        val app = context.applicationContext
        val ver = runCatching {
            val pi = app.packageManager.getPackageInfo(app.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            "${pi.versionName} ($code)"
        }.getOrDefault("?")
        return "Устройство: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Приложение: $ver"
    }
}
