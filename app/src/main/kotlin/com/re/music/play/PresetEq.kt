// Virtualizer（虚拟环绕）在 API 30+ 被标记弃用，但系统仍实现且效果可用，
// 这里保留并显式抑制弃用告警，避免整个文件编译时刷一屏警告。
@file:Suppress("DEPRECATION")

package com.re.music.play

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.re.music.data.util.DiagLog
import com.re.music.quietly

/** 一条频段的展示信息：[ratio] 是 0..1 的归一化电平，用来画竖条。 */
data class EqBand(
    val index: Int,
    val freqHz: Int,
    val label: String,
    val ratio: Float,
    /** 当前该频段的真实增益（dB），显示用。 */
    val db: Float = 0f,
    val minDb: Float = 0f,
    val maxDb: Float = 0f,
)

/**
 * 一键音效包。照老版 `sound_presets.dart`：一个预设不只改 EQ，
 * 还同时描述低音增强、虚拟环绕、环境混响和响度补偿。
 */
data class SoundPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val group: String,
    /** 统一 10 段目标增益（dB），落到设备真实频段时线性插值。 */
    val gains: List<Double>,
    /** BassBoost strength，0..1000，0 = 关。 */
    val bass: Int = 0,
    /** Virtualizer strength，0..1000，0 = 关。 */
    val virtualizer: Int = 0,
    /** PresetReverb preset，0 = 不加混响，1..6 = SMALLROOM..PLATE。 */
    val reverb: Int = 0,
    /** LoudnessEnhancer 目标增益（dB）。 */
    val loudness: Double = 0.0,
    val eqEnabled: Boolean = true,
)

/** 音效广场分组。 */
val kSoundGroups: List<String> = listOf("精选", "流派", "场景")

/** 手动调过任意一项之后落到这个 id，不再高亮任何预设。 */
const val CUSTOM_SOUND_PRESET = "custom"

/** 均衡器预设：统一 10 段目标增益（dB），按设备真实频段数线性插值。照老版 audio_effects.dart。 */
data class EqPreset(val name: String, val gains: List<Double>)

/** 7 套 EQ 曲线，顺序与老版 kEqPresets 一致。 */
val kEqPresets: List<EqPreset> = listOf(
    EqPreset("平直", listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)),
    EqPreset("流行", listOf(-1.0, 2.0, 4.0, 4.0, 1.0, -1.0, -2.0, -1.0, 0.0, -1.0)),
    EqPreset("摇滚", listOf(5.0, 3.0, -1.0, -3.0, -2.0, 1.0, 3.0, 5.0, 5.0, 5.0)),
    EqPreset("古典", listOf(0.0, 0.0, 0.0, -1.0, -1.0, 0.0, 1.0, 2.0, 2.0, 2.0)),
    EqPreset("爵士", listOf(3.0, 2.0, 1.0, 2.0, -1.0, -1.0, 0.0, 1.0, 2.0, 3.0)),
    EqPreset("重低音", listOf(7.0, 6.0, 5.0, 3.0, 0.0, -1.0, -2.0, -2.0, -1.0, 0.0)),
    EqPreset("人声增强", listOf(-2.0, -2.0, -1.0, 2.0, 4.0, 4.0, 3.0, 1.0, 0.0, -1.0)),
)

/** 声场预设，照老版 spatial_settings.dart：preset 是 PresetReverb 编号（0=无混响）。 */
data class SpatialPreset(val id: String, val label: String, val reverb: Int, val strength: Int)

object SpatialPresets {
    val all: List<SpatialPreset> = listOf(
        SpatialPreset("headphone", "耳机宽声场", 0, 620),
        SpatialPreset("cinema", "影院", 3, 520),
        SpatialPreset("hall", "音乐厅", 5, 430),
        SpatialPreset("room", "小房间", 1, 300),
        SpatialPreset("plate", "板式混响", 6, 380),
    )
}

/**
 * 全局音效：全部挂 session 0（混音输出），对整机输出生效，不依赖某个播放器实例。
 *
 * 效果链：均衡器 + 低音增强 + 虚拟环绕 + 环境混响 + 响度增强。
 * 每个单独 try，个别机型不支持某一项时不影响其它项。
 */
class PresetEq {

    private var equalizer: Equalizer? = null

    private var loudness: LoudnessEnhancer? = null

    private var virtualizer: Virtualizer? = null

    private var bass: BassBoost? = null

    private var reverb: PresetReverb? = null

    var enabled by mutableStateOf(false)
        private set

    /**
     * 均衡器是否真的在起作用：**总开关 + 子开关都开**。
     *
     * 两个开关不是一回事：`enabled` 是整条系统效果链的电源（响度、环绕、混响都挂在它下面），
     * `eqEnabled` 只控制 EQ 那 10 个频段。选 DSP 风格时我们只关 EQ（`updateEqEnabled(false)`），
     * 不能把整条链断电，否则叠加项一起哑掉。所以界面上的「均衡器」开关只能看这个派生值，
     * 直接读 `enabled` 会出现「风格已接管、开关还亮着」。
     */
    val eqActive: Boolean
        get() = enabled && eqEnabled

