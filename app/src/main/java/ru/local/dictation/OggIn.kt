package ru.local.dictation

object OggIn {
    fun record(context: android.content.Context, samples: FloatArray): Boolean {
        return runCatching {
            TextPost.saveRecording(context, samples, 16000)
            true
        }.getOrDefault(false)
    }
}
