package ru.local.dictation

import android.content.Intent
import android.service.quicksettings.TileService

/** Плитка в быстрых настройках: одно нажатие — переход в приложение к нужным переключателям. */
class DictationTile : TileService() {
    override fun onClick() {
        unlockAndRun {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}