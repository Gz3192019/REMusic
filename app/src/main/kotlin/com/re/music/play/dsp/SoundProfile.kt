package com.re.music.play.dsp
import com.re.music.data.util.DiagLog

/**
 * 音效风格：**只描述 DSP 这一层**。
 *
 * v-1.0.1 起把 `systemBass / reverb / loudnessDb` 三个字段删掉了，原因是实测炸麦：
 * 选「全景声」时 DSP 抬 +8dB 低频，系统 BassBoost 260 再抬一次，LoudnessEnhancer 又加 +2dB，
 * 而 DSP 的限幅器在系统 effect **之前**——它管不到后面那层削波，于是直接轰耳。
 *
 * 结论：**一个风格只走一条链**。要做宽场、低频、通透，全在 [DspAudioProcessor] 里算完，
 * 系统那套（BassBoost / Virtualizer / Reverb / Loudness）默认全关，只在用户主动去
 * 「设备音效」里开，且那时 DSP 的风格会退到「原声」让位。
 */
data class SoundStyle(
    val id: String,
    val name: String,
    val subtitle: String,
    /** 10 段目标增益（dB），31Hz … 16kHz。 */
    val gains: List<Float>,
    /** 低音搁架增益（dB），120Hz 以下。 */
    val bassDb: Float = 0f,
    /** 人声清晰度：2.8kHz 附近的 peaking 提升（dB）。 */
    val clarityDb: Float = 0f,
    /** 中高频立体声宽度，1.0 = 原样，上限 1.45（再高会把中置声像推塌）。 */
    val width: Float = 1f,
    /**
     * 空间强度 0..1（v-1.0.29）。
     *
     * 决定 side 声道怎么处理：低频是否收成单声道、是否叠早期反射。
     * 只有真正想营造「空间」的风格才该给它非 0 值——纯 EQ 风格给了只会白烧 CPU。
     */
    val space: Float = 0f,
)

/** DSP 频段中心频率（Hz）。 */
val DSP_BANDS: FloatArray = floatArrayOf(
    31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f,
)

object SoundStyles {

    const val OFF_ID = "off"

