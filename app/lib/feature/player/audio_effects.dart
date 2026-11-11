import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:just_audio/just_audio.dart'
    show AndroidEqualizerBand, AndroidEqualizerParameters;

import '../../core/design/tokens.dart';
import '../../core/widgets/pressable.dart';
import '../../data/player/playback_service.dart';
import '../settings/spatial_settings.dart';
import 'player_controller.dart';
import 'sound_effect_controller.dart';
import 'sound_presets.dart';

/// 均衡器预设。统一 10 段目标增益（dB），按实际频段数等比采样：
/// 设备只有 5 段就用 0/2/4/6/8 号位置，12 段就线性插值。
class EqPreset {
  const EqPreset(this.name, this.gains);

  final String name;
  final List<double> gains;

  /// 把 10 段预设映射到 [bandCount] 个频段。
  List<double> forBands(int bandCount) {
    if (bandCount <= 1) return <double>[gains.first];
    return <double>[
      for (int i = 0; i < bandCount; i++)
        gains[(i * (gains.length - 1) / (bandCount - 1)).round()],
    ];
  }
}

const List<EqPreset> kEqPresets = <EqPreset>[
  EqPreset('平直', <double>[0, 0, 0, 0, 0, 0, 0, 0, 0, 0]),
  EqPreset('流行', <double>[-1, 2, 4, 4, 1, -1, -2, -1, 0, -1]),
  EqPreset('摇滚', <double>[5, 3, -1, -3, -2, 1, 3, 5, 5, 5]),
  EqPreset('古典', <double>[0, 0, 0, -1, -1, 0, 1, 2, 2, 2]),
  EqPreset('爵士', <double>[3, 2, 1, 2, -1, -1, 0, 1, 2, 3]),
  EqPreset('重低音', <double>[7, 6, 5, 3, 0, -1, -2, -2, -1, 0]),
  EqPreset('人声增强', <double>[-2, -2, -1, 2, 4, 4, 3, 1, 0, -1]),
];

/// 音效面板：一键音效广场 / 淡入淡出 / 音调 / 响度 / 均衡器 / 低音 / 空间。
///
/// 用一个可拖动的底栏承载，往下滑能看到全部；均衡器频段数量因设备而异，
/// 进来时按需拉一次参数。一键预设会同时改 EQ、响度和原生效果链，
/// 改完再拉一次参数，手动滑杆才不会停在旧位置。
Future<void> showAudioEffectsSheet(BuildContext context) {
  return showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    builder: (BuildContext ctx) => const _AudioEffectsSheet(),
  );
}

class _AudioEffectsSheet extends ConsumerStatefulWidget {
  const _AudioEffectsSheet();

  @override
  ConsumerState<_AudioEffectsSheet> createState() => _AudioEffectsSheetState();
}

class _AudioEffectsSheetState extends ConsumerState<_AudioEffectsSheet> {
  /// 均衡器参数（频段列表）。null = 正在加载 / 不可用。
  Future<AndroidEqualizerParameters?>? _eqFuture;

  /// 当前各频段增益（dB），等参数加载后按频段数初始化。
  List<double>? _bandGains;

  @override
  void initState() {
    super.initState();
    final PlayerController controller = ref.read(playerControllerProvider);
    if (controller.equalizerAvailable) {
      _eqFuture = _loadEq(controller);
    }
  }

  Future<AndroidEqualizerParameters?> _loadEq(
      PlayerController controller) async {
    final PlaybackService? service = ref.read(playbackServiceProvider);
    final params = await service?.equalizerParameters();
    if (params == null) return null;
    if (!mounted) return params;
    // 用当前频段增益初始化滑条，避免一进来先显示全 0。
    _bandGains ??= <double>[for (final AndroidEqualizerBand b in params.bands) b.gain];
    return params;
  }

