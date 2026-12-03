package com.kiffly.music.player

import com.kiffly.music.data.remote.dto.SeparationJobDto
import com.kiffly.music.data.remote.dto.StemResultDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class MvsepModelOption(
    val id: String,
    val category: String,
    val name: String,
    val sepType: Int,
    val opt1: Int? = null,
    val opt2: Int? = null,
    val desc: String
)

object MvsepClient {

    private const val BASE_URL = "https://mvsep.com/api"
    const val TOKEN_HELP_URL = "https://mvsep.com/user-api"

    const val CAT_MUSIC_VOCALS = "1. Music and vocals"
    const val CAT_KEEP_BACKING = "2. Keep backing vocals"
    const val CAT_EXTRACT_BACKING = "3. Extract backing vocals"
    const val CAT_BASS = "4. Bass"
    const val CAT_DRUMS = "5. Drums"
    const val CAT_GUITAR = "6. Guitar"
    const val CAT_SAXOPHONE = "7. Saxophone"
    const val CAT_SPLITTER = "8. Splitter (Multi-stem)"
    const val CAT_DEECHO = "9. De-echo / De-reverb"
    const val CAT_DECROWD = "10. De-crowd"
    const val CAT_RESTORATION = "11. Restoration (Denoise & Enhance)"
    const val CAT_OTHER_MF = "12. Other (Male / Female Vocals)"

    val CATEGORIES: List<String> = listOf(
        CAT_MUSIC_VOCALS,
        CAT_KEEP_BACKING,
        CAT_EXTRACT_BACKING,
        CAT_BASS,
        CAT_DRUMS,
        CAT_GUITAR,
        CAT_SAXOPHONE,
        CAT_SPLITTER,
        CAT_DEECHO,
        CAT_DECROWD,
        CAT_RESTORATION,
        CAT_OTHER_MF
    )

