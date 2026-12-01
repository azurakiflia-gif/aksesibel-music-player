package com.kiffly.music.player

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.LameGlobalFlags
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Parse
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.VbrMode
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/**
 * Decodes downloaded AAC/M4A or Opus/WebM audio to 16-bit PCM using Android MediaCodec
 * and encodes it cleanly to MP3 at the requested CBR bitrate (128 / 192 / 320 kbps)
 * using jump3r's pure-Java LAME core (without any javax.sound desktop dependencies).
 */
object AudioToMp3Converter {

    private const val TAG = "AudioToMp3Converter"

    private class DirectLameSession(
        sampleRate: Int,
        private val channels: Int,
        bitrateKbps: Int
    ) {
        private val lame = Lame()
        private val ga = GainAnalysis()
        private val bs = BitStream()
        private val p = Presets()
        private val qupvt = QuantizePVT()
        private val qu = Quantize()
        private val vbr = VBRTag()
        private val ver = Version()
        private val id3 = ID3Tag()
        private val rv = Reservoir()
        private val tak = Takehiro()
        private val parse = Parse()
        private val mpg = MPGLib()
        private val intf = Interface()
        private val common = Common()
        private val gfp: LameGlobalFlags

        init {
            lame.setModules(ga, bs, p, qupvt, qu, vbr, ver, id3, mpg)
            bs.setModules(ga, mpg, ver, vbr)
            id3.setModules(bs, ver)
            p.setModules(lame)
            qu.setModules(bs, rv, qupvt, tak)
            qupvt.setModules(tak, rv, lame.enc.psy)
            rv.setModules(bs)
            tak.setModules(qupvt)
            vbr.setModules(lame, bs, ver)
            parse.setModules(ver, id3, p)
            mpg.setModules(intf, common)
            intf.setModules(vbr, common)

            gfp = lame.lame_init()
            gfp.num_channels = channels.coerceIn(1, 2)
            gfp.in_samplerate = sampleRate
            gfp.out_samplerate = sampleRate
            gfp.mode = if (gfp.num_channels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO
            gfp.VBR = VbrMode.vbr_off
            gfp.brate = bitrateKbps
            gfp.quality = 5 // Balanced fast & clean quality on mobile CPUs
            id3.id3tag_init(gfp)
            gfp.write_id3tag_automatic = false
            gfp.findReplayGain = false

            val res = lame.lame_init_params(gfp)
            require(res >= 0) { "LAME init failed with code $res" }
        }

        fun encodePcm16(
            pcmBytes: ByteArray,
            length: Int,
            outStream: FileOutputStream
        ) {
            val ch = gfp.num_channels
            val frameBytes = ch * 2
            val numFrames = length / frameBytes
            if (numFrames <= 0) return

            val left = IntArray(numFrames)
            val right = IntArray(numFrames)

            var idx = 0
            if (ch == 1) {
                for (i in 0 until numFrames) {
                    val sample = ((pcmBytes[idx].toInt() and 0xFF) or (pcmBytes[idx + 1].toInt() shl 8)).toShort()
                    left[i] = sample.toInt() shl 16
                    idx += 2
                }
            } else {
                for (i in 0 until numFrames) {
                    val lSample = ((pcmBytes[idx].toInt() and 0xFF) or (pcmBytes[idx + 1].toInt() shl 8)).toShort()
                    val rSample = ((pcmBytes[idx + 2].toInt() and 0xFF) or (pcmBytes[idx + 3].toInt() shl 8)).toShort()
                    left[i] = lSample.toInt() shl 16
                    right[i] = rSample.toInt() shl 16
                    idx += 4
                }
            }

            val mp3BufSize = (1.25 * numFrames + 7200).toInt().coerceAtLeast(8192)
            val mp3Buf = ByteArray(mp3BufSize)
            val encoded = lame.lame_encode_buffer_int(gfp, left, right, numFrames, mp3Buf, 0, mp3BufSize)
            if (encoded > 0) {
                outStream.write(mp3Buf, 0, encoded)
            }
        }

        fun finish(outStream: FileOutputStream) {
            val flushBuf = ByteArray(16384)
            val flushed = lame.lame_encode_flush(gfp, flushBuf, 0, flushBuf.size)
            if (flushed > 0) {
                outStream.write(flushBuf, 0, flushed)
            }
            lame.lame_close(gfp)
        }
    }

    suspend fun convertToMp3(
        inputFile: File,
        outputMp3File: File,
        bitrateKbps: Int,
        onProgress: (Float) -> Unit = {}
    ): Boolean {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var lameSession: DirectLameSession? = null
        var fos: FileOutputStream? = null

        try {
            extractor.setDataSource(inputFile.absolutePath)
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
            if (audioTrackIndex < 0 || inputFormat == null) return false

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return false
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            } else 1L

            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            var channels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 2

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            fos = FileOutputStream(outputMp3File)
            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEOS = false
            var sawOutputEOS = false
            var lastReportedPct = -1f
            var pcmScratch = ByteArray(32768)

            while (!sawOutputEOS) {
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

                            val pct = ((pts.toDouble() / durationUs.toDouble()) * 100f).toFloat().coerceIn(0f, 99f)
                            if (pct - lastReportedPct >= 3f) {
                                lastReportedPct = pct
                                onProgress(pct)
                            }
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
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                        if (lameSession == null) {
                            lameSession = DirectLameSession(sampleRate, channels, bitrateKbps)
                        }
                    }
                    outIdx >= 0 -> {
                        if (lameSession == null) {
                            lameSession = DirectLameSession(sampleRate, channels, bitrateKbps)
                        }
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            if (pcmScratch.size < bufferInfo.size) {
                                pcmScratch = ByteArray(bufferInfo.size)
                            }
                            outBuf.get(pcmScratch, 0, bufferInfo.size)
                            lameSession.encodePcm16(pcmScratch, bufferInfo.size, fos)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEOS = true
                        }
                    }
                }
            }

            lameSession?.finish(fos)
            fos.flush()
            onProgress(100f)
            return outputMp3File.exists() && outputMp3File.length() > 8192L
        } catch (e: kotlinx.coroutines.CancellationException) {
            outputMp3File.delete()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "MP3 conversion error: ${e.message}", e)
            outputMp3File.delete()
            return false
        } finally {
            runCatching { fos?.close() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