  /// 一键预设改过 EQ 之后重拉一次参数，让手动滑杆跟上新曲线。
  void _refreshEq() {
    if (!mounted) return;
    setState(() {
      _bandGains = null;
      _eqFuture = _loadEq(ref.read(playerControllerProvider));
    });
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.86,
      maxChildSize: 0.96,
      minChildSize: 0.5,
      builder: (BuildContext ctx, ScrollController scroll) {
        return Column(
          children: <Widget>[
            Padding(
              padding:
                  const EdgeInsets.fromLTRB(Insets.page, 8, Insets.page, 8),
              child: Row(
                children: <Widget>[
                  Text('音效', style: ctx.t.titleLarge),
                  const Spacer(),
                  Text(
                    '实时生效',
                    style: ctx.t.bodySmall?.copyWith(color: c.textTertiary),
                  ),
                ],
              ),
            ),
            Divider(color: c.hairline, height: 1),
            Expanded(
              child: ListView(
                controller: scroll,
                padding: const EdgeInsets.only(bottom: 32),
                children: <Widget>[
                  _PresetGallery(onApplied: _refreshEq),
                  _FadeSection(),
                  _PitchSection(),
                  _LoudnessSection(),
                  _EqualizerSection(
                    eqFuture: _eqFuture,
                    bandGains: _bandGains,
                    onBandChanged: (int i, double v) {
                      setState(() => _bandGains?[i] = v);
                    },
                  ),
                  const _SpatialSection(),
                ],
              ),
            ),
          ],
        );
      },
    );
  }
}

// ------------------------------------------------------------ 一键音效广场

const Map<String, IconData> _kPresetIcons = <String, IconData>{
  'original': Icons.waves_rounded,
  'galaxy': Icons.auto_awesome_rounded,
  'vocal': Icons.record_voice_over_rounded,
  'cinema': Icons.theaters_rounded,
  'bass': Icons.graphic_eq_rounded,
  'live': Icons.celebration_rounded,
  'hifi': Icons.high_quality_rounded,
  'pop': Icons.music_note_rounded,
  'rock': Icons.bolt_rounded,
  'jazz': Icons.local_bar_rounded,
  'classical': Icons.menu_book_rounded,
  'electronic': Icons.blur_on_rounded,
  'dance': Icons.celebration_rounded,
  'folk': Icons.spa_rounded,
  'blues': Icons.album_rounded,
  'hiphop': Icons.mic_rounded,
  'light': Icons.waves_rounded,
  'metal': Icons.bolt_rounded,
  'rnb': Icons.headphones_rounded,
  'headphone': Icons.headphones_rounded,
  'speaker': Icons.speaker_rounded,
  'car': Icons.directions_car_rounded,
  'concert': Icons.celebration_rounded,
  'theater': Icons.theaters_rounded,
  'bathroom': Icons.blur_on_rounded,
  'ktv': Icons.mic_rounded,
  'sleep': Icons.bedtime_rounded,
  'workout': Icons.fitness_center_rounded,
  'study': Icons.menu_book_rounded,
};

IconData _iconOf(String key) => _kPresetIcons[key] ?? Icons.graphic_eq_rounded;

/// 音效广场：按「精选 / 流派 / 场景」分组，点一张卡就切整套效果链。
class _PresetGallery extends ConsumerStatefulWidget {
  const _PresetGallery({required this.onApplied});

  final VoidCallback onApplied;

  @override
  ConsumerState<_PresetGallery> createState() => _PresetGalleryState();
}

class _PresetGalleryState extends ConsumerState<_PresetGallery> {
  String _group = kSoundGroups.first;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final SoundEffectState current = ref.watch(soundEffectProvider);
    final String status = current.isCustom
        ? '当前：自定义'
        : '当前：${current.preset!.name} · 点选即生效';

    return _SectionCard(
      title: '音效广场',
      subtitle: status,
      children: <Widget>[
        const SizedBox(height: 12),
        Wrap(
          spacing: 8,
          children: <Widget>[
            for (final String g in kSoundGroups)
              _ChoiceChip(
                label: g,
                selected: _group == g,
                onTap: () => setState(() => _group = g),
              ),
          ],
        ),
        const SizedBox(height: 12),
        LayoutBuilder(
          builder: (BuildContext context, BoxConstraints constraints) {
            final double cardWidth = (constraints.maxWidth - 10) / 2;
            return Wrap(
              spacing: 10,
              runSpacing: 10,
              children: <Widget>[
                for (final SoundPreset p in kSoundPresets)
                  if (p.group == _group)
                    SizedBox(
                      width: cardWidth,
                      child: _PresetCard(
                        preset: p,
                        selected: current.presetId == p.id,
                        onTap: () async {
                          await ref
                              .read(soundEffectProvider.notifier)
                              .apply(p);
                          widget.onApplied();
                        },
                      ),
                    ),
              ],
            );
          },
        ),
        const SizedBox(height: 10),
        Text(
          '预设会同时切换均衡器、响度、低音增强、虚拟环绕与混响；'
          '下面任意手动调整都会切到「自定义」。',
          style: context.t.bodySmall?.copyWith(
            color: c.textTertiary,
            fontSize: 11.5,
            height: 1.5,
          ),
        ),
      ],
    );
  }
}

