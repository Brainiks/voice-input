package ru.local.dictation

import android.content.Context
import android.util.Log
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

object ModelDownloader {

    private val running = AtomicBoolean(false)
    private var thread: Thread? = null

    private fun prefs(context: Context) =
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE)

    fun isRunning(context: Context, spec: ModelCatalog.Spec): Boolean =
        prefs(context).getBoolean("dl_busy_${spec.id}", false)

    fun lastError(context: Context, spec: ModelCatalog.Spec): String =
        prefs(context).getString("dl_error_${spec.id}", "").orEmpty()

    fun start(context: Context, spec: ModelCatalog.Spec) {
        if (isRunning(context, spec)) return
        val dir = ModelCatalog.dir(context, spec)
        dir.mkdirs()
        prefs(context).edit()
            .putBoolean("dl_busy_${spec.id}", true)
            .putBoolean("dl_failed_${spec.id}", false)
            .putString("dl_error_${spec.id}", "")
            .putLong("dl_done_${spec.id}", ModelCatalog.downloadedBytes(context, spec))
            .apply()

        val app = context.applicationContext
        running.set(true)
        thread = Thread({
            val error = runCatching { downloadAll(app, spec, dir) }
                .getOrElse { "Сбой: ${it.message ?: it.javaClass.simpleName}" }
            val ok = error.isEmpty()
            if (!ok) AppLog.log(app, "model", "Загрузка ${spec.id}: $error")
            prefs(app).edit()
                .putBoolean("dl_busy_${spec.id}", false)
                .putBoolean("dl_failed_${spec.id}", !ok)
                .putString("dl_error_${spec.id}", error)
                .putLong("dl_done_${spec.id}", ModelCatalog.downloadedBytes(app, spec))
                .apply()
            running.set(false)
        }, "model-download").apply { start() }
    }

    private fun downloadAll(context: Context, spec: ModelCatalog.Spec, dir: File): String {
        for (rf in spec.files) {
            val dest = File(dir, rf.name)
            if (dest.exists() && dest.length() >= rf.bytes * 95 / 100) continue
            var lastError = "не удалось скачать ${rf.name}"
            var done = false
            for (attempt in 1..3) {
                if (!running.get()) return ""
                lastError = downloadFile(context, spec, rf, dir) ?: run { done = true; "" }
                if (done) break
                Thread.sleep(2000L * attempt)
            }
            if (!done) return lastError
        }
        return ""
    }

    private fun downloadFile(context: Context, spec: ModelCatalog.Spec, rf: ModelCatalog.RemoteFile, dir: File): String? {
        val dest = File(dir, rf.name)
        val part = File(dir, "${rf.name}.part")
        val have = if (part.exists()) part.length() else 0L
        val expected = rf.bytes

        val conn = runCatching { open(rf.url, have) }.getOrElse { return "нет соединения: ${it.message}" }
            ?: return "сервер недоступен"

        return try {
            val code = conn.responseCode
            val append = have > 0 && code == HttpURLConnection.HTTP_PARTIAL
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                conn.disconnect()
                return "HTTP $code"
            }
            val startAt = if (append) have else 0L
            if (!append && part.exists()) part.delete()
            conn.inputStream.use { input ->
                java.io.FileOutputStream(part, append).use { output ->
                    val buf = ByteArray(1 shl 16)
                    var written = startAt
                    while (true) {
                        if (!running.get()) return ""
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        written += n
                        if (written % (4L * 1024 * 1024) < n) {
                            prefs(context).edit()
                                .putLong("dl_done_${spec.id}", ModelCatalog.downloadedBytes(context, spec) + written - startAt)
                                .apply()
                        }
                    }
                }
            }
            val got = part.length()
            if (got < expected * 95 / 100) {
                return "недокачано: ${got / (1024 * 1024)} из ${expected / (1024 * 1024)} МБ"
            }
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
            prefs(context).edit()
                .putLong("dl_done_${spec.id}", ModelCatalog.downloadedBytes(context, spec))
                .apply()
            null
        } catch (e: Throwable) {
            Log.e("ModelDownloader", "fail: ${e.message}")
            "обрыв: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun open(url: String, offset: Long): HttpURLConnection? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.setRequestProperty("User-Agent", "GigaAM-Dictation/1.6")
        if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
        conn.connect()
        return conn
    }

    fun cancel(context: Context, spec: ModelCatalog.Spec) {
        running.set(false)
        thread?.interrupt()
        prefs(context).edit()
            .putBoolean("dl_busy_${spec.id}", false)
            .putString("dl_error_${spec.id}", "")
            .apply()
    }

    fun progress(context: Context, spec: ModelCatalog.Spec): Long {
        val done = prefs(context).getLong("dl_done_${spec.id}", 0L)
        return maxOf(done, ModelCatalog.downloadedBytes(context, spec)).coerceAtMost(spec.totalBytes)
    }

    fun failed(context: Context, spec: ModelCatalog.Spec): Boolean =
        prefs(context).getBoolean("dl_failed_${spec.id}", false)

    fun clean(context: Context, spec: ModelCatalog.Spec) {
        prefs(context).edit()
            .remove("dl_done_${spec.id}")
            .remove("dl_failed_${spec.id}")
            .remove("dl_error_${spec.id}")
            .apply()
    }

    fun freeSpaceMb(context: Context): Long {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return dir.usableSpace / (1024 * 1024)
    }
}