    var available by mutableStateOf(false)
        private set

    /** 响度增强增益（毫贝），0 表示关闭。 */
    var loudnessMb by mutableStateOf(0)
        private set

    /** 环绕声开关（strength 0 = 关）。 */
    var virtualizerEnabled by mutableStateOf(false)
        private set

    /** 环绕强度 0..1000（空间小节独立记录，与开关分开）。 */
    var virtualizerStrength by mutableStateOf(0)
        private set

    /** 低音增强 strength，0..1000。 */
    var bassStrength by mutableStateOf(0)
        private set

    /** 混响预设，0 = 关，1..6 = 小房间…板式。 */
    var reverbPreset by mutableStateOf(0)
        private set

    /** 空间与低音小节总开关（关时释放环绕/混响/低音，但不改记忆值）。 */
    var spatialEnabled by mutableStateOf(false)
        private set

    /** 当前声场预设 id，选中高亮用。 */
    var spatialPresetId by mutableStateOf("headphone")
        private set

    /**
     * 这台机器到底**探测过**没有。
     *
     * 和 [available] 不是一回事：v-1.0.25 起不再进页就建句柄探测，所以冷启动时
     * `available=false` 只代表「还没试过」，不代表「本机拒绝全局音效」。
     * 界面要把这两种情况分开说，否则用户一进音效页就看到「本机拒绝了全局音效」。
     */
    var probed by mutableStateOf(false)
        private set

    /**
     * 空间小节状态变化回调，由 UI 层挂上来落盘。
     *
     * 这几个值以前只在内存里，重启后开关与真实状态会互相脱节：
     * 开关看着是灰的、`virtualizerOn` 却把环绕重新挂上了；或者反过来，
     * 开关亮着但句柄早被 bypass 释放干净。落盘之后两者才不会再打架。
     */
    var onSpatialChanged: (() -> Unit)? = null

    /** 当前音效包 id，`custom` 表示手动调过。 */
    var presetId by mutableStateOf("off")
        private set

    /** 设备实际频段，设备不支持时为空。 */
    var bands by mutableStateOf<List<EqBand>>(emptyList())
        private set

    /** 按开关状态应用；重复调用安全。 */
    /**
     * @return 关闭时恒为 `true`；开启时只有常驻 `Equalizer(0,0)` 句柄真实存在且接口可用才返回 `true`。
     * 调用方据此决定 App 内置 DSP 是否让位，避免「系统均衡没挂上却把内置音效关了」两头都空。
     */
    fun setEnabled(context: Context, on: Boolean): Boolean {
        enabled = on
        if (on) {
            ensureCreated()
            val handle = equalizer
            if (handle != null) {
                quietly { handle.enabled = true }
            }
            refreshBands()
        } else {
            quietly { equalizer?.enabled = false }
        }
        com.re.music.data.util.DiagLog.event("eq", "系统均衡器总开关 → $on（available=$available）")
        return !on || (equalizer != null && available)
    }

    /**
     * 响度增强（毫贝）。0 = 关闭。
     *
     * v-1.0.1 两处收紧，起因是「关了音效还是有电流声」：
     * 1. 上限从 2000（+20dB）收到 600（+6dB）。LoudnessEnhancer 是**动态**增益，
     *    安静段落会自动把增益往上推，底噪（量化噪声 + HAL 噪声）一起被放大，
     *    听感就是持续嘶嘶的电流声——+20dB 时尤其明显。
     * 2. 关的时候必须把 targetGain 也归零。只 `enabled = false` 的话，
     *    部分机型的 HAL 仍按上一次的增益处理，等于没关掉。
     */
    fun setLoudness(mb: Int) {
        loudnessMb = mb.coerceIn(0, MAX_LOUDNESS_MB)
        if (loudnessMb == 0) {
            quietly {
                loudness?.setTargetGain(0)
                loudness?.enabled = false
            }
            return
        }
        ensureLoudness()
        quietly {
            loudness?.setTargetGain(loudnessMb)
            loudness?.enabled = true
        }
    }

    /** 环绕声开关：等价于 strength 0 / 300。 */
    fun setVirtualizer(on: Boolean) {
        // 开关状态要跟着走：只改强度不改 spatialEnabled 的话，
        // 冷启动按 virtualizerOn 把环绕挂上了，界面上的「空间与低音」却还是灰的。
        spatialEnabled = on
        updateVirtualizer(if (on) 300 else 0)
        notifySpatial()
    }

    fun updateVirtualizer(strength: Int) {
        val value = strength.coerceIn(0, 1000)
        virtualizerStrength = value
        virtualizerEnabled = value > 0
        if (value == 0) {
            quietly { virtualizer?.enabled = false }
            return
        }
        ensureVirtualizer()
        quietly {
            virtualizer?.setStrength(value.toShort())
            virtualizer?.enabled = true
        }
    }

