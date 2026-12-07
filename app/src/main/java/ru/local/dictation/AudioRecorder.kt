package ru.local.dictation

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

class AudioRecorder(private val context: Context) {

    companion object {
        const val TARGET_RATE = 16000
        const val SOURCE_RAW = 0
        const val SOURCE_PROCESSED = 1
        private const val PREFS = "dictation"

        fun sourceMode(context: Context): Int =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("source_mode", SOURCE_RAW)

        fun setSourceMode(context: Context, mode: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt("source_mode", mode).apply()
        }
    }

    private var recorder: AudioRecord? = null
    private var thread: Thread? = null
    private val effects = ArrayList<AudioEffect>()
    @Volatile private var running = false
    private var total = 0
    @Volatile private var peakDb = -90f
    @Volatile private var lastDb = -90f
    private var captureRate = TARGET_RATE

    private val chunks = ArrayList<FloatArray>()

    val peakDbLevel: Float get() = peakDb
    val currentDbLevel: Float get() = lastDb
    val actualRate: Int get() = TARGET_RATE

    fun start() {
        if (running) return
        chunks.clear()
        total = 0
        peakDb = -90f
        lastDb = -90f

        val candidates = listOf(
            intArrayOf(TARGET_RATE, MediaRecorder.AudioSource.VOICE_RECOGNITION),
            intArrayOf(TARGET_RATE, MediaRecorder.AudioSource.MIC),
            intArrayOf(TARGET_RATE, MediaRecorder.AudioSource.DEFAULT),
        )

        var created: AudioRecord? = null
        for (c in candidates) {
            created = tryOpen(c[0], c[1])
            if (created != null) {
                captureRate = c[0]
                break
            }
        }
        val rec = created ?: throw IllegalStateException("Микрофон недоступен")

        if (sourceMode(context) == SOURCE_PROCESSED) enableProcessing(rec.audioSessionId)
        else disableProcessing(rec.audioSessionId)

        rec.startRecording()
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            runCatching { rec.release() }
            throw IllegalStateException("Не удалось начать запись")
        }

        recorder = rec
        running = true

        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buf = ShortArray(maxOf(rec.bufferSizeInFrames, 4096))
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                val pcm = FloatArray(n) { buf[it] / 32768f }
                if (pcm.isEmpty()) continue
                var acc = 0.0
                for (v in pcm) acc += v.toDouble() * v
                val rms = sqrt(acc / pcm.size).toFloat()
                val db = if (rms <= 0f) -90f else (20 * log10(rms.toDouble())).toFloat()
                lastDb = db
                if (db > peakDb) peakDb = db
                synchronized(chunks) {
                    chunks.add(pcm)
                    total += pcm.size
                }
            }
        }, "audio-capture").apply { start() }
    }

    private fun tryOpen(rate: Int, source: Int): AudioRecord? {
        val minBuf = try {
            AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        } catch (_: Throwable) {
            return null
        }
        if (minBuf <= 0) return null
        val rec = try {
            AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 4)
        } catch (_: Throwable) {
            return null
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { rec.release() }
            return null
        }
        return rec
    }

    /** Шумодав и АРУ телефона. По умолчанию выключены: на многих прошивках они выедают тихие участки речи, и модель слышит только хвост фразы. */
    private fun enableProcessing(sessionId: Int) {
        runCatching {
            NoiseSuppressor.create(sessionId)?.let {
                effects.add(it)
                it.enabled = true
            }
        }
        runCatching {
            AutomaticGainControl.create(sessionId)?.let {
                effects.add(it)
                it.enabled = true
            }
        }
        runCatching {
            AcousticEchoCanceler.create(sessionId)?.let {
                effects.add(it)
                it.enabled = true
            }
        }
    }

    private fun disableProcessing(sessionId: Int) {
        runCatching { AutomaticGainControl.create(sessionId)?.enabled = false }
        runCatching { NoiseSuppressor.create(sessionId)?.enabled = false }
        runCatching { AcousticEchoCanceler.create(sessionId)?.enabled = false }
    }

    private fun releaseEffects() {
        for (e in effects) runCatching { e.release() }
        effects.clear()
    }

    fun stop(): FloatArray {
        stopInternal()
        val all: FloatArray
        synchronized(chunks) {
            all = FloatArray(total)
            var pos = 0
            for (c in chunks) {
                c.copyInto(all, pos)
                pos += c.size
            }
            chunks.clear()
        }
        return trimSilence(trimWarmup(all))
    }

    fun discard() {
        stopInternal()
        synchronized(chunks) { chunks.clear() }
        total = 0
    }

    private fun stopInternal() {
        running = false
        try {
            thread?.join(1500)
        } catch (_: InterruptedException) {
        }
        thread = null
        releaseEffects()
        recorder?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        recorder = null
    }

    /** Убирает цифровую тишину в начале (прогрев микрофона), не срезая атаку слова. */
    private fun trimWarmup(samples: FloatArray): FloatArray {
        if (samples.size < TARGET_RATE / 5) return samples
        val limit = (TARGET_RATE * 0.35f).toInt().coerceAtMost(samples.size)
        var onset = -1
        for (i in 0 until limit) {
            if (abs(samples[i]) > 0.002f) {
                onset = i
                break
            }
        }
        if (onset <= 0) return samples
        val keep = (TARGET_RATE * 0.05f).toInt()
        val from = (onset - keep).coerceAtLeast(0)
        if (from == 0) return samples
        return samples.copyOfRange(from, samples.size)
    }

    private fun trimSilence(samples: FloatArray): FloatArray {
        if (samples.size < TARGET_RATE / 10) return samples
        val minRun = (TARGET_RATE * 0.3f).toInt()
        fun quiet(v: Float) = abs(v) < 0.0015f
        var start = 0
        while (start < samples.size && quiet(samples[start])) start++
        var end = samples.size - 1
        while (end > start && quiet(samples[end])) end--
        if (end <= start) return samples
        val pad = (TARGET_RATE * 0.02f).toInt()
        val from = if (start >= minRun) (start - pad).coerceAtLeast(0) else 0
        val to = if (samples.size - 1 - end >= minRun) (end + pad).coerceAtMost(samples.size - 1) else samples.size - 1
        if (from == 0 && to == samples.size - 1) return samples
        return samples.copyOfRange(from, to + 1)
    }
}