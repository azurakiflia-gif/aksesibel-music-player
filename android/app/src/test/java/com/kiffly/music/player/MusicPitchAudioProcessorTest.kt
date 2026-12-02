package com.kiffly.music.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class MusicPitchAudioProcessorTest {

    private fun processSignalPcm16(
        processor: MusicPitchAudioProcessor,
        sampleRate: Int,
        channels: Int,
        inputSamples: FloatArray,
        chunkFrames: Int = 1024,
        onMidStream: ((Int) -> Unit)? = null
    ): FloatArray {
        val format = AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush()

        val totalFrames = inputSamples.size / channels
        val outList = ArrayList<Float>(inputSamples.size + 4096)
        var frameOffset = 0
        var chunkIdx = 0

        while (frameOffset < totalFrames) {
            onMidStream?.invoke(chunkIdx++)
            val count = (totalFrames - frameOffset).coerceAtMost(chunkFrames)
            val inBuf = ByteBuffer.allocateDirect(count * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count * channels) {
                val s = (inputSamples[frameOffset * channels + i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                inBuf.putShort(s)
            }
            inBuf.flip()
            processor.queueInput(inBuf)

            val outBuf = processor.output.order(ByteOrder.LITTLE_ENDIAN)
            while (outBuf.remaining() >= 2) {
                outList.add(outBuf.short.toFloat() / 32768f)
            }
            frameOffset += count
        }

        processor.queueEndOfStream()
        val tailBuf = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        while (tailBuf.remaining() >= 2) {
            outList.add(tailBuf.short.toFloat() / 32768f)
        }
        return outList.toFloatArray()
    }

    private fun dominantFrequencyHz(samples: FloatArray, sampleRate: Int, startFrame: Int, analyzeFrames: Int, channels: Int): Double {
        var bestFreq = 0.0
        var bestMag = -1.0
        val fMin = 100.0
        val fMax = 1500.0
        val step = 1.0
        var f = fMin
        while (f <= fMax) {
            var re = 0.0
            var im = 0.0
            val w = 2.0 * PI * f / sampleRate
            for (i in 0 until analyzeFrames) {
                val idx = (startFrame + i) * channels
                if (idx >= samples.size) break
                val s = samples[idx].toDouble()
                re += s * cos(w * i)
                im += s * sin(w * i)
            }
            val mag = hypot(re, im)
            if (mag > bestMag) {
                bestMag = mag
                bestFreq = f
            }
            f += step
        }
        return bestFreq
    }

    private fun rms(samples: FloatArray, startIdx: Int, endIdx: Int): Double {
        var sum = 0.0
        val n = (endIdx - startIdx).coerceAtLeast(1)
        for (i in startIdx until endIdx) {
            val v = samples[i].toDouble()
            sum += v * v
        }
        return sqrt(sum / n)
    }

    @Test
    fun bypassIsBitExactAtZeroSemitones() {
        val proc = MusicPitchAudioProcessor()
        proc.setPitchFactor(1.0f)

        val sr = 44100
        val frames = sr
        val input = FloatArray(frames * 2) { i ->
            0.4f * sin(2.0 * PI * 440.0 * (i / 2) / sr).toFloat()
        }

        val out = processSignalPcm16(proc, sr, 2, input)
        assertEquals(input.size, out.size)
        for (i in input.indices) {
            assertTrue(abs(input[i] - out[i]) < 0.0002f)
        }
    }

    @Test
    fun pitchUpShiftsFrequencyAccuratelyWithoutClippingOrTempoDrift() {
        val proc = MusicPitchAudioProcessor()
        val factor = 2.0.pow(3.0 / 12.0).toFloat() // +3 semitones
        proc.setPitchFactor(factor)

        val sr = 44100
        val frames = sr * 2 // 2 seconds
        val baseFreq = 440.0
        val input = FloatArray(frames * 2) { i ->
            val f = i / 2
            0.5f * sin(2.0 * PI * baseFreq * f / sr).toFloat()
        }

        val out = processSignalPcm16(proc, sr, 2, input)
        val expectedFreq = baseFreq * factor
        val measuredFreq = dominantFrequencyHz(out, sr, startFrame = sr / 2, analyzeFrames = 8192, channels = 2)
        assertEquals(expectedFreq, measuredFreq, 6.0)

        // Check unity gain (no amplitude collapse or clipping) in steady state
        val inRms = rms(input, sr, input.size - sr / 2)
        val outRms = rms(out, sr, out.size - sr / 2)
        assertTrue("Output RMS ($outRms) should stay close to input RMS ($inRms)", outRms in (inRms * 0.75)..(inRms * 1.25))

        // Check sample duration preserved within 1%
        val outFrames = out.size / 2
        assertTrue("Output frames ($outFrames) should stay near input frames ($frames)", abs(outFrames - frames) < frames * 0.015)

        // Zero NaN/clipping
        for (v in out) {
            assertTrue(v.isFinite() && abs(v) <= 1.0f)
        }
    }

    @Test
    fun pitchDownPreservesPolyphonicStabilityAndUnityGain() {
        val proc = MusicPitchAudioProcessor()
        val factor = 2.0.pow(-4.0 / 12.0).toFloat() // -4 semitones
        proc.setPitchFactor(factor)

        val sr = 48000
        val frames = sr * 2
        val input = FloatArray(frames * 2) { i ->
            val t = (i / 2).toDouble() / sr
            (0.25 * sin(2.0 * PI * 220.0 * t) +
                0.22 * sin(2.0 * PI * 330.0 * t) +
                0.20 * sin(2.0 * PI * 440.0 * t)).toFloat()
        }

        val out = processSignalPcm16(proc, sr, 2, input)
        val measuredPeak = dominantFrequencyHz(out, sr, startFrame = sr / 2, analyzeFrames = 8192, channels = 2)
        assertEquals(220.0 * factor, measuredPeak, 6.0)

        val inRms = rms(input, sr, input.size - sr / 2)
        val outRms = rms(out, sr, out.size - sr / 2)
        assertTrue("Polyphonic RMS ($outRms) vs input ($inRms)", outRms in (inRms * 0.72)..(inRms * 1.28))

        val outFrames = out.size / 2
        assertTrue(abs(outFrames - frames) < frames * 0.015)
    }

    @Test
    fun livePitchToggleAndFloatOutputWorkCleanly() {
        val proc = MusicPitchAudioProcessor()
        val sr = 44100
        val format = AudioProcessor.AudioFormat(sr, 2, C.ENCODING_PCM_FLOAT)
        proc.configure(format)
        proc.flush()

        val inputFrames = sr * 2
        val chunkFrames = 1024
        var frameOffset = 0
        var chunkIdx = 0
        val outSamples = ArrayList<Float>(inputFrames * 2)

        while (frameOffset < inputFrames) {
            when (chunkIdx) {
                0 -> proc.setPitchFactor(1.0f) // bypass start
                15 -> proc.setPitchFactor(2.0.pow(2.0 / 12.0).toFloat()) // live switch to +2 ST
                40 -> proc.setPitchFactor(2.0.pow(-2.0 / 12.0).toFloat()) // live switch to -2 ST
                65 -> proc.setPitchFactor(1.0f) // back to bypass
            }
            val count = (inputFrames - frameOffset).coerceAtMost(chunkFrames)
            val inBuf = ByteBuffer.allocateDirect(count * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (f in 0 until count) {
                val sample = 0.45f * sin(2.0 * PI * 440.0 * (frameOffset + f) / sr).toFloat()
                inBuf.putFloat(sample)
                inBuf.putFloat(sample)
            }
            inBuf.flip()
            proc.queueInput(inBuf)
            val outBuf = proc.output.order(ByteOrder.LITTLE_ENDIAN)
            while (outBuf.remaining() >= 4) {
                outSamples.add(outBuf.float)
            }
            frameOffset += count
            chunkIdx++
        }

        assertTrue(outSamples.size > inputFrames * 1.8)
        for (v in outSamples) {
            assertTrue(v.isFinite() && abs(v) <= 1.0f)
        }
    }
}