    // Lengkap 12 Kategori & 37 Model SOTA sesuai modul VocalRemover (.ppk)
    val MODELS: List<MvsepModelOption> = listOf(
        // 1: Music and vocals (4 models)
        MvsepModelOption("mel_roformer_deux", CAT_MUSIC_VOCALS, "Mel-Roformer deux (becruily)", 48, 11, 2, "Model terbaik untuk memisahkan vokal dan musik"),
        MvsepModelOption("bs_roformer_hyperace", CAT_MUSIC_VOCALS, "BS-Roformer HyperACE (unwa)", 40, 142, 2, "Lebih jernih dan minim keruh (Less muddy)"),
        MvsepModelOption("mdx23c", CAT_MUSIC_VOCALS, "MDX23C", 25, null, null, "Pemisahan cepat dan seimbang"),
        MvsepModelOption("bs_polarformer", CAT_MUSIC_VOCALS, "BS PolarFormer", 123, null, null, "Arsitektur baru untuk audio panjang"),

        // 2: Keep backing vocals (3 models)
        MvsepModelOption("bs_kar_anvuew", CAT_KEEP_BACKING, "BS-RoFormer Kar (anvuew)", 49, 7, 0, "Mempertahankan vokal latar dengan bersih"),
        MvsepModelOption("bs_kar_frazer", CAT_KEEP_BACKING, "BS-RoFormer Kar (frazer & becruily)", 49, 5, 0, "Pemisahan vokal karaoke profesional"),
        MvsepModelOption("mel_kar_becruily", CAT_KEEP_BACKING, "Mel-RoFormer Kar by becruily", 49, 1, 0, "Menjaga harmoni dan vokal latar"),

        // 3: Extract backing vocals (2 models)
        MvsepModelOption("mel_lead_back", CAT_EXTRACT_BACKING, "Mel-RoFormer Lead/Back", 49, 0, 1, "Memisahkan vokal utama, vokal latar, dan musik"),
        MvsepModelOption("phantom_center", CAT_EXTRACT_BACKING, "Phantom Center (BS-RoFormer)", 55, 1, null, "Pemisahan vokal tengah dan stereo samping"),

        // 4: Bass (1 model)
        MvsepModelOption("bs_bass", CAT_BASS, "BS-RoFormer", 41, 0, 0, "Isolasi nada bass instrumen"),

        // 5: Drums (1 model)
        MvsepModelOption("mel_drums", CAT_DRUMS, "Mel-RoFormer", 44, 1, 0, "Isolasi seluruh perangkat drum dan perkusi"),

        // 6: Guitar (8 models)
        MvsepModelOption("guitar_bs_sw", CAT_GUITAR, "BS Roformer SW", 31, 7, null, "Kualitas separasi gitar terbaik"),
        MvsepModelOption("guitar_mel_2024", CAT_GUITAR, "Mel-RoFormer (2024.06)", 31, 3, null, "Model gitar akustik dan elektrik"),
        MvsepModelOption("guitar_ensemble", CAT_GUITAR, "Ensemble (BS + Mel Roformer)", 31, 6, null, "Kombinasi seimbang untuk semua genre"),
        MvsepModelOption("guitar_bs_viperx", CAT_GUITAR, "BS-Roformer (viperx)", 31, 5, null, "Isolasi gitar (edisi viperx)"),
        MvsepModelOption("guitar_mel_acoustic", CAT_GUITAR, "Mel-RoFormer (Acoustic) β", 66, null, 0, "Gitar akustik langsung dari musik"),
        MvsepModelOption("guitar_electric", CAT_GUITAR, "Electric Guitar (Mel-Roformer)", 81, null, 0, "Isolasi gitar elektrik"),
        MvsepModelOption("guitar_lead_rhythm", CAT_GUITAR, "Lead & Rhythm Guitar (Two-stage)", 101, 0, null, "Memecah lead dan rhythm gitar"),
        MvsepModelOption("guitar_pedal_steel", CAT_GUITAR, "Pedal Steel Guitar", 124, null, null, "Isolasi pedal steel dan slide gitar"),

        // 7: Saxophone (2 models)
        MvsepModelOption("sax_bs", CAT_SAXOPHONE, "BS-RoFormer", 61, 3, null, "Isolasi saksofon akurasi tinggi"),
        MvsepModelOption("sax_melband", CAT_SAXOPHONE, "MelBand Roformer", 61, 1, null, "Model saksofon alternatif"),

        // 8: Splitter (Multi-stem) (3 models)
        MvsepModelOption("split_demucs4", CAT_SPLITTER, "Demucs4 HT (4 stems)", 20, 0, null, "4 trek: vokal, drum, bass, lainnya"),
        MvsepModelOption("split_bs_sw_6", CAT_SPLITTER, "BS-Roformer SW (6 stems)", 63, null, null, "6 trek: vokal, bass, drum, gitar, piano, lainnya"),
        MvsepModelOption("split_drumsep", CAT_SPLITTER, "DrumSep (6 stems)", 37, 7, 0, "6 bagian drum: kick, snare, cymbal, tom, hihat, crash"),

        // 9: De-echo / De-reverb (3 models)
        MvsepModelOption("dereverb_stereo", CAT_DEECHO, "DeReverb stereo (BS-Roformer)", 22, 7, 1, "Menghilangkan reverb dan gema stereo"),
        MvsepModelOption("dereverb_room", CAT_DEECHO, "DeReverb room (BS-Roformer)", 22, 6, 1, "Menghilangkan pantulan ruangan (dry vocal)"),
        MvsepModelOption("dereverb_mel", CAT_DEECHO, "Reverb removal (Mel-Roformer)", 22, 5, 1, "Pembersih reverb vokal halus"),

        // 10: De-crowd (2 models)
        MvsepModelOption("decrowd_bs", CAT_DECROWD, "BS-Roformer", 34, 2, null, "Menghilangkan suara penonton dan kerumunan"),
        MvsepModelOption("decrowd_mel", CAT_DECROWD, "Mel-Roformer", 34, 0, null, "Pembersih suara penonton live alternatif"),

        // 11: Restoration (Denoise & Enhance) (3 models)
        MvsepModelOption("restore_denoise", CAT_RESTORATION, "DeNoise (aufr33 & gabox)", 47, 0, null, "Membersihkan desis kaset dan derau latar"),
        MvsepModelOption("restore_apollo", CAT_RESTORATION, "Apollo Audio Enhancer", 51, 3, 0, "Penjernih frekuensi MP3 dan bitrate rendah"),
        MvsepModelOption("restore_audiosr", CAT_RESTORATION, "AudioSR (Super Resolution)", 59, 0, null, "Meningkatkan resolusi audio ke 48 kHz"),

        // 12: Other (Male / Female Vocals) (5 models)
        MvsepModelOption("mf_mel_2025", CAT_OTHER_MF, "Mel-RoFormer (2025.01) (Beta Version)", 57, 2, 1, "Model terbaik pemisah vokal pria dan wanita (Beta)"),
        MvsepModelOption("mf_mel_acapella", CAT_OTHER_MF, "Mel-RoFormer (2025.01) (Acapella only) (Beta)", 57, 2, 0, "Pemisahan langsung untuk trek acapella (tanpa musik)"),
        MvsepModelOption("mf_scnet_xl", CAT_OTHER_MF, "SCNet XL (Beta Version)", 57, 1, 1, "Model SCNet XL untuk pemisahan vokal pria dan wanita"),
        MvsepModelOption("mf_bs_aufr33", CAT_OTHER_MF, "BS-RoFormer by aufr33 (Beta Version)", 57, 3, 1, "Model BS-Roformer racikan aufr33 (Beta)"),
        MvsepModelOption("mf_bs_sucial", CAT_OTHER_MF, "BS-RoFormer by Sucial (Beta Version)", 57, 0, 1, "Model BS-Roformer racikan Sucial (Beta)")
    )

