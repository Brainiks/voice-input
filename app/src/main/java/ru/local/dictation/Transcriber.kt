package ru.local.dictation

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig

object Transcriber {

    private const val SAMPLE_RATE = 16000
    private const val MAX_CHUNK = SAMPLE_RATE * 18
    private const val MIN_PART = SAMPLE_RATE * 3 / 5

    data class Result(val text: String, val millis: Long, val chunks: Int, val audioMs: Int)

    /** Последняя сводка для экрана «Тест»: сколько секунд, кусков и потерял ли VAD речь. */
    @Volatile
    var lastInfo: String = ""
        private set

    fun transcribe(context: Context, samples: FloatArray): Result {
        val started = System.currentTimeMillis()
        val recognitionStart = System.currentTimeMillis()

        val audio = trimEdges(samples)
        // Короткую запись распознаём целиком: VAD на коротких фразах иногда отдаёт только хвост,
        // и модель «слышит» последнее слово вместо всей фразы.
        val parts = if (audio.size <= MAX_CHUNK) listOf(audio) else split(context, audio)
        if (parts.isEmpty()) {
            return Result("", System.currentTimeMillis() - recognitionStart, 0, Wav.durationMs(samples.size, SAMPLE_RATE))
        }

        val format = AsrEngine.settings(context).format

        val sb = StringBuilder()
        val attempt = runCatching { decodeInto(AsrEngine.recognizer(context), parts, sb) }
        if (attempt.isFailure) {
            android.util.Log.w("Transcriber", "decode failed: ${attempt.exceptionOrNull()?.message}")
            AppLog.log(context, "asr", "Ошибка распознавания", attempt.exceptionOrNull())
            if (AsrEngine.usingAssets(context)) {
                runCatching {
                    AsrEngine.forceFileMode(context)
                    sb.setLength(0)
                    decodeInto(AsrEngine.recognizer(context), parts, sb)
                }
            }
        }

        if (sb.isEmpty() && rms(audio) > 0.0025f) {
            val whole = splitByQuiet(audio)
            if (whole.size != parts.size || whole.firstOrNull()?.size != parts.firstOrNull()?.size) {
                decodeInto(AsrEngine.recognizer(context), whole, sb)
            }
        }

        val raw = sb.toString().trim()
        lastInfo = "%.1f с · кусков: %d".format(samples.size / SAMPLE_RATE.toFloat(), parts.size)
        val clean = TextPost.cleaningEnabled(context)
        val polished = if (raw.isEmpty()) {
            ""
        } else {
            TextPost.polish(
                raw,
                commands = true,
                format = format,
                clean = clean,
                paragraphs = TextPost.lineBreaksEnabled(context),
            )
        }
        val corrected = if (polished.isNotEmpty() && AutoCorrect.enabled(context)) {
            AutoCorrect.apply(polished)
        } else {
            polished
        }
        // Смайлики — последними: до этого шага текст проходит чистку и форматирование.
        val finished = if (corrected.isNotEmpty() && EmojiPost.enabled(context)) {
            EmojiPost.apply(corrected)
        } else {
            corrected
        }
        return Result(
            text = finished,
            millis = System.currentTimeMillis() - recognitionStart,
            chunks = parts.size,
            audioMs = Wav.durationMs(samples.size, SAMPLE_RATE),
        )
    }

    private fun decodeInto(recognizer: OfflineRecognizer, parts: List<FloatArray>, sb: StringBuilder) {
        for (part in parts) {
            if (rms(part) < 0.0015f) continue
            val stream = recognizer.createStream()
            stream.acceptWaveform(part, SAMPLE_RATE)
            recognizer.decode(stream)
            val text = recognizer.getResult(stream).text.trim()
            stream.release()
            if (isNoiseArtifact(text, part)) continue
            if (text.isNotEmpty()) {
                if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append(' ')
                sb.append(text)
            }
        }
    }

