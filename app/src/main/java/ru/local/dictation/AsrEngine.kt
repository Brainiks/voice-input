package ru.local.dictation

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig

object AsrEngine {

    data class Settings(val threads: Int, val format: Boolean, val useHotwords: Boolean)

    private var instance: OfflineRecognizer? = null
    private val lock = Any()

    fun settings(context: Context): Settings {
        val p = prefs(context)
        return Settings(
            threads = p.getInt("threads", defaultThreads()).coerceIn(1, 8),
            format = p.getBoolean("format", true),
            useHotwords = p.getBoolean("hotwords_on", true),
        )
    }

    fun update(context: Context, reload: Boolean = true, block: (android.content.SharedPreferences.Editor) -> Unit) {
        val editor = prefs(context).edit()
        block(editor)
        editor.apply()
        if (reload) release()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences("dictation", Context.MODE_PRIVATE)

    private fun defaultThreads(): Int =
        Runtime.getRuntime().availableProcessors().coerceIn(2, 6)

    fun recognizer(context: Context): OfflineRecognizer {
        instance?.let { return it }
        synchronized(lock) {
            instance?.let { return it }
            val created = build(context.applicationContext)
            instance = created
            return created
        }
    }

    fun isLoaded(): Boolean = instance != null

    /** Модель читается прямо из APK: экономит ~250 МБ во внутренней памяти. */
    fun usingAssets(context: Context): Boolean =
        prefs(context).getBoolean("model_assets", true) && ModelCatalog.selected(context).builtIn

    /** Откат на копирование модели в память, если чтение из APK не удалось. */
    fun forceFileMode(context: Context) {
        prefs(context).edit().putBoolean("model_assets", false).apply()
        release()
    }

    fun release() {
        synchronized(lock) {
            instance?.let { runCatching { it.release() } }
            instance = null
        }
    }

    fun prewarmOnLaunchIfEnabled(context: Context) {
        if (!prefs(context).getBoolean("prewarm", true)) return
        Thread {
            runCatching { recognizer(context.applicationContext) }
        }.apply { isDaemon = true }.start()
    }

    fun selectModel(context: Context, spec: ModelCatalog.Spec) {
        ModelCatalog.select(context, spec)
        release()
    }

    private fun build(context: Context): OfflineRecognizer {
        val s = settings(context)
        val spec = ModelCatalog.selected(context)
        val fromApkAllowed = prefs(context).getBoolean("model_assets", true)
        if (spec.builtIn && fromApkAllowed) {
            val fromApk = runCatching {
                OfflineRecognizer(
                    assetManager = context.assets,
                    config = config(ModelStore.ASSET_DIR, spec, s),
                )
            }
            val ready = fromApk.getOrNull()
            if (ready != null) {
                android.util.Log.i("AsrEngine", "assets ${ModelStore.ASSET_DIR} threads=${s.threads}")
                Thread { runCatching { ModelStore.cleanupLegacy(context.applicationContext) } }
                    .apply { isDaemon = true }
                    .start()
                return ready
            }
            android.util.Log.w("AsrEngine", "assets failed: ${fromApk.exceptionOrNull()?.message}")
            AppLog.log(context, "asr", "Встроенная модель из APK не загрузилась", fromApk.exceptionOrNull())
        }
        val dir = if (spec.builtIn) {
            ModelStore.ensure(context).absolutePath
        } else {
            ModelCatalog.dir(context, spec).absolutePath
        }
        android.util.Log.i("AsrEngine", "spec=${spec.id} dir=$dir threads=${s.threads}")
        return OfflineRecognizer(assetManager = null, config = config(dir, spec, s))
    }

    private fun config(dir: String, spec: ModelCatalog.Spec, s: Settings): OfflineRecognizerConfig {
        val model = OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(
                encoder = "$dir/${spec.encoder}",
                decoder = "$dir/${spec.decoder}",
                joiner = "$dir/${spec.joiner}",
            ),
            tokens = "$dir/${spec.tokens}",
            modelType = "nemo_transducer",
            numThreads = s.threads,
            debug = false,
            provider = "cpu",
            modelingUnit = if (spec.bpeVocab != null) "bpe" else "",
            bpeVocab = spec.bpeVocab?.let { "$dir/$it" } ?: "",
        )

        val hotwords = ""

        return OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 64),
            modelConfig = model,
            decodingMethod = if (hotwords.isNotEmpty()) "modified_beam_search" else "greedy_search",
            maxActivePaths = 4,
            hotwordsFile = hotwords,
            hotwordsScore = 2.5f,
        )
    }
}