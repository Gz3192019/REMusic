package com.re.music.play.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

/**
 * 第 7.1 口：自研参数均衡器纯 JVM 模型。
 *
 * 支持 8 种标准滤波：Peak（峰值）/ Low Shelf（低架）/ High Shelf（高架）/ Low Pass（低通）/ High Pass（高通）/
 * Band Pass（带通）/ Notch（陷波）/ All Pass（全通），外加前级增益（preamp）。
 * 系数算法是标准 RBJ Audio EQ Cookbook 双二阶（biquad），做成纯函数方便在 JVM 上直接验证频响与稳定性。
 *
 * 挂接位置：不新建独立播放链，而是作为额外 biquad 段插进既有 [DspAudioProcessor] 串联段末尾，
 * 天然共享它的 DC 阻断、preGain 余量补偿、峰值限制器和软膝保护，对 Media3 播放链零改动。
 */
enum class ParamEqFilterType(
    val label: String,
    val jsonKey: String,
    /** 频段卡片上 2 字短标签，8 种类型排两行正好放下。 */
    val shortLabel: String,
    /** 是否使用 gainDb 增益滑杆（低通/高通/带通/陷波/全通的频响形状由频率与 Q 决定，gainDb 不参与系数）。 */
    val usesGain: Boolean,
) {
    PEAK("Peak 峰值", "peak", "峰值", true),
    LOW_SHELF("Low Shelf 低架", "low_shelf", "低架", true),
    HIGH_SHELF("High Shelf 高架", "high_shelf", "高架", true),
    LOW_PASS("Low Pass 低通", "low_pass", "低通", false),
    HIGH_PASS("High Pass 高通", "high_pass", "高通", false),
    BAND_PASS("Band Pass 带通", "band_pass", "带通", false),
    NOTCH("Notch 陷波", "notch", "陷波", false),
    ALL_PASS("All Pass 全通", "all_pass", "全通", false);

    companion object {
        private val ALIASES: Map<String, ParamEqFilterType> = mapOf(
            "lowpass" to LOW_PASS, "lpf" to LOW_PASS,
            "highpass" to HIGH_PASS, "hpf" to HIGH_PASS,
            "bandpass" to BAND_PASS, "bpf" to BAND_PASS,
            "notch" to NOTCH, "bsf" to NOTCH,
            "allpass" to ALL_PASS, "apf" to ALL_PASS,
            "pk" to PEAK, "peak" to PEAK,
            "ls" to LOW_SHELF, "lshelf" to LOW_SHELF, "lowshelf" to LOW_SHELF,
            "hs" to HIGH_SHELF, "hshelf" to HIGH_SHELF, "highshelf" to HIGH_SHELF,
        )

        fun fromJsonKey(raw: String?): ParamEqFilterType? {
            val s = raw?.trim().orEmpty()
            if (s.isEmpty()) return null
            entries.firstOrNull { it.jsonKey.equals(s, ignoreCase = true) || it.name.equals(s, ignoreCase = true) }
                ?.let { return it }
            return ALIASES[s.lowercase().replace("_", "").replace(" ", "")]
        }
    }
}

data class ParamEqBand(
    val type: ParamEqFilterType = ParamEqFilterType.PEAK,
    val freqHz: Float = 1_000f,
    val gainDb: Float = 0f,
    val q: Float = DEFAULT_Q,
    val enabled: Boolean = true,
) {
    /** 该频段是否不会产生任何处理（关闭，或增益型滤波器增益为 0dB）。cutoff 类滤波器 0dB 时依然工作。 */
    val isNeutral: Boolean
        get() = !enabled || (type.usesGain && abs(gainDb) < 0.01f)

    fun sanitized(): ParamEqBand = ParamEqBand(
        type = type,
        freqHz = if (freqHz.isFinite()) freqHz.coerceIn(MIN_FREQ_HZ, MAX_FREQ_HZ) else DEFAULT_FREQ_HZ,
        gainDb = if (gainDb.isFinite()) gainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) else 0f,
        q = if (q.isFinite()) q.coerceIn(MIN_Q, MAX_Q) else DEFAULT_Q,
        enabled = enabled,
    )

    companion object {
        const val MIN_FREQ_HZ = 20f
        const val MAX_FREQ_HZ = 20_000f
        const val MIN_GAIN_DB = -12f
        const val MAX_GAIN_DB = 12f
        const val MIN_Q = 0.3f
        const val MAX_Q = 6f
        const val DEFAULT_Q = 1.414f
        const val DEFAULT_FREQ_HZ = 1_000f
    }
}

