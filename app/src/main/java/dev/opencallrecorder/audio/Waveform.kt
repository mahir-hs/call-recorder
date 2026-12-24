package dev.opencallrecorder.audio

import java.io.ByteArrayOutputStream
import kotlin.math.abs

/** Collects a loudness value every 100 ms, then shrinks the call to a fixed number of bars for the player. */
class Waveform(sampleRate: Int) {
    private val window = sampleRate / 10
    private val levels = ByteArrayOutputStream()
    private var peak = 0
    private var seen = 0

    fun add(samples: ShortArray, count: Int) {
        for (i in 0 until count) {
            peak = maxOf(peak, abs(samples[i].toInt()))
            if (++seen == window) {
                levels.write((peak shr 7).coerceAtMost(255))
                peak = 0
                seen = 0
            }
        }
    }

    fun bars(count: Int = 72): ByteArray {
        val all = levels.toByteArray()
        if (all.isEmpty()) return all
        return ByteArray(count) { bar ->
            val from = (bar.toLong() * all.size / count).toInt()
            val to = ((bar + 1L) * all.size / count).toInt().coerceAtLeast(from + 1)
            (from until to).maxOf { all[it].toInt() and 0xFF }.toByte()
        }
    }
}
