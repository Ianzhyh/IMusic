package com.ianmusica.android.domain

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln

/**
 * 音效设置，对齐桌面端 `eqStore` 的**功能意图**（均衡器 + 低音增强 + 声场 + 预设）。
 *
 * 与桌面端的差异（平台能力取舍，需要如实说明）：
 * - 桌面端是 Web Audio 自研 DSP：10 段参量均衡（2x 过采样）、谐波激励、Haas 声场扩展、
 *   FDN 混响、母带压缩、真峰值限幅。
 * - Android 侧使用**系统音频效果框架**（`android.media.audiofx`）：`Equalizer` +
 *   `BassBoost` + `Virtualizer` + `LoudnessEnhancer`。频段数量由设备决定（通常 5 段），
 *   没有激励/混响/限幅这些需要自研 DSP 的效果。
 *
 * 预设以「10 个倍频程中心频率上的增益曲线」定义，运行时按设备实际频段中心频率插值，
 * 因此在 5 段/10 段设备上都能得到合理的等效曲线。
 */
enum class EqPreset {
    FLAT, POP, ROCK, CLASSICAL, JAZZ, VOCAL, BASS_BOOST, ELECTRONIC, CUSTOM
}

data class AudioEffectSettings(
    val enabled: Boolean = false,
    val preset: EqPreset = EqPreset.FLAT,
    /** 用户手动调整的各频段增益（dB）。空表示跟随预设曲线。 */
    val customBandGainsDb: List<Float> = emptyList(),
    /** 低音增强强度，0..100（百分比，底层换算成 millibel）。 */
    val bassBoostPercent: Int = 0,
    /** 声场扩展强度，0..100。 */
    val virtualizerPercent: Int = 0,
    /** 响度增强（对齐桌面端「响度均衡」）。 */
    val loudnessEnabled: Boolean = false
)

object AudioEffectDefaults {
    const val MIN_PERCENT = 0
    const val MAX_PERCENT = 100
    const val MAX_BAND_GAIN_DB = 15f
    const val MIN_BAND_GAIN_DB = -15f

    /** 预设曲线使用的 10 个倍频程中心频率（Hz）。 */
    val CURVE_FREQUENCIES = intArrayOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

    /** 各预设的增益曲线（dB），与 [CURVE_FREQUENCIES] 一一对应。 */
    private val curves: Map<EqPreset, FloatArray> = mapOf(
        EqPreset.FLAT to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        EqPreset.POP to floatArrayOf(-1f, 1f, 3f, 4f, 2f, 0f, -1f, -1f, 1f, 2f),
        EqPreset.ROCK to floatArrayOf(5f, 4f, 2f, 0f, -1f, -1f, 1f, 3f, 4f, 5f),
        EqPreset.CLASSICAL to floatArrayOf(4f, 3f, 2f, 1f, 0f, 0f, 0f, 1f, 2f, 3f),
        EqPreset.JAZZ to floatArrayOf(3f, 2f, 1f, 1f, 0f, 0f, 1f, 2f, 2f, 3f),
        EqPreset.VOCAL to floatArrayOf(-2f, -1f, 0f, 2f, 4f, 4f, 3f, 1f, 0f, -1f),
        EqPreset.BASS_BOOST to floatArrayOf(7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f),
        EqPreset.ELECTRONIC to floatArrayOf(5f, 4f, 2f, 0f, -1f, 1f, 0f, 1f, 3f, 5f),
        // CUSTOM 无固定曲线，运行时用用户手动值
        EqPreset.CUSTOM to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    )

    /**
     * 在 [hz] 处求该预设的增益（dB）。
     *
     * 用**对数频率**线性插值：倍频程刻度上等比距离才对应听觉上的等距，
     * 直接按 Hz 线性插值会让低频段严重失真。
     */
    fun gainAt(preset: EqPreset, hz: Int): Float {
        val curve = curves[preset] ?: return 0f
        if (hz <= CURVE_FREQUENCIES.first()) return curve.first()
        if (hz >= CURVE_FREQUENCIES.last()) return curve.last()

        for (i in 0 until CURVE_FREQUENCIES.lastIndex) {
            val lo = CURVE_FREQUENCIES[i]
            val hi = CURVE_FREQUENCIES[i + 1]
            if (hz in lo..hi) {
                val t = (ln(hz.toDouble()) - ln(lo.toDouble())) /
                    (ln(hi.toDouble()) - ln(lo.toDouble()))
                return (curve[i] + (curve[i + 1] - curve[i]) * t).toFloat()
            }
        }
        return 0f
    }

