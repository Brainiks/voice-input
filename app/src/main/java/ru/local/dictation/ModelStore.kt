package ru.local.dictation

import android.content.Context
import java.io.File

object ModelStore {

    const val ASSET_DIR = "models/gigaam_v4_e2e_rnnt"

    private val files = listOf(
        "gigaam_v4_e2e_rnnt_encoder_int8.onnx",
        "gigaam_v4_e2e_rnnt_decoder.onnx",
        "gigaam_v4_e2e_rnnt_joint.onnx",
        "gigaam_v4_e2e_rnnt_tokens.txt",
        "bpe.vocab",
    )

    fun ensure(context: Context): File {
        val dir = File(context.filesDir, ASSET_DIR).apply { mkdirs() }
        for (name in files) {
            val out = File(dir, name)
            val expected = runCatching {
                context.assets.openFd("$ASSET_DIR/$name").use { it.length }
            }.getOrDefault(-1L)
            if (out.exists() && out.length() > 0 && (expected <= 0 || out.length() == expected)) continue
            copy(context, name, out)
        }
        return dir
    }

    fun isReady(context: Context): Boolean {
        val dir = File(context.filesDir, ASSET_DIR)
        return files.all { File(dir, it).let { f -> f.exists() && f.length() > 0 } }
    }

    private fun copy(context: Context, name: String, out: File) {
        val tmp = File(out.parentFile, "$name.tmp")
        context.assets.open("$ASSET_DIR/$name").use { input ->
            tmp.outputStream().use { output -> input.copyTo(output, 1 shl 16) }
        }
        if (out.exists()) out.delete()
        if (!tmp.renameTo(out)) {
            tmp.copyTo(out, overwrite = true)
            tmp.delete()
        }
    }

    fun sizeMb(context: Context): Int {
        val dir = File(context.filesDir, ASSET_DIR)
        return (files.sumOf { File(dir, it).length() } / (1024 * 1024)).toInt()
    }

    /**
     * Раньше встроенная модель копировалась во внутреннюю память (~250 МБ). Сейчас она
     * читается прямо из APK, поэтому старую копию можно удалить.
     */
    fun cleanupLegacy(context: Context): Long {
        val dir = File(context.filesDir, ASSET_DIR)
        if (!dir.exists()) return 0L
        val freed = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        runCatching { dir.deleteRecursively() }
        return freed
    }
}
