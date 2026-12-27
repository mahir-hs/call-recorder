package dev.opencallrecorder.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

/**
 * How loud a finished recording is, twenty times a second, for the zoomable waveform. It is measured from the
 * finished file and not while recording, because encoding shifts the sound by about a tenth of a second.
 */
object Levels {
    const val MS = 50

    fun fileFor(audio: File) = File(audio.path.removeSuffix(".m4a") + ".wave")

    /** Measures the first time and remembers the result. [onPart] gets what is known so far, now and then. */
    fun load(audio: File, onPart: (ByteArray) -> Unit = {}): ByteArray {
        val saved = fileFor(audio)
        if (saved.exists()) return saved.readBytes()
        val levels = measure(audio, onPart)
        val unfinished = File.createTempFile("wave", null, audio.parentFile)
        unfinished.writeBytes(levels)
        // The recording may have been deleted meanwhile.
        if (!audio.exists() || !unfinished.renameTo(saved)) unfinished.delete()
        return levels
    }

    private fun measure(audio: File, onPart: (ByteArray) -> Unit): ByteArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(audio.path)
            extractor.selectTrack(0)
            val format = extractor.getTrackFormat(0)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
            codec.start()
            return decode(extractor, codec, format, onPart)
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    private fun decode(extractor: MediaExtractor, codec: MediaCodec, format: MediaFormat, onPart: (ByteArray) -> Unit): ByteArray {
        val levels = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var meter = Meter(format, levels)
        var sent = false
        var reported = System.nanoTime()
        while (true) {
            if (!sent) {
                val index = codec.dequeueInputBuffer(5_000)
                if (index >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                    sent = size < 0
                    codec.queueInputBuffer(index, 0, size.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0), if (sent) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    extractor.advance()
                }
            }
            val index = codec.dequeueOutputBuffer(info, if (sent) 5_000 else 0)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) meter = Meter(codec.outputFormat, levels)
            if (index < 0) continue
            val sound = codec.getOutputBuffer(index)!!
            sound.position(info.offset).limit(info.offset + info.size)
            meter.add(sound.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer())
            codec.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return levels.toByteArray()
            if (System.nanoTime() - reported > 400_000_000) {
                onPart(levels.toByteArray())
                reported = System.nanoTime()
            }
        }
    }

    private class Meter(format: MediaFormat, private val out: ByteArrayOutputStream) {
        private val window = format.getInteger(MediaFormat.KEY_SAMPLE_RATE) * format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) * MS / 1000
        private var peak = 0
        private var seen = 0

        init {
            val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
            check(encoding == AudioFormat.ENCODING_PCM_16BIT)
        }

        fun add(sound: java.nio.ShortBuffer) {
            while (sound.hasRemaining()) {
                peak = maxOf(peak, abs(sound.get().toInt()))
                if (++seen == window) {
                    out.write((peak shr 7).coerceAtMost(255))
                    peak = 0
                    seen = 0
                }
            }
        }
    }
}
