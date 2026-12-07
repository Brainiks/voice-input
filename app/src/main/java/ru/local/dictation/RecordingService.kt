package ru.local.dictation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.ResultReceiver
import java.util.concurrent.Executors

class RecordingService : Service() {

    private val worker = Executors.newSingleThreadExecutor()
    private var recorder: AudioRecorder? = null
    private var receiver: ResultReceiver? = null
    private var stopping = false
    private var cancelled = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRecording(intent)
            ACTION_STOP -> stopRecording()
            ACTION_CANCEL -> cancelRecording()
        }
        return START_NOT_STICKY
    }

    private fun startRecording(intent: Intent) {
        receiver = intent.getParcelableExtra(EXTRA_RECEIVER)
        level = 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification("Слушаю…"),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification("Слушаю…"))
        }

        val rec = AudioRecorder(applicationContext)
        try {
            rec.start()
        } catch (e: Throwable) {
            sendError(e.message ?: "микрофон недоступен")
            stopSelf()
            return
        }
        recorder = rec

        worker.execute {
            var silenceSince = 0L
            var voiced = false
            val started = System.currentTimeMillis()
            while (!stopping && recorder != null) {
                Thread.sleep(100)
                val db = rec.currentDbLevel
                level = ((db + 55f) / 45f).coerceIn(0f, 1f)
                if (db > -55f) {
                    voiced = true
                    silenceSince = 0
                } else if (voiced) {
                    if (silenceSince == 0L) silenceSince = System.currentTimeMillis()
                    if (System.currentTimeMillis() - silenceSince > 4000) break
                }
                if (System.currentTimeMillis() - started > 90_000) break
            }
            stopRecording()
        }
    }

    private fun stopRecording() {
        if (stopping) return
        stopping = true
        val rec = recorder
        recorder = null
        if (rec == null) {
            stopSelf()
            return
        }
        worker.execute {
            if (cancelled) {
                stopSelf()
                return@execute
            }
            val peak = rec.peakDbLevel
            val samples = rec.stop()
            if (samples.size < 4000) {
                sendError("Слишком короткая запись")
                stopSelf()
                return@execute
            }
            if (peak < -75f) {
                sendError("Микрофон молчит — возможно, занят другим приложением")
                stopSelf()
                return@execute
            }
            val result = runCatching { Transcriber.transcribe(applicationContext, samples) }
            result.onSuccess { r ->
                if (r.text.isNotBlank()) Stats.record(applicationContext, r.text, r.audioMs)
                Haptics.success(applicationContext)
                sendResult(r.text)
            }.onFailure { e ->
                sendError(e.message ?: "ошибка распознавания")
            }
            stopSelf()
        }
    }

    private fun cancelRecording() {
        cancelled = true
        stopping = true
        recorder?.discard()
        recorder = null
        stopSelf()
    }

    private fun sendResult(text: String) {
        receiver?.send(RESULT_OK, android.os.Bundle().apply { putString(EXTRA_TEXT, text) })
    }

    private fun sendError(message: String) {
        receiver?.send(RESULT_ERROR, android.os.Bundle().apply { putString(EXTRA_TEXT, message) })
    }

    private fun notification(text: String): Notification {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Запись с кнопки",
                NotificationManager.IMPORTANCE_LOW,
            )
            manager.createNotificationChannel(channel)
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Голосовой ввод")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        recorder?.discard()
        worker.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "ru.local.dictation.START"
        @Volatile
        var level: Float = 0f
        const val ACTION_STOP = "ru.local.dictation.STOP"
        const val ACTION_CANCEL = "ru.local.dictation.CANCEL"
        const val EXTRA_RECEIVER = "receiver"
        const val EXTRA_TEXT = "text"
        const val RESULT_OK = 1
        const val RESULT_ERROR = 2
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 7

        fun start(context: Context, receiver: ResultReceiver) {
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RECEIVER, receiver)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancel(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).apply {
                action = ACTION_CANCEL
            })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).apply {
                action = ACTION_STOP
            })
        }
    }
}
