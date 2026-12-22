package com.kiffly.music.player

import android.content.Context
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class EqBandState(
    val index: Int,
    val label: String,
    val levelDb: Int // -12..+12 dB
)

data class EqPresetOption(
    val name: String,
    val gainsDb: List<Int>
)

/**
 * Manages Equalizer (5-band) and Volume Booster (0%..200%) state & settings,
 * feeding live coefficients directly to ExoPlayer's in-process [DspAudioProcessor]
 * and optionally mirroring to Android's session effects if supported by hardware.
 */
class AudioEffectsManager(context: Context) {

    private val prefs = context.getSharedPreferences("kiffly_eq_settings", Context.MODE_PRIVATE)

    val dspProcessor = DspAudioProcessor()

    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var attachedSessionId: Int = 0
    private val minDb: Int = -12
    private val maxDb: Int = 12

    val presets = listOf(
        EqPresetOption("Normal", listOf(0, 0, 0, 0, 0)),
        EqPresetOption("Bass Boost", listOf(7, 4, 0, 0, 1)),
        EqPresetOption("Vokal Jernih", listOf(-3, 0, 5, 5, 2)),
        EqPresetOption("Pop", listOf(-1, 2, 5, 3, -1)),
        EqPresetOption("Rock", listOf(5, 3, -2, 3, 5)),
        EqPresetOption("Jazz", listOf(4, 2, -2, 2, 4)),
        EqPresetOption("Klasik", listOf(4, 3, -1, 3, 4))
    )

    private val defaultLabels = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

    private val _isEqEnabled = MutableStateFlow(prefs.getBoolean("eq_enabled", false))
    val isEqEnabled: StateFlow<Boolean> = _isEqEnabled.asStateFlow()

    private val _selectedPreset = MutableStateFlow(prefs.getString("eq_preset", "Normal") ?: "Normal")
    val selectedPreset: StateFlow<String> = _selectedPreset.asStateFlow()

    private val _bands = MutableStateFlow(loadSavedBands())
    val bands: StateFlow<List<EqBandState>> = _bands.asStateFlow()

    private val _boosterPercent = MutableStateFlow(prefs.getInt("booster_percent", 0).coerceIn(0, 200))
    val boosterPercent: StateFlow<Int> = _boosterPercent.asStateFlow()

    init {
        syncDspProcessor()
    }

    private fun loadSavedBands(): List<EqBandState> {
        return (0 until 5).map { i ->
            EqBandState(
                index = i,
                label = defaultLabels[i],
                levelDb = prefs.getInt("band_$i", 0).coerceIn(-12, 12)
            )
        }
    }

    fun isAnyEffectActive(): Boolean {
        return _isEqEnabled.value || _boosterPercent.value > 0
    }

    fun attachToAudioSession(audioSessionId: Int) {
        attachedSessionId = audioSessionId
        syncDspProcessor()
    }

    fun setEqEnabled(enabled: Boolean) {
        _isEqEnabled.value = enabled
        prefs.edit().putBoolean("eq_enabled", enabled).apply()
        applyCurrentEffects()
    }

    fun selectPreset(presetName: String) {
        val preset = presets.find { it.name == presetName } ?: return
        _selectedPreset.value = preset.name
        if (!_isEqEnabled.value) {
            _isEqEnabled.value = true
            prefs.edit().putBoolean("eq_enabled", true).apply()
        }
        val current = _bands.value.mapIndexed { idx, band ->
            val gain = preset.gainsDb.getOrElse(idx) { 0 }.coerceIn(minDb, maxDb)
            prefs.edit().putInt("band_$idx", gain).apply()
            band.copy(levelDb = gain)
        }
        _bands.value = current
        prefs.edit().putString("eq_preset", preset.name).apply()
        applyCurrentEffects()
    }

    fun adjustBand(bandIndex: Int, deltaDb: Int) {
        val target = _bands.value.find { it.index == bandIndex } ?: return
        setBandLevel(bandIndex, target.levelDb + deltaDb)
    }

    fun setBandLevel(bandIndex: Int, levelDb: Int) {
        val nextDb = levelDb.coerceIn(minDb, maxDb)
        val wasDisabled = !_isEqEnabled.value
        val existing = _bands.value.find { it.index == bandIndex } ?: return
        if (!wasDisabled && existing.levelDb == nextDb) return

        val editor = prefs.edit()
        if (wasDisabled) {
            _isEqEnabled.value = true
            editor.putBoolean("eq_enabled", true)
        }
        if (existing.levelDb != nextDb) {
            val updated = _bands.value.map { band ->
                if (band.index == bandIndex) band.copy(levelDb = nextDb) else band
            }
            _bands.value = updated
            editor.putInt("band_$bandIndex", nextDb)
            _selectedPreset.value = "Kustom"
            editor.putString("eq_preset", "Kustom")
        }
        editor.apply()
        applyCurrentEffects()
    }

    fun setBoosterPercent(percent: Int) {
        val clamped = percent.coerceIn(0, 200)
        _boosterPercent.value = clamped
        prefs.edit().putInt("booster_percent", clamped).apply()
        applyCurrentEffects()
    }

    fun increaseBooster() = setBoosterPercent(_boosterPercent.value + 10)
    fun decreaseBooster() = setBoosterPercent(_boosterPercent.value - 10)

    fun resetAll() {
        _selectedPreset.value = "Normal"
        val resetBands = _bands.value.map {
            prefs.edit().putInt("band_${it.index}", 0).apply()
            it.copy(levelDb = 0)
        }
        _bands.value = resetBands
        _boosterPercent.value = 0
        _isEqEnabled.value = false
        prefs.edit()
            .putBoolean("eq_enabled", false)
            .putString("eq_preset", "Normal")
            .putInt("booster_percent", 0)
            .apply()
        applyCurrentEffects()
    }

    private fun syncDspProcessor() {
        dspProcessor.updateSettings(
            eqEnabled = _isEqEnabled.value,
            bandsDb = _bands.value.map { it.levelDb },
            boosterPercent = _boosterPercent.value
        )
    }

    private fun applyCurrentEffects() {
        syncDspProcessor()
    }

    fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        loudnessEnhancer = null
        attachedSessionId = 0
    }
}
