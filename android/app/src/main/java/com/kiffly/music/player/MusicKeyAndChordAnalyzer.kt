package com.kiffly.music.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.ensureActive
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class DetectedChord(
    val root: Int, // 0..11 (C..B), -1 = silence / no chord
    val isMinor: Boolean
)

data class SongHarmonicAnalysis(
    val originalKeyRoot: Int, // 0..11
    val isMinor: Boolean,
    val stepMs: Long,
    val chords: List<DetectedChord>
) {
    fun chordAt(positionMs: Long): DetectedChord? {
        if (chords.isEmpty() || positionMs < 0L) return null
        val idx = (positionMs / stepMs).toInt().coerceIn(0, chords.lastIndex)
        val c = chords[idx]
        return if (c.root in 0..11) c else null
    }
}

/**
 * High-precision musical key & chord analyzer using:
 * - 4096-point Radix-2 FFT (~2.7 Hz resolution at 11kHz) with parabolic sub-bin interpolation
 * - Automatic A=440Hz detuning estimation & compensation
 * - Separate Bass (55-220Hz) and Harmonic (75-2200Hz) Pitch Class Profiles (HPCP)
 * - Per-frame L2 normalization + edge/cadence emphasis
 * - Mean-centered Pearson correlation against Temperley + Krumhansl-Schmuckler key profiles
 */
object MusicKeyAndChordAnalyzer {

    private const val TAG = "HarmonyAnalyzer"
    private const val STEP_MS = 500L
    private const val FFT_SIZE = 4096
    private const val MAX_FRAMES = 960 // up to 8 minutes at 500ms step

    private val NOTE_NAMES = arrayOf(
        "C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"
    )

    // Temperley (2007) Rock/Pop + Krumhansl-Schmuckler blended key profiles
    private val MAJOR_PROFILE = doubleArrayOf(
        5.50, 2.10, 3.50, 2.15, 4.45, 4.05, 2.25, 4.85, 2.20, 3.60, 1.90, 3.45
    )
    private val MINOR_PROFILE = doubleArrayOf(
        5.50, 2.30, 3.50, 4.90, 2.30, 3.80, 2.25, 4.65, 3.70, 2.35, 2.40, 3.60
    )

