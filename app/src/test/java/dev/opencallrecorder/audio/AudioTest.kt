package dev.opencallrecorder.audio

import java.io.ByteArrayInputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTest {
    private fun frame(payload: ByteArray, rate: Int): ByteArray {
        val out = ByteArray(Adts.HEADER_SIZE + payload.size)
        Adts.writeHeader(out, payload.size, rate)
        payload.copyInto(out, Adts.HEADER_SIZE)
        return out
    }

    private fun tone(amplitude: Int, seconds: Int = 1) =
        ShortArray(16000 * seconds) { (amplitude * sin(2 * PI * 440 * it / 16000)).toInt().toShort() }

    private fun levels(vararg parts: Pair<Int, Int>) = parts.flatMap { (level, seconds) -> List(seconds * 1000 / Levels.MS) { level.toByte() } }.toByteArray()

    @Test fun findsSilenceButNotQuietVoices() {
        assertEquals(listOf(2300..4750), Silence.find(levels(120 to 2, 2 to 3, 120 to 2)))
        // The other person, far from the microphone.
        assertEquals(emptyList<IntRange>(), Silence.find(levels(120 to 5, 14 to 3, 120 to 5, 2 to 1, 110 to 1, 3 to 1)))
        assertEquals(emptyList<IntRange>(), Silence.find(levels(3 to 10)))
        assertEquals(emptyList<IntRange>(), Silence.find(ByteArray(0)))
    }

    private fun ShortArray.peakAtEnd() = takeLast(1600).maxOf { abs(it.toInt()) }

    @Test
    fun `adts frames survive a round trip`() {
        for (rate in listOf(16000, 44100)) for (size in listOf(1, 300, 2040, 8000)) {
            val payload = ByteArray(size) { it.toByte() }
            val read = Adts.readFrame(ByteArrayInputStream(frame(payload, rate)))!!
            assertEquals(rate, read.sampleRate)
            assertArrayEquals(payload, read.payload)
        }
    }

    @Test
    fun `a frame cut short by a crash ends the file`() {
        val good = frame(ByteArray(100), 44100)
        val input = ByteArrayInputStream(good + good.copyOf(50))
        assertNotNull(Adts.readFrame(input))
        assertNull(Adts.readFrame(input))
    }

    @Test
    fun `audio config matches the AAC standard`() {
        assertArrayEquals(byteArrayOf(0x12, 0x08), Adts.audioConfig(44100))
        assertArrayEquals(byteArrayOf(0x14, 0x08), Adts.audioConfig(16000))
    }

    @Test
    fun `quiet voice is raised`() {
        val pcm = tone(400)
        VoiceBoost(16000).process(pcm, pcm.size)
        assertTrue("peak ${pcm.peakAtEnd()}", pcm.peakAtEnd() > 2500)
    }

    @Test
    fun `loud voice is not raised`() {
        val pcm = tone(20000)
        VoiceBoost(16000).process(pcm, pcm.size)
        assertEquals(20000.0, pcm.peakAtEnd().toDouble(), 300.0)
    }

    @Test
    fun `background hiss is not raised`() {
        val pcm = tone(30)
        VoiceBoost(16000).process(pcm, pcm.size)
        assertTrue(pcm.peakAtEnd() <= 30)
    }

    @Test
    fun `loud voice straight after a quiet one does not wrap round`() {
        val pcm = tone(400) + tone(30000)
        VoiceBoost(16000).process(pcm, pcm.size)
        val original = tone(400) + tone(30000)
        assertTrue(pcm.indices.all { abs(original[it].toInt()) < 1000 || pcm[it] * original[it].toInt() > 0 })
    }

    @Test
    fun `waveform keeps the shape of the call`() {
        val wave = Waveform(16000)
        val pcm = tone(1000, 5) + tone(30000, 5)
        wave.add(pcm, pcm.size)
        val bars = wave.bars(10).map { it.toInt() and 0xFF }
        assertEquals(10, bars.size)
        assertTrue(bars.take(5).all { it < 20 })
        assertTrue(bars.drop(5).all { it > 200 })
    }

    @Test
    fun `very short calls still get a waveform`() {
        val wave = Waveform(16000)
        assertEquals(0, wave.bars(10).size)
        wave.add(tone(1000), 4800)
        assertEquals(10, wave.bars(10).size)
    }

    @Test
    fun `preferred source goes first`() {
        val all = AudioSources.candidates(sdk = 34)
        assertEquals(all.size, AudioSources.startingWith(all[2], all).toSet().size)
        assertEquals(all[2], AudioSources.startingWith(all[2], all).first())
    }
}