    fun updateBass(strength: Int) {
        bassStrength = strength.coerceIn(0, 1000)
        if (bassStrength == 0) {
            quietly { bass?.enabled = false }
            return
        }
        ensureBass()
        quietly {
            bass?.setStrength(bassStrength.toShort())
            bass?.enabled = true
        }
    }

    fun setReverb(preset: Int) {
        reverbPreset = preset.coerceIn(0, 6)
        if (reverbPreset == 0) {
            quietly { reverb?.enabled = false }
            return
        }
        ensureReverb()
        quietly {
            reverb?.setPreset(reverbPreset.toShort())
            reverb?.enabled = true
        }
    }

    /** 手动点声场预设 chip：一次写入 强度 + 混响 + 高亮，并打开空间小节。 */
    fun selectSpatialPreset(preset: SpatialPreset) {
        spatialPresetId = preset.id
        spatialEnabled = true
        updateVirtualizer(preset.strength)
        setReverb(preset.reverb)
        presetId = CUSTOM_SOUND_PRESET
        notifySpatial()
    }

    /**
     * 空间与低音小节总开关：开则重放当前强度/混响/低音，关则只 disable 不改记忆值。
     *
     * v-1.0.32 修两处「开关亮了但没用」：
     * 1. 原来开的时候用 `virtualizerStrength.coerceAtLeast(1)` 兜底 —— 1% 的
     *    Virtualizer 基本听不出来，低音和混响还都是 0，等于开关点下去什么都没发生。
     *    现在三个值全为 0（全新打开 / 刚被 bypass 清过）时给一组能听出来的默认值。
     * 2. 强度被 bypass 清零后重新打开，起点也变成了 1% 而不是用户上次调的值。
     *    现在 bypass 保留记忆值，重开按上次的来。
     */
    fun updateSpatialEnabled(on: Boolean) {
        spatialEnabled = on
        if (on) {
            if (virtualizerStrength <= 0 && bassStrength <= 0 && reverbPreset <= 0) {
                updateVirtualizer(DEFAULT_SPATIAL_STRENGTH)
                updateBass(DEFAULT_BASS_STRENGTH)
            } else {
                updateVirtualizer(virtualizerStrength)
                updateBass(bassStrength)
                setReverb(reverbPreset)
            }
        } else {
            // 关的时候**真释放句柄**，不是只 enabled=false。
            // 这是我们早就验证过的坑（LoudnessEnhancer / BassBoost / PresetReverb 同理）：
            // 实例挂在 session 0 上，部分 HAL 在 enabled=false 之后仍按残留的
            // strength / preset 处理，听感就是「开关关了声音还在染」。
            // 记忆值留在字段里，重新打开时按上次的强度重建。
            quietly { virtualizer?.release() }
            quietly { bass?.release() }
            quietly { reverb?.release() }
            virtualizer = null
            bass = null
            reverb = null
            virtualizerEnabled = false
        }
        presetId = CUSTOM_SOUND_PRESET
        notifySpatial()
    }

    /**
     * 冷启动恢复空间小节：按落盘的值重挂，并保证开关显示与真实挂载一致。
     *
     * 之前只恢复 `virtualizerOn` 这个布尔，强度固定成 300、低音和混响全丢，
     * 而且 `spatialEnabled` 没人恢复 —— 于是开关是灰的、环绕却已经在跑。
     */
    fun restoreSpatial(
        enabled: Boolean,
        strength: Int,
        bassLevel: Int,
        reverb: Int,
        presetId: String,
    ) {
        spatialPresetId = presetId.ifBlank { "headphone" }
        virtualizerStrength = strength.coerceIn(0, 1000)
        bassStrength = bassLevel.coerceIn(0, 1000)
        reverbPreset = reverb.coerceIn(0, 6)
        if (!enabled) {
            spatialEnabled = false
            return
        }
        spatialEnabled = true
        updateVirtualizer(virtualizerStrength)
        updateBass(bassStrength)
        setReverb(reverbPreset)
        notifySpatial()
    }

    /** 环绕强度滑杆；拖动即视为自定义并打开空间小节。 */
    fun setSpatialStrength(value: Int) {
        spatialEnabled = true
        updateVirtualizer(value)
        presetId = CUSTOM_SOUND_PRESET
        notifySpatial()
    }

    /** 低音增强滑杆；拖动即视为自定义并打开空间小节。 */
    fun setSpatialBass(value: Int) {
        spatialEnabled = true
        updateBass(value)
        presetId = CUSTOM_SOUND_PRESET
        notifySpatial()
    }

    /** 单独设置混响编号（老版一键音效包会带自己的 reverb）。 */
    fun setReverbPresetOnly(preset: Int) = setReverb(preset)