    /**
     * 各风格的增益都做了收敛（原版低频到 +8dB、width 到 1.9）。
     *
     * 收敛依据不是「怕吵」，而是**物理余量**：16-bit PCM 的满刻度就那么多，
     * 低频段三个 section（31/62/125 + 低音搁架）会叠加，+8dB 叠完等于把余量吃光，
     * 任何一段本来就录得响的曲子都会顶到天花板。现在最大叠加约 +11dB，
     * 配合 pre-gain 与限制器，听感仍在但不会再破。
     */
    val all: List<SoundStyle> = listOf(
        SoundStyle(
            id = OFF_ID,
            name = "原声",
            subtitle = "关掉 DSP 与系统音效，听见解码器本来的样子",
            gains = List(10) { 0f },
        ),
        SoundStyle(
            id = "atmos",
            name = "全景声",
            // 老实说清楚能做到什么：立体声没有高度信息，做不出「头顶」。
            // 能做的就是把声像推到音箱外侧、低频收稳、加一点早期反射给出包围感。
            subtitle = "声像推到音箱外侧，低频收稳，带一点房间反射的包围感",
            gains = listOf(2f, 2.5f, 1.5f, 0f, -1f, 0f, 1f, 1.5f, 2f, 1.5f),
            bassDb = 2.0f,
            clarityDb = 1.0f,
            width = 1.40f,
            space = 1f,
        ),
        SoundStyle(
            id = "dtsx",
            name = "DTS:X 风格",
            subtitle = "分离度优先：声像拉宽、细节前移，锋利但不刺耳",
            gains = listOf(2f, 2.5f, 1f, 0f, -1f, 0f, 1f, 2.5f, 3f, 2.5f),
            bassDb = 1.5f,
            clarityDb = 1.0f,
            width = 1.42f,
            space = 0.85f,
        ),
        SoundStyle(
            id = "vocal",
            name = "清澈人声",
            subtitle = "齿音收一收、中频抬起来，人声贴耳",
            gains = listOf(-2f, -1f, 0f, 1f, 2f, 3f, 3f, 2f, 0f, -1f),
            bassDb = -1.0f,
            clarityDb = 4.0f,
            width = 1.05f,
        ),
        SoundStyle(
            id = "bass",
            name = "超重低音",
            subtitle = "下潜与冲击力优先，鼓点砸得下去",
            gains = listOf(6f, 5f, 3.5f, 1.5f, -1f, -1f, -1f, 0f, 1f, 0f),
            bassDb = 5.0f,
            width = 1.0f,
        ),
        SoundStyle(
            id = "wide3d",
            name = "3D 丽音",
            subtitle = "最大声场 + 满量反射，耳机里像坐进一个小厅",
            gains = listOf(1f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 3f, 2f),
            bassDb = 1.0f,
            clarityDb = 1.0f,
            width = DspAudioProcessor.MAX_WIDTH,
            space = 1f,
        ),
        SoundStyle(
            id = "hifi",
            name = "HiFi 母带",
            subtitle = "不染色，只做位深对齐与峰值保护——给好录音留空间",
            gains = List(10) { 0f },
        ),
        SoundStyle(
            id = "edm",
            name = "动感电音",
            subtitle = "次低频与高频空气感同时拉满，适合电子与舞曲",
            gains = listOf(4f, 4f, 1.5f, 0f, -1f, 0f, 1.5f, 3f, 4f, 3f),
            bassDb = 4.0f,
            clarityDb = 1.5f,
            width = 1.25f,
        ),
        SoundStyle(
            id = "night",
            name = "夜间",
            subtitle = "压掉低频轰鸣、抬一点人声，小音量也听得清",
            gains = listOf(-4f, -3f, -1f, 1f, 3f, 3f, 2f, 1f, 0f, 0f),
            bassDb = -3f,
            clarityDb = 2f,
            width = 1.0f,
        ),
        SoundStyle(
            id = "outdoor",
            name = "户外",
            subtitle = "中频前推，盖过环境噪声；声场略宽一点更耐听",
            gains = listOf(-2f, -1f, 0f, 2f, 4f, 3f, 2f, 1f, 1f, 0f),
            clarityDb = 3f,
            width = 1.15f,
        ),
        SoundStyle(
            id = "car",
            name = "车载",
            subtitle = "补中频、收极端低频，车厢里引擎声再大也不糊",
            gains = listOf(2f, 3f, 2f, 1f, 2f, 3f, 2f, 1f, 0f, -1f),
            bassDb = 1.5f,
            clarityDb = 3f,
            width = 1.30f,
        ),
    )

    fun byId(id: String): SoundStyle? = all.firstOrNull { it.id == id }
}

/**
 * DSP 的参数总线：UI 写、音频线程读。
 *
 * 全部字段 `@Volatile`，写操作只换引用不原地改数组 ——
 * 音频线程可能正读到一半，原地改会让某一帧拿到混合的新旧系数。
 * [revision] 自增后音频线程才知道要重算 biquad 系数。
 */
object SoundProfile {

    @Volatile
    var enabled: Boolean = false
        private set

    @Volatile
    var styleId: String = SoundStyles.OFF_ID
        private set

    /** 参数版本号；音频线程比对它决定要不要重算系数。 */
    @Volatile
    var revision: Int = 0
        private set

    @Volatile
    private var gainsRef: FloatArray = FloatArray(DSP_BANDS.size)

    val gains: FloatArray get() = gainsRef

    @Volatile
    var bassDb: Float = 0f
        private set

    @Volatile
    var clarityDb: Float = 0f
        private set

    @Volatile
    var width: Float = 1f
        private set

    /**
     * 空间强度 0..1（v-1.0.29）。
     *
     * 0 = 不做空间处理；1 = side 低频全单声道化 + 满量早期反射。
     * 和 [width] 是两件事：width 只决定「差信号放多大」，space 决定
     * 「差信号里低频要不要收掉、要不要加反射」——前者是量，后者是结构。
     */
    @Volatile
    var space: Float = 0f
        private set

    /**
     * ReplayGain 响度均衡增益（dB，v1.0.58）。
     *
     * 与音效风格相互独立：风格是「原声」时这项仍可单独生效（DSP 会跑一条只有增益与
     * 限制器的直通路径）。0 = 不施加。由 PlaybackService 在切歌 / 用户切换开关时写入。
     */
    @Volatile
    var replayGainDb: Float = 0f
        private set

