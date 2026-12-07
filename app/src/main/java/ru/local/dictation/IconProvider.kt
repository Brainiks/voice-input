package ru.local.dictation

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream

class IconProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/png"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        val size = uri.getQueryParameter("size")?.toIntOrNull() ?: 192
        val safe = size.coerceIn(48, 512)
        val dir = File(ctx.cacheDir, "icons").apply { mkdirs() }
        val file = File(dir, "mipmap-$safe.png")
        if (!file.exists() || file.length() == 0L) {
            Bitmap.createScaledBitmap(IconFactory.icon(ctx, safe), safe, safe, true).let {
                FileOutputStream(file).use { out -> it.compress(Bitmap.CompressFormat.PNG, 100, out) }
            }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