const val MAX_PARAM_BANDS = 10

/** 新建配置时的默认 4 段：低架 / 两个峰值 / 高架，初始全 0dB（打开开关也不染色，拖到哪个加哪个）。 */
fun defaultParamEqBands(): List<ParamEqBand> = listOf(
    ParamEqBand(type = ParamEqFilterType.LOW_SHELF, freqHz = 63f),
    ParamEqBand(type = ParamEqFilterType.PEAK, freqHz = 250f),
    ParamEqBand(type = ParamEqFilterType.PEAK, freqHz = 2_500f),
    ParamEqBand(type = ParamEqFilterType.HIGH_SHELF, freqHz = 10_000f),
)

data class ParametricEqConfig(
    val enabled: Boolean = false,
    val preampDb: Float = 0f,
    val bands: List<ParamEqBand> = defaultParamEqBands(),
) {
    fun sanitized(): ParametricEqConfig = ParametricEqConfig(
        enabled = enabled,
        preampDb = if (preampDb.isFinite()) preampDb.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB) else 0f,
        bands = bands.take(MAX_PARAM_BANDS).map { it.sanitized() },
    )

    /** 是否有非中性处理值得让 DSP 跑起来（全 0dB 直通时不白烧 CPU，出声与开启时完全一致）。 */
    val isProcessingActive: Boolean
        get() = enabled && (abs(preampDb) > 0.001f || bands.any { !it.isNeutral })

    companion object {
        const val MIN_PREAMP_DB = -12f
        const val MAX_PREAMP_DB = 12f
    }
}

/** 归一化 biquad 系数（a0 已除净）：`y = b0*x + b1*x1 + b2*x2 - a1*y1 - a2*y2`。 */
data class ParametricBiquad(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    val isIdentity: Boolean get() = b0 == 1.0 && b1 == 0.0 && b2 == 0.0 && a1 == 0.0 && a2 == 0.0
}

val UNITY_BIQUAD = ParametricBiquad(1.0, 0.0, 0.0, 0.0, 0.0)

/**
 * 计算一段参数均衡的 RBJ 双二阶系数（已按 a0 归一化）。
 *
 * - 低架/高架用 RBJ 的 Q 形式（`alpha = sin(w0)/(2Q)`，`beta = 2*sqrt(A)*alpha`），
 *   当 `Q = 1/√2 ≈ 0.707` 时与 Butterworth 最平坦搁架完全等价，Q 拉大则拐点带共振。
 * - 频率上限夹在奈奎斯特的 45%（防高频贴近采样率一半时相位/系数畸变），越界与 NaN 一律安全收敛。
 */
