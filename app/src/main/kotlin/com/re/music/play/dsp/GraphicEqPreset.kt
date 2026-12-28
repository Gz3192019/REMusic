package com.re.music.play.dsp

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Melox 式 10 段图形均衡器预设与数值规则（纯 JVM，无 Android 依赖）。
 *
 * 直接映射到 [SoundProfile.gains]（[DSP_BANDS]：31Hz … 16kHz），与音效风格共用同一条 DSP 链路，
 * 不再暴露参数均衡器的前级、Q 值、滤波类型等概念。增益范围与步进对标 Melox：±6dB、0.5dB 一档。
 */
const val GRAPHIC_EQ_MIN_DB = -6f
const val GRAPHIC_EQ_MAX_DB = 6f
const val GRAPHIC_EQ_STEP_DB = 0.5f
const val GRAPHIC_EQ_BAND_COUNT = 10

enum class GraphicEqPreset(
    val label: String,
    /** null 表示「自定义」平直基准（点选后从 0dB 开始手调）。 */
    val presetGains: List<Float>?,
) {
    CUSTOM("自定义", null),
    POP("流行", listOf(-2f, -1.5f, -3f, -1f, 0f, 0.5f, 1.5f, 2f, 2.5f, 2f)),
    ROCK("摇滚", listOf(4f, 3.5f, 2f, 0f, -1.5f, -1f, 0.5f, 2f, 3.5f, 4f)),
    ELECTRONIC("电子", listOf(4f, 3f, 1.5f, 0f, -1f, 0f, 1f, 2.5f, 4f, 3f)),
    CLASSICAL("古典", listOf(0f, 0f, 0f, 0.5f, 0.5f, 1f, 2f, 3f, 4f, 4f)),
    JAZZ("爵士", listOf(2.5f, 2f, 1.5f, 1f, -0.5f, -1f, 0f, 1.5f, 2.5f, 3f)),
    VOCAL("人声", listOf(-2f, -1.5f, 0f, 1.5f, 2.5f, 3.5f, 3.5f, 2f, 0f, -1f)),
    BASS("重低音", listOf(6f, 5f, 3.5f, 1.5f, -0.5f, -1f, -1f, 0f, 1f, 0f)),
}

/** 把推子输入夹在 [-6, +6] 并对齐到 0.5dB 步进；消除 -0.0。 */
fun snapGraphicEqGain(db: Float): Float {
    if (!db.isFinite()) return 0f
    val clamped = db.coerceIn(GRAPHIC_EQ_MIN_DB, GRAPHIC_EQ_MAX_DB)
    val snapped = (clamped / GRAPHIC_EQ_STEP_DB).roundToInt() * GRAPHIC_EQ_STEP_DB
    return if (snapped == 0f) 0f else snapped
}

/** 根据当前 10 段增益匹配预设；全部不符时归为「自定义」。 */
fun matchGraphicEqPreset(gains: List<Float>): GraphicEqPreset {
    for (preset in GraphicEqPreset.entries) {
        val target = preset.presetGains ?: continue
        if (target.size == GRAPHIC_EQ_BAND_COUNT &&
            target.indices.all { abs(target[it] - gains.getOrElse(it) { 0f }) < 0.05f }
        ) {
            return preset
        }
    }
    return GraphicEqPreset.CUSTOM
}

/** 推子正下方的紧凑频率标签（`31`、`250`、`1k`、`16k`）。 */
fun graphicFreqShortLabel(hz: Float): String {
    return if (hz >= 1_000f) {
        "${trimDecimal(hz / 1_000f)}k"
    } else {
        "${hz.roundToInt()}"
    }
}

/** 顶部实时读数用的完整频率标签（`31 Hz`、`1 kHz`）。 */
fun graphicFreqFullLabel(hz: Float): String {
    return if (hz >= 1_000f) {
        "${trimDecimal(hz / 1_000f)} kHz"
    } else {
        "${hz.roundToInt()} Hz"
    }
}

/** 推子下方的紧凑 dB 数值（`0`、`+3`、`-2`、`+3.5`）。 */
fun graphicGainLabel(db: Float): String {
    val clean = if (!db.isFinite()) 0f else db
    if (abs(clean) < 0.001f) return "0"
    val s = trimDecimal(clean)
    return if (clean > 0f) "+$s" else s
}

private fun trimDecimal(v: Float): String =
    String.format(Locale.US, "%.1f", v).trimEnd('0').trimEnd('.')
