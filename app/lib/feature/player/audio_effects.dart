import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:just_audio/just_audio.dart'
    show AndroidEqualizerBand, AndroidEqualizerParameters;

import '../../core/design/tokens.dart';
import '../../core/widgets/pressable.dart';
import '../../data/player/playback_service.dart';
import 'player_controller.dart';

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

/// 音效面板：淡入淡出 / 音调 / 响度增强 / 均衡器。
///
/// 用一个可拖动的底栏承载，往下滑能看到全部；均衡器频段数量因设备而异，
/// 进来时按需拉一次参数。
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

  Future<AndroidEqualizerParameters?> _loadEq(PlayerController controller) async {
    final PlaybackService? service = ref.read(playbackServiceProvider);
    final params = await service?.equalizerParameters();
    if (params == null) return null;
    if (!mounted) return params;
    // 用当前频段增益初始化滑条，避免一进来先显示全 0。
    _bandGains ??= <double>[for (final b in params.bands) b.gain];
    return params;
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.78,
      maxChildSize: 0.94,
      minChildSize: 0.5,
      builder: (BuildContext ctx, ScrollController scroll) {
        return Column(
          children: <Widget>[
            Padding(
              padding: const EdgeInsets.fromLTRB(Insets.page, 8, Insets.page, 8),
              child: Row(
                children: <Widget>[
                  Text('音效与均衡器', style: ctx.t.titleLarge),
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
                  const _SpatialNote(),
                ],
              ),
            ),
          ],
        );
      },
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
                onChanged: (double v) =>
                    ref.read(playerControllerProvider).setPitch(v),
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
              Text('低', style: context.t.bodySmall?.copyWith(color: c.textTertiary)),
              TextButton(
                onPressed: () =>
                    ref.read(playerControllerProvider).setPitch(1.0),
                child: const Text('还原'),
              ),
              Text('高', style: context.t.bodySmall?.copyWith(color: c.textTertiary)),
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
                  if (v > 0) {
                    ref.read(playerControllerProvider).setLoudnessEnabled(true);
                  } else {
                    ref.read(playerControllerProvider).setLoudnessEnabled(false);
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
  bool _enabled = false;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final PlayerController controller = ref.read(playerControllerProvider);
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

/// 杜比 / DTS / 空间音效的说明条。
///
/// 这些是系统级音效（由设备厂商在系统设置里提供），Android 没有开放给第三方
/// App 调用的公开 API，just_audio 也只暴露了均衡器 + 响度增强两种效果。
/// 这里如实说明，并给出近似替代（响度增强 + 人声/重低音预设）。
class _SpatialNote extends StatelessWidget {
  const _SpatialNote();

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Container(
      margin: const EdgeInsets.fromLTRB(Insets.page, 14, Insets.page, 0),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: c.surface,
        borderRadius: Radii.card,
        border: Border.all(color: c.hairline),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Icon(Icons.surround_sound_rounded, size: 18, color: c.textTertiary),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              '关于杜比 / DTS / 空间音效：这些是系统级音效，由设备厂商在系统设置里'
              '提供，第三方应用无法直接调用。可用上方「响度增强 + 重低音 / 人声增强」'
              '预设获得近似的增强效果。',
              style: context.t.bodySmall?.copyWith(
                color: c.textTertiary,
                fontSize: 11.5,
                height: 1.5,
              ),
            ),
          ),
        ],
      ),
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
