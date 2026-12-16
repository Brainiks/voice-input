package ru.local.dictation

import android.app.Application
import android.app.NotificationManager

class VoiceInputApp : Application() {

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        AsrEngine.prewarmOnLaunchIfEnabled(this)
        if (KeepAliveService.enabled(this)) {
            runCatching { KeepAliveService.start(this) }
        }
    }
}