fun designParametricBiquad(band: ParamEqBand, sampleRateHz: Int): ParametricBiquad {
    val b = band.sanitized()
    if (b.isNeutral || sampleRateHz <= 0) return UNITY_BIQUAD
    val fs = sampleRateHz.toDouble()
    val freq = b.freqHz.toDouble().coerceIn(10.0, fs * 0.45)
    val q = b.q.toDouble()
    val gainDb = b.gainDb.toDouble()
    val a = Math.pow(10.0, gainDb / 40.0)
    val w0 = 2.0 * PI * freq / fs
    val sinw = sin(w0)
    val cosw = cos(w0)
    val alpha = sinw / (2.0 * q)

    val b0: Double
    val b1: Double
    val b2: Double
    val a0: Double
    val a1: Double
    val a2: Double
    when (b.type) {
        ParamEqFilterType.PEAK -> {
            b0 = 1.0 + alpha * a
            b1 = -2.0 * cosw
            b2 = 1.0 - alpha * a
            a0 = 1.0 + alpha / a
            a1 = -2.0 * cosw
            a2 = 1.0 - alpha / a
        }
        ParamEqFilterType.LOW_SHELF -> {
            val beta = 2.0 * sqrt(a) * alpha
            b0 = a * ((a + 1.0) - (a - 1.0) * cosw + beta)
            b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosw)
            b2 = a * ((a + 1.0) - (a - 1.0) * cosw - beta)
            a0 = (a + 1.0) + (a - 1.0) * cosw + beta
            a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosw)
            a2 = (a + 1.0) + (a - 1.0) * cosw - beta
        }
        ParamEqFilterType.HIGH_SHELF -> {
            val beta = 2.0 * sqrt(a) * alpha
            b0 = a * ((a + 1.0) + (a - 1.0) * cosw + beta)
            b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosw)
            b2 = a * ((a + 1.0) + (a - 1.0) * cosw - beta)
            a0 = (a + 1.0) - (a - 1.0) * cosw + beta
            a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosw)
            a2 = (a + 1.0) - (a - 1.0) * cosw - beta
        }
        ParamEqFilterType.LOW_PASS -> {
            b0 = (1.0 - cosw) * 0.5
            b1 = 1.0 - cosw
            b2 = (1.0 - cosw) * 0.5
            a0 = 1.0 + alpha
            a1 = -2.0 * cosw
            a2 = 1.0 - alpha
        }
        ParamEqFilterType.HIGH_PASS -> {
            b0 = (1.0 + cosw) * 0.5
            b1 = -(1.0 + cosw)
            b2 = (1.0 + cosw) * 0.5
            a0 = 1.0 + alpha
            a1 = -2.0 * cosw
            a2 = 1.0 - alpha
        }
        ParamEqFilterType.BAND_PASS -> {
            // 恒 0dB 峰值增益带通：中心频率不衰减不放大，两侧按 Q 衰减
            b0 = alpha
            b1 = 0.0
            b2 = -alpha
            a0 = 1.0 + alpha
            a1 = -2.0 * cosw
            a2 = 1.0 - alpha
        }
        ParamEqFilterType.NOTCH -> {
            b0 = 1.0
            b1 = -2.0 * cosw
            b2 = 1.0
            a0 = 1.0 + alpha
            a1 = -2.0 * cosw
            a2 = 1.0 - alpha
        }
        ParamEqFilterType.ALL_PASS -> {
            // 全通：幅频恒 0dB，只改变相位；启用即生效（不归入 isNeutral）
            b0 = 1.0 - alpha
            b1 = -2.0 * cosw
            b2 = 1.0 + alpha
            a0 = 1.0 + alpha
            a1 = -2.0 * cosw
            a2 = 1.0 - alpha
        }
    }
    if (a0 == 0.0 || !a0.isFinite() || !b0.isFinite() || !b1.isFinite() || !b2.isFinite() || !a1.isFinite() || !a2.isFinite()) {
        return UNITY_BIQUAD
    }
    return ParametricBiquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
}

/** 计算 biquad 在指定频率处的幅频响应（dB），供曲线预览与 JVM 单测数值验证使用。 */
fun biquadMagnitudeDb(coef: ParametricBiquad, freqHz: Double, sampleRateHz: Int): Double {
    val w = 2.0 * PI * freqHz.coerceIn(1.0, sampleRateHz * 0.499) / sampleRateHz
    val cos1 = cos(w)
    val sin1 = -sin(w)
    val cos2 = cos(2.0 * w)
    val sin2 = -sin(2.0 * w)
    val nr = coef.b0 + coef.b1 * cos1 + coef.b2 * cos2
    val ni = coef.b1 * sin1 + coef.b2 * sin2
    val dr = 1.0 + coef.a1 * cos1 + coef.a2 * cos2
    val di = coef.a1 * sin1 + coef.a2 * sin2
    val n2 = nr * nr + ni * ni
    val d2 = dr * dr + di * di
    if (n2 <= 1e-30 || !n2.isFinite()) return -180.0
    if (d2 <= 1e-30 || !d2.isFinite()) return 180.0
    return 10.0 * log10(n2 / d2)
}

/** 计算当前整套参数均衡（前级 + 所有开启频段）在给定频率处的总频响（dB）。 */
fun parametricEqResponseDb(config: ParametricEqConfig, freqHz: Double, sampleRateHz: Int): Double {
    val cfg = config.sanitized()
    if (!cfg.enabled) return 0.0
    var sum = cfg.preampDb.toDouble()
    for (band in cfg.bands) {
        if (band.isNeutral) continue
        sum += biquadMagnitudeDb(designParametricBiquad(band, sampleRateHz), freqHz, sampleRateHz)
    }
    return sum
}

/** 频率滑杆用对数刻度（20Hz..20kHz 映射 0..1），低频段细腻、高频段不挤。 */
fun paramFreqToSlider(freqHz: Float): Float {
    val f = if (freqHz.isFinite()) freqHz.coerceIn(ParamEqBand.MIN_FREQ_HZ, ParamEqBand.MAX_FREQ_HZ) else ParamEqBand.MIN_FREQ_HZ
    return (ln(f.toDouble() / 20.0) / ln(1_000.0)).toFloat().coerceIn(0f, 1f)
}

