package ru.local.dictation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object UpdateManager {

    const val BASE_URL = "https://vvodgolosa.ru"
    const val MANIFEST_URL = "$BASE_URL/update.json"

    private const val TAG = "UpdateManager"
    private const val PREFS = "updates"
    private const val KEY_DISMISSED = "dismissed_code"
    private const val KEY_PENDING_INSTALL = "pending_install"

    data class Info(
        val versionCode: Long,
        val versionName: String,
        val url: String,
        val sha256: String,
        val size: Long,
        val notes: String,
    )

    sealed class State {
        object Idle : State()
        object Checking : State()
        data class UpToDate(val latest: Info?) : State()
        data class Available(val info: Info) : State()
        data class Downloading(val info: Info, val done: Long, val total: Long) : State()
        data class Ready(val info: Info, val file: File) : State()
        data class Failed(val message: String, val info: Info? = null) : State()
    }

    @Volatile
    var state: State = State.Idle
        private set

    @Volatile
    var onChange: (() -> Unit)? = null

    @Volatile
    private var cancelDownload = false

    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun publish(next: State) {
        main.post {
            state = next
            onChange?.invoke()
        }
    }

    @Suppress("DEPRECATION")
    fun currentVersionCode(context: Context): Long = runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    }.getOrDefault(0L)

    fun currentVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    fun updatesDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "updates").apply { mkdirs() }
    }

    fun apkFile(context: Context, info: Info): File =
        File(updatesDir(context), "update-${info.versionCode}.apk")

    fun isDismissed(context: Context, versionCode: Long): Boolean =
        prefs(context).getLong(KEY_DISMISSED, 0L) == versionCode

    fun dismiss(context: Context, versionCode: Long) {
        prefs(context).edit().putLong(KEY_DISMISSED, versionCode).apply()
    }

    fun clearDismissed(context: Context) {
        prefs(context).edit().remove(KEY_DISMISSED).apply()
    }

    fun autoCheck(context: Context) {
        if (state is State.Idle) check(context)
    }

    fun check(context: Context) {
        if (state is State.Checking || state is State.Downloading) return
        val app = context.applicationContext
        val current = currentVersionCode(app)
        publish(State.Checking)
        worker = Thread({
            val result = runCatching {
                val info = fetchManifest(currentVersionName(app))
                if (info.versionCode > current) {
                    val existing = apkFile(app, info)
                    if (existing.exists() && existing.length() == info.size && matchesSha(existing, info.sha256)) {
                        State.Ready(info, existing)
                    } else {
                        State.Available(info)
                    }
                } else {
                    State.UpToDate(info)
                }
            }.getOrElse { e ->
                Log.e(TAG, "check failed", e)
                AppLog.log(app, "update", "Проверка обновлений: ${e.message}", e)
                State.Failed("Не удалось проверить обновления: ${friendlyError(e)}")
            }
            publish(result)
        }, "update-check").apply { start() }
    }

    fun download(context: Context, info: Info) {
        if (state is State.Downloading) return
        val app = context.applicationContext
        val dir = updatesDir(app)
        if (dir.usableSpace < info.size + 50L * 1024 * 1024) {
            publish(State.Failed("Недостаточно места для загрузки обновления", info))
            return
        }
        cancelDownload = false
        val dest = apkFile(app, info)
        val part = File(dir, "update-${info.versionCode}.apk.part")
        publish(State.Downloading(info, 0L, info.size))
        worker = Thread({
            try {
                val conn = (URL(info.url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20000
                    readTimeout = 60000
                    setRequestProperty("User-Agent", "GigaAM-Dictation/${currentVersionName(app)}")
                }
                try {
                    val code = conn.responseCode
                    if (code != HttpURLConnection.HTTP_OK) {
                        publish(State.Failed("Сервер вернул HTTP $code", info))
                        return@Thread
                    }
                    val total = if (info.size > 0) info.size else conn.contentLengthLong.coerceAtLeast(0L)
                    var lastReport = 0L
                    conn.inputStream.use { input ->
                        FileOutputStream(part, false).use { output ->
                            val buf = ByteArray(1 shl 16)
                            var written = 0L
                            while (true) {
                                if (cancelDownload) {
                                    output.close()
                                    part.delete()
                                    publish(if (state is State.Downloading) State.Available(info) else State.Idle)
                                    return@Thread
                                }
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                written += n
                                if (written - lastReport >= 512L * 1024) {
                                    lastReport = written
                                    publish(State.Downloading(info, written, total))
                                }
                            }
                        }
                    }
                    val got = part.length()
                    if (total > 0 && got != total) {
                        part.delete()
                        publish(State.Failed("Загрузка прервалась: ${mb(got)} из ${mb(total)}", info))
                        return@Thread
                    }
                    publish(State.Downloading(info, got, total))
                    if (info.sha256.isNotBlank() && !matchesSha(part, info.sha256)) {
                        part.delete()
                        publish(State.Failed("Файл повреждён: контрольная сумма не совпала", info))
                        return@Thread
                    }
                    if (dest.exists()) dest.delete()
                    if (!part.renameTo(dest)) {
                        part.copyTo(dest, overwrite = true)
                        part.delete()
                    }
                    publish(State.Ready(info, dest))
                } finally {
                    runCatching { conn.disconnect() }
                }
            } catch (e: Throwable) {
                if (cancelDownload) {
                    part.delete()
                    publish(State.Available(info))
                } else {
                    Log.e(TAG, "download failed", e)
                    AppLog.log(app, "update", "Загрузка ${info.versionName}: ${e.message}", e)
                    publish(State.Failed("Ошибка загрузки: ${friendlyError(e)}", info))
                }
            }
        }, "update-download").apply { start() }
    }

    fun cancel(context: Context) {
        cancelDownload = true
    }

    fun clearError() {
        val cur = state
        if (cur is State.Failed) publish(if (cur.info != null) State.Available(cur.info) else State.Idle)
    }

    private fun fetchManifest(versionName: String): Info {
        val conn = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("User-Agent", "GigaAM-Dictation/$versionName")
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) error("HTTP $code")
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val o = JSONObject(body)
            val versionCode = o.optLong("versionCode", 0L)
            val versionName = o.optString("versionName", "")
            val url = o.optString("url", "")
            if (versionCode <= 0L || versionName.isBlank() || url.isBlank()) error("некорректный ответ сервера")
            return Info(
                versionCode = versionCode,
                versionName = versionName,
                url = if (url.startsWith("http")) url else BASE_URL + "/" + url.trimStart('/'),
                sha256 = o.optString("sha256", ""),
                size = o.optLong("size", 0L),
                notes = o.optString("notes", ""),
            )
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun matchesSha(file: File, expected: String): Boolean = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }.equals(expected.trim(), ignoreCase = true)
    }.getOrDefault(false)

    private fun friendlyError(e: Throwable): String = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException -> "нет соединения"
        is java.net.SocketTimeoutException -> "сервер не отвечает"
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun mb(bytes: Long): String = "%d МБ".format(bytes / (1024 * 1024))

    fun sizeMb(bytes: Long): String = mb(bytes)

    fun install(context: Context, info: Info): Boolean {
        val app = context.applicationContext
        val file = apkFile(app, info)
        if (!file.exists()) {
            publish(State.Available(info))
            return false
        }
        if (!app.packageManager.canRequestPackageInstalls()) {
            prefs(app).edit().putLong(KEY_PENDING_INSTALL, info.versionCode).apply()
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { app.startActivity(intent) }
            return false
        }
        return launchInstaller(app, file)
    }

    fun resumeInstallIfNeeded(context: Context) {
        val app = context.applicationContext
        val pending = prefs(app).getLong(KEY_PENDING_INSTALL, 0L)
        if (pending <= 0L) return
        val cur = state
        if (cur !is State.Ready || cur.info.versionCode != pending) return
        if (!app.packageManager.canRequestPackageInstalls()) return
        prefs(app).edit().remove(KEY_PENDING_INSTALL).apply()
        launchInstaller(app, cur.file)
    }

    private fun launchInstaller(app: Context, file: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        app.startActivity(intent)
        true
    }.getOrElse { e ->
        Log.e(TAG, "install failed", e)
        AppLog.log(app, "update", "Запуск установщика: ${e.message}", e)
        false
    }
}
