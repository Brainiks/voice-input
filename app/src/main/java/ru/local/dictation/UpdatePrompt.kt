package ru.local.dictation

import android.content.DialogInterface
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class UpdatePrompt(private val activity: AppCompatActivity) {

    private var availableDialog: AlertDialog? = null
    private var progressDialog: AlertDialog? = null
    private var progressBar: ProgressBar? = null
    private var progressText: TextView? = null
    private var failedDialog: AlertDialog? = null
    private var lastReadyVersion = -1L

    private fun dp(v: Number): Int = UI.dp(activity, v)

    fun sync() {
        val st = UpdateManager.state
        when (st) {
            is UpdateManager.State.Available -> {
                dismissProgress()
                dismissFailed()
                if (!UpdateManager.isDismissed(activity, st.info.versionCode) && availableDialog?.isShowing != true) {
                    showAvailable(st.info)
                }
            }
            is UpdateManager.State.Downloading -> {
                dismissAvailable()
                dismissFailed()
                showProgress(st)
            }
            is UpdateManager.State.Ready -> {
                dismissAvailable()
                dismissProgress()
                dismissFailed()
                if (lastReadyVersion != st.info.versionCode) {
                    lastReadyVersion = st.info.versionCode
                    UpdateManager.install(activity, st.info)
                }
            }
            is UpdateManager.State.Failed -> {
                dismissProgress()
                if (st.info != null && failedDialog?.isShowing != true) showFailed(st)
            }
            else -> {
                dismissProgress()
                dismissFailed()
            }
        }
    }

    fun dismissAll() {
        dismissAvailable()
        dismissProgress()
        dismissFailed()
    }

    private fun dismissAvailable() {
        runCatching { availableDialog?.dismiss() }
        availableDialog = null
    }

    private fun dismissProgress() {
        runCatching { progressDialog?.dismiss() }
        progressDialog = null
        progressBar = null
        progressText = null
    }

    private fun dismissFailed() {
        runCatching { failedDialog?.dismiss() }
        failedDialog = null
    }

    private fun showAvailable(info: UpdateManager.Info) {
        val msg = buildString {
            append("Вышла версия ").append(info.versionName)
            append(" (у вас ").append(UpdateManager.currentVersionName(activity)).append(").")
            if (info.size > 0) append("\nРазмер: ").append(UpdateManager.sizeMb(info.size)).append(".")
            if (info.notes.isNotBlank()) append("\n\n").append(info.notes)
            append("\n\nСкачать и установить сейчас?")
        }
        val d = AlertDialog.Builder(activity)
            .setTitle("Доступно обновление")
            .setMessage(msg)
            .setPositiveButton("Обновить") { _, _ ->
                availableDialog = null
                UpdateManager.download(activity, info)
            }
            .setNegativeButton("Позже") { _, _ ->
                availableDialog = null
                UpdateManager.dismiss(activity, info.versionCode)
            }
            .setOnCancelListener {
                availableDialog = null
                UpdateManager.dismiss(activity, info.versionCode)
            }
            .setCancelable(true)
            .create()
        availableDialog = d
        runCatching { d.show() }
    }

    private fun showProgress(st: UpdateManager.State.Downloading) {
        if (progressDialog?.isShowing == true) {
            val total = if (st.total > 0) st.total else 1L
            val pct = (st.done * 100L / total).toInt().coerceIn(0, 100)
            progressBar?.progress = pct
            progressText?.text = buildString {
                append("Загрузка ").append(pct).append("%")
                append(" · ").append(UpdateManager.sizeMb(st.done))
                if (st.total > 0) append(" из ").append(UpdateManager.sizeMb(st.total))
            }
            return
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(6))
        }
        val text = UI.text(activity, "Загрузка…", 12f, UI.th(activity).ink).apply {
            gravity = Gravity.START
        }
        box.addView(text, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = (st.done * 100L / (if (st.total > 0) st.total else 1L)).toInt().coerceIn(0, 100)
            setPadding(0, dp(12), 0, dp(8))
        }
        box.addView(bar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        progressText = text
        progressBar = bar
        val d = AlertDialog.Builder(activity)
            .setTitle("Обновление ${st.info.versionName}")
            .setView(box)
            .setNegativeButton("Отмена") { _, _ -> UpdateManager.cancel(activity) }
            .setCancelable(false)
            .create()
        progressDialog = d
        runCatching { d.show() }
        showProgress(st)
    }

    private fun showFailed(st: UpdateManager.State.Failed) {
        val info = st.info ?: return
        val d = AlertDialog.Builder(activity)
            .setTitle("Не удалось обновить")
            .setMessage(st.message)
            .setPositiveButton("Повторить") { _, _ ->
                failedDialog = null
                UpdateManager.download(activity, info)
            }
            .setNegativeButton("Закрыть") { _, _ ->
                failedDialog = null
                UpdateManager.clearError()
            }
            .setOnCancelListener {
                failedDialog = null
                UpdateManager.clearError()
            }
            .setCancelable(true)
            .create()
        failedDialog = d
        runCatching { d.show() }
    }

    fun resetReadyGuard() {
        lastReadyVersion = -1L
    }
}
