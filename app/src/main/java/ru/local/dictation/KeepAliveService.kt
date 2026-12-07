package ru.local.dictation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Лёгкий foreground-сервис, не дающий системе убить приложение, когда оно свёрнуто.
 * Пока он жив, служба доступности слышит события от Google-клавиатуры и кнопка
 * появляется над клавиатурой в любом приложении, а не только после запуска своей.
 */
class KeepAliveService : Service() {

    override fun onCreate() {
        super.onCreate()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching { startForeground(NOTIF_ID, buildNotification(this)) }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIF_ID = 901
        private const val CHANNEL = "keepalive"
        private const val PREF = "keep_alive"

        fun buildNotification(c: Context): Notification {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Голосовой ввод", NotificationManager.IMPORTANCE_LOW)
                )
            }
            val open = PendingIntent.getActivity(
                c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            return Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.icon_bg)
                .setContentTitle(c.getString(R.string.app_name))
                .setContentText("Кнопка над клавиатурой активна")
                .setContentIntent(open)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setShowWhen(false)
                .build()
        }

        fun start(c: Context) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) {
                    c.startForegroundService(Intent(c, KeepAliveService::class.java))
                } else {
                    c.startService(Intent(c, KeepAliveService::class.java))
                }
            }
        }

        fun stop(c: Context) {
            runCatching { c.stopService(Intent(c, KeepAliveService::class.java)) }
        }

        fun enabled(c: Context): Boolean =
            c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("on", true)

        fun setEnabled(c: Context, value: Boolean) {
            c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("on", value).apply()
            if (value) start(c) else stop(c)
        }
    }
}