/// 音效包预设（对标 QQ 音乐的音效广场）。
///
/// 一个预设不只是 10 段 EQ：它同时描述低音增强（BassBoost）、
/// 虚拟环绕（Virtualizer）、环境混响（PresetReverb）和响度补偿
/// （LoudnessEnhancer）。点一下就把整条效果链切过去，这才是「音效」
/// 而不是「调均衡器」。
///
/// 这里刻意不 import Flutter：纯数据 + 纯函数，可以直接用 dart test 验。
/// 图标用字符串名，UI 层再映射到 IconData。
class SoundPreset {
  const SoundPreset({
    required this.id,
    required this.name,
    required this.subtitle,
    required this.group,
    required this.icon,
    required this.gains,
    this.bass = 0,
    this.virtualizer = 0,
    this.reverb = 0,
    this.loudness = 0,
    this.eqEnabled = true,
  });

  final String id;
  final String name;
  final String subtitle;
  final String group;

  /// 图标名，见 `audio_effects.dart` 的 `_iconOf`。
  final String icon;

  /// 10 段目标增益（dB），从 31Hz 到 16kHz 大致等比铺开。
  final List<double> gains;

  /// BassBoost.setStrength，0..1000。
  final int bass;

  /// Virtualizer.setStrength，0..1000。
  final int virtualizer;

  /// PresetReverb.setPreset，0 = 不加混响，1..6 = SMALLROOM..PLATE。
  final int reverb;

  /// LoudnessEnhancer 目标增益（dB），0 = 关闭。
  final double loudness;

  /// false 表示绕过均衡器（「原声」用）。
  final bool eqEnabled;

  bool get hasChain => bass > 0 || virtualizer > 0 || reverb > 0;

  /// 把 10 段预设线性插值到设备真实的频段数（一般是 5 段）。
  /// 用插值而不是取整采样，5 段设备上曲线不会变成台阶。
  List<double> forBands(int bandCount) {
    if (bandCount <= 0) return <double>[];
    if (bandCount == 1) return <double>[gains[gains.length ~/ 2]];
    return <double>[
      for (int i = 0; i < bandCount; i++)
        _at(i * (gains.length - 1) / (bandCount - 1)),
    ];
  }

  double _at(double pos) {
    final int lo = pos.floor();
    final int hi = pos.ceil().clamp(0, gains.length - 1);
    final double f = pos - lo;
    return gains[lo] + (gains[hi] - gains[lo]) * f;
  }
}

const List<String> kSoundGroups = <String>['精选', '流派', '场景'];

/// 「自定义」：用户手调过任意一项之后就落到这个 id，不再高亮任何预设。
const String kCustomSoundPreset = 'custom';

