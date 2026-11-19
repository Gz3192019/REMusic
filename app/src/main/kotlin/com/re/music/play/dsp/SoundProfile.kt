package com.re.music.play.dsp

/**
 * 音效风格：一套参数同时喂给两条链——
 * 1. [DspAudioProcessor]（自研 DSP，媒体流解码后、进 AudioTrack 前处理，精确可控）；
 * 2. 系统 audiofx（低音增强 / 混响 / 响度），在 DSP 之后再做一层染色。
 *
 * 为什么不直接调手机的杜比/DTS：那是厂商在 HAL 层的 effect，
 * 第三方 App 只能通过隐藏的 `AudioEffect(Descriptor)` 构造句柄，Android 9 起被 hiddenapi 拦掉。
 * 所以这里用「自己算」的方式把听感做出来，厂商音效交给用户在系统设置里开（见 VendorSound）。
 *
 * 频段固定 10 段，与 [com.re.music.play.EqPreset] 的曲线口径一致，
 * 落不到设备真实频段也不用管——DSP 的 biquad 是自由频率，不依赖厂家的 EQ 实现。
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
    /** 立体声宽度，1.0 = 原样，>1 更宽，<1 更收。 */
    val width: Float = 1f,
    /** 软限幅，防止低音拉高后削波；HiFi 纯净档可以关。 */
    val limiter: Boolean = true,
    /** 系统 BassBoost strength（0..1000），0 = 不动系统 effect。 */
    val systemBass: Int = 0,
    /** PresetReverb 编号，0 = 无混响。 */
    val reverb: Int = 0,
    /** 系统响度增强（dB）。 */
    val loudnessDb: Double = 0.0,
)

/** DSP 频段中心频率（Hz）。 */
val DSP_BANDS: FloatArray = floatArrayOf(
    31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f,
)

object SoundStyles {

    const val OFF_ID = "off"

    val all: List<SoundStyle> = listOf(
        SoundStyle(
            id = OFF_ID,
            name = "原声",
            subtitle = "关掉 DSP 与系统音效，听见解码器本来的样子",
            gains = List(10) { 0f },
            limiter = false,
        ),
        SoundStyle(
            id = "atmos",
            name = "全景声",
            subtitle = "宽声场 + 低频包围，杜比全景声那种「头顶也有声」的听感",
            gains = listOf(3f, 4f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 2f),
            bassDb = 3.5f,
            clarityDb = 1.5f,
            width = 1.55f,
            systemBass = 260,
            reverb = 4,
            loudnessDb = 2.0,
        ),
        SoundStyle(
            id = "dtsx",
            name = "DTS:X 风格",
            subtitle = "分离度优先：声像拉宽、细节前移，DTS 系那种锋利感",
            gains = listOf(2f, 3f, 1f, -1f, -1f, 0f, 1f, 3f, 4f, 3f),
            bassDb = 2.5f,
            clarityDb = 1.0f,
            width = 1.75f,
            systemBass = 180,
            reverb = 3,
            loudnessDb = 1.5,
        ),
        SoundStyle(
            id = "vocal",
            name = "清澈人声",
            subtitle = "齿音收一收、中频抬起来，人声贴耳",
            gains = listOf(-2f, -1f, 0f, 1f, 2f, 3f, 3f, 2f, 0f, -1f),
            bassDb = -1.5f,
            clarityDb = 4.5f,
            width = 1.05f,
        ),
        SoundStyle(
            id = "bass",
            name = "超重低音",
            subtitle = "下潜与冲击力优先，鼓点砸得下去",
            gains = listOf(8f, 7f, 5f, 2f, -1f, -1f, -1f, 0f, 1f, 0f),
            bassDb = 8f,
            width = 1.0f,
            systemBass = 520,
            loudnessDb = 2.5,
        ),
        SoundStyle(
            id = "wide3d",
            name = "3D 丽音",
            subtitle = "极致声场，耳机里像坐在舞台中央",
            gains = listOf(1f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 3f, 2f),
            bassDb = 1.5f,
            clarityDb = 1.0f,
            width = 1.9f,
            reverb = 5,
        ),
        SoundStyle(
            id = "hifi",
            name = "HiFi 母带",
            subtitle = "完全不染色，只做位深对齐——给好录音留空间",
            gains = List(10) { 0f },
            limiter = false,
        ),
        SoundStyle(
            id = "edm",
            name = "动感电音",
            subtitle = "次低频与高频空气感同时拉满，适合电子与舞曲",
            gains = listOf(5f, 5f, 2f, -1f, -1f, 0f, 2f, 4f, 5f, 4f),
            bassDb = 5f,
            clarityDb = 1.5f,
            width = 1.25f,
            systemBass = 380,
            loudnessDb = 2.0,
        ),
        SoundStyle(
            id = "night",
            name = "夜间",
            subtitle = "压掉低频轰鸣、抬一点人声，小音量也听得清",
            gains = listOf(-4f, -3f, -1f, 1f, 3f, 3f, 2f, 1f, 0f, 0f),
            bassDb = -3f,
            clarityDb = 2f,
            width = 1.0f,
            loudnessDb = 3.0,
        ),
        SoundStyle(
            id = "outdoor",
            name = "户外",
            subtitle = "中频前推，盖过环境噪声；声场略宽一点更耐听",
            gains = listOf(-2f, -1f, 0f, 2f, 4f, 3f, 2f, 1f, 1f, 0f),
            clarityDb = 3f,
            width = 1.15f,
            loudnessDb = 4.0,
        ),
        SoundStyle(
            id = "car",
            name = "车载",
            subtitle = "补中频、收极端低频，车厢里引擎声再大也不糊",
            gains = listOf(2f, 3f, 2f, 1f, 2f, 3f, 2f, 1f, 0f, -1f),
            bassDb = 2f,
            clarityDb = 3f,
            width = 1.3f,
            systemBass = 220,
            loudnessDb = 2.0,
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

    @Volatile
    var limiter: Boolean = true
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
        width = style.width
        limiter = style.limiter
        revision++
    }

    fun disable() {
        enabled = false
        styleId = SoundStyles.OFF_ID
        gainsRef = FloatArray(DSP_BANDS.size)
        bassDb = 0f
        clarityDb = 0f
        width = 1f
        limiter = true
        revision++
    }

    fun restore(id: String) {
        val style = SoundStyles.byId(id)
        if (style == null || style.id == SoundStyles.OFF_ID) disable() else apply(style)
    }

    /**
     * 只改立体声宽度，其它参数（EQ / 低音 / 人声）留着。
     *
     * 给「用户手动开系统环绕」这条路径用：宽度已经在系统那层做了，
     * 这里把 mid/side 收到 1.0 让位。两层同时开会把中置声像推塌，反而糊。
     */
    fun setWidth(value: Float) {
        val next = value.coerceIn(0.5f, 2f)
        if (next == width) return
        width = next
        revision++
    }
}