    /** 套用 7 套 EQ 曲线之一：写进设备频段并刷新读数，套完滑杆跳到新曲线。 */
    fun applyEqPreset(preset: EqPreset) {
        enabled = true
        // 点预设就等于「我要用均衡器」：子开关必须一起打开。
        // 否则刚用过 DSP 风格时 eqEnabled 还是 false，曲线写进去了但 equalizer 仍是旁路，
        // 点了没声音变化，界面上开关也不会亮。
        eqEnabled = true
        ensureCreated()
        equalizer?.let { writeGains(it, preset.gains) }
        quietly { equalizer?.enabled = true }
        refreshBands()
        presetId = CUSTOM_SOUND_PRESET
    }

    /** 均衡器小节开关：只切 equalizer，不动其它效果链。 */
    var eqEnabled by mutableStateOf(true)
        private set

    fun updateEqEnabled(on: Boolean) {
        eqEnabled = on
        quietly { equalizer?.enabled = on }
        presetId = CUSTOM_SOUND_PRESET
    }

    /** 套用一键音效包：EQ / 低音 / 环绕 / 混响 / 响度整条链一起切。 */
    fun applySoundPreset(preset: SoundPreset) {
        presetId = preset.id
        enabled = true
        if (preset.eqEnabled) {
            ensureCreated()
            equalizer?.let { writeGains(it, preset.gains) }
            quietly { equalizer?.enabled = true }
        } else {
            quietly { equalizer?.enabled = false }
        }
        updateBass(preset.bass)
        updateVirtualizer(preset.virtualizer)
        setReverb(preset.reverb)
        setLoudness((preset.loudness * 100).toInt())
        spatialEnabled = preset.virtualizer > 0 || preset.reverb > 0 || preset.bass > 0
        eqEnabled = preset.eqEnabled
        refreshBands()
        notifySpatial()
    }

    /** 手动拖某条频段；[ratio] 为 0..1。 */
    fun setBandRatio(bandIndex: Int, ratio: Float) {
        val band = bands.firstOrNull { it.index == bandIndex } ?: return
        ensureCreated()
        val eq = equalizer ?: return
        val range = runCatching { eq.bandLevelRange }.getOrNull() ?: return
        val min = range[0].toFloat()
        val max = range[1].toFloat()
        val mB = (min + (max - min) * ratio.coerceIn(0f, 1f)).toInt()
        quietly { eq.setBandLevel(bandIndex.toShort(), mB.toShort()) }
        presetId = CUSTOM_SOUND_PRESET
        bands = bands.map {
            if (it.index == bandIndex) {
                it.copy(ratio = ratio.coerceIn(0f, 1f), db = mB / 100f)
            } else {
                it
            }
        }
    }

    /** 直接按 dB 设置某条频段（手动输数值用），返回真正落到的 dB。 */
    fun setBandDb(bandIndex: Int, db: Float): Float {
        val band = bands.firstOrNull { it.index == bandIndex } ?: return 0f
        ensureCreated()
        val eq = equalizer ?: return band.db
        // 手拖频段等于「开始用均衡器」：总开关与子开关都先打开，
        // 否则写完增益仍是旁路，滑杆动了却听不出变化。
        if (!eqActive) {
            enabled = true
            eqEnabled = true
            quietly { eq.enabled = true }
        }
        val range = runCatching { eq.bandLevelRange }.getOrNull() ?: return band.db
        val min = range[0].toFloat()
        val max = range[1].toFloat()
        val mB = db.times(100).toInt().coerceIn(min.toInt(), max.toInt())
        quietly { eq.setBandLevel(bandIndex.toShort(), mB.toShort()) }
        presetId = CUSTOM_SOUND_PRESET
        val applied = mB / 100f
        bands = bands.map {
            if (it.index == bandIndex) {
                it.copy(db = applied, ratio = if (max > min) ((mB - min) / (max - min)).coerceIn(0f, 1f) else 0.5f)
            } else {
                it
            }
        }
        return applied
    }

    /**
     * 重新读一次设备频段。
     *
     * v-1.0.25 修：只读不常驻。读频段纯粹是「显示」，读到就立即 release 掉临时句柄，
     * 绝不在 session 0（全局混音输出）上留一个 disabled 的 Equalizer。
     *
     * 旧实现走 [ensureCreated]，会把一个从未 enabled 的 Equalizer 挂到 session 0 上
     * 赖着不走。在 HyperOS/MIUI 上，这个残留句柄会在下一次 ExoPlayer 重建渲染链时
     * 让全局混音输出短暂中断，表现为「选音效 / 切歌弹『音乐无法播放』」。
     * 这里改成探测专用：要么复用真正在用的句柄，要么临时建一个用完立刻 release。
     */
    fun refreshBands() {
        // 真正在用的均衡器直接读，不新建
        val existing = equalizer
        if (existing != null) {
            readBandsInto(existing)
            return
        }
        // 否则临时探测一次，读完立刻释放，不留句柄
        val probe = runCatching { Equalizer(0, 0) }.getOrNull()
        if (probe == null) {
            available = false
            probed = true
            bands = emptyList()
            return
        }
        try {
            readBandsInto(probe)
        } finally {
            quietly { probe.release() }
        }
    }