    private val HANN_WINDOW = DoubleArray(FFT_SIZE) { i ->
        0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))
    }

    private data class SpectralPeak(
        val freq: Double,
        val weight: Double
    )

    fun noteName(pitchClass: Int): String {
        val norm = ((pitchClass % 12) + 12) % 12
        return NOTE_NAMES[norm]
    }

    private fun splitSemitoneShift(pitchSemitones: Float): Pair<Int, Float> {
        val snapped = ((pitchSemitones * 2f).roundToInt()) / 2f
        val whole = snapped.toInt()
        val frac = snapped - whole
        return whole to frac
    }

    private fun formatOffsetSuffix(frac: Float): String {
        return when {
            frac > 0.1f -> " (+0.5)"
            frac < -0.1f -> " (-0.5)"
            else -> ""
        }
    }

    fun formatTransposedKey(analysis: SongHarmonicAnalysis, pitchSemitones: Float): String {
        val (wholeShift, frac) = splitSemitoneShift(pitchSemitones)
        val transposedRoot = ((analysis.originalKeyRoot + wholeShift) % 12 + 12) % 12
        val mode = if (analysis.isMinor) "Minor" else "Mayor"
        return "${noteName(transposedRoot)} $mode${formatOffsetSuffix(frac)}"
    }

    fun formatOriginalKey(analysis: SongHarmonicAnalysis): String {
        val mode = if (analysis.isMinor) "Minor" else "Mayor"
        return "${noteName(analysis.originalKeyRoot)} $mode"
    }

    fun formatTransposedChord(chord: DetectedChord?, pitchSemitones: Float): String {
        if (chord == null || chord.root !in 0..11) return "--"
        val (wholeShift, frac) = splitSemitoneShift(pitchSemitones)
        val transposedRoot = ((chord.root + wholeShift) % 12 + 12) % 12
        val suffix = if (chord.isMinor) "m" else ""
        return "${noteName(transposedRoot)}$suffix${formatOffsetSuffix(frac)}"
    }

    suspend fun analyzeFromUri(context: Context, uri: Uri): SongHarmonicAnalysis? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) return null

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            var channels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            // Target ~11-12 kHz for optimal bass + harmonic frequency resolution
            var downsampleStep = (sampleRate / 11025).coerceAtLeast(1)
            var effectiveRate = sampleRate.toDouble() / downsampleStep
            var samplesPerStep = ((effectiveRate * STEP_MS) / 1000.0).roundToInt().coerceAtLeast(1024)

            val ringBuffer = FloatArray(FFT_SIZE)
            var ringHead = 0
            var ringCount = 0
            var totalDownsampledSinceStep = 0
            var rawSampleCounter = 0

            val framePeaksList = ArrayList<List<SpectralPeak>>(512)
            val tuningBins = DoubleArray(50) // -0.5..+0.5 semitones in 0.02 ST buckets
            val ln2 = ln(2.0)

            val real = DoubleArray(FFT_SIZE)
            val imag = DoubleArray(FFT_SIZE)
            val magSpectrum = DoubleArray(FFT_SIZE / 2)

            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEOS = false
            var sawOutputEOS = false
            var scratch = ByteArray(32768)

            while (!sawOutputEOS && framePeaksList.size < MAX_FRAMES) {
                coroutineContext.ensureActive()

                if (!sawInputEOS) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEOS = true
                        } else {
                            val pts = extractor.sampleTime.coerceAtLeast(0L)
                            codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                        downsampleStep = (sampleRate / 11025).coerceAtLeast(1)
                        effectiveRate = sampleRate.toDouble() / downsampleStep
                        samplesPerStep = ((effectiveRate * STEP_MS) / 1000.0).roundToInt().coerceAtLeast(1024)
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            if (scratch.size < bufferInfo.size) {
                                scratch = ByteArray(bufferInfo.size)
                            }
                            outBuf.get(scratch, 0, bufferInfo.size)

                            val bytesPerFrame = channels * 2
                            val frameCount = bufferInfo.size / bytesPerFrame
                            var bytePos = 0
                            for (f in 0 until frameCount) {
                                var monoSum = 0f
                                for (c in 0 until channels) {
                                    val s = ((scratch[bytePos].toInt() and 0xFF) or (scratch[bytePos + 1].toInt() shl 8)).toShort()
                                    monoSum += s / 32768f
                                    bytePos += 2
                                }
                                if (rawSampleCounter % downsampleStep == 0) {
                                    val mono = monoSum / channels
                                    ringBuffer[ringHead] = mono
                                    ringHead = (ringHead + 1) % FFT_SIZE
                                    if (ringCount < FFT_SIZE) ringCount++

                                    totalDownsampledSinceStep++
                                    if (totalDownsampledSinceStep >= samplesPerStep && ringCount == FFT_SIZE) {
                                        totalDownsampledSinceStep = 0
                                        val peaks = extractSpectralPeaks(ringBuffer, ringHead, effectiveRate, real, imag, magSpectrum)
                                        framePeaksList.add(peaks)

                                        // Accumulate A=440Hz tuning deviation histogram from clean mid-register peaks
                                        for (pk in peaks) {
                                            if (pk.freq in 110.0..1500.0) {
                                                val midi = 69.0 + 12.0 * (ln(pk.freq / 440.0) / ln2)
                                                val dev = midi - midi.roundToInt() // -0.5..+0.5
                                                val bucket = (((dev + 0.5) * 50.0).toInt()).coerceIn(0, 49)
                                                tuningBins[bucket] += pk.weight
                                            }
                                        }

                                        if (framePeaksList.size >= MAX_FRAMES) {
                                            sawOutputEOS = true
                                            break
                                        }
                                    }
                                }
                                rawSampleCounter++
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEOS = true
                        }
                    }
                }
            }

            if (framePeaksList.isEmpty()) return null

            // Find modal tuning offset so detuned tracks map accurately onto 12 semitones
            var bestBucket = 25
            var bestBucketWeight = -1.0
            for (b in tuningBins.indices) {
                if (tuningBins[b] > bestBucketWeight) {
                    bestBucketWeight = tuningBins[b]
                    bestBucket = b
                }
            }
            val tuningOffsetSemitones = ((bestBucket + 0.5) / 50.0) - 0.5

            val frameCount = framePeaksList.size
            val chromaFrames = ArrayList<FloatArray>(frameCount)
            val globalFullChroma = DoubleArray(12)
            val globalBassChroma = DoubleArray(12)

            for (idx in 0 until frameCount) {
                val peaks = framePeaksList[idx]
                val full = FloatArray(12)
                val bass = FloatArray(12)

                for (pk in peaks) {
                    val midi = 69.0 + 12.0 * (ln(pk.freq / 440.0) / ln2) - tuningOffsetSemitones
                    val nearestMidi = midi.roundToInt()
                    val dist = abs(midi - nearestMidi)
                    if (dist <= 0.40) {
                        // Raised-cosine sharpness: full weight near exact pitch, tapers toward ±0.4 ST
                        val pitchFocus = cos(PI * (dist / 0.80)).pow(2.0)
                        val pc = ((nearestMidi % 12) + 12) % 12
                        val harmonicRegWeight = when {
                            pk.freq < 180.0 -> 1.45
                            pk.freq <= 950.0 -> 1.20
                            else -> 0.70
                        }
                        val contrib = (pk.weight * pitchFocus * harmonicRegWeight).toFloat()
                        full[pc] += contrib
                        if (pk.freq <= 220.0) {
                            bass[pc] += (pk.weight * pitchFocus).toFloat()
                        }
                    }
                }

                // Per-frame L2 normalization prevents loud chorus hits from drowning verses/intros
                val fullNorm = l2Norm(full)
                val bassNorm = l2Norm(bass)
                if (fullNorm > 0.01f) {
                    // Slight tonic cadence boost for opening/closing sections of the track
                    val posFrac = idx.toDouble() / frameCount.coerceAtLeast(1)
                    val cadenceWeight = if (posFrac < 0.12 || posFrac > 0.86) 1.35 else 1.0
                    for (pc in 0 until 12) {
                        globalFullChroma[pc] += (full[pc] / fullNorm) * cadenceWeight
                        if (bassNorm > 0.01f) {
                            globalBassChroma[pc] += (bass[pc] / bassNorm) * cadenceWeight
                        }
                    }
                }
                chromaFrames.add(full)
            }

            val (keyRoot, isMinorKey) = detectKeyAccurate(globalFullChroma, globalBassChroma)
            val chords = detectChordTimeline(chromaFrames, keyRoot, isMinorKey)
            return SongHarmonicAnalysis(
                originalKeyRoot = keyRoot,
                isMinor = isMinorKey,
                stepMs = STEP_MS,
                chords = chords
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Harmony analysis failed: ${e.message}")
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun l2Norm(vec: FloatArray): Float {
        var sumSq = 0f
        for (v in vec) sumSq += v * v
        return sqrt(sumSq)
    }

    private fun extractSpectralPeaks(
        samples: FloatArray,
        ringHead: Int,
        sampleRate: Double,
        real: DoubleArray,
        imag: DoubleArray,
        magSpectrum: DoubleArray
    ): List<SpectralPeak> {
        for (i in 0 until FFT_SIZE) {
            val idx = (ringHead + i) % FFT_SIZE
            real[i] = samples[idx] * HANN_WINDOW[i]
            imag[i] = 0.0
        }
        fft(real, imag)

        val half = FFT_SIZE / 2
        val minBin = ((55.0 * FFT_SIZE) / sampleRate).toInt().coerceAtLeast(2)
        val maxBin = ((2200.0 * FFT_SIZE) / sampleRate).toInt().coerceAtMost(half - 2)

        for (b in (minBin - 1)..(maxBin + 1)) {
            val re = real[b]
            val im = imag[b]
            magSpectrum[b] = sqrt(re * re + im * im)
        }

        val peaks = ArrayList<SpectralPeak>(48)
        for (b in minBin..maxBin) {
            val center = magSpectrum[b]
            if (center < 0.20) continue
            val left = magSpectrum[b - 1]
            val right = magSpectrum[b + 1]
            if (center > left && center >= right) {
                // Parabolic interpolation for sub-bin frequency precision
                val denom = left - 2.0 * center + right
                val delta = if (abs(denom) > 1e-9) {
                    (0.5 * (left - right) / denom).coerceIn(-0.5, 0.5)
                } else 0.0
                val exactFreq = (b + delta) * sampleRate / FFT_SIZE
                // Log-compressed amplitude reduces percussion transient bias
                val weight = ln(1.0 + 18.0 * center)
                peaks.add(SpectralPeak(exactFreq, weight))
            }
        }
        return peaks
    }

    private fun fft(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wlenRe = cos(ang)
            val wlenIm = sin(ang)
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                val half = len shr 1
                for (k in 0 until half) {
                    val uRe = real[i + k]
                    val uIm = imag[i + k]
                    val vRe = real[i + k + half] * wRe - imag[i + k + half] * wIm
                    val vIm = real[i + k + half] * wIm + imag[i + k + half] * wRe
                    real[i + k] = uRe + vRe
                    imag[i + k] = uIm + vIm
                    real[i + k + half] = uRe - vRe
                    imag[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wlenRe - wIm * wlenIm
                    wIm = wRe * wlenIm + wIm * wlenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun pearsonCorrelation(chroma: DoubleArray, profile: DoubleArray, root: Int): Double {
        var sumX = 0.0
        var sumY = 0.0
        for (i in 0 until 12) {
            sumX += chroma[(root + i) % 12]
            sumY += profile[i]
        }
        val meanX = sumX / 12.0
        val meanY = sumY / 12.0

        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for (i in 0 until 12) {
            val dx = chroma[(root + i) % 12] - meanX
            val dy = profile[i] - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        val den = sqrt(denX * denY)
        return if (den > 1e-9) num / den else 0.0
    }

    private fun detectKeyAccurate(
        globalFullChroma: DoubleArray,
        globalBassChroma: DoubleArray
    ): Pair<Int, Boolean> {
        val bassTotal = globalBassChroma.sum().coerceAtLeast(1e-6)
        val bassNorm = DoubleArray(12) { globalBassChroma[it] / bassTotal }

        var bestScore = Double.NEGATIVE_INFINITY
        var bestRoot = 0
        var bestIsMinor = false

        for (root in 0 until 12) {
            val majCorr = pearsonCorrelation(globalFullChroma, MAJOR_PROFILE, root)
            val minCorr = pearsonCorrelation(globalFullChroma, MINOR_PROFILE, root)

            // Bass root + dominant 5th anchor strongly separates relative Major vs Minor (e.g. C vs Am)
            val bassAnchor = bassNorm[root] * 1.0 + bassNorm[(root + 7) % 12] * 0.45
            val majTotal = majCorr + bassAnchor * 1.40
            val minTotal = minCorr + bassAnchor * 1.40

            if (majTotal > bestScore) {
                bestScore = majTotal
                bestRoot = root
                bestIsMinor = false
            }
            if (minTotal > bestScore) {
                bestScore = minTotal
                bestRoot = root
                bestIsMinor = true
            }
        }
        return bestRoot to bestIsMinor
    }

    private fun detectChordTimeline(
        frames: List<FloatArray>,
        keyRoot: Int,
        isMinorKey: Boolean
    ): List<DetectedChord> {
        val diatonicChords: Set<Int> = if (!isMinorKey) {
            setOf(
                ((keyRoot + 0) % 12),
                ((keyRoot + 2) % 12) + 100,
                ((keyRoot + 4) % 12) + 100,
                ((keyRoot + 5) % 12),
                ((keyRoot + 7) % 12),
                ((keyRoot + 9) % 12) + 100
            )
        } else {
            setOf(
                ((keyRoot + 0) % 12) + 100,
                ((keyRoot + 3) % 12),
                ((keyRoot + 5) % 12) + 100,
                ((keyRoot + 7) % 12) + 100,
                ((keyRoot + 7) % 12),
                ((keyRoot + 8) % 12),
                ((keyRoot + 10) % 12)
            )
        }

        val out = ArrayList<DetectedChord>(frames.size)
        for (i in frames.indices) {
            val smoothed = FloatArray(12)
            var energy = 0f
            for (pc in 0 until 12) {
                val prev = if (i > 0) frames[i - 1][pc] else frames[i][pc]
                val curr = frames[i][pc]
                val next = if (i < frames.lastIndex) frames[i + 1][pc] else frames[i][pc]
                val v = 0.25f * prev + 0.50f * curr + 0.25f * next
                smoothed[pc] = v
                energy += v
            }
            if (energy < 1.5f) {
                out.add(DetectedChord(-1, false))
                continue
            }

            var bestScore = Float.NEGATIVE_INFINITY
            var bestRoot = keyRoot
            var bestIsMinor = isMinorKey

            for (r in 0 until 12) {
                val rN = smoothed[r] / energy
                val fifthN = smoothed[(r + 7) % 12] / energy
                val majThirdN = smoothed[(r + 4) % 12] / energy
                val minThirdN = smoothed[(r + 3) % 12] / energy

                val majBonus = if (r in diatonicChords) 0.06f else 0f
                val minBonus = if ((r + 100) in diatonicChords) 0.06f else 0f

                val majScore = rN * 1.0f + majThirdN * 0.85f + fifthN * 0.85f + majBonus
                val minScore = rN * 1.0f + minThirdN * 0.85f + fifthN * 0.85f + minBonus

                if (majScore > bestScore) {
                    bestScore = majScore
                    bestRoot = r
                    bestIsMinor = false
                }
                if (minScore > bestScore) {
                    bestScore = minScore
                    bestRoot = r
                    bestIsMinor = true
                }
            }
            out.add(DetectedChord(bestRoot, bestIsMinor))
        }
        return out
    }
}
