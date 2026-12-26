package com.re.music.play

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.annotation.OptIn
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * 交叉淡入淡出（Crossfade）纯 JVM 数学与 PCM 增益层（v1.0.122）。
 *
 * 设计约束（兼容性审视结论）：
 * 1. 不走 `AudioProcessor` 链：高解析直通开启时 `DefaultAudioSink` 浮点路径不加载自定义
 *    `AudioProcessor`，会把备播放器预加载的声音直接漏出来。改为在 [RemusicAudioSink.handleBuffer]
 *    出口对所有 PCM 编码原地缩放一次，16/24/32bit 与 float 全部覆盖且绝不重复处理。
 * 2. 不动 `Player.volume`：与设置页「起播淡入、暂停淡出」的 `setVolume` 互不覆盖、无残留静音。
 * 3. 两个 ExoPlayer 各持独立实例（状态只含一个 `@Volatile gain`，无任何缓冲队列，跨播放器互不串音）。
 */
object CrossfadeMath {

    /** 预加载提前量：在自然播完前 (fade + lead) 窗口开始给备播放器 prepare。 */
    const val DEFAULT_PREPARE_LEAD_MS = 1_200L

    /** 时长余量：歌曲总长至少比淡化时长多这么多，避免短音频两首重叠比歌还长。 */
    const val MIN_DURATION_MARGIN_MS = 500L

    /** 单曲循环常量（Player.REPEAT_MODE_ONE），写成常量便于纯 JVM 测试。 */
    const val REPEAT_MODE_ONE = 2

    /**
     * 等功率交叉淡化增益：返回 `Pair(新曲增益, 旧曲增益)`。
     * angle = p * π/2 → incoming = sin(angle)、outgoing = cos(angle)。
     * 相比线性交叉（中点两曲各 0.5 导致总声功率塌陷 3dB），等功率曲线中点各约 0.707，能量守恒听感平滑。
     */
    fun equalPowerGains(progress: Float): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        val angle = (p * PI / 2.0)
        return sin(angle).toFloat() to cos(angle).toFloat()
    }

    /** 是否进入预加载窗口。 */
    fun shouldPrepare(remainingMs: Long, fadeMs: Long, leadMs: Long = DEFAULT_PREPARE_LEAD_MS): Boolean =
        remainingMs >= 0L && remainingMs <= fadeMs + leadMs

    /** 是否到达淡化起点。 */
    fun shouldStart(remainingMs: Long, fadeMs: Long): Boolean =
        remainingMs >= 0L && remainingMs <= fadeMs

    /**
     * 是否允许启动一次自动交叉淡化。
     * 排除：功能关闭、暂停中、时长未知或过短、单曲循环、无下一首（nextIndex == -1）、目标即当前曲。
     */
    fun canStartCrossfade(
        enabled: Boolean,
        isPlaying: Boolean,
        durationMs: Long,
        positionMs: Long,
        fadeMs: Long,
        repeatMode: Int,
        nextIndex: Int,
        currentIndex: Int,
    ): Boolean {
        if (!enabled || !isPlaying) return false
        if (fadeMs <= 0L || durationMs <= fadeMs + MIN_DURATION_MARGIN_MS) return false
        if (repeatMode == REPEAT_MODE_ONE) return false
        if (nextIndex < 0 || nextIndex == currentIndex) return false
        val remaining = durationMs - positionMs
        return remaining > 0L
    }
}

/**
 * 单个播放器的 PCM 输出包络增益：由 Coordinator 写 [gain]，由 [RemusicAudioSink] 在每帧 PCM 上原地应用。
 *
 * 用 `ByteBuffer` 绝对位置索引 + `duplicate()` 读写，**绝不推进原 buffer 的 position/limit**，
 * 避免影响下游 `DefaultAudioSink` 读取同一缓冲区。
 */
@OptIn(UnstableApi::class)
class CrossfadeGain {

    @Volatile
    var gain: Float = 1f

    /** 当前增益下是否需要实际处理（1.0 为完全直通零开销）。 */
    private fun isBypass(g: Float): Boolean = g >= 0.999f && g <= 1.001f

    /**
     * 对 [buffer] 内剩余字节按 [encoding] 原地乘增益，返回处理样本数（未处理返回 0）。
     */
    fun applyInPlace(buffer: ByteBuffer, encoding: Int): Int {
        val g = gain.coerceIn(0f, 1.5f)
        if (isBypass(g)) return 0
        val count = buffer.remaining()
        if (count <= 0) return 0
        val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val start = dup.position()
        val end = dup.limit()

        // 完全静音：直接整块写零，防止预加载备播放器漏出任何微弱底噪
        if (g <= 0.0001f) {
            var p = start
            while (p < end) {
                dup.put(p, 0)
                p++
            }
            return count
        }

        var processed = 0
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                var p = start
                while (p + 1 < end) {
                    val v = dup.getShort(p)
                    val scaled = (v * g).roundToInt().coerceIn(-32_768, 32_767).toShort()
                    dup.putShort(p, scaled)
                    p += 2
                    processed++
                }
            }
            C.ENCODING_PCM_24BIT -> {
                var p = start
                while (p + 2 < end) {
                    val b0 = dup.get(p).toInt() and 0xFF
                    val b1 = dup.get(p + 1).toInt() and 0xFF
                    val b2 = dup.get(p + 2).toInt()
                    var raw = b0 or (b1 shl 8) or (b2 shl 16)
                    if (raw and 0x80_0000 != 0) raw = raw or -0x1_00_00_00
                    val scaled = (raw * g).roundToInt().coerceIn(-8_388_608, 8_388_607)
                    dup.put(p, (scaled and 0xFF).toByte())
                    dup.put(p + 1, ((scaled shr 8) and 0xFF).toByte())
                    dup.put(p + 2, ((scaled shr 16) and 0xFF).toByte())
                    p += 3
                    processed++
                }
            }
            C.ENCODING_PCM_32BIT -> {
                var p = start
                while (p + 3 < end) {
                    val v = dup.getInt(p).toDouble()
                    val scaled = (v * g).roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                    dup.putInt(p, scaled)
                    p += 4
                    processed++
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                var p = start
                while (p + 3 < end) {
                    val v = dup.getFloat(p)
                    val scaled = (v * g).coerceIn(-1f, 1f)
                    dup.putFloat(p, scaled)
                    p += 4
                    processed++
                }
            }
        }
        return processed
    }
}