    fun release() {
        val hadHandles = equalizer != null || loudness != null ||
            virtualizer != null || bass != null || reverb != null
        quietly { equalizer?.release() }
        quietly { loudness?.release() }
        quietly { virtualizer?.release() }
        quietly { bass?.release() }
        quietly { reverb?.release() }
        equalizer = null
        loudness = null
        virtualizer = null
        bass = null
        reverb = null
        available = false
        // 记录「有没有真的释放过句柄」——排查「音乐无法播放」时，
        // 需要知道报错前一刻 session 0 上到底还挂着东西没有。
        if (hadHandles) {
            com.re.music.data.util.DiagLog.event("eq", "释放全部系统音效句柄（release）")
        }
    }

    /**
     * 彻底旁路：**真正释放**每一个 effect，而不是只 `enabled = false`。
     *
     * 这是「关了音效还有电流声」的修复点。只关开关不释放的话，实例仍然挂在
     * session 0（全局混音输出）上；不同厂商 Effect 实现质量差异很大，有的在
     * `enabled=false` 后仍按内部残留的 targetGain / preset 处理，等于没关。
     * 把句柄 release 掉才是干净的。
     *
     * `available` 要保留：它表示「这台机器支持系统效果」，与「现在有没有挂上去」是两件事，
     * 旁路后界面不该把它说成不可用。下次 `setEnabled(true)` 会走 ensureCreated 重建。
     */
    fun bypass() {
        val wasAvailable = available
        // 无条件释放所有句柄，把 session 0（全局混音输出）清干净。
        //
        // v-1.0.25 改回无条件 release。上一版（v-1.0.24）这里加了「只有 enabled 才 release」，
        // 本意是避免「读频段临时建的 Equalizer 被误 release 导致 HAL 中断」。但这个判断
        // 反而漏掉了真正的坑：那个 disabled 的 Equalizer 一直赖在 session 0 上没被清掉，
        // 等下次 ExoPlayer 重建 AudioTrack / 渲染链时，HyperOS 的音频 HAL 在全局混音输出
        // 上被这个残留句柄打断，照样抛「音乐无法播放」。
        //
        // 正确的修法是把「读频段」和「真接管」拆开（见 refreshBands）：读频段不再留句柄，
        // 那这里就不存在「误释放临时句柄」的问题，可以放心地无条件 release。
        release()
        available = wasAvailable
        // 内部状态一并归零，避免界面读到的还是上一轮的值
        enabled = false
        eqEnabled = false
        loudnessMb = 0
        virtualizerEnabled = false
        // v-1.0.32：spatialEnabled 必须跟着落下来。
        //
        // 旧版这里只清了强度、没清这个开关，于是凡是走 bypass 的路径（选 DSP 风格、
        // 拖精调滑杆、冷启动选了风格、全部旁路）之后，回到音效页看到的「空间与低音」
        // 还是亮的，但句柄全被释放、滑杆显示 0 —— 点一下只是把它关掉，得再点一次才真开。
        // 这就是「高级系统叠加项的开关有问题」。
        spatialEnabled = false
        // 但强度 / 混响 / 低音的记忆值保留：句柄没了不等于用户调的参数也该忘掉，
        // 下次打开要按上次的来，而不是从 0 起步（0 起步等于开了也没声）。
        com.re.music.data.util.DiagLog.event("eq", "bypass：清空 session 0 上的全部系统音效")
        notifySpatial()
    }

