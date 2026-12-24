package dev.opencallrecorder.audio

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

object M4a {
    /** Repackages an ADTS file as .m4a without re-encoding. Returns the length in ms, or 0 if it held no audio. */
    fun fromAdts(source: File, target: File): Long {
        source.inputStream().buffered().use { input ->
            var frame = Adts.readFrame(input) ?: return 0
            val rate = frame.sampleRate
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1)
            format.setByteBuffer("csd-0", ByteBuffer.wrap(Adts.audioConfig(rate)))

            val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val track = muxer.addTrack(format)
                muxer.start()
                val info = MediaCodec.BufferInfo()
                var frames = 0L
                while (true) {
                    val time = frames * Adts.SAMPLES_PER_FRAME * 1_000_000 / rate
                    info.set(0, frame.payload.size, time, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    muxer.writeSampleData(track, ByteBuffer.wrap(frame.payload), info)
                    frames++
                    frame = Adts.readFrame(input) ?: break
                }
                muxer.stop()
                return frames * Adts.SAMPLES_PER_FRAME * 1000 / rate
            } finally {
                muxer.release()
            }
        }
    }
}