    /** 某预设在各频段上的目标增益（用于 UI 回显滑条位置）。 */
    fun gainsFor(preset: EqPreset, centerFrequencies: IntArray): List<Float> =
        centerFrequencies.map { gainAt(preset, it) }
}

// ------------------------------------------------------------------ 序列化

private const val KEY_ENABLED = "enabled"
private const val KEY_PRESET = "preset"
private const val KEY_BANDS = "bands"
private const val KEY_BASS = "bass"
private const val KEY_VIRTUALIZER = "virtualizer"
private const val KEY_LOUDNESS = "loudness"

fun AudioEffectSettings.toJson(): String = JSONObject().apply {
    put(KEY_ENABLED, enabled)
    put(KEY_PRESET, preset.name)
    put(KEY_BANDS, JSONArray(bandGainsForStorage()))
    put(KEY_BASS, bassBoostPercent)
    put(KEY_VIRTUALIZER, virtualizerPercent)
    put(KEY_LOUDNESS, loudnessEnabled)
}.toString()

/** 解析并做钳制；任何损坏输入都回落默认值，绝不抛异常。 */
fun parseAudioEffectSettings(json: String?): AudioEffectSettings {
    if (json.isNullOrBlank()) return AudioEffectSettings()
    return try {
        val root = JSONObject(json)
        val bandsArr = root.optJSONArray(KEY_BANDS)
        val bands = mutableListOf<Float>()
        if (bandsArr != null) {
            for (i in 0 until bandsArr.length()) {
                bands.add(
                    bandsArr.optDouble(i, 0.0).toFloat()
                        .coerceIn(AudioEffectDefaults.MIN_BAND_GAIN_DB, AudioEffectDefaults.MAX_BAND_GAIN_DB)
                )
            }
        }
        AudioEffectSettings(
            enabled = root.optBoolean(KEY_ENABLED, false),
            preset = EqPreset.entries.firstOrNull { it.name == root.optString(KEY_PRESET) }
                ?: EqPreset.FLAT,
            customBandGainsDb = bands,
            bassBoostPercent = root.optInt(KEY_BASS, 0)
                .coerceIn(AudioEffectDefaults.MIN_PERCENT, AudioEffectDefaults.MAX_PERCENT),
            virtualizerPercent = root.optInt(KEY_VIRTUALIZER, 0)
                .coerceIn(AudioEffectDefaults.MIN_PERCENT, AudioEffectDefaults.MAX_PERCENT),
            loudnessEnabled = root.optBoolean(KEY_LOUDNESS, false)
        )
    } catch (e: Exception) {
        AudioEffectSettings()
    }
}

private fun AudioEffectSettings.bandGainsForStorage(): List<Double> =
    customBandGainsDb.map { it.coerceIn(AudioEffectDefaults.MIN_BAND_GAIN_DB, AudioEffectDefaults.MAX_BAND_GAIN_DB).toDouble() }

/** 百分比 → 0..1000 强度（Android AudioEffect 的强度量程）。 */
fun percentToEffectStrength(percent: Int): Int =
    percent.coerceIn(AudioEffectDefaults.MIN_PERCENT, AudioEffectDefaults.MAX_PERCENT) * 10

/** dB → millibel（Android Equalizer 的 band level 单位）。 */
fun dbToMillibel(db: Float): Int = (db * 100f).toInt()

/** millibel → dB。 */
fun millibelToDb(millibel: Int): Float = millibel / 100f

/** 供 UI 显示用的频段标签（如 "62Hz" / "1kHz"）。 */
fun formatFrequencyLabel(hz: Int): String =
    if (hz >= 1000) "${hz / 1000}kHz" else "${hz}Hz"

/** 把 dB 值夹到合法范围。 */
fun clampBandGain(db: Float): Float =
    db.coerceIn(AudioEffectDefaults.MIN_BAND_GAIN_DB, AudioEffectDefaults.MAX_BAND_GAIN_DB)

/** 把百分比夹到合法范围。 */
fun clampPercent(percent: Int): Int =
    percent.coerceIn(AudioEffectDefaults.MIN_PERCENT, AudioEffectDefaults.MAX_PERCENT)
