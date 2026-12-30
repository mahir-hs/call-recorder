package dev.opencallrecorder.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.abs

enum class Quality(val sampleRate: Int, val bitRate: Int) {
    SMALL(16000, 32000),
    CLEAR(44100, 80000),
}

/** Records the microphone to an ADTS file until [finish] is called. [onFinished] runs on this thread. */
class CallRecorder(
    private val output: File,
    private val sources: List<Int>,
    private val quality: Quality,
    boost: Boolean,
    private val onFinished: (Result) -> Unit,
) : Thread("call-recorder") {

    /** [heard] is false when Android gave us nothing but silence. [blocked] lists the sources Android muted. */
    class Result(
        val source: Int,
        val heard: Boolean,
        val blocked: Set<Int>,
        val bars: ByteArray,
        val error: Exception?,
    )

    private val boost = if (boost) VoiceBoost(quality.sampleRate) else null
    private val waveform = Waveform(quality.sampleRate)
    private var sourceIndex = 0
    private var heardAnything = false
    private val blockedSources = mutableSetOf<Int>()

    @Volatile
    private var stopping = false

    /** While true nothing is recorded and the microphone is free for others. */
    @Volatile
    var paused = false

    /** How much has been recorded, without the pauses. */
    @Volatile
    var recordedMs = 0L
        private set

    fun finish() {
        stopping = true
    }

    override fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        var error: Exception? = null
        try {
            record()
        } catch (e: Exception) {
            Log.e(TAG, "Recording failed", e)
            error = e
        }
        onFinished(Result(sources[sourceIndex], heardAnything, blockedSources, waveform.bars(), error))
    }

    private fun record() {
        FileOutputStream(output).use { out ->
            val encoder = Encoder(out)
            var microphone: AudioRecord? = null
            try {
                microphone = openFrom(sourceIndex)
                val pcm = ShortArray(CHUNK)
                var heardThisSource = false
                var silentSamples = 0
                var switches = 0

                while (!stopping) {
                    if (paused) {
                        microphone?.release()
                        microphone = null
                        level = 0
                        while (paused && !stopping) sleep(50)
                        if (stopping) break
                        microphone = reopen()
                        silentSamples = 0
                        continue
                    }
                    val count = microphone!!.read(pcm, 0, pcm.size)
                    val muted = isMutedByAndroid(microphone)
                    val silent = count > 0 && (0 until count).all { pcm[it] == 0.toShort() }

                    if (count > 0) {
                        if (muted || silent) {
                            silentSamples += count
                        } else {
                            silentSamples = 0
                            heardThisSource = true
                            heardAnything = true
                        }
                        boost?.process(pcm, count)
                        waveform.add(pcm, count)
                        level = (0 until count).maxOf { abs(pcm[it].toInt()) } shr 7
                        encoder.write(pcm, count)
                        recordedMs = encoder.samples * 1000 / quality.sampleRate
                    }

                    // Silence after we have heard something is usually the user pressing mute, so keep the source then.
                    val patience = if (muted) MUTED_SECONDS else SILENCE_SECONDS
                    val blocked = silentSamples > patience * quality.sampleRate && (muted || !heardThisSource)
                    if (count < 0 || blocked) {
                        if (switches >= sources.size) {
                            if (count < 0) throw IOException("Microphone stopped with error $count")
                            continue
                        }
                        if (muted && !heardThisSource) blockedSources += sources[sourceIndex]
                        switches++
                        microphone.release()
                        microphone = null
                        microphone = openFrom((sourceIndex + 1) % sources.size)
                        silentSamples = 0
                        heardThisSource = false
                    }
                }
            } finally {
                microphone?.release()
                encoder.close()
            }
        }
    }

    /** Right after a call the microphone can be busy for a moment. */
    private fun reopen(): AudioRecord {
        repeat(8) {
            try {
                return openFrom(sourceIndex)
            } catch (e: IOException) {
                sleep(300)
            }
        }
        return openFrom(sourceIndex)
    }

    /** Opens the first source that works, starting at [first] and wrapping round. */
    @SuppressLint("MissingPermission") // CallService checks before it starts a recording.
    private fun openFrom(first: Int): AudioRecord {
        val rate = quality.sampleRate
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val buffer = maxOf(AudioRecord.getMinBufferSize(rate, channel, encoding), rate)
        for (step in sources.indices) {
            val index = (first + step) % sources.size
            val record = try {
                AudioRecord(sources[index], rate, channel, encoding, buffer)
            } catch (e: IllegalArgumentException) {
                continue
            }
            if (record.state == AudioRecord.STATE_INITIALIZED) {
                runCatching { record.startRecording() }
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    sourceIndex = index
                    Log.i(TAG, "Recording with audio source ${sources[index]}")
                    return record
                }
            }
            record.release()
        }
        throw IOException("No microphone mode could be opened")
    }

    private fun isMutedByAndroid(record: AudioRecord): Boolean =
        Build.VERSION.SDK_INT >= 29 && record.activeRecordingConfiguration?.isClientSilenced == true

    private inner class Encoder(private val out: FileOutputStream) {
        private val info = MediaCodec.BufferInfo()
        var samples = 0L
            private set
        private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, quality.sampleRate, 1)
            format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            format.setInteger(MediaFormat.KEY_BIT_RATE, quality.bitRate)
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK * 2)
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            start()
        }

        fun write(pcm: ShortArray, count: Int) {
            queue(count * 2, 0) { index ->
                codec.getInputBuffer(index)!!.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, 0, count)
            }
            samples += count
            drain()
        }

        fun close() {
            try {
                queue(0, MediaCodec.BUFFER_FLAG_END_OF_STREAM) {}
                var tries = 0
                while (!drain() && tries++ < 50) sleep(10)
                codec.stop()
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Encoder did not close cleanly", e)
            } finally {
                codec.release()
            }
        }

        private inline fun queue(size: Int, flags: Int, fill: (Int) -> Unit) {
            repeat(100) {
                val index = codec.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    fill(index)
                    codec.queueInputBuffer(index, 0, size, samples * 1_000_000 / quality.sampleRate, flags)
                    return
                }
                drain()
            }
            throw IllegalStateException("The audio encoder stopped responding")
        }

        /** Returns true once the encoder has delivered its last frame. */
        private fun drain(): Boolean {
            while (true) {
                val index = codec.dequeueOutputBuffer(info, 0)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
                if (index < 0) return false
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val frame = ByteArray(Adts.HEADER_SIZE + info.size)
                    Adts.writeHeader(frame, info.size, quality.sampleRate)
                    val data = codec.getOutputBuffer(index)!!
                    data.position(info.offset)
                    data.get(frame, Adts.HEADER_SIZE, info.size)
                    out.write(frame)
                }
                codec.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
            }
        }
    }

    companion object {
        /** How loud the recording under way is right now, from 0 to 255. */
        @Volatile
        var level = 0
            private set

        private const val TAG = "CallRecorder"
        private const val CHUNK = 1024
        private const val MUTED_SECONDS = 2
        private const val SILENCE_SECONDS = 4
    }
}
