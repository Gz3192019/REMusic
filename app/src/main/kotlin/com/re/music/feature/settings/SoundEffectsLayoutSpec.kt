package com.re.music.feature.settings

import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 音效页纯布局与文案规则（不依赖 Android / Compose，便于 JVM 单测覆盖窄屏与大字体场景）。
 */

/**
 * 风格卡片使用短标签，避免长说明在双列网格里频繁出现省略号。
 * 未知风格 id 回退到模型自带 subtitle，由 UI 层做单行省略保护。
 */
internal fun soundStyleTagline(styleId: String, fallback: String): String = when (styleId) {
    "off" -> "自然解码"
    "atmos" -> "立体包围"
    "dtsx" -> "宽场解析"
    "vocal" -> "贴耳人声"
    "bass" -> "低频下潜"
    "wide3d" -> "宽阔环绕"
    "hifi" -> "位深对齐"
    "edm" -> "律动低频"
    "night" -> "小音量清晰"
    "outdoor" -> "中频前推"
    "car" -> "车厢均衡"
    else -> fallback
}

/**
 * 根据可用内容宽度与系统字体缩放计算网格列数。
 *
 * 列数先满足「单格最小宽度」，再受 [preferredColumns] 约束，避免出现窄屏或 1.2x 以上
 * 大字体下文字挤在一起或固定高度卡片把字裁掉的问题。
 */
internal fun adaptiveGridColumns(
    availableWidthDp: Float,
    preferredColumns: Int,
    minCellWidthDp: Float,
    spacingDp: Float = 6f,
    fontScale: Float = 1f,
): Int {
    val maxCols = preferredColumns.coerceAtLeast(1)
    if (availableWidthDp.isNaN() || availableWidthDp <= 0f || !availableWidthDp.isFinite()) return 1
    val scale = if (fontScale.isFinite()) fontScale.coerceIn(1f, 2f) else 1f
    val safeSpacing = if (spacingDp.isFinite()) spacingDp.coerceAtLeast(0f) else 0f
    val cellNeed = (minCellWidthDp.coerceAtLeast(16f) * scale) + safeSpacing
    val fit = floor((availableWidthDp + safeSpacing) / cellNeed).toInt()
    return fit.coerceIn(1, maxCols)
}

/** 频段矩阵格子里的紧凑频率文本（如 `60`、`1k`、`3.2k`、`12k`、`20k`），宽度稳定不超 4 个字符。 */
internal fun compactBandFreq(hz: Float): String {
    if (!hz.isFinite() || hz <= 0f) return "0"
    return when {
        hz >= 9_950f -> "${(hz / 1_000f).roundToInt()}k"
        hz >= 1_000f -> {
            val v = String.format(Locale.US, "%.1f", hz / 1_000f).trimEnd('0').trimEnd('.')
            "${v}k"
        }
        else -> "${hz.roundToInt()}"
    }
}

/** 设置页整页大气模块卡底部的功能说明小字（区别于实时状态摘要，描述模块能做什么，未知模块返回空串）。 */
internal fun soundModuleNote(section: String): String = when (section) {
    SoundSections.STYLE -> "预设听感一键切换"
    SoundSections.EQ -> "多段推子精细调校"
    SoundSections.SYSTEM_EQ -> "跟随系统音效链路"
    SoundSections.SPACE -> "声场与响度听感增强"
    SoundSections.PLAYBACK -> "切歌过渡与导出处理"
    else -> ""
}
/**
 * Melox 式三级音效页模块分区常量（v1.0.134）：
 * 音效入口层只列这 5 个模块，每个模块进入对应独立详情页（[titleOf] 为详情页大标题）。
 */
object SoundSections {
    const val STYLE = "style"
    const val EQ = "eq"
    const val SYSTEM_EQ = "system_eq"
    const val SPACE = "space"
    const val PLAYBACK = "playback"

    val all: List<String> = listOf(STYLE, EQ, SYSTEM_EQ, SPACE, PLAYBACK)

    fun isValid(section: String): Boolean = section in all

    fun titleOf(section: String): String = when (section) {
        STYLE -> "音效风格"
        EQ -> "均衡器"
        SYSTEM_EQ -> "系统均衡器"
        SPACE -> "空间与增强"
        PLAYBACK -> "切歌与输出"
        else -> "音效"
    }
}