class _PresetCard extends StatelessWidget {
  const _PresetCard({
    required this.preset,
    required this.selected,
    required this.onTap,
  });

  final SoundPreset preset;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: AnimatedContainer(
        duration: Motion.quick,
        curve: Motion.standard,
        height: 74,
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 10),
        decoration: BoxDecoration(
          color: selected ? c.accentSoft : c.surfaceHigh,
          borderRadius: Radii.card,
          border: Border.all(
            color: selected
                ? c.accent.withValues(alpha: 0.65)
                : c.hairline,
            width: selected ? 1.2 : 1,
          ),
        ),
        child: Row(
          children: <Widget>[
            Icon(
              _iconOf(preset.icon),
              size: 20,
              color: selected ? c.accent : c.textSecondary,
            ),
            const SizedBox(width: 9),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisAlignment: MainAxisAlignment.center,
                children: <Widget>[
                  Text(
                    preset.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: context.t.titleSmall?.copyWith(
                      fontSize: 13,
                      fontWeight: FontWeight.w600,
                      color: selected ? c.accent : c.text,
                    ),
                  ),
                  const SizedBox(height: 3),
                  Text(
                    preset.subtitle,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: context.t.bodySmall?.copyWith(
                      color: c.textTertiary,
                      fontSize: 10.5,
                      height: 1.25,
                    ),
                  ),
                ],
              ),
            ),
            if (selected)
              Icon(Icons.check_circle_rounded, size: 16, color: c.accent),
          ],
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------- 淡入淡出

class _FadeSection extends ConsumerStatefulWidget {
  const _FadeSection();

  @override
  ConsumerState<_FadeSection> createState() => _FadeSectionState();
}

class _FadeSectionState extends ConsumerState<_FadeSection> {
  static const List<(int, String)> _presets = <(int, String)>[
    (100, '0.1s'),
    (200, '0.2s'),
    (400, '0.4s'),
    (800, '0.8s'),
  ];

  @override
  Widget build(BuildContext context) {
    final bool enabled = ref.watch(playerControllerProvider).fadeEnabled;
    final Duration duration = ref.watch(playerControllerProvider).fadeDuration;

    return _SectionCard(
      title: '淡入淡出',
      subtitle: '播放淡入、暂停淡出，切换不生硬',
      trailing: _MiniSwitch(
        value: enabled,
        onChanged: (bool v) =>
            ref.read(playerControllerProvider).setFadeEnabled(v),
      ),
      children: <Widget>[
        if (enabled)
          Padding(
            padding: const EdgeInsets.only(top: 12),
            child: Wrap(
              spacing: 8,
              children: <Widget>[
                for (final (int ms, String label) in _presets)
                  _ChoiceChip(
                    label: label,
                    selected: duration.inMilliseconds == ms,
                    onTap: () => ref
                        .read(playerControllerProvider)
                        .setFadeDuration(Duration(milliseconds: ms)),
                  ),
              ],
            ),
          ),
      ],
    );
  }
}

// ---------------------------------------------------------------- 音调

class _PitchSection extends ConsumerWidget {
  const _PitchSection();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final double pitch = ref.watch(pitchProvider).valueOrNull ?? 1.0;