    companion object {
        /**
         * 响度增强上限（毫贝）= +6dB。
         *
         * LoudnessEnhancer 会自动把安静段落推响，代价是底噪一起上来。
         * +20dB 那档在安静段基本就是在听电流声，所以砍到 +6dB。
         */
        const val MAX_LOUDNESS_MB = 600

        /**
         * 「空间与低音」第一次打开时的默认强度。
         *
         * 必须给一组**听得出来**的值：旧版用 `coerceAtLeast(1)` 兜底，1% 的 Virtualizer
         * 加 0 低音等于什么都没开，用户只会觉得开关坏了。450/200 大约相当于
         * 「耳机宽声场 + 一点点低频」，打开即有感知，又不会一上来就轰。
         */
        const val DEFAULT_SPATIAL_STRENGTH = 450
        const val DEFAULT_BASS_STRENGTH = 200

        /** 混响档位名称，下标即 PresetReverb 的 preset 值。 */
        val reverbLabels: List<String> = listOf("关", "小房间", "中房间", "大房间", "礼堂", "剧场", "板式")

        /** 一键音效包全集，照老版 sound_presets.dart 抄。 */
        val soundPresets: List<SoundPreset> = listOf(
            // ---------------------------------------------------------- 精选
            SoundPreset(
                id = "off",
                name = "原声",
                subtitle = "关闭所有音效，保留录音原貌",
                group = "精选",
                gains = List(10) { 0.0 },
                eqEnabled = false,
            ),
            SoundPreset(
                id = "galaxy",
                name = "银河全景",
                subtitle = "宽声场 + 音乐厅混响，适合大编制",
                group = "精选",
                gains = listOf(-1.0, 0.0, 1.0, 2.0, 0.0, -1.0, 0.0, 1.0, 2.0, 1.0),
                bass = 200,
                virtualizer = 700,
                reverb = 5,
                loudness = 2.5,
            ),
            SoundPreset(
                id = "viper",
                name = "超清人声",
                subtitle = "抬中频、压低频浑浊，人声贴耳",
                group = "精选",
                gains = listOf(-3.0, -2.0, -1.0, 2.0, 4.0, 4.0, 3.0, 2.0, 1.0, 0.0),
                bass = 80,
                virtualizer = 300,
                loudness = 3.0,
            ),
            SoundPreset(
                id = "cinema",
                name = "影院环绕",
                subtitle = "大空间纵深 + 低频氛围",
                group = "精选",
                gains = listOf(4.0, 3.0, 1.0, 0.0, -1.0, 0.0, 1.0, 2.0, 2.0, 1.0),
                bass = 350,
                virtualizer = 820,
                reverb = 3,
                loudness = 2.0,
            ),
            SoundPreset(
                id = "bassplus",
                name = "超重低音",
                subtitle = "低频冲击 + 响度补偿",
                group = "精选",
                gains = listOf(7.0, 6.0, 5.0, 3.0, 0.0, -1.0, -2.0, -2.0, -1.0, 0.0),
                bass = 950,
                virtualizer = 250,
                loudness = 4.0,
            ),
            SoundPreset(
                id = "live",
                name = "现场 Live",
                subtitle = "舞台纵深与观众包围感",
                group = "精选",
                gains = listOf(2.0, 2.0, 1.0, 0.0, 0.0, 1.0, 2.0, 3.0, 3.0, 2.0),
                bass = 220,
                virtualizer = 520,
                reverb = 4,
                loudness = 2.5,
            ),
            SoundPreset(
                id = "hifi",
                name = "HiFi 纯净",
                subtitle = "不染色，只补一点点响度",
                group = "精选",
                gains = List(10) { 0.0 },
                loudness = 1.5,
            ),
            SoundPreset(
                id = "vocal",
                name = "清澈人声",
                subtitle = "干声靠前，齿音收一收",
                group = "精选",
                gains = listOf(-2.0, -2.0, -1.0, 1.0, 3.0, 4.0, 3.0, 1.0, 0.0, -1.0),
                virtualizer = 180,
                reverb = 1,
                loudness = 2.5,
            ),

            // ---------------------------------------------------------- 流派
            SoundPreset(
                id = "pop",
                name = "流行",
                subtitle = "中高频明亮，人声突出",
                group = "流派",
                gains = listOf(-1.0, 2.0, 4.0, 4.0, 1.0, -1.0, -2.0, -1.0, 0.0, -1.0),
                loudness = 1.5,
            ),
            SoundPreset(
                id = "rock",
                name = "摇滚",
                subtitle = "双端抬升，吉他与鼓更有力",
                group = "流派",
                gains = listOf(5.0, 3.0, -1.0, -3.0, -2.0, 1.0, 3.0, 5.0, 5.0, 5.0),
                bass = 250,
                loudness = 2.0,
            ),
            SoundPreset(
                id = "jazz",
                name = "爵士",
                subtitle = "低频温润，铜管不刺",
                group = "流派",
                gains = listOf(3.0, 2.0, 1.0, 2.0, -1.0, -1.0, 0.0, 1.0, 2.0, 3.0),
                bass = 150,
            ),
            SoundPreset(
                id = "classical",
                name = "古典",
                subtitle = "克制染色，保留动态",
                group = "流派",
                gains = listOf(0.0, 0.0, 0.0, -1.0, -1.0, 0.0, 1.0, 2.0, 2.0, 2.0),
                loudness = 1.0,
            ),
            SoundPreset(
                id = "electronic",
                name = "电子",
                subtitle = "次低频与高频空气感",
                group = "流派",
                gains = listOf(6.0, 4.0, 1.0, -2.0, -1.0, 1.0, 2.0, 3.0, 4.0, 5.0),
                bass = 600,
                virtualizer = 300,
            ),
            SoundPreset(
                id = "dance",
                name = "舞曲",
                subtitle = "强调拍点与节奏低频",
                group = "流派",
                gains = listOf(6.0, 5.0, 3.0, 0.0, -1.0, 0.0, 1.0, 3.0, 4.0, 4.0),
                bass = 700,
            ),
            SoundPreset(
                id = "folk",
                name = "民谣",
                subtitle = "木吉他与近距离人声",
                group = "流派",
                gains = listOf(1.0, 1.0, 2.0, 2.0, 1.0, 0.0, 1.0, 2.0, 2.0, 1.0),
                reverb = 1,
            ),
            SoundPreset(
                id = "blues",
                name = "蓝调",
                subtitle = "中低频厚度，口琴不冲",
                group = "流派",
                gains = listOf(3.0, 2.0, 0.0, 0.0, 1.0, 2.0, 1.0, 1.0, 2.0, 2.0),
                bass = 120,
            ),
            SoundPreset(
                id = "hiphop",
                name = "说唱",
                subtitle = "808 低频 + 清晰咬字",
                group = "流派",
                gains = listOf(7.0, 6.0, 3.0, 1.0, -1.0, 0.0, 1.0, 2.0, 2.0, 1.0),
                bass = 850,
            ),
            SoundPreset(
                id = "light",
                name = "轻音乐",
                subtitle = "柔和通透，长时间聆听",
                group = "流派",
                gains = listOf(0.0, 1.0, 1.0, 0.0, 0.0, 1.0, 2.0, 2.0, 1.0, 0.0),
                loudness = 1.0,
            ),
            SoundPreset(
                id = "metal",
                name = "金属",
                subtitle = "失真吉他中高频与底鼓",
                group = "流派",
                gains = listOf(6.0, 4.0, 0.0, -2.0, -1.0, 1.0, 3.0, 5.0, 5.0, 5.0),
                bass = 350,
            ),
            SoundPreset(
                id = "rnb",
                name = "R&B",
                subtitle = "低频律动 + 顺滑人声",
                group = "流派",
                gains = listOf(4.0, 3.0, 1.0, 0.0, -1.0, 0.0, 2.0, 3.0, 2.0, 1.0),
                bass = 450,
            ),

            // ---------------------------------------------------------- 场景
            SoundPreset(
                id = "headphone",
                name = "耳机",
                subtitle = "默认宽声场，久听不累",
                group = "场景",
                gains = listOf(0.0, 1.0, 2.0, 1.0, 0.0, 0.0, 1.0, 2.0, 1.0, 0.0),
                virtualizer = 620,
            ),
            SoundPreset(
                id = "speaker",
                name = "外放",
                subtitle = "补中频，压掉小喇叭的轰鸣",
                group = "场景",
                gains = listOf(-2.0, -1.0, 0.0, 2.0, 3.0, 3.0, 2.0, 1.0, 0.0, -1.0),
                bass = 100,
                loudness = 3.0,
            ),
            SoundPreset(
                id = "car",
                name = "车载",
                subtitle = "抵消路噪，抬低频与响度",
                group = "场景",
                gains = listOf(4.0, 3.0, 1.0, 0.0, -1.0, 0.0, 1.0, 2.0, 2.0, 1.0),
                bass = 400,
                virtualizer = 200,
                loudness = 3.0,
            ),
            SoundPreset(
                id = "concert",
                name = "演唱会",
                subtitle = "大厅混响 + 环绕观众席",
                group = "场景",
                gains = listOf(3.0, 2.0, 1.0, 0.0, 0.0, 1.0, 2.0, 3.0, 3.0, 2.0),
                virtualizer = 600,
                reverb = 4,
                loudness = 2.0,
            ),
            SoundPreset(
                id = "theater",
                name = "剧场",
                subtitle = "对白清楚，空间感克制",
                group = "场景",
                gains = listOf(2.0, 1.0, 0.0, -1.0, 0.0, 1.0, 2.0, 2.0, 1.0, 0.0),
                virtualizer = 480,
                reverb = 3,
            ),
            SoundPreset(
                id = "bathroom",
                name = "浴室",
                subtitle = "短促板式混响，磁砖反射",
                group = "场景",
                gains = listOf(1.0, 1.0, 0.0, -1.0, 0.0, 1.0, 2.0, 2.0, 1.0, 0.0),
                virtualizer = 300,
                reverb = 6,
            ),
            SoundPreset(
                id = "ktv",
                name = "KTV",
                subtitle = "人声靠前 + 包房混响",
                group = "场景",
                gains = listOf(2.0, 1.0, 0.0, 1.0, 3.0, 3.0, 2.0, 1.0, 0.0, -1.0),
                virtualizer = 350,
                reverb = 5,
                loudness = 2.0,
            ),
            SoundPreset(
                id = "sleep",
                name = "睡前",
                subtitle = "两端收窄，音量更平和",
                group = "场景",
                gains = listOf(-3.0, -2.0, -1.0, 0.0, 1.0, 1.0, 0.0, -1.0, -2.0, -3.0),
                loudness = 1.0,
            ),
            SoundPreset(
                id = "workout",
                name = "运动",
                subtitle = "强拍点，节奏感拉满",
                group = "场景",
                gains = listOf(6.0, 5.0, 3.0, 0.0, -1.0, 0.0, 1.0, 2.0, 3.0, 3.0),
                bass = 700,
                loudness = 2.5,
            ),
            SoundPreset(
                id = "study",
                name = "书房",
                subtitle = "不抢注意力，背景听",
                group = "场景",
                gains = listOf(-1.0, 0.0, 1.0, 1.0, 0.0, 0.0, 1.0, 1.0, 0.0, -1.0),
                loudness = 1.0,
            ),
        )
    }

