package ru.local.dictation

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.Build

/**
 * Быстрый переход в приложение с главного экрана: создаёт ярлык «Голосовой ввод».
 * Нужен, чтобы из любого экрана за один тап попадать в настройки «поверх всех приложений»
 * и другие запрещённые разделы.
 */
object ShortcutHelper {

    fun add(c: Context): Boolean {
        return try {
            val shortcutIntent = Intent(c, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val iconRes = Intent.ShortcutIconResource.fromContext(c, R.mipmap.ic_launcher)
            val broadcast = Intent("com.android.launcher.action.INSTALL_SHORTCUT").apply {
                putExtra(Intent.EXTRA_SHORTCUT_INTENT, shortcutIntent)
                putExtra(Intent.EXTRA_SHORTCUT_NAME, c.getString(R.string.app_name))
                putExtra("duplicate", false)
                putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, iconRes)
            }
            c.sendBroadcast(broadcast)
            if (Build.VERSION.SDK_INT >= 26) {
                runCatching {
                    val sm = c.getSystemService(ShortcutManager::class.java) ?: return@runCatching
                    val info = ShortcutInfo.Builder(c, "open_app")
                        .setShortLabel(c.getString(R.string.app_name))
                        .setIcon(android.graphics.drawable.Icon.createWithResource(c, R.mipmap.ic_launcher))
                        .setIntent(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                        .build()
                    sm.requestPinShortcut(info, null)
                }
            }
            true
        } catch (e: Throwable) {
            false
        }
    }
}