    return _SectionCard(
      title: '音调',
      subtitle: '1.0 原调，可低八度或高八度',
      children: <Widget>[
        Row(
          children: <Widget>[
            Expanded(
              child: Slider(
                value: pitch.clamp(0.5, 2.0),
                min: 0.5,
                max: 2.0,
                divisions: 30,
                label: '${pitch.toStringAsFixed(2)}x',
                onChanged: (double v) {
                  ref.read(playerControllerProvider).setPitch(v);
                  ref.read(soundEffectProvider.notifier).markCustom();
                },
              ),
            ),
            SizedBox(
              width: 56,
              child: Text(
                '${pitch.toStringAsFixed(2)}x',
                textAlign: TextAlign.end,
                style: context.t.bodySmall?.copyWith(
                  color: c.textSecondary,
                  fontFeatures: kTabularFigures,
                ),
              ),
            ),
          ],
        ),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: <Widget>[
              Text('低',
                  style: context.t.bodySmall?.copyWith(color: c.textTertiary)),
              TextButton(
                onPressed: () =>
                    ref.read(playerControllerProvider).setPitch(1.0),
                child: const Text('还原'),
              ),
              Text('高',
                  style: context.t.bodySmall?.copyWith(color: c.textTertiary)),
            ],
          ),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------- 响度增强

class _LoudnessSection extends ConsumerWidget {
  const _LoudnessSection();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final PlayerController controller = ref.read(playerControllerProvider);
    if (!controller.loudnessAvailable) return const SizedBox.shrink();

    final double gain = ref.watch(loudnessGainProvider).valueOrNull ?? 0;

    return _SectionCard(
      title: '响度增强',
      subtitle: '抬升整体响度，小音量下更饱满',
      children: <Widget>[
        Row(
          children: <Widget>[
            Expanded(
              child: Slider(
                value: gain.clamp(0.0, 10.0),
                min: 0,
                max: 10,
                divisions: 20,
                label: '+${gain.toStringAsFixed(1)} dB',
                onChanged: (double v) {
                  ref.read(playerControllerProvider).setLoudnessGain(v);
                  ref.read(soundEffectProvider.notifier).markCustom();
                  if (v > 0) {
                    ref.read(playerControllerProvider).setLoudnessEnabled(true);
                  } else {
                    ref
                        .read(playerControllerProvider)
                        .setLoudnessEnabled(false);
                  }
                },
              ),
            ),
            SizedBox(
              width: 56,
              child: Text(
                '+${gain.toStringAsFixed(1)}',
                textAlign: TextAlign.end,
                style: context.t.bodySmall?.copyWith(
                  color: c.textSecondary,
                  fontFeatures: kTabularFigures,
                ),
              ),
            ),
          ],
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------- 均衡器

class _EqualizerSection extends ConsumerStatefulWidget {
  const _EqualizerSection({
    required this.eqFuture,
    required this.bandGains,
    required this.onBandChanged,
  });

  final Future<AndroidEqualizerParameters?>? eqFuture;
  final List<double>? bandGains;
  final void Function(int index, double gain) onBandChanged;

  @override
  ConsumerState<_EqualizerSection> createState() => _EqualizerSectionState();
}

class _EqualizerSectionState extends ConsumerState<_EqualizerSection> {
  // 一键音效包也走均衡器，所以面板打开时默认按「已启用」显示；
  // 选中「原声」会由下面的 listen 关掉。
  bool _enabled = true;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final PlayerController controller = ref.read(playerControllerProvider);
    ref.listen<SoundEffectState>(soundEffectProvider,
        (SoundEffectState? prev, SoundEffectState next) {
      final SoundPreset? p = next.preset;
      if (p != null && p.eqEnabled != _enabled) {
        setState(() => _enabled = p.eqEnabled);
      }
    });
    if (!controller.equalizerAvailable) {
      return _SectionCard(
        title: '均衡器',
        subtitle: '当前设备不支持（仅 Android）',
        children: const <Widget>[],
      );
    }

    final Future<AndroidEqualizerParameters?>? eq = widget.eqFuture;
    if (eq == null) return const SizedBox.shrink();

    return _SectionCard(
      title: '均衡器',
      subtitle: '频段增益，单位 dB',
      trailing: _MiniSwitch(
        value: _enabled,
        onChanged: (bool v) {
          setState(() => _enabled = v);
          controller.setEqualizerEnabled(v);
        },
      ),
      children: <Widget>[
        Padding(
          padding: const EdgeInsets.only(top: 12),
          child: Wrap(
            spacing: 8,
            runSpacing: 8,
            children: <Widget>[
              for (final EqPreset preset in kEqPresets)
                _ChoiceChip(
                  label: preset.name,
                  selected: false,
                  onTap: () => _applyPreset(controller, preset),
                ),
            ],
          ),
        ),
        FutureBuilder<AndroidEqualizerParameters?>(
          future: eq,
          builder: (BuildContext context,
              AsyncSnapshot<AndroidEqualizerParameters?> snap) {
            if (snap.connectionState != ConnectionState.done) {
              return const Padding(
                padding: EdgeInsets.symmetric(vertical: 24),
                child: Center(
                  child: SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  ),
                ),
              );
            }
            final AndroidEqualizerParameters? params = snap.data;
            if (params == null || params.bands.isEmpty) {
              return Padding(
                padding: const EdgeInsets.symmetric(vertical: 16),
                child: Text(
                  '读取均衡器参数失败，可能是不支持的设备',
                  style: context.t.bodySmall?.copyWith(color: c.textTertiary),
                ),
              );
            }
            final List<double> gains = widget.bandGains ??
                <double>[for (final b in params.bands) b.gain];
            return Column(
              children: <Widget>[
                for (int i = 0; i < params.bands.length; i++)
                  _BandSlider(
                    band: params.bands[i],
                    gain: gains.length > i ? gains[i] : 0,
                    minDb: params.minDecibels,
                    maxDb: params.maxDecibels,
                    enabled: _enabled,
                    onChanged: (double v) {
                      widget.onBandChanged(i, v);
                      controller.setEqualizerBandGain(i, v);
                      ref.read(soundEffectProvider.notifier).markCustom();
                    },
                  ),
              ],
            );
          },
        ),
      ],
    );
  }

  void _applyPreset(PlayerController controller, EqPreset preset) {
    final Future<AndroidEqualizerParameters?>? eq = widget.eqFuture;
    if (eq == null) return;
    ref.read(soundEffectProvider.notifier).markCustom();
    eq.then((AndroidEqualizerParameters? params) {
      if (params == null) return;
      final List<double> gains = preset.forBands(params.bands.length);
      for (int i = 0; i < params.bands.length; i++) {
        controller.setEqualizerBandGain(i, gains[i]);
      }
      if (mounted) {
        setState(() {
          _bandGainsNow(gains);
          _enabled = true;
        });
        controller.setEqualizerEnabled(true);
      }
    });
  }

  void _bandGainsNow(List<double> gains) {
    // 把预设结果写回父组件持有的 _bandGains，让滑块位置同步。
    for (int i = 0; i < gains.length; i++) {
      widget.onBandChanged(i, gains[i]);
    }
  }
}

class _BandSlider extends StatelessWidget {
  const _BandSlider({
    required this.band,
    required this.gain,
    required this.minDb,
    required this.maxDb,
    required this.enabled,
    required this.onChanged,
  });

  final AndroidEqualizerBand band;
  final double gain;
  final double minDb;
  final double maxDb;
  final bool enabled;
  final ValueChanged<double> onChanged;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final String freq = band.centerFrequency >= 1000
        ? '${(band.centerFrequency / 1000).toStringAsFixed(1)}kHz'
        : '${band.centerFrequency.round()}Hz';
    return Row(
      children: <Widget>[
        SizedBox(
          width: 44,
          child: Text(
            freq,
            style: context.t.bodySmall?.copyWith(
              color: c.textTertiary,
              fontSize: 11,
              fontFeatures: kTabularFigures,
            ),
          ),
        ),
        Expanded(
          child: Slider(
            value: gain.clamp(minDb, maxDb),
            min: minDb,
            max: maxDb,
            label: '${gain.toStringAsFixed(1)} dB',
            onChanged: enabled ? onChanged : null,
          ),
        ),
        SizedBox(
          width: 44,
          child: Text(
            '${gain >= 0 ? '+' : ''}${gain.toStringAsFixed(1)}',
            textAlign: TextAlign.end,
            style: context.t.bodySmall?.copyWith(
              color: c.textSecondary,
              fontSize: 11,
              fontFeatures: kTabularFigures,
            ),
          ),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------- 通用小组件

/// 原生效果链：Virtualizer（双耳虚拟环绕）+ PresetReverb（环境混响）+
/// BassBoost（低音增强）。杜比/DTS 是解码授权，普通 App 拿不到；
/// 但这三个是 AOSP 标准接口，挂在全局输出 session 0 即可生效。
class _SpatialSection extends ConsumerWidget {
  const _SpatialSection();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final SpatialSettings s = ref.watch(spatialSettingsProvider);
    final bool available =
        ref.watch(spatialAvailableProvider).valueOrNull ?? false;

    void touched() => ref.read(soundEffectProvider.notifier).markCustom();

    return _SectionCard(
      title: '空间与低音',
      subtitle: available
          ? '虚拟环绕 + 环境混响 + 低音增强（系统 AudioEffect，实时生效）'
          : '这台设备/系统没有暴露 AudioEffect 效果；开关仍可设置，但不会出声',
      trailing: _MiniSwitch(
        value: s.enabled,
        onChanged: (bool v) {
          ref.read(spatialSettingsProvider.notifier).setEnabled(v);
          touched();
        },
      ),
      children: <Widget>[
        Text('声场预设', style: context.t.bodySmall),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: <Widget>[
            for (final SpatialPreset p in SpatialPreset.all)
              _ChoiceChip(
                label: p.label,
                selected: s.enabled && s.presetId == p.id && s.reverb < 0,
                onTap: () {
                  ref
                      .read(spatialSettingsProvider.notifier)
                      .setPreset(p.id);
                  touched();
                },
              ),
          ],
        ),
        const SizedBox(height: 14),
        Row(
          children: <Widget>[
            Text('环绕强度', style: context.t.bodySmall),
            const Spacer(),
            Text(
              '${(s.strength / 10).round()}%',
              style: context.t.bodySmall?.copyWith(
                color: c.accent,
                fontFeatures: kTabularFigures,
              ),
            ),
          ],
        ),
        Slider(
          value: s.strength / 1000,
          onChanged: (double v) {
            ref
                .read(spatialSettingsProvider.notifier)
                .setStrength((v * 1000).round());
            touched();
          },
        ),
        const SizedBox(height: 4),
        Row(
          children: <Widget>[
            Text('低音增强', style: context.t.bodySmall),
            const Spacer(),
            Text(
              '${(s.bass / 10).round()}%',
              style: context.t.bodySmall?.copyWith(
                color: c.accent,
                fontFeatures: kTabularFigures,
              ),
            ),
          ],
        ),
        Slider(
          value: s.bass / 1000,
          onChanged: (double v) {
            ref
                .read(spatialSettingsProvider.notifier)
                .setBass((v * 1000).round());
            touched();
          },
        ),
        Text(
          '说明：效果作用于系统全局输出（audioSession 0），戴耳机时最明显；'
          '关闭开关即可完全释放。不同 ROM 的实现强度会有差异。',
          style: context.t.bodySmall?.copyWith(
            color: c.textTertiary,
            fontSize: 11.5,
            height: 1.5,
          ),
        ),
      ],
    );
  }
}

class _SectionCard extends StatelessWidget {
  const _SectionCard({
    required this.title,
    this.subtitle,
    this.trailing,
    required this.children,
  });

  final String title;
  final String? subtitle;
  final Widget? trailing;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Container(
      margin: const EdgeInsets.fromLTRB(Insets.page, 10, Insets.page, 0),
      padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
      decoration: BoxDecoration(
        color: c.surface,
        borderRadius: Radii.card,
        border: Border.all(color: c.hairline),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Row(
            children: <Widget>[
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Text(title, style: context.t.titleMedium),
                    if (subtitle != null) ...<Widget>[
                      const SizedBox(height: 2),
                      Text(
                        subtitle!,
                        style: context.t.bodySmall
                            ?.copyWith(color: c.textTertiary, fontSize: 11.5),
                      ),
                    ],
                  ],
                ),
              ),
              if (trailing != null) trailing!,
            ],
          ),
          ...children,
        ],
      ),
    );
  }
}

class _MiniSwitch extends StatelessWidget {
  const _MiniSwitch({required this.value, required this.onChanged});