    private fun notifySpatial() {
        onSpatialChanged?.invoke()
    }

    /** 把 [eq] 的频段读进 [bands]；读失败置为不可用。 */
    private fun readBandsInto(eq: Equalizer) {
        val range = runCatching { eq.bandLevelRange }.getOrNull()
        if (range == null) {
            available = false
            bands = emptyList()
            return
        }
        val min = range[0].toFloat()
        val max = range[1].toFloat()
        val count = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
        bands = buildList {
            for (b in 0 until count) {
                val freqHz = runCatching { eq.getCenterFreq(b.toShort()) / 1000 }.getOrDefault(0)
                val level = runCatching { eq.getBandLevel(b.toShort()).toFloat() }.getOrDefault(min)
                add(
                    EqBand(
                        index = b,
                        freqHz = freqHz,
                        label = freqLabel(freqHz),
                        ratio = if (max > min) ((level - min) / (max - min)).coerceIn(0f, 1f) else 0.5f,
                        db = level / 100f,
                        minDb = min / 100f,
                        maxDb = max / 100f,
                    ),
                )
            }
        }
        available = bands.isNotEmpty()
    }

    /** 10 段曲线按设备频段数线性插值，5 段设备也不会变成台阶。 */
    private fun writeGains(eq: Equalizer, gains: List<Double>) {
        val range = runCatching { eq.bandLevelRange }.getOrNull() ?: return
        val min = range[0].toFloat()
        val max = range[1].toFloat()
        val count = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
        if (count <= 0 || gains.isEmpty()) return
        for (b in 0 until count) {
            val db = if (count == 1) {
                gains[gains.size / 2]
            } else {
                interpolate(gains, b * (gains.size - 1).toDouble() / (count - 1))
            }
            val mB = (db * 100).toInt().coerceIn(min.toInt(), max.toInt())
            quietly { eq.setBandLevel(b.toShort(), mB.toShort()) }
        }
    }