    private fun split(context: Context, samples: FloatArray): List<FloatArray> {
        val byVad = runCatching { splitByVad(context, samples) }.getOrNull()
        if (byVad != null && byVad.isNotEmpty()) return byVad
        if (rms(samples) < 0.0025f) return emptyList()
        return splitByQuiet(samples)
    }

    private fun rms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var acc = 0.0
        for (s in samples) acc += s.toDouble() * s
        return kotlin.math.sqrt(acc / samples.size).toFloat()
    }

    private const val FRAME = 320 // 20 мс при 16 кГц

    private fun frameRms(samples: FloatArray, from: Int): Float {
        val to = (from + FRAME).coerceAtMost(samples.size)
        if (to <= from) return 0f
        var acc = 0.0
        for (i in from until to) acc += samples[i].toDouble() * samples[i]
        return kotlin.math.sqrt(acc / (to - from)).toFloat()
    }

    /** Обрезает тишину по краям: на длинных паузах модель выдумывает слова, часто английские. */
    private fun trimEdges(samples: FloatArray): FloatArray {
        if (samples.size < FRAME * 10) return samples
        val threshold = 0.0025f
        var start = 0
        while (start + FRAME <= samples.size && frameRms(samples, start) < threshold) start += FRAME
        var end = samples.size
        while (end - FRAME >= start && frameRms(samples, end - FRAME) < threshold) end -= FRAME
        if (end - start < FRAME * 10) return samples
        val pad = SAMPLE_RATE / 5
        val from = if (start >= SAMPLE_RATE / 4) (start - pad).coerceAtLeast(0) else 0
        val to = if (samples.size - end >= SAMPLE_RATE / 4) (end + pad).coerceAtMost(samples.size) else samples.size
        if (from == 0 && to == samples.size) return samples
        return samples.copyOfRange(from, to)
    }

    private fun speechRatio(part: FloatArray): Float {
        if (part.size < FRAME) return 0f
        var voiced = 0
        var total = 0
        var i = 0
        while (i + FRAME <= part.size) {
            if (frameRms(part, i) > 0.012f) voiced++
            total++
            i += FRAME
        }
        return if (total == 0) 0f else voiced.toFloat() / total
    }

    private val fillers = setOf("okay", "окей", "ok", "ок", "окэй", "okey", "оке")

    private fun isNoiseArtifact(text: String, part: FloatArray): Boolean {
        val clean = text.trim().trim('.', '!', '?', ',', '…', '"', '«', '»')
        if (clean.isEmpty()) return true
        val lower = clean.lowercase()
        if (lower in fillers) {
            if (part.size < SAMPLE_RATE) return true
            if (rms(part) < 0.010f) return true
            val seconds = part.size.toFloat() / SAMPLE_RATE
            return clean.length / seconds < 2.0f
        }
        // Короткое слово латиницей на почти пустом фоне — типичная выдумка модели
        // («message», «thank you», «bye»). Настоящая речь занимает больше кадров.
        val words = clean.split(' ').count { it.isNotBlank() }
        val latin = clean.all { it.code < 128 || it.isWhitespace() }
        if (latin && words <= 2 && clean.length <= 16 && speechRatio(part) < 0.45f) return true
        return false
    }

    private fun splitByVad(context: Context, samples: FloatArray): List<FloatArray>? {
        val config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = "models/vad/silero_vad.onnx",
                threshold = 0.45f,
                minSilenceDuration = 0.8f,
                minSpeechDuration = 0.2f,
                windowSize = 512,
                maxSpeechDuration = 30f,
            ),
            sampleRate = SAMPLE_RATE,
            numThreads = 1,
            provider = "cpu",
            debug = false,
        )
        val vad = Vad(assetManager = context.assets, config = config)
        return try {
            // VAD ждёт поток маленькими окнами: если отдать весь массив разом,
            // он размечает только хвост записи — это и резало фразы до последнего слова.
            var pos = 0
            while (pos < samples.size) {
                val end = (pos + 512).coerceAtMost(samples.size)
                vad.acceptWaveform(samples.copyOfRange(pos, end))
                pos = end
            }
            vad.flush()
            val out = ArrayList<FloatArray>()
            var current = FloatArray(0)
            while (!vad.empty()) {
                val seg = vad.front()
                val chunk = seg.samples
                vad.pop()
                if (chunk.isEmpty()) continue
                if (current.isEmpty()) {
                    current = chunk
                } else if (current.size + chunk.size <= MAX_CHUNK) {
                    current = concatenate(current, chunk)
                } else {
                    out.add(current)
                    current = chunk
                }
            }
            if (current.isNotEmpty()) out.add(current)
            val merged = mergeShort(out)
            val covered = merged.sumOf { it.size }.toFloat()
            val voiced = voicedSamples(samples)
            // Если VAD собрал меньше половины речи — он ошибся, надёжнее распознать всё аудио.
            if (voiced > 0 && covered < voiced * 0.5f) {
                android.util.Log.w("Transcriber", "vad зря порезал: covered=${covered.toInt()} voiced=$voiced")
                return null
            }
            merged
        } finally {
            vad.release()
        }
    }

    /** Сколько сэмплов занимают кадры с речью — по ним видно, потерял ли VAD куски. */
    private fun voicedSamples(samples: FloatArray): Float {
        var voiced = 0
        var i = 0
        while (i + FRAME <= samples.size) {
            if (frameRms(samples, i) > 0.012f) voiced += FRAME
            i += FRAME
        }
        return voiced.toFloat()
    }

    /**
     * Кусок короче 0.6 с распознаётся хуже целого: модель теряет контекст и выдумывает слова.
     * Приклеиваем такие обрывки к соседу, если вместе они влезают в MAX_CHUNK.
     */
    private fun mergeShort(parts: List<FloatArray>): List<FloatArray> {
        val out = ArrayList<FloatArray>(parts.size)
        var carry: FloatArray? = null
        for (part in parts) {
            if (part.isEmpty()) continue
            val cur = carry?.let { concatenate(it, part) } ?: part
            carry = null
            if (cur.size < MIN_PART) {
                if (out.isNotEmpty() && out.last().size + cur.size <= MAX_CHUNK) {
                    out[out.size - 1] = concatenate(out.last(), cur)
                } else {
                    carry = cur
                }
                continue
            }
            out.add(cur)
        }
        carry?.let { c ->
            if (out.isNotEmpty() && out.last().size + c.size <= MAX_CHUNK) {
                out[out.size - 1] = concatenate(out.last(), c)
            } else {
                out.add(c)
            }
        }
        return out
    }

    private fun concatenate(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(a.size + b.size)
        a.copyInto(out, 0)
        b.copyInto(out, a.size)
        return out
    }

    private fun splitByQuiet(samples: FloatArray): List<FloatArray> {
        if (samples.size <= MAX_CHUNK) return listOf(samples)
        val out = ArrayList<FloatArray>()
        var pos = 0
        while (pos < samples.size) {
            val hard = (pos + MAX_CHUNK).coerceAtMost(samples.size)
            val end = if (hard == samples.size) hard else quietPointNear(samples, pos, hard)
            out.add(samples.copyOfRange(pos, end))
            pos = end
        }
        return out
    }

    private fun quietPointNear(samples: FloatArray, from: Int, to: Int): Int {
        val window = SAMPLE_RATE / 4
        val searchFrom = (to - window).coerceAtLeast(from)
        var bestIdx = to
        var bestRms = Float.MAX_VALUE
        var i = searchFrom
        val step = 160
        while (i + 160 < to) {
            var acc = 0f
            for (j in i until i + 160) acc += samples[j] * samples[j]
            val rms = acc / 160f
            if (rms < bestRms) {
                bestRms = rms
                bestIdx = i + 80
            }
            i += step
        }
        return bestIdx.coerceAtLeast(from + 1)
    }
}
