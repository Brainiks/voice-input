package ru.local.dictation

import kotlin.math.log10

object Fix {
    fun log10(v: Float): Float = if (v <= 0f) -90f else 20f * kotlin.math.log10(v.toDouble()).toFloat()
}