const List<SoundPreset> kSoundPresets = <SoundPreset>[
  // ---------------------------------------------------------------- 精选
  SoundPreset(
    id: 'off',
    name: '原声',
    subtitle: '关闭所有音效，保留录音原貌',
    group: '精选',
    icon: 'original',
    gains: <double>[0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    eqEnabled: false,
  ),
  SoundPreset(
    id: 'galaxy',
    name: '银河全景',
    subtitle: '宽声场 + 音乐厅混响，适合大编制',
    group: '精选',
    icon: 'galaxy',
    gains: <double>[-1, 0, 1, 2, 0, -1, 0, 1, 2, 1],
    bass: 200,
    virtualizer: 700,
    reverb: 5,
    loudness: 2.5,
  ),
  SoundPreset(
    id: 'viper',
    name: '超清人声',
    subtitle: '抬中频、压低频浑浊，人声贴耳',
    group: '精选',
    icon: 'vocal',
    gains: <double>[-3, -2, -1, 2, 4, 4, 3, 2, 1, 0],
    bass: 80,
    virtualizer: 300,
    loudness: 3,
  ),
  SoundPreset(
    id: 'cinema',
    name: '影院环绕',
    subtitle: '大空间纵深 + 低频氛围',
    group: '精选',
    icon: 'cinema',
    gains: <double>[4, 3, 1, 0, -1, 0, 1, 2, 2, 1],
    bass: 350,
    virtualizer: 820,
    reverb: 3,
    loudness: 2,
  ),
  SoundPreset(
    id: 'bassplus',
    name: '超重低音',
    subtitle: '低频冲击 + 响度补偿',
    group: '精选',
    icon: 'bass',
    gains: <double>[7, 6, 5, 3, 0, -1, -2, -2, -1, 0],
    bass: 950,
    virtualizer: 250,
    loudness: 4,
  ),
  SoundPreset(
    id: 'live',
    name: '现场 Live',
    subtitle: '舞台纵深与观众包围感',
    group: '精选',
    icon: 'live',
    gains: <double>[2, 2, 1, 0, 0, 1, 2, 3, 3, 2],
    bass: 220,
    virtualizer: 520,
    reverb: 4,
    loudness: 2.5,
  ),
  SoundPreset(
    id: 'hifi',
    name: 'HiFi 纯净',
    subtitle: '不染色，只补一点点响度',
    group: '精选',
    icon: 'hifi',
    gains: <double>[0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    loudness: 1.5,
  ),
  SoundPreset(
    id: 'vocal',
    name: '清澈人声',
    subtitle: '干声靠前，齿音收一收',
    group: '精选',
    icon: 'vocal',
    gains: <double>[-2, -2, -1, 1, 3, 4, 3, 1, 0, -1],
    virtualizer: 180,
    reverb: 1,
    loudness: 2.5,
  ),

  // ---------------------------------------------------------------- 流派
  SoundPreset(
    id: 'pop',
    name: '流行',
    subtitle: '中高频明亮，人声突出',
    group: '流派',
    icon: 'pop',
    gains: <double>[-1, 2, 4, 4, 1, -1, -2, -1, 0, -1],
    loudness: 1.5,
  ),
  SoundPreset(
    id: 'rock',
    name: '摇滚',
    subtitle: '双端抬升，吉他与鼓更有力',
    group: '流派',
    icon: 'rock',
    gains: <double>[5, 3, -1, -3, -2, 1, 3, 5, 5, 5],
    bass: 250,
    loudness: 2,
  ),
  SoundPreset(
    id: 'jazz',
    name: '爵士',
    subtitle: '低频温润，铜管不刺',
    group: '流派',
    icon: 'jazz',
    gains: <double>[3, 2, 1, 2, -1, -1, 0, 1, 2, 3],
    bass: 150,
  ),
  SoundPreset(
    id: 'classical',
    name: '古典',
    subtitle: '克制染色，保留动态',
    group: '流派',
    icon: 'classical',
    gains: <double>[0, 0, 0, -1, -1, 0, 1, 2, 2, 2],
    loudness: 1,
  ),
  SoundPreset(
    id: 'electronic',
    name: '电子',
    subtitle: '次低频与高频空气感',
    group: '流派',
    icon: 'electronic',
    gains: <double>[6, 4, 1, -2, -1, 1, 2, 3, 4, 5],
    bass: 600,
    virtualizer: 300,
  ),
  SoundPreset(
    id: 'dance',
    name: '舞曲',
    subtitle: '强调拍点与节奏低频',
    group: '流派',
    icon: 'dance',
    gains: <double>[6, 5, 3, 0, -1, 0, 1, 3, 4, 4],
    bass: 700,
  ),
  SoundPreset(
    id: 'folk',
    name: '民谣',
    subtitle: '木吉他与近距离人声',
    group: '流派',
    icon: 'folk',
    gains: <double>[1, 1, 2, 2, 1, 0, 1, 2, 2, 1],
    reverb: 1,
  ),
  SoundPreset(
    id: 'blues',
    name: '蓝调',
    subtitle: '中低频厚度，口琴不冲',
    group: '流派',
    icon: 'blues',
    gains: <double>[3, 2, 0, 0, 1, 2, 1, 1, 2, 2],
    bass: 120,
  ),
  SoundPreset(
    id: 'hiphop',
    name: '说唱',
    subtitle: '808 低频 + 清晰咬字',
    group: '流派',
    icon: 'hiphop',
    gains: <double>[7, 6, 3, 1, -1, 0, 1, 2, 2, 1],
    bass: 850,
  ),
  SoundPreset(
    id: 'light',
    name: '轻音乐',
    subtitle: '柔和通透，长时间聆听',
    group: '流派',
    icon: 'light',
    gains: <double>[0, 1, 1, 0, 0, 1, 2, 2, 1, 0],
    loudness: 1,
  ),
  SoundPreset(
    id: 'metal',
    name: '金属',
    subtitle: '失真吉他中高频与底鼓',
    group: '流派',
    icon: 'metal',
    gains: <double>[6, 4, 0, -2, -1, 1, 3, 5, 5, 5],
    bass: 350,
  ),
  SoundPreset(
    id: 'rnb',
    name: 'R&B',
    subtitle: '低频律动 + 顺滑人声',
    group: '流派',
    icon: 'rnb',
    gains: <double>[4, 3, 1, 0, -1, 0, 2, 3, 2, 1],
    bass: 450,
  ),

  // ---------------------------------------------------------------- 场景
  SoundPreset(
    id: 'headphone',
    name: '耳机',
    subtitle: '默认宽声场，久听不累',
    group: '场景',
    icon: 'headphone',
    gains: <double>[0, 1, 2, 1, 0, 0, 1, 2, 1, 0],
    virtualizer: 620,
  ),
  SoundPreset(
    id: 'speaker',
    name: '外放',
    subtitle: '补中频，压掉小喇叭的轰鸣',
    group: '场景',
    icon: 'speaker',
    gains: <double>[-2, -1, 0, 2, 3, 3, 2, 1, 0, -1],
    bass: 100,
    loudness: 3,
  ),
  SoundPreset(
    id: 'car',
    name: '车载',
    subtitle: '抵消路噪，抬低频与响度',
    group: '场景',
    icon: 'car',
    gains: <double>[4, 3, 1, 0, -1, 0, 1, 2, 2, 1],
    bass: 400,
    virtualizer: 200,
    loudness: 3,
  ),
  SoundPreset(
    id: 'concert',
    name: '演唱会',
    subtitle: '大厅混响 + 环绕观众席',
    group: '场景',
    icon: 'concert',
    gains: <double>[3, 2, 1, 0, 0, 1, 2, 3, 3, 2],
    virtualizer: 600,
    reverb: 4,
    loudness: 2,
  ),
  SoundPreset(
    id: 'theater',
    name: '剧场',
    subtitle: '对白清楚，空间感克制',
    group: '场景',
    icon: 'theater',
    gains: <double>[2, 1, 0, -1, 0, 1, 2, 2, 1, 0],
    virtualizer: 480,
    reverb: 3,
  ),
  SoundPreset(
    id: 'bathroom',
    name: '浴室',
    subtitle: '短促板式混响，磁砖反射',
    group: '场景',
    icon: 'bathroom',
    gains: <double>[1, 1, 0, -1, 0, 1, 2, 2, 1, 0],
    virtualizer: 300,
    reverb: 6,
  ),
  SoundPreset(
    id: 'ktv',
    name: 'KTV',
    subtitle: '人声靠前 + 包房混响',
    group: '场景',
    icon: 'ktv',
    gains: <double>[2, 1, 0, 1, 3, 3, 2, 1, 0, -1],
    virtualizer: 350,
    reverb: 5,
    loudness: 2,
  ),
  SoundPreset(
    id: 'sleep',
    name: '睡前',
    subtitle: '两端收窄，音量更平和',
    group: '场景',
    icon: 'sleep',
    gains: <double>[-3, -2, -1, 0, 1, 1, 0, -1, -2, -3],
    loudness: 1,
  ),
  SoundPreset(
    id: 'workout',
    name: '运动',
    subtitle: '强拍点，节奏感拉满',
    group: '场景',
    icon: 'workout',
    gains: <double>[6, 5, 3, 0, -1, 0, 1, 2, 3, 3],
    bass: 700,
    loudness: 2.5,
  ),
  SoundPreset(
    id: 'study',
    name: '书房',
    subtitle: '不抢注意力，背景听',
    group: '场景',
    icon: 'study',
    gains: <double>[-1, 0, 1, 1, 0, 0, 1, 1, 0, -1],
    loudness: 1,
  ),
];

SoundPreset soundPresetById(String id) => kSoundPresets.firstWhere(
      (SoundPreset p) => p.id == id,
      orElse: () => kSoundPresets.first,
    );