    /** 参数均衡器配置（不可变对象整体替换，音频线程读取安全）。 */
    @Volatile
    private var paramEqRef: ParametricEqConfig = ParametricEqConfig()

    val paramEq: ParametricEqConfig get() = paramEqRef

    /**
     * 更新参数均衡器。[smooth] = true 时按微调处理（只重算系数、不清滤波器状态）；
     * false 时按结构变化处理（清状态 + 3ms 淡入），适合总开关/增删段/导入预设。
     */
    fun setParamEq(config: ParametricEqConfig, smooth: Boolean = true) {
        val next = config.sanitized()
        if (next == paramEqRef) return
        paramEqRef = next
        tuningOnly = smooth
        revision++
    }

    /**
     * 写入图形均衡器（Melox 式 10 根纵向推子）的 10 段增益并启用 DSP。
     *
     * 只改 [gainsRef]，保留当前 width / space / bassDb / clarityDb（低频与人声微调仍在同一 DSP 里生效），
     * [styleId] 标为 [CUSTOM_ID] 表示手调状态；持久化沿用既有 `soundTuning` 快照与 `CUSTOM_ID` 恢复逻辑。
     * [smooth] = true 用于拖动推子（只换系数不清状态），false 用于预设/开关/重置（清状态 + 3ms 淡入）。
     */
    fun setGraphicGains(gains: List<Float>, smooth: Boolean = true) {
        val next = FloatArray(DSP_BANDS.size) { i ->
            val v = gains.getOrElse(i) { 0f }
            if (v.isFinite()) v.coerceIn(-12f, 12f) else 0f
        }
        if (enabled && styleId == CUSTOM_ID && gainsRef.contentEquals(next) && tuningOnly == smooth) return
        gainsRef = next
        enabled = true
        styleId = CUSTOM_ID
        tuningOnly = smooth
        revision++
    }

    /** 设置当前曲目的 ReplayGain 增益；带 3ms 淡入避免切歌瞬间电平跳变。 */
    fun setReplayGain(db: Float) {
        val next = if (db.isFinite()) db.coerceIn(-24f, 24f) else 0f
        if (next == replayGainDb) return
        replayGainDb = next
        tuningOnly = false
        revision++
    }

    /** 精调过任意一项之后落这个 id，界面上不再高亮任何预设。 */
    const val CUSTOM_ID = "custom"

    /**
     * 这次 revision 变化是**微调**还是**换风格**，决定 DSP 要不要清状态 + 淡入。
     *
     * 换风格（[apply] / [disable]）：参数是跳变的，必须清状态并淡入，否则爆音。
     * 拖滑块微调（[setBass] / [setClarity] / [setWidth]）：每帧都在变，
     * 如果也清状态 + 淡入，拖动一次就是上百次淡入，声音会一直「半响不响」。
     * 这种连续变化只需要重算系数，滤波器状态保持连续才是正确做法。
     */
    @Volatile
    var tuningOnly: Boolean = false
        private set

    fun apply(style: SoundStyle) {
        styleId = style.id
        enabled = style.id != SoundStyles.OFF_ID
        val target = FloatArray(DSP_BANDS.size)
        for (i in target.indices) {
            target[i] = style.gains.getOrElse(i) { 0f }
        }
        gainsRef = target
        bassDb = style.bassDb
        clarityDb = style.clarityDb
        width = style.width.coerceIn(0.5f, DspAudioProcessor.MAX_WIDTH)
        space = style.space.coerceIn(0f, 1f)
        tuningOnly = false
        revision++
        com.re.music.data.util.DiagLog.event("dsp", "切换风格 → ${style.name}（${style.id}）")
    }

    fun disable() {
        enabled = false
        styleId = SoundStyles.OFF_ID
        gainsRef = FloatArray(DSP_BANDS.size)
        bassDb = 0f
        clarityDb = 0f
        width = 1f
        space = 0f
        tuningOnly = false
        revision++
        com.re.music.data.util.DiagLog.event("dsp", "DSP 退回原声")
    }

