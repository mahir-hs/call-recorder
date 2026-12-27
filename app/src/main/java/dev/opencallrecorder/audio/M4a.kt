package dev.opencallrecorder.audio

import android.media.MediaCodec
import android.media.MediaExtractor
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

    /** Copies the part between two moments to a new file, without re-encoding. It is exact to one frame, under 0.1 s. */
    fun cut(source: File, target: File, fromMs: Int, toMs: Int) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(source.path)
            extractor.selectTrack(0)
            val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val track = muxer.addTrack(extractor.getTrackFormat(0))
                muxer.start()
                extractor.seekTo(fromMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val first = extractor.sampleTime
                val buffer = ByteBuffer.allocate(64 * 1024)
                val info = MediaCodec.BufferInfo()
                while (extractor.sampleTime in 0..toMs * 1000L) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.set(0, size, extractor.sampleTime - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    muxer.writeSampleData(track, buffer, info)
                    extractor.advance()
                }
                muxer.stop()
            } finally {
                muxer.release()
            }
        } finally {
            extractor.release()
        }
    }
}
