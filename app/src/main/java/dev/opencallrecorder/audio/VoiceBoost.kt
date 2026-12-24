package dev.opencallrecorder.audio

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Evens out loudness: the phone's owner is close to the microphone and the other person is not.
 * Quiet speech is raised, near-silence is left alone so that hiss is not amplified.
 */
class VoiceBoost(sampleRate: Int) {
    private val block = sampleRate / 100
    private var gain = 1f

    fun process(samples: ShortArray, count: Int) {
        var start = 0
        while (start < count) {
            val end = minOf(start + block, count)
            processBlock(samples, start, end)
            start = end
        }
    }

    private fun processBlock(samples: ShortArray, start: Int, end: Int) {
        var energy = 0.0
        for (i in start until end) energy += samples[i].toDouble() * samples[i]
        val rms = sqrt(energy / (end - start)).toFloat()

        val wanted = if (rms < NOISE_FLOOR) 1f else (TARGET / rms).coerceIn(1f, MAX_GAIN)
        // Drop quickly when someone speaks loudly, rise gently so that the change is not heard as pumping.
        val next = gain + (wanted - gain) * if (wanted < gain && rms >= NOISE_FLOOR) 0.6f else 0.05f

        for (i in start until end) {
            val g = gain + (next - gain) * (i - start) / (end - start)
            samples[i] = limit(samples[i] * g)
        }
        gain = next
    }

    private fun limit(value: Float): Short {
        val size = abs(value)
        if (size <= KNEE) return value.toInt().toShort()
        val soft = KNEE + (MAX - KNEE) * tanh((size - KNEE) / (MAX - KNEE))
        return (if (value < 0) -soft else soft).toInt().toShort()
    }

    private companion object {
        const val TARGET = 3000f
        const val NOISE_FLOOR = 40f
        const val MAX_GAIN = 10f
        const val KNEE = 24000f
        const val MAX = 32767f
    }
}
