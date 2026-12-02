package com.kiffly.music.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Real-time Float32 STFT Phase Vocoder pitch shifter with Laroche-Dolson Identity Phase Locking
 * and 4-point Catmull-Rom cubic resampling.
 *
 * Designed specifically for music playback: preserves polyphonic harmonics, vocal clarity, and
 * drum transients without the metallic/robotic 16-bit WSOLA artifacts of speech-grade pitch shifters.
 * Acts as a bit-exact zero-overhead bypass when pitch factor is 1.0 (0 semitones).
 */
class MusicPitchAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val FFT_SIZE = 2048
        private const val HALF_FFT = FFT_SIZE / 2
        private const val SYNTH_HOP = FFT_SIZE / 4 // 75% overlap for unity periodic-Hann COLA
        private const val COLA_NORM = 1.5f
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val INV_FFT_SIZE = 1.0f / FFT_SIZE
        private const val BYPASS_EPS = 0.0005f
        private const val COMPACT_THRESHOLD = 4096
        private const val HISTORY_KEEP = FFT_SIZE
    }

    @Volatile
    private var desiredPitchFactor: Float = 1.0f

    private var configuredChannels = 2
    private var configuredEncoding = C.ENCODING_PCM_16BIT
    private var wasPitchActive = false

    // Precomputed trigonometric & window tables (zero allocations during playback)
    private val window = FloatArray(FFT_SIZE) { n ->
        (0.5 * (1.0 - cos(2.0 * PI * n / FFT_SIZE))).toFloat()
    }
    private val expectedDeltaPerSample = FloatArray(HALF_FFT + 1) { k ->
        (2.0 * PI * k / FFT_SIZE).toFloat()
    }
    private val bitRev = IntArray(FFT_SIZE)
    private val twiddleCos = FloatArray(HALF_FFT)
    private val twiddleSin = FloatArray(HALF_FFT)

    init {
        val bits = Integer.numberOfTrailingZeros(FFT_SIZE)
        for (i in 0 until FFT_SIZE) {
            var x = i
            var rev = 0
            for (b in 0 until bits) {
                rev = (rev shl 1) or (x and 1)
                x = x ushr 1
            }
            bitRev[i] = rev
        }
        for (k in 0 until HALF_FFT) {
            val angle = -2.0 * PI * k / FFT_SIZE
            twiddleCos[k] = cos(angle).toFloat()
            twiddleSin[k] = sin(angle).toFloat()
        }
    }

    // Reusable per-frame FFT scratch arrays (accessed strictly on ExoPlayer's audio thread)
    private val fftRe = FloatArray(FFT_SIZE)
    private val fftIm = FloatArray(FFT_SIZE)
    private val mag = FloatArray(HALF_FFT + 1)
    private val phase = FloatArray(HALF_FFT + 1)
    private val synthPhase = FloatArray(HALF_FFT + 1)
    private val peakBins = IntArray(HALF_FFT + 1)

    private class ChannelState {
        var inBuf = FloatArray(16384)
        var inSize = 0
        var analysisPos = 0.0
        var hasPrevFrame = false
        var prevFrameStart = 0

        val prevPhase = FloatArray(HALF_FFT + 1)
        val prevSynthPhase = FloatArray(HALF_FFT + 1)
        val prevMag = FloatArray(HALF_FFT + 1)
        var avgFlux = 0f

        val synthOverlap = FloatArray(FFT_SIZE)

        var stretchedBuf = FloatArray(16384)
        var stretchedSize = 0
        var resamplePos = 1.0

        var outBuf = FloatArray(8192)
        var outSize = 0

        // Short rolling history kept during bypass so activating pitch mid-song is seamless
        val bypassHistory = FloatArray(HISTORY_KEEP)
        var bypassHistCount = 0

        fun resetProcessingState() {
            inSize = 0
            analysisPos = 0.0
            hasPrevFrame = false
            prevFrameStart = 0
            prevPhase.fill(0f)
            prevSynthPhase.fill(0f)
            prevMag.fill(0f)
            avgFlux = 0f
            synthOverlap.fill(0f)
            // Pre-pad 1 sample of zero for 4-point Catmull-Rom tap (i - 1)
            stretchedBuf[0] = 0f
            stretchedSize = 1
            resamplePos = 1.0
            outSize = 0
        }

        fun resetAll() {
            resetProcessingState()
            bypassHistory.fill(0f)
            bypassHistCount = 0
        }

        fun appendInput(sample: Float) {
            if (inSize >= inBuf.size) {
                inBuf = inBuf.copyOf(inBuf.size * 2)
            }
            inBuf[inSize++] = sample
        }

        fun appendStretched(sample: Float) {
            if (stretchedSize >= stretchedBuf.size) {
                stretchedBuf = stretchedBuf.copyOf(stretchedBuf.size * 2)
            }
            stretchedBuf[stretchedSize++] = sample
        }

        fun appendOut(sample: Float) {
            if (outSize >= outBuf.size) {
                outBuf = outBuf.copyOf(outBuf.size * 2)
            }
            outBuf[outSize++] = sample
        }

        fun recordBypassSample(sample: Float) {
            if (bypassHistCount < HISTORY_KEEP) {
                bypassHistory[bypassHistCount++] = sample
            } else {
                System.arraycopy(bypassHistory, 1, bypassHistory, 0, HISTORY_KEEP - 1)
                bypassHistory[HISTORY_KEEP - 1] = sample
            }
        }
    }

    private var channelStates: Array<ChannelState> = Array(2) { ChannelState() }

    fun setPitchFactor(factor: Float) {
        desiredPitchFactor = factor.coerceIn(0.5f, 2.0f)
    }

    fun getPitchFactor(): Float = desiredPitchFactor

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        configuredEncoding = inputAudioFormat.encoding
        configuredChannels = inputAudioFormat.channelCount.coerceIn(1, 8)
        if (channelStates.size != configuredChannels) {
            channelStates = Array(configuredChannels) { ChannelState() }
        }
        for (state in channelStates) {
            state.resetAll()
        }
        wasPitchActive = false
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return inputAudioFormat != AudioProcessor.AudioFormat.NOT_SET
    }

    override fun onFlush() {
        for (state in channelStates) {
            state.resetAll()
        }
        wasPitchActive = false
    }

    override fun onReset() {
        for (state in channelStates) {
            state.resetAll()
        }
        wasPitchActive = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val pitchFactor = desiredPitchFactor
        val isBypass = abs(pitchFactor - 1.0f) < BYPASS_EPS

        if (isBypass) {
            if (wasPitchActive) {
                // Smoothly clear phase vocoder state when returning to 0 semitones
                for (state in channelStates) {
                    state.resetAll()
                }
                wasPitchActive = false
            }

            // Fast copy bypass + keep rolling bypass history for click-free activation
            val outBuffer = replaceOutputBuffer(remaining)
            val dup = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            recordBypassBuffer(dup)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        if (!wasPitchActive) {
            for (state in channelStates) {
                state.resetProcessingState()
                // Seed the FFT input buffer with recent audio so pitch activation has zero dropout
                val keepCount = state.bypassHistCount.coerceAtMost(FFT_SIZE - SYNTH_HOP)
                val startOffset = state.bypassHistCount - keepCount
                for (i in 0 until keepCount) {
                    state.appendInput(state.bypassHistory[startOffset + i])
                }
            }
            wasPitchActive = true
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val chCount = configuredChannels

        when (configuredEncoding) {
            C.ENCODING_PCM_16BIT -> {
                val frames = remaining / (2 * chCount)
                for (f in 0 until frames) {
                    for (ch in 0 until chCount) {
                        val s = inputBuffer.short.toFloat() / 32768.0f
                        channelStates[ch].appendInput(s)
                    }
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val frames = remaining / (4 * chCount)
                for (f in 0 until frames) {
                    for (ch in 0 until chCount) {
                        channelStates[ch].appendInput(inputBuffer.float)
                    }
                }
            }
        }

        processChannelsAndEmit(pitchFactor)
    }

    override fun onQueueEndOfStream() {
        if (!wasPitchActive) return
        val pitchFactor = desiredPitchFactor
        if (abs(pitchFactor - 1.0f) < BYPASS_EPS) return

        // Flush remaining buffered audio tail cleanly with zero-padding
        for (ch in 0 until configuredChannels) {
            val state = channelStates[ch]
            repeat(FFT_SIZE) {
                state.appendInput(0f)
            }
        }
        processChannelsAndEmit(pitchFactor)
    }

    private fun recordBypassBuffer(buf: ByteBuffer) {
        val chCount = configuredChannels
        when (configuredEncoding) {
            C.ENCODING_PCM_16BIT -> {
                val frames = buf.remaining() / (2 * chCount)
                val skip = (frames - HISTORY_KEEP).coerceAtLeast(0)
                if (skip > 0) {
                    buf.position(buf.position() + skip * 2 * chCount)
                }
                val toRead = frames - skip
                for (f in 0 until toRead) {
                    for (ch in 0 until chCount) {
                        channelStates[ch].recordBypassSample(buf.short.toFloat() / 32768.0f)
                    }
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val frames = buf.remaining() / (4 * chCount)
                val skip = (frames - HISTORY_KEEP).coerceAtLeast(0)
                if (skip > 0) {
                    buf.position(buf.position() + skip * 4 * chCount)
                }
                val toRead = frames - skip
                for (f in 0 until toRead) {
                    for (ch in 0 until chCount) {
                        channelStates[ch].recordBypassSample(buf.float)
                    }
                }
            }
        }
    }

    private fun processChannelsAndEmit(pitchFactor: Float) {
        val chCount = configuredChannels
        for (ch in 0 until chCount) {
            processSingleChannel(channelStates[ch], pitchFactor.toDouble())
        }

        var minFrames = Int.MAX_VALUE
        for (ch in 0 until chCount) {
            val avail = channelStates[ch].outSize
            if (avail < minFrames) minFrames = avail
        }
        if (minFrames <= 0 || minFrames == Int.MAX_VALUE) {
            val emptyBuf = replaceOutputBuffer(0)
            emptyBuf.flip()
            return
        }

        val bytesPerSample = if (configuredEncoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val outBuffer = replaceOutputBuffer(minFrames * chCount * bytesPerSample)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        if (configuredEncoding == C.ENCODING_PCM_FLOAT) {
            for (f in 0 until minFrames) {
                for (ch in 0 until chCount) {
                    outBuffer.putFloat(softLimit(channelStates[ch].outBuf[f]))
                }
            }
        } else {
            for (f in 0 until minFrames) {
                for (ch in 0 until chCount) {
                    val sample = softLimit(channelStates[ch].outBuf[f])
                    val pcm = (sample * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
                    outBuffer.putShort(pcm)
                }
            }
        }

        for (ch in 0 until chCount) {
            val state = channelStates[ch]
            val leftover = state.outSize - minFrames
            if (leftover > 0) {
                System.arraycopy(state.outBuf, minFrames, state.outBuf, 0, leftover)
            }
            state.outSize = leftover
        }

        outBuffer.flip()
    }

    private fun processSingleChannel(state: ChannelState, pitchFactor: Double) {
        val analysisHop = SYNTH_HOP.toDouble() / pitchFactor

        // Stage A: STFT Phase Vocoder (time-scale by pitchFactor with fixed synthesis hop)
        while (true) {
            val frameStart = state.analysisPos.toInt()
            if (frameStart + FFT_SIZE > state.inSize) break

            val actualHa = if (state.hasPrevFrame) {
                (frameStart - state.prevFrameStart).coerceAtLeast(1)
            } else {
                SYNTH_HOP
            }

            // Copy & apply analysis Hann window
            val inArr = state.inBuf
            for (n in 0 until FFT_SIZE) {
                fftRe[n] = inArr[frameStart + n] * window[n]
                fftIm[n] = 0f
            }

            fft(fftRe, fftIm, inverse = false)

            var magSum = 0f
            var flux = 0f
            for (k in 0..HALF_FFT) {
                val r = fftRe[k]
                val im = fftIm[k]
                val m = hypot(r.toDouble(), im.toDouble()).toFloat()
                mag[k] = m
                phase[k] = atan2(im.toDouble(), r.toDouble()).toFloat()
                magSum += m
                val diff = m - state.prevMag[k]
                if (diff > 0f) flux += diff
                state.prevMag[k] = m
            }

            val isTransient = if (state.hasPrevFrame && magSum > 1e-3f && state.avgFlux > 1e-4f) {
                flux > 3.2f * state.avgFlux
            } else {
                false
            }
            state.avgFlux = if (!state.hasPrevFrame) flux else (0.85f * state.avgFlux + 0.15f * flux)

            if (!state.hasPrevFrame || isTransient) {
                for (k in 0..HALF_FFT) {
                    synthPhase[k] = phase[k]
                    state.prevPhase[k] = phase[k]
                    state.prevSynthPhase[k] = phase[k]
                }
            } else {
                // Laroche & Dolson Identity Phase Locking:
                // Only spectral peaks accumulate phase freely; neighboring bins lock rigidly to peaks.
                var peakCount = 0
                for (k in 1 until HALF_FFT) {
                    if (mag[k] >= mag[k - 1] && mag[k] > mag[k + 1]) {
                        peakBins[peakCount++] = k
                    }
                }

                if (peakCount == 0) {
                    for (k in 0..HALF_FFT) {
                        val expected = expectedDeltaPerSample[k] * actualHa
                        val dev = princArg(phase[k] - state.prevPhase[k] - expected)
                        val trueFreq = expectedDeltaPerSample[k] + dev / actualHa
                        val nextSynth = princArg(state.prevSynthPhase[k] + SYNTH_HOP * trueFreq)
                        synthPhase[k] = nextSynth
                        state.prevPhase[k] = phase[k]
                        state.prevSynthPhase[k] = nextSynth
                    }
                } else {
                    for (pIdx in 0 until peakCount) {
                        val p = peakBins[pIdx]
                        val expected = expectedDeltaPerSample[p] * actualHa
                        val dev = princArg(phase[p] - state.prevPhase[p] - expected)
                        val trueFreq = expectedDeltaPerSample[p] + dev / actualHa
                        val newPeakSynth = princArg(state.prevSynthPhase[p] + SYNTH_HOP * trueFreq)
                        val rotation = newPeakSynth - phase[p]

                        val regionStart = if (pIdx == 0) 0 else (peakBins[pIdx - 1] + p) / 2 + 1
                        val regionEnd = if (pIdx == peakCount - 1) HALF_FFT else (p + peakBins[pIdx + 1]) / 2
                        for (k in regionStart..regionEnd) {
                            val locked = princArg(phase[k] + rotation)
                            synthPhase[k] = locked
                            state.prevPhase[k] = phase[k]
                            state.prevSynthPhase[k] = locked
                        }
                    }
                }
            }

            // Reconstruct Hermitian symmetric spectrum
            fftRe[0] = mag[0] * cos(synthPhase[0].toDouble()).toFloat()
            fftIm[0] = 0f
            for (k in 1 until HALF_FFT) {
                val m = mag[k]
                val sp = synthPhase[k].toDouble()
                val re = (m * cos(sp)).toFloat()
                val im = (m * sin(sp)).toFloat()
                fftRe[k] = re
                fftIm[k] = im
                fftRe[FFT_SIZE - k] = re
                fftIm[FFT_SIZE - k] = -im
            }
            fftRe[HALF_FFT] = mag[HALF_FFT] * cos(synthPhase[HALF_FFT].toDouble()).toFloat()
            fftIm[HALF_FFT] = 0f

            fft(fftRe, fftIm, inverse = true)

            // Overlap-add synthesis with unity COLA periodic Hann window
            val ov = state.synthOverlap
            for (n in 0 until FFT_SIZE) {
                ov[n] += (fftRe[n] * INV_FFT_SIZE) * (window[n] / COLA_NORM)
            }

            for (n in 0 until SYNTH_HOP) {
                state.appendStretched(ov[n])
            }
            System.arraycopy(ov, SYNTH_HOP, ov, 0, FFT_SIZE - SYNTH_HOP)
            ov.fill(0f, FFT_SIZE - SYNTH_HOP, FFT_SIZE)

            state.prevFrameStart = frameStart
            state.hasPrevFrame = true
            state.analysisPos += analysisHop
        }

        // Compact input buffer periodically
        if (state.analysisPos >= COMPACT_THRESHOLD) {
            val drop = state.analysisPos.toInt()
            val remain = state.inSize - drop
            if (remain > 0) {
                System.arraycopy(state.inBuf, drop, state.inBuf, 0, remain)
            }
            state.inSize = remain.coerceAtLeast(0)
            state.analysisPos -= drop
            state.prevFrameStart -= drop
        }

        // Stage B: 4-point Catmull-Rom Cubic Resampler back to original 1.0x tempo
        val sBuf = state.stretchedBuf
        while (true) {
            val idx = state.resamplePos.toInt()
            if (idx < 1 || idx + 2 >= state.stretchedSize) break

            val f = (state.resamplePos - idx).toFloat()
            val y0 = sBuf[idx - 1]
            val y1 = sBuf[idx]
            val y2 = sBuf[idx + 1]
            val y3 = sBuf[idx + 2]

            val c0 = y1
            val c1 = 0.5f * (y2 - y0)
            val c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3
            val c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2)
            val sample = ((c3 * f + c2) * f + c1) * f + c0

            state.appendOut(sample)
            state.resamplePos += pitchFactor
        }

        // Compact stretched buffer periodically while preserving the idx - 1 cubic tap
        if (state.resamplePos >= COMPACT_THRESHOLD) {
            val drop = state.resamplePos.toInt() - 1
            val remain = state.stretchedSize - drop
            if (remain > 0) {
                System.arraycopy(state.stretchedBuf, drop, state.stretchedBuf, 0, remain)
            }
            state.stretchedSize = remain.coerceAtLeast(0)
            state.resamplePos -= drop
        }
    }

    private fun fft(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until FFT_SIZE) {
            val j = bitRev[i]
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var len = 2
        while (len <= FFT_SIZE) {
            val halfLen = len ushr 1
            val step = FFT_SIZE / len
            for (i in 0 until FFT_SIZE step len) {
                var twIdx = 0
                for (j in 0 until halfLen) {
                    val wr = twiddleCos[twIdx]
                    val wi = if (inverse) -twiddleSin[twIdx] else twiddleSin[twIdx]
                    val k = i + j
                    val m = k + halfLen
                    val tr = wr * re[m] - wi * im[m]
                    val ti = wr * im[m] + wi * re[m]
                    re[m] = re[k] - tr
                    im[m] = im[k] - ti
                    re[k] += tr
                    im[k] += ti
                    twIdx += step
                }
            }
            len = len shl 1
        }
    }

    private inline fun princArg(angle: Float): Float {
        var a = angle % TWO_PI
        if (a > PI.toFloat()) a -= TWO_PI
        else if (a <= -PI.toFloat()) a += TWO_PI
        return a
    }

    private inline fun softLimit(x: Float): Float {
        if (!x.isFinite()) return 0f
        val ax = abs(x)
        if (ax <= 0.92f) return x
        val excess = (ax - 0.92f) / 0.075f
        val compressed = 0.92f + 0.075f * tanh(excess.toDouble()).toFloat()
        return if (x >= 0f) compressed else -compressed
    }
}
