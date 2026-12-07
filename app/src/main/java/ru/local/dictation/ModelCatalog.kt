package ru.local.dictation

import android.content.Context
import java.io.File

object ModelCatalog {

    data class RemoteFile(val name: String, val url: String, val bytes: Long)

    data class Spec(
        val id: String,
        val title: String,
        val subtitle: String,
        val languages: String,
        val builtIn: Boolean,
        val encoder: String,
        val decoder: String,
        val joiner: String,
        val tokens: String,
        val bpeVocab: String?,
        val totalBytes: Long,
        val files: List<RemoteFile>,
    ) {
        val sizeMb: Int get() = (totalBytes / (1024 * 1024)).toInt()
        val supportsHotwords: Boolean get() = bpeVocab != null
    }

    private const val HF = "https://huggingface.co/mercxry/sherpa-onnx-gigaam-multilingual-v2-e2e-int8/resolve/main"

    val RU_EN = Spec(
        id = "gigaam_v4",
        title = "Русский + английский",
        subtitle = "GigaAM v4 · встроена в приложение",
        languages = "ru, en (термины)",
        builtIn = true,
        encoder = "gigaam_v4_e2e_rnnt_encoder_int8.onnx",
        decoder = "gigaam_v4_e2e_rnnt_decoder.onnx",
        joiner = "gigaam_v4_e2e_rnnt_joint.onnx",
        tokens = "gigaam_v4_e2e_rnnt_tokens.txt",
        bpeVocab = "bpe.vocab",
        totalBytes = 239_885_452L + 4_600_129L + 2_712_897L + 9_982L + 14_063L,
        files = emptyList(),
    )

    val MULTILINGUAL = Spec(
        id = "gigaam_ml_v2",
        title = "Мультиязычная",
        subtitle = "GigaAM Multilingual v2 · 21 язык",
        languages = "ru, en, kk, ky, uz, be, fr, es, ba, ka, hy, ro, tk, az, tg, de, it, nl, pl, pt, tt",
        builtIn = false,
        encoder = "encoder.int8.onnx",
        decoder = "decoder.onnx",
        joiner = "joiner.onnx",
        tokens = "tokens.txt",
        bpeVocab = null,
        totalBytes = 777_709_751L + 8_442_683L + 6_895_150L + 40_401L,
        files = listOf(
            RemoteFile("encoder.int8.onnx", "$HF/encoder.int8.onnx", 777_709_751L),
            RemoteFile("decoder.onnx", "$HF/decoder.onnx", 8_442_683L),
            RemoteFile("joiner.onnx", "$HF/joiner.onnx", 6_895_150L),
            RemoteFile("tokens.txt", "$HF/tokens.txt", 40_401L),
        ),
    )

    fun all(): List<Spec> = listOf(RU_EN, MULTILINGUAL)

    fun byId(id: String?): Spec = all().firstOrNull { it.id == id } ?: RU_EN

    fun selected(context: Context): Spec {
        val id = prefs(context).getString("model_id", RU_EN.id)
        val spec = byId(id)
        return if (isAvailable(context, spec)) spec else RU_EN
    }

    fun select(context: Context, spec: Spec) {
        prefs(context).edit().putString("model_id", spec.id).apply()
    }

    fun dir(context: Context, spec: Spec): File = if (spec.builtIn) {
        File(context.filesDir, "models/${spec.id}")
    } else {
        File(context.getExternalFilesDir(null) ?: context.filesDir, "models/${spec.id}")
    }

    fun isAvailable(context: Context, spec: Spec): Boolean {
        if (spec.builtIn) return true
        val dir = dir(context, spec)
        return spec.files.all { rf ->
            val f = File(dir, rf.name)
            f.exists() && f.length() > 0 && f.length() >= rf.bytes - 1024
        }
    }

    fun downloaded(context: Context, spec: Spec): Boolean =
        !isDownloading(context, spec) && isAvailable(context, spec)

    fun isDownloading(context: Context, spec: Spec): Boolean =
        ModelDownloader.isRunning(context, spec)

    fun hasPartial(context: Context, spec: Spec): Boolean {
        if (spec.builtIn) return false
        val dir = dir(context, spec)
        if (!dir.exists()) return false
        val any = dir.listFiles()?.any { it.length() > 0 } == true
        return any && !isAvailable(context, spec)
    }

    fun isReadyNow(context: Context, spec: Spec): Boolean {
        if (spec.builtIn) return true
        val dir = dir(context, spec)
        return spec.files.all { rf ->
            val f = File(dir, rf.name)
            f.exists() && f.length() > 0 && f.length() >= rf.bytes - 1024
        }
    }

    fun downloadedBytes(context: Context, spec: Spec): Long {
        val dir = dir(context, spec)
        return spec.files.sumOf { rf ->
            val f = File(dir, rf.name)
            if (f.exists()) f.length().coerceAtMost(rf.bytes) else 0L
        }
    }

    fun delete(context: Context, spec: Spec) {
        if (spec.builtIn) return
        dir(context, spec).deleteRecursively()
        if (selected(context).id == spec.id) {
            select(context, RU_EN)
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE)
}