package com.kiffly.music.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DspAudioProcessorMeterTest {

    private fun pcm16Buffer(samples: ShortArray): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) buf.putShort(s)
        buf.flip()
        return buf
    }

    @Test
    fun bypassPath_measuresLoudSignalAndPreservesAudioBytes() {
        val dsp = DspAudioProcessor()
        dsp.configure(AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT))
        dsp.flush()

        val samples = ShortArray(256) { if (it % 2 == 0) 16000 else -16000 }
        val input = pcm16Buffer(samples)
        dsp.queueInput(input)

        assertTrue("Expected positive RMS level for loud audio", dsp.currentOutputLevel > 0.3f)
        assertTrue("Expected positive peak level for loud audio", dsp.peakOutputLevel > 0.4f)

        val out = dsp.output.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(samples.size * 2, out.remaining())
        assertEquals(samples[0], out.short)
        assertEquals(samples[1], out.short)

        dsp.reset()
        assertEquals(0f, dsp.currentOutputLevel, 0.0001f)
        assertEquals(0f, dsp.peakOutputLevel, 0.0001f)
    }

    @Test
    fun activeEqPath_silenceReportsZeroLevel() {
        val dsp = DspAudioProcessor()
        dsp.updateSettings(eqEnabled = true, bandsDb = listOf(6, 3, 0, -2, 4), boosterPercent = 20)
        dsp.configure(AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT))
        dsp.flush()

        val silence = pcm16Buffer(ShortArray(256))
        dsp.queueInput(silence)

        assertEquals(0f, dsp.currentOutputLevel, 0.0001f)
        assertEquals(0f, dsp.peakOutputLevel, 0.0001f)
    }
}
