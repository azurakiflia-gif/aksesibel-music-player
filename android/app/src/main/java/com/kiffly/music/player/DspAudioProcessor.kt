package com.kiffly.music.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * In-process real-time 5-band Biquad Equalizer + Soft-Clipped Volume Booster for ExoPlayer.
 * Processes PCM samples directly inside ExoPlayer's audio pipeline so EQ & Volume Booster
 * work reliably across all Android devices and OEMs without AudioEffect HAL failures.
 */
class DspAudioProcessor : BaseAudioProcessor() {

    private data class BiquadCoeffs(
        val b0: Float,
        val b1: Float,
        val b2: Float,
        val a1: Float,
        val a2: Float
    )

    private data class DspParams(
        val eqEnabled: Boolean,
        val bandGainsDb: IntArray,
        val boosterGain: Float
    )

    @Volatile
    private var desiredParams = DspParams(
        eqEnabled = false,
        bandGainsDb = IntArray(5),
        boosterGain = 1.0f
    )

    private var appliedParams: DspParams? = null
    private var configuredSampleRate = 44100
    private var configuredChannels = 2

    private val centerFreqs = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)
    private var bandCoeffs: Array<BiquadCoeffs?> = arrayOfNulls(5)

    // Filter state [band][channel]
    private var z1 = Array(5) { FloatArray(8) }
    private var z2 = Array(5) { FloatArray(8) }

    // Lock-free real-time output level meter (0f..1f) read by the EQ bar meter UI
    @Volatile
    var currentOutputLevel: Float = 0f
        private set

    @Volatile
    var peakOutputLevel: Float = 0f
        private set

    @Volatile
    var lastAudioMeterUpdateNs: Long = 0L
        private set

    fun updateSettings(eqEnabled: Boolean, bandsDb: List<Int>, boosterPercent: Int) {
        val gainsCopy = IntArray(5) { idx -> bandsDb.getOrElse(idx) { 0 }.coerceIn(-15, 15) }
        // Map 0%..200% perceptually: 0% -> 1.0x (0dB), 100% -> ~3.16x (+10dB), 200% -> ~6.31x (+16dB)
        val clampedPct = boosterPercent.coerceIn(0, 200)
        val gain = if (clampedPct == 0) 1.0f else 10.0.pow((clampedPct * 0.08) / 20.0).toFloat()
        desiredParams = DspParams(
            eqEnabled = eqEnabled,
            bandGainsDb = gainsCopy,
            boosterGain = gain
        )
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        configuredSampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        configuredChannels = inputAudioFormat.channelCount.coerceIn(1, 8)
        appliedParams = null
        resetFilterStates()
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return inputAudioFormat != AudioProcessor.AudioFormat.NOT_SET
    }

    override fun onFlush() {
        resetFilterStates()
        resetMeter()
    }

    override fun onReset() {
        resetFilterStates()
        resetMeter()
        appliedParams = null
    }

    private fun resetMeter() {
        currentOutputLevel = 0f
        peakOutputLevel = 0f
        lastAudioMeterUpdateNs = 0L
    }

    private fun updateMeterFromRms(sumSquares: Double, sampleCount: Int, maxPeak: Float) {
        if (sampleCount <= 0) return
        val rms = sqrt(sumSquares / sampleCount).toFloat().coerceIn(0f, 1f)
        // Slight perceptual lift so quiet music still shows readable LED bar movement
        val displayLevel = sqrt(rms).coerceIn(0f, 1f)
        val prevLevel = currentOutputLevel
        currentOutputLevel = if (displayLevel > prevLevel) {
            displayLevel * 0.65f + prevLevel * 0.35f
        } else {
            displayLevel * 0.25f + prevLevel * 0.75f
        }
        val peakDisplay = maxPeak.coerceIn(0f, 1f)
        val prevPeak = peakOutputLevel
        peakOutputLevel = if (peakDisplay >= prevPeak) {
            peakDisplay
        } else {
            (prevPeak * 0.94f).coerceAtLeast(displayLevel)
        }
        lastAudioMeterUpdateNs = System.nanoTime()
    }

    private fun resetFilterStates() {
        for (b in 0 until 5) {
            z1[b].fill(0f)
            z2[b].fill(0f)
        }
    }

    private fun ensureCoeffs(params: DspParams) {
        if (appliedParams === params) return
        appliedParams = params
        if (!params.eqEnabled) {
            bandCoeffs.fill(null)
            return
        }
        val sr = configuredSampleRate.toDouble()
        for (b in 0 until 5) {
            val gainDb = params.bandGainsDb[b]
            if (gainDb == 0) {
                bandCoeffs[b] = null
                continue
            }
            val freq = centerFreqs[b].toDouble().coerceAtMost(sr * 0.45)
            bandCoeffs[b] = when (b) {
                0 -> computeLowShelf(freq, gainDb.toDouble(), sr)
                4 -> computeHighShelf(freq, gainDb.toDouble(), sr)
                else -> computePeakingEq(freq, gainDb.toDouble(), 1.1, sr)
            }
        }
    }

    private fun computePeakingEq(freq: Double, gainDb: Double, q: Double, sampleRate: Double): BiquadCoeffs {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha / a
        return BiquadCoeffs(
            b0 = ((1.0 + alpha * a) / a0).toFloat(),
            b1 = ((-2.0 * cosW0) / a0).toFloat(),
            b2 = ((1.0 - alpha * a) / a0).toFloat(),
            a1 = ((-2.0 * cosW0) / a0).toFloat(),
            a2 = ((1.0 - alpha / a) / a0).toFloat()
        )
    }

    private fun computeLowShelf(freq: Double, gainDb: Double, sampleRate: Double): BiquadCoeffs {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 * 0.5 * sqrt(2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        return BiquadCoeffs(
            b0 = ((a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0).toFloat(),
            b1 = ((2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0).toFloat(),
            b2 = ((a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0).toFloat(),
            a1 = ((-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0).toFloat(),
            a2 = (((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0).toFloat()
        )
    }

    private fun computeHighShelf(freq: Double, gainDb: Double, sampleRate: Double): BiquadCoeffs {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 * 0.5 * sqrt(2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
        return BiquadCoeffs(
            b0 = ((a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0).toFloat(),
            b1 = ((-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / a0).toFloat(),
            b2 = ((a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0).toFloat(),
            a1 = ((2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / a0).toFloat(),
            a2 = (((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0).toFloat()
        )
    }

    private inline fun softLimit(x: Float): Float {
        val ax = abs(x)
        if (ax <= 0.72f) return x
        val excess = (ax - 0.72f) / 0.27f
        val compressed = 0.72f + 0.27f * tanh(excess.toDouble()).toFloat()
        return if (x >= 0f) compressed else -compressed
    }

    private fun processSample(sample: Float, ch: Int, eqEnabled: Boolean, boosterGain: Float): Float {
        var y = sample
        if (eqEnabled) {
            for (b in 0 until 5) {
                val c = bandCoeffs[b] ?: continue
                val out = c.b0 * y + z1[b][ch]
                z1[b][ch] = c.b1 * y - c.a1 * out + z2[b][ch]
                z2[b][ch] = c.b2 * y - c.a2 * out
                y = out
            }
        }
        y *= boosterGain
        return softLimit(y)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val params = desiredParams
        ensureCoeffs(params)
        val hasEqActive = params.eqEnabled && bandCoeffs.any { it != null }
        val hasBoostActive = params.boosterGain > 1.001f

        val outBuffer = replaceOutputBuffer(remaining)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        if (!hasEqActive && !hasBoostActive) {
            // Measure strided RMS/peak without advancing inputBuffer position
            val startPos = inputBuffer.position()
            var sumSq = 0.0
            var counted = 0
            var maxPeak = 0f
            when (inputAudioFormat.encoding) {
                C.ENCODING_PCM_16BIT -> {
                    val totalSamples = remaining / 2
                    val stride = if (totalSamples > 128) 8 else 1
                    var i = 0
                    while (i < totalSamples) {
                        val norm = inputBuffer.getShort(startPos + i * 2).toFloat() / 32768.0f
                        val ax = abs(norm)
                        if (ax > maxPeak) maxPeak = ax
                        sumSq += norm * norm
                        counted++
                        i += stride
                    }
                }
                C.ENCODING_PCM_FLOAT -> {
                    val totalSamples = remaining / 4
                    val stride = if (totalSamples > 128) 8 else 1
                    var i = 0
                    while (i < totalSamples) {
                        val norm = inputBuffer.getFloat(startPos + i * 4)
                        val ax = abs(norm)
                        if (ax > maxPeak) maxPeak = ax
                        sumSq += norm * norm
                        counted++
                        i += stride
                    }
                }
            }
            updateMeterFromRms(sumSq, counted, maxPeak)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        val chCount = configuredChannels
        var sumSq = 0.0
        var maxPeak = 0f
        var sampleCount = 0
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                var ch = 0
                sampleCount = remaining / 2
                for (i in 0 until sampleCount) {
                    val raw = inputBuffer.short
                    val norm = raw.toFloat() / 32768.0f
                    val processed = processSample(norm, ch, hasEqActive, params.boosterGain)
                    val ax = abs(processed)
                    if (ax > maxPeak) maxPeak = ax
                    sumSq += processed * processed
                    val scaled = (processed * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
                    outBuffer.putShort(scaled)
                    ch = (ch + 1) % chCount
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                var ch = 0
                sampleCount = remaining / 4
                for (i in 0 until sampleCount) {
                    val norm = inputBuffer.float
                    val processed = processSample(norm, ch, hasEqActive, params.boosterGain)
                    val ax = abs(processed)
                    if (ax > maxPeak) maxPeak = ax
                    sumSq += processed * processed
                    outBuffer.putFloat(processed)
                    ch = (ch + 1) % chCount
                }
            }
        }
        updateMeterFromRms(sumSq, sampleCount, maxPeak)
        outBuffer.flip()
    }
}