  final bool value;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: () => onChanged(!value),
      haptic: true,
      child: AnimatedContainer(
        duration: Motion.quick,
        curve: Motion.standard,
        width: 44,
        height: 26,
        padding: const EdgeInsets.all(3),
        decoration: BoxDecoration(
          color: value ? c.accent : c.surfaceHigh,
          borderRadius: BorderRadius.circular(Radii.pill),
          border: Border.all(
            color: value ? Colors.transparent : c.hairlineStrong,
          ),
        ),
        alignment: value ? Alignment.centerRight : Alignment.centerLeft,
        child: Container(
          width: 20,
          height: 20,
          decoration: BoxDecoration(
            color: Colors.white,
            shape: BoxShape.circle,
            boxShadow: <BoxShadow>[
              BoxShadow(
                color: Colors.black.withValues(alpha: 0.18),
                blurRadius: 6,
                offset: const Offset(0, 2),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ChoiceChip extends StatelessWidget {
  const _ChoiceChip({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: AnimatedContainer(
        duration: Motion.quick,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
        decoration: BoxDecoration(
          color: selected ? c.accent : c.surfaceHigh,
          borderRadius: BorderRadius.circular(Radii.pill),
          border: Border.all(
            color: selected ? Colors.transparent : c.hairline,
          ),
        ),
        child: Text(
          label,
          style: context.t.labelLarge?.copyWith(
            color: selected ? c.onAccent : c.textSecondary,
            fontSize: 12,
          ),
        ),
      ),
    );
  }
}