fun paramSliderToFreq(position: Float): Float {
    val pos = position.coerceIn(0f, 1f)
    val hz = 20.0 * exp(pos.toDouble() * ln(1_000.0))
    val rounded = when {
        hz < 100.0 -> (hz / 1.0).roundToInt() * 1.0
        hz < 1_000.0 -> (hz / 5.0).roundToInt() * 5.0
        else -> (hz / 10.0).roundToInt() * 10.0
    }
    return rounded.toFloat().coerceIn(ParamEqBand.MIN_FREQ_HZ, ParamEqBand.MAX_FREQ_HZ)
}

fun formatParamFreq(freqHz: Float): String =
    if (freqHz >= 1_000f) {
        val text = String.format(java.util.Locale.US, "%.2f", freqHz / 1_000f).trimEnd('0').trimEnd('.')
        "${text}kHz"
    } else {
        "${freqHz.roundToInt()}Hz"
    }

fun formatSignedDb(db: Float): String = String.format(java.util.Locale.US, "%+.1f dB", db)

/**
 * 参数均衡器 JSON 编解码（带 schema / version 校验与字段收敛）。
 *
 * 除自家格式外，解码端也兼容常见字段别名（`frequency`/`freq`、`gain`/`preamp`），
 * 但绝不静默收下坏文件：不是 JSON 对象、没有 bands 数组、版本过新或全部频段无效时一律返回 null。
 */
object ParametricEqJson {
    const val SCHEMA = "remusic.parametric_eq"
    const val VERSION = 1
    private const val MAX_TEXT_CHARS = 64 * 1024

    fun encode(config: ParametricEqConfig, presetName: String = ""): String {
        val cfg = config.sanitized()
        val root = JSONObject()
            .put("schema", SCHEMA)
            .put("version", VERSION)
            .put("enabled", cfg.enabled)
            .put("preampDb", cfg.preampDb.toDouble())
        if (presetName.isNotBlank()) root.put("name", presetName)
        val arr = JSONArray()
        for (b in cfg.bands) {
            arr.put(
                JSONObject()
                    .put("type", b.type.jsonKey)
                    .put("freqHz", b.freqHz.toDouble())
                    .put("gainDb", b.gainDb.toDouble())
                    .put("q", b.q.toDouble())
                    .put("enabled", b.enabled),
            )
        }
        root.put("bands", arr)
        return root.toString(2)
    }

    fun decode(text: String?): ParametricEqConfig? {
        if (text.isNullOrBlank() || text.length > MAX_TEXT_CHARS) return null
        return runCatching {
            val root = JSONObject(text)
            if (root.has("schema")) {
                val schema = root.optString("schema", "")
                if (schema != SCHEMA) return null
            }
            val ver = root.optInt("version", VERSION)
            if (ver > VERSION || ver < 1) return null
            val arr = root.optJSONArray("bands") ?: return null
            if (arr.length() == 0 || arr.length() > 200) return null

            val bands = ArrayList<ParamEqBand>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val freq = readFiniteDouble(o, "freqHz", "frequency", "freq") ?: continue
                val gain = readFiniteDouble(o, "gainDb", "gain") ?: 0.0
                val qVal = readFiniteDouble(o, "q", "Q") ?: 1.414
                val type = when (val rawType = o.opt("type")) {
                    is Number -> when (rawType.toInt()) {
                        1 -> ParamEqFilterType.LOW_SHELF
                        2 -> ParamEqFilterType.HIGH_SHELF
                        else -> ParamEqFilterType.PEAK
                    }
                    is String -> ParamEqFilterType.fromJsonKey(rawType) ?: continue
                    else -> ParamEqFilterType.PEAK
                }
                bands.add(
                    ParamEqBand(
                        type = type,
                        freqHz = freq.toFloat(),
                        gainDb = gain.toFloat(),
                        q = qVal.toFloat(),
                        enabled = if (o.has("enabled")) o.optBoolean("enabled", true) else true,
                    ).sanitized(),
                )
                if (bands.size >= MAX_PARAM_BANDS) break
            }
            if (bands.isEmpty()) return null

            val preamp = readFiniteDouble(root, "preampDb", "preamp") ?: 0.0
            ParametricEqConfig(
                enabled = if (root.has("enabled")) root.optBoolean("enabled", true) else true,
                preampDb = preamp.toFloat(),
                bands = bands,
            ).sanitized()
        }.getOrNull()
    }

    private fun readFiniteDouble(obj: JSONObject, vararg keys: String): Double? {
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val raw = obj.opt(k)
            val v: Double = when (raw) {
                is Number -> raw.toDouble()
                is String -> raw.trim().toDoubleOrNull() ?: continue
                else -> continue
            }
            if (v.isFinite()) return v
        }
        return null
    }
}
