package com.re.music.play.dsp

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
    /** 立体声宽度，1.0 = 原样，上限 1.45（再高会把中置声像推塌）。 */
    val width: Float = 1f,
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
            subtitle = "宽声场 + 低频包围，杜比全景声那种「头顶也有声」的听感",
            gains = listOf(2f, 2.5f, 1.5f, 0f, -1f, 0f, 1f, 1.5f, 2f, 1.5f),
            bassDb = 2.0f,
            clarityDb = 1.0f,
            width = 1.40f,
        ),
        SoundStyle(
            id = "dtsx",
            name = "DTS:X 风格",
            subtitle = "分离度优先：声像拉宽、细节前移，DTS 系那种锋利感",
            gains = listOf(2f, 2.5f, 1f, 0f, -1f, 0f, 1f, 2.5f, 3f, 2.5f),
            bassDb = 1.5f,
            clarityDb = 1.0f,
            width = 1.42f,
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
            subtitle = "极致声场，耳机里像坐在舞台中央",
            gains = listOf(1f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 3f, 2f),
            bassDb = 1.0f,
            clarityDb = 1.0f,
            width = DspAudioProcessor.MAX_WIDTH,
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
        tuningOnly = false
        revision++
        com.re.music.data.DiagLog.event("dsp", "切换风格 → ${style.name}（${style.id}）")
    }

    fun disable() {
        enabled = false
        styleId = SoundStyles.OFF_ID
        gainsRef = FloatArray(DSP_BANDS.size)
        bassDb = 0f
        clarityDb = 0f
        width = 1f
        tuningOnly = false
        revision++
        com.re.music.data.DiagLog.event("dsp", "DSP 退回原声")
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

    /** 精调结果的整体复位（回原声）。 */
    fun resetTuning() = disable()

    /**
     * 把当前参数序列化成一个字符串，供 [com.re.music.data.SettingsStore] 落盘。
     *
     * 为什么要存：PlaybackService 可能先于 UI 被系统拉起，它只能靠这份快照恢复；
     * 不存的话「精调过的声音」每次冷启动都会退回原声。
     * 格式固定四段 `bass|clarity|width|g1,g2,...,g10`，解析失败就整体作废（不放半截进去）。
     */
    fun snapshot(): String = buildString {
        append(bassDb).append('|')
        append(clarityDb).append('|')
        append(width).append('|')
        for (i in gainsRef.indices) {
            if (i > 0) append(',')
            append(gainsRef[i])
        }
    }

    fun restoreTuning(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val parts = raw.split('|')
        if (parts.size != 4) return false
        val b = parts[0].toFloatOrNull() ?: return false
        val c = parts[1].toFloatOrNull() ?: return false
        val w = parts[2].toFloatOrNull() ?: return false
        val g = parts[3].split(',').mapNotNull { it.toFloatOrNull() }
        if (g.size != DSP_BANDS.size) return false
        gainsRef = g.toFloatArray()
        bassDb = b.coerceIn(-8f, 8f)
        clarityDb = c.coerceIn(-6f, 6f)
        width = w.coerceIn(0.5f, DspAudioProcessor.MAX_WIDTH)
        styleId = CUSTOM_ID
        enabled = true
        tuningOnly = false
        revision++
        return true
    }
}