    fun restore(id: String) {
        val style = SoundStyles.byId(id)
        if (style == null || style.id == SoundStyles.OFF_ID) {
            // 精调过的组合要能跨进程恢复（恢复播放时 Service 先起来，UI 还没到）
            if (id == CUSTOM_ID && enabled) return
            disable()
        } else {
            apply(style)
        }
    }

    /**
     * 精调：在**当前风格**的基础上改单个参数。
     *
     * 改完把 [styleId] 标成 [CUSTOM_ID]，这样界面知道「已经不是任何预设了」，
     * 冷启动时 [restore] 也不会把用户手调的结果覆盖回预设值。
     */
    fun setBass(db: Float) {
        val next = db.coerceIn(-8f, 8f)
        if (next == bassDb) return
        bassDb = next
        styleId = CUSTOM_ID
        enabled = true
        tuningOnly = true
        revision++
    }

    fun setClarity(db: Float) {
        val next = db.coerceIn(-6f, 6f)
        if (next == clarityDb) return
        clarityDb = next
        styleId = CUSTOM_ID
        enabled = true
        tuningOnly = true
        revision++
    }

    /**
     * 立体声宽度。
     *
     * 上限 1.45：mid/side 放大的是左右反相成分，超过这个值人声（居中）会被
     * 相对压下去，声像塌成「两头响中间空」。
     */
    fun setWidth(value: Float) {
        val next = value.coerceIn(0.5f, DspAudioProcessor.MAX_WIDTH)
        if (next == width) return
        width = next
        styleId = CUSTOM_ID
        enabled = true
        tuningOnly = true
        revision++
    }

    /**
     * 空间强度 0..1。
     *
     * 它改的是 side 的结构（低频收不收、加不加反射），不是音量，
     * 所以和拖 width 一样属于「微调」：只重算参数、不清滤波器状态。
     */
    fun setSpace(value: Float) {
        val next = value.coerceIn(0f, 1f)
        if (next == space) return
        space = next
        styleId = CUSTOM_ID
        enabled = true
        tuningOnly = true
        revision++
    }

    /** 精调结果的整体复位（回原声）。 */
    fun resetTuning() = disable()

    /**
     * 把当前参数序列化成一个字符串，供 [com.re.music.data.SettingsStore] 落盘。
     *
     * 为什么要存：PlaybackService 可能先于 UI 被系统拉起，它只能靠这份快照恢复；
     * 不存的话「精调过的声音」每次冷启动都会退回原声。
     * 格式固定五段 `bass|clarity|width|space|g1,g2,...,g10`，解析失败就整体作废（不放半截进去）。
     *
     * v-1.0.29 加了第四段 space。旧版存的四段串仍然能读（见 [restoreTuning]），
     * 否则用户升级一次，之前手调的音效就被悄悄清掉了。
     */
    fun snapshot(): String = buildString {
        append(bassDb).append('|')
        append(clarityDb).append('|')
        append(width).append('|')
        append(space).append('|')
        for (i in gainsRef.indices) {
            if (i > 0) append(',')
            append(gainsRef[i])
        }
    }

    fun restoreTuning(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val parts = raw.split('|')
        // 四段 = v-1.0.28 及更早存的，没有 space，按 0 处理
        if (parts.size != 5 && parts.size != 4) return false
        val legacy = parts.size == 4
        val b = parts[0].toFloatOrNull() ?: return false
        val c = parts[1].toFloatOrNull() ?: return false
        val w = parts[2].toFloatOrNull() ?: return false
        val sp = if (legacy) 0f else parts[3].toFloatOrNull() ?: return false
        val g = parts[if (legacy) 3 else 4].split(',').mapNotNull { it.toFloatOrNull() }
        if (g.size != DSP_BANDS.size) return false
        gainsRef = g.toFloatArray()
        bassDb = b.coerceIn(-8f, 8f)
        clarityDb = c.coerceIn(-6f, 6f)
        width = w.coerceIn(0.5f, DspAudioProcessor.MAX_WIDTH)
        space = sp.coerceIn(0f, 1f)
        styleId = CUSTOM_ID
        enabled = true
        tuningOnly = false
        revision++
        return true
    }
}
