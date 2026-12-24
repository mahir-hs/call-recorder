package dev.opencallrecorder.audio

import java.io.InputStream

/**
 * AAC in ADTS framing. We record to this first because every frame stands alone: if the phone kills the
 * app mid-call, everything written so far can still be recovered.
 */
object Adts {
    const val HEADER_SIZE = 7
    const val SAMPLES_PER_FRAME = 1024

    private val sampleRates =
        intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

    /** Writes a mono AAC-LC header for a payload of [payloadSize] bytes to the start of [out]. */
    fun writeHeader(out: ByteArray, payloadSize: Int, sampleRate: Int) {
        val rate = sampleRates.indexOf(sampleRate)
        require(rate >= 0) { "Unsupported sample rate $sampleRate" }
        val length = payloadSize + HEADER_SIZE
        val channels = 1
        out[0] = 0xFF.toByte()
        out[1] = 0xF1.toByte()
        out[2] = ((1 shl 6) or (rate shl 2)).toByte()
        out[3] = ((channels shl 6) or (length shr 11)).toByte()
        out[4] = (length shr 3).toByte()
        out[5] = (((length and 7) shl 5) or 0x1F).toByte()
        out[6] = 0xFC.toByte()
    }

    /** The two-byte AudioSpecificConfig an MP4 file needs. */
    fun audioConfig(sampleRate: Int): ByteArray {
        val rate = sampleRates.indexOf(sampleRate)
        require(rate >= 0) { "Unsupported sample rate $sampleRate" }
        val bits = (2 shl 11) or (rate shl 7) or (1 shl 3)
        return byteArrayOf((bits shr 8).toByte(), bits.toByte())
    }

    class Frame(val sampleRate: Int, val payload: ByteArray)

    /** Reads the next frame, or null at the end, including when the last frame was cut short. */
    fun readFrame(input: InputStream): Frame? {
        val header = readFully(input, HEADER_SIZE) ?: return null
        val b = IntArray(HEADER_SIZE) { header[it].toInt() and 0xFF }
        if (b[0] != 0xFF || b[1] and 0xF0 != 0xF0) return null
        val rate = sampleRates.getOrNull((b[2] shr 2) and 0xF) ?: return null
        val length = ((b[3] and 3) shl 11) or (b[4] shl 3) or (b[5] shr 5)
        if (length <= HEADER_SIZE) return null
        val payload = readFully(input, length - HEADER_SIZE) ?: return null
        return Frame(rate, payload)
    }

    private fun readFully(input: InputStream, size: Int): ByteArray? {
        val out = ByteArray(size)
        var done = 0
        while (done < size) {
            val n = input.read(out, done, size - done)
            if (n < 0) return null
            done += n
        }
        return out
    }
}
