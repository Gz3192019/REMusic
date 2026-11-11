import 'package:flutter/material.dart';

/// 一个可选的固定强调色。
///
/// 这里的 Color 是**种子色**，仍会经过 `Accent.fromSeed` 统一派生出
/// primary / soft / wash / deep 等全套语义色，深浅主题都保持同一色相。
class AccentPreset {
  const AccentPreset({
    required this.id,
    required this.label,
    required this.seed,
  });

  final String id;
  final String label;
  final Color seed;
}

class AccentPresets {
  const AccentPresets._();

  static const String defaultId = 'amber';

  /// 品牌琥珀 + B 站式蓝粉 + 常见的绿/紫/青配色。
  /// 色值尽量取中高饱和的中亮色，避免 `fromSeed` 夹紧后发灰。
  static const List<AccentPreset> all = <AccentPreset>[
    AccentPreset(id: 'amber', label: '琥珀', seed: Color(0xFFE0A458)),
    AccentPreset(id: 'blue', label: '晴空蓝', seed: Color(0xFF34B7F1)),
    AccentPreset(id: 'pink', label: '樱粉', seed: Color(0xFFFB7299)),
    AccentPreset(id: 'green', label: '青竹', seed: Color(0xFF4FB3A5)),
    AccentPreset(id: 'violet', label: '薰衣草', seed: Color(0xFF9B7BD4)),
    AccentPreset(id: 'lime', label: '苔绿', seed: Color(0xFF7FAE72)),
    AccentPreset(id: 'coral', label: '陶土', seed: Color(0xFFD9746A)),
    AccentPreset(id: 'graphite', label: '石墨蓝', seed: Color(0xFF8E9AA8)),
  ];

  static AccentPreset byId(String? id) => all.firstWhere(
        (AccentPreset p) => p.id == id,
        orElse: () => all.first,
      );
}