    private fun interpolate(values: List<Double>, pos: Double): Double {
        val lo = pos.toInt().coerceIn(0, values.lastIndex)
        val hi = (lo + 1).coerceAtMost(values.lastIndex)
        val frac = pos - lo
        return values[lo] + (values[hi] - values[lo]) * frac
    }

    private fun freqLabel(freqHz: Int): String = when {
        freqHz <= 0 -> "-"
        freqHz < 1000 -> "$freqHz"
        else -> {
            val k = freqHz / 1000f
            if (k % 1f == 0f) "${k.toInt()}K" else String.format("%.1fK", k)
        }
    }

    private fun ensureCreated() {
        if (equalizer != null) return
        probed = true
        runCatching {
            val eq = Equalizer(0, 0)
            if (eq.numberOfPresets > 0) {
                eq.usePreset(0)
            }
            equalizer = eq
            available = true
            com.re.music.data.util.DiagLog.event("eq", "Equalizer 在 session 0 上创建成功")
        }.onFailure {
            available = false
            equalizer = null
            com.re.music.data.util.DiagLog.event("eq", "Equalizer 创建失败：${it.message}")
        }
    }

    private fun ensureLoudness() {
        if (loudness != null) return
        runCatching { loudness = LoudnessEnhancer(0) }.onFailure {
            loudness = null
            loudnessMb = 0
        }
    }

    private fun ensureVirtualizer() {
        if (virtualizer != null) return
        runCatching { virtualizer = Virtualizer(0, 0) }.onFailure {
            virtualizer = null
            virtualizerEnabled = false
        }
        // 能建出来就说明这台机器允许 App 在 session 0 上挂全局效果。
        // 不把 available 置真的话，[com.re.music.ui.AppShell] 的 closeDspStyle()
        // 会以为「系统那层没挂上」而不让 DSP 退出，两条链同时染同一段频谱 = 削波。
        if (virtualizer != null) {
            available = true
            probed = true
        }
    }

    private fun ensureBass() {
        if (bass != null) return
        runCatching { bass = BassBoost(0, 0) }.onFailure {
            bass = null
            bassStrength = 0
        }
        if (bass != null) {
            available = true
            probed = true
        }
    }

    private fun ensureReverb() {
        if (reverb != null) return
        runCatching { reverb = PresetReverb(0, 0) }.onFailure {
            reverb = null
            reverbPreset = 0
        }
        if (reverb != null) {
            available = true
            probed = true
        }
    }
}

