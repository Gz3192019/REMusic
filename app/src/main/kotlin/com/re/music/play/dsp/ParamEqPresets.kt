package com.re.music.play.dsp

/**
 * 音效页小尾巴（v1.0.130）：参数均衡器内置曲风预设包。
 *
 * 全部使用 RBJ 标准增益型滤波（LowShelf / Peak / HighShelf）做听感调音，避免低通/陷波等滤波器
 * 在误触一键套用后把整段频带直接砍掉；每套都配负前级预留叠加余量，交由现有 DspAudioProcessor
 * 的 limiter 与软膝保护兜底，纯 JVM 可调可测。
 */
object ParamEqPresets {

    data class Preset(
        val id: String,
        val label: String,
        val desc: String,
        val preampDb: Float,
        val bands: List<ParamEqBand>,
    ) {
        fun applyTo(base: ParametricEqConfig): ParametricEqConfig = ParametricEqConfig(
            enabled = true,
            preampDb = preampDb,
            bands = bands.map { it.sanitized() },
        ).sanitized()
    }

    private fun peak(freq: Float, gain: Float, q: Float = 1.2f) =
        ParamEqBand(type = ParamEqFilterType.PEAK, freqHz = freq, gainDb = gain, q = q)

    private fun lowShelf(freq: Float, gain: Float) =
        ParamEqBand(type = ParamEqFilterType.LOW_SHELF, freqHz = freq, gainDb = gain)

    private fun highShelf(freq: Float, gain: Float) =
        ParamEqBand(type = ParamEqFilterType.HIGH_SHELF, freqHz = freq, gainDb = gain)

    val presets: List<Preset> = listOf(
        Preset(
            id = "pop_vocal",
            label = "流行人声",
            desc = "突出人声存在感与齿音清晰度",
            preampDb = -2.5f,
            bands = listOf(
                lowShelf(80f, -1.5f),
                peak(220f, -1.5f, 1.4f),
                peak(3_200f, 2.8f, 1.2f),
                highShelf(10_000f, 2.0f),
            ),
        ),
        Preset(
            id = "clear_female",
            label = "清澈女声",
            desc = "柔化低频闷感、提亮空气感",
            preampDb = -2.0f,
            bands = listOf(
                lowShelf(120f, -3.0f),
                peak(1_200f, -1.0f, 1.0f),
                peak(4_500f, 2.2f, 1.4f),
                highShelf(12_000f, 3.0f),
            ),
        ),
        Preset(
            id = "rock_live",
            label = "摇滚现场",
            desc = "紧致鼓点与吉他冲击力",
            preampDb = -3.0f,
            bands = listOf(
                lowShelf(70f, 3.5f),
                peak(400f, -1.5f, 1.0f),
                peak(2_200f, 2.5f, 1.1f),
                highShelf(9_000f, 2.0f),
            ),
        ),
        Preset(
            id = "classic_wide",
            label = "古典原声",
            desc = "平直均衡、微提两端泛音",
            preampDb = -1.5f,
            bands = listOf(
                lowShelf(60f, 1.0f),
                peak(500f, 0.8f, 0.9f),
                peak(3_000f, 0.8f, 0.9f),
                highShelf(12_000f, 1.5f),
            ),
        ),
        Preset(
            id = "bass_punch",
            label = "重低音",
            desc = "增强下潜与鼓点弹性（建议搭配限幅）",
            preampDb = -4.5f,
            bands = listOf(
                lowShelf(65f, 5.5f),
                peak(180f, 2.0f, 1.2f),
                peak(2_500f, -1.5f, 1.0f),
                highShelf(11_000f, 1.0f),
            ),
        ),
        Preset(
            id = "acg_bright",
            label = "ACG 燃曲",
            desc = "清脆高频与热血编曲层次",
            preampDb = -3.0f,
            bands = listOf(
                lowShelf(85f, 2.0f),
                peak(1_000f, -1.0f, 1.2f),
                peak(3_800f, 2.5f, 1.2f),
                highShelf(11_000f, 3.0f),
            ),
        ),
        Preset(
            id = "folk_warm",
            label = "民谣暖声",
            desc = "木吉他温暖共鸣、耐听不刺耳",
            preampDb = -2.0f,
            bands = listOf(
                lowShelf(100f, 2.0f),
                peak(700f, 1.5f, 1.1f),
                peak(4_000f, -1.5f, 1.3f),
                highShelf(10_000f, -1.0f),
            ),
        ),
        Preset(
            id = "flat_reset",
            label = "中性归零",
            desc = "一键清空染色曲线并开启参数 EQ 开关",
            preampDb = 0f,
            bands = defaultParamEqBands(),
        ),
    )
}