    fun modelsForCategory(category: String): List<MvsepModelOption> {
        return MODELS.filter { it.category == category }.ifEmpty { MODELS }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    suspend fun separate(
        token: String,
        audioFile: File,
        songTitle: String,
        model: MvsepModelOption,
        outputFormatCode: String = "0", // "0" = MP3 320 kbps, "1" = WAV
        onProgress: (step: String, progress: Float) -> Unit,
        onHashCreated: (String) -> Unit
    ): Result<SeparationJobDto> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) {
            return@withContext Result.failure(
                Exception("API Token MVSEP belum tersedia.")
            )
        }
        if (!audioFile.exists() || audioFile.length() <= 1024L) {
            return@withContext Result.failure(Exception("File audio tidak ditemukan untuk diunggah."))
        }

        try {
            var jobHash: String? = null
            var createErr: String? = null

            for (attempt in 1..15) {
                onProgress("Mengunggah ke MVSEP (${model.name})...", 20f)
                val bodyBuilder = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("api_token", cleanToken)
                    .addFormDataPart("sep_type", model.sepType.toString())
                    .addFormDataPart("output_format", outputFormatCode)
                    .addFormDataPart("is_demo", "0")

                if (model.opt1 != null) {
                    bodyBuilder.addFormDataPart("add_opt1", model.opt1.toString())
                }
                if (model.opt2 != null) {
                    bodyBuilder.addFormDataPart("add_opt2", model.opt2.toString())
                }

                val safeUploadName = audioFile.name.replace("\"", "_")
                bodyBuilder.addFormDataPart(
                    "audiofile",
                    safeUploadName,
                    audioFile.asRequestBody("application/octet-stream".toMediaTypeOrNull())
                )

                val req = Request.Builder()
                    .url("$BASE_URL/separation/create")
                    .post(bodyBuilder.build())
                    .header("User-Agent", "Mozilla/5.0")
                    .build()

                val (code, respText) = client.newCall(req).execute().use { resp ->
                    resp.code to (resp.body?.string().orEmpty())
                }

                if (code >= 400) {
                    if (respText.contains("unprocessed file in queue", ignoreCase = true) && attempt < 15) {
                        onProgress("Antrean MVSEP masih penuh, mencoba ulang...", 22f)
                        delay(5000L)
                        continue
                    }
                    createErr = extractMvsepError(respText, code)
                    break
                }

                val json = runCatching { JSONObject(respText) }.getOrNull()
                val hash = json?.optJSONObject("data")?.optString("hash", "")?.takeIf { it.isNotBlank() }
                if (json?.optBoolean("success", false) == true && hash != null) {
                    jobHash = hash
                    onHashCreated(hash)
                    break
                } else {
                    createErr = extractMvsepError(respText, code)
                    break
                }
            }

            val hash = jobHash ?: return@withContext Result.failure(
                Exception(createErr ?: "Gagal membuat tugas pemisahan di MVSEP.")
            )

            onProgress("Unggahan selesai. Menunggu antrean GPU MVSEP...", 35f)

            val encodedToken = URLEncoder.encode(cleanToken, "UTF-8")
            val encodedHash = URLEncoder.encode(hash, "UTF-8")

            for (poll in 1..180) {
                delay(4500L)
                val pollReq = Request.Builder()
                    .url("$BASE_URL/separation/get?api_token=$encodedToken&hash=$encodedHash")
                    .get()
                    .header("User-Agent", "Mozilla/5.0")
                    .build()

                val pollBody = client.newCall(pollReq).execute().use { resp ->
                    resp.body?.string().orEmpty()
                }
                val json = runCatching { JSONObject(pollBody) }.getOrNull() ?: continue
                val status = json.optString("status", "").lowercase()
                val data = json.optJSONObject("data")

                when (status) {
                    "failed" -> {
                        val msg = data?.optString("message", "")?.takeIf { it.isNotBlank() }
                            ?: "Pemisahan gagal di server MVSEP."
                        return@withContext Result.failure(Exception(msg))
                    }
                    "done" -> {
                        val filesArr = data?.optJSONArray("files")
                        if (filesArr == null || filesArr.length() == 0) {
                            return@withContext Result.failure(Exception("MVSEP selesai tetapi tidak ada file hasil."))
                        }
                        val ext = if (outputFormatCode == "1") "wav" else "mp3"
                        val stems = buildList {
                            for (i in 0 until filesArr.length()) {
                                val item = filesArr.optJSONObject(i) ?: continue
                                val url = item.optString("link", "").ifBlank { item.optString("url", "") }
                                if (url.isBlank()) continue
                                val rawType = item.optString("type", "")
                                    .ifBlank { item.optString("download", "") }
                                val label = mapCleanStemLabelId(rawType, model)
                                val safePrefix = songTitle.replace(Regex("[\\\\/*?:\"<>|\\s]+"), "_").take(40)
                                val safeStem = label.replace(Regex("[^a-zA-Z0-9_-]+"), "_").trim('_')
                                val size = item.optLong("size", 0L)
                                add(
                                    StemResultDto(
                                        id = "${i}_$safeStem",
                                        label = label,
                                        filename = "${safePrefix}_${safeStem}.$ext",
                                        sizeBytes = size,
                                        url = url
                                    )
                                )
                            }
                        }
                        if (stems.isEmpty()) {
                            return@withContext Result.failure(Exception("Link unduhan hasil tidak tersedia."))
                        }
                        return@withContext Result.success(
                            SeparationJobDto(
                                jobId = hash,
                                title = songTitle,
                                engineRequested = "mvsep",
                                engineUsed = "MVSEP • ${model.name}",
                                mode = model.category,
                                status = "completed",
                                progress = 100f,
                                step = "Pemisahan audio selesai!",
                                stems = stems
                            )
                        )
                    }
                    "waiting" -> {
                        val order = data?.opt("current_order")?.toString()?.takeIf { it != "null" && it.isNotBlank() }
                        val orderText = if (order != null) "Antrean ke-$order" else "Menunggu giliran"
                        onProgress("Di server MVSEP: $orderText...", 45f)
                    }
                    "processing" -> {
                        val pct = (55f + (poll * 0.4f)).coerceAtMost(88f)
                        onProgress("AI MVSEP sedang memisahkan audio di GPU...", pct)
                    }
                    else -> {
                        onProgress("Tahap $status di server MVSEP...", 90f)
                    }
                }
            }

            Result.failure(Exception("Waktu tunggu server MVSEP habis. Coba lagi beberapa saat lagi."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(Exception(e.localizedMessage ?: "Gagal terhubung ke server MVSEP."))
        }
    }

    suspend fun cancelJob(token: String, hash: String) = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank() || hash.isBlank()) return@withContext
        runCatching {
            val form = FormBody.Builder()
                .add("api_token", cleanToken)
                .add("hash", hash)
                .build()
            val req = Request.Builder()
                .url("$BASE_URL/separation/cancel")
                .post(form)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().close()
        }
    }

    private fun extractMvsepError(body: String, httpCode: Int): String {
        val json = runCatching { JSONObject(body) }.getOrNull()
        val msg = json?.optString("message")?.takeIf { it.isNotBlank() }
            ?: json?.optJSONObject("data")?.optString("message")?.takeIf { it.isNotBlank() }
        return msg ?: "Server MVSEP mengembalikan HTTP $httpCode"
    }

    private fun mapCleanStemLabelId(rawType: String, model: MvsepModelOption): String {
        val s = rawType.lowercase().trim()
        val cat = model.category.lowercase()
        return when {
            s.contains("noreverb") || s.contains("no-reverb") -> "De-reverbed (Dry)"
            s.contains("reverb") && !s.contains("no") -> "Reverb only"
            s.contains("crowd") -> "Crowd Noise"
            s.contains("dry") || s.contains("restored") || s.contains("clean") -> "Restored"
            s.contains("noise") -> "Noise removed"
            s.contains("center") -> "Center (Phantom)"
            s.contains("wide") || s.contains("sides") -> "Sides (Stereo)"
            s.contains("kick") -> "Kick"
            s.contains("snare") -> "Snare"
            s.contains("cymbal") -> "Cymbals"
            s.contains("tom") -> "Toms"
            s.contains("hi-hat") || s.contains("hh") -> "Hi-Hat"
            s.contains("ride") -> "Ride"
            s.contains("crash") -> "Crash"
            s.contains("acoustic") && s.contains("guitar") -> "Acoustic Guitar"
            s.contains("electric") && s.contains("guitar") -> "Electric Guitar"
            s.contains("pedal") || s.contains("steel") -> "Pedal Steel Guitar"
            s.contains("lead") && s.contains("guitar") -> "Lead Guitar"
            s.contains("rhythm") && s.contains("guitar") -> "Rhythm Guitar"
            s.contains("all") && s.contains("guitar") -> "All Guitar"
            s.contains("no") && s.contains("guitar") -> "Instrumental (no Guitar)"
            s.contains("guitar") -> "Guitar"
            s.contains("piano") -> "Piano"
            s.contains("string") -> "Strings"
            s.contains("sax") -> "Saxophone"
            s.contains("bass") -> "Bass"
            s.contains("drum") -> "Drums"
            s.contains("female") -> "Vokal Wanita (Female)"
            s.contains("male") -> "Vokal Pria (Male)"
            s.contains("back") && (s.contains("instrum") || s.contains("music") || s.contains("+") || s.contains("track")) -> "Musik + Backing Vocal"
            s.contains("lead") -> "Vokal Utama (Lead)"
            s.contains("back") -> "Vokal Latar (Backing)"
            s.contains("only") && s.contains("instrum") -> "Instrumental only"
            s.contains("vocal") -> "Vokal Saja (Acapella)"
            s.contains("other") || s.contains("instrum") || s.contains("music") -> when {
                cat.contains("keep backing") -> "Musik + Backing Vocal"
                cat.contains("extract backing") -> "Instrumental only"
                cat.contains("bass") -> "Instrumental (no Bass)"
                cat.contains("drum") -> "Instrumental (no Drums)"
                cat.contains("guitar") -> "Instrumental (no Guitar)"
                cat.contains("sax") -> "Instrumental (no Saxophone)"
                cat.contains("de-crowd") -> "Clean (no Crowd)"
                else -> "Musik Saja (Instrumental)"
            }
            rawType.isNotBlank() -> rawType
            else -> "Hasil Audio"
        }
    }
}
