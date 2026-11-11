import 'package:flutter/material.dart';

import '../../core/design/tokens.dart';

/// 下载时的资源品质选择。
///
/// 在线音乐有两条取流通道，品质体系不同：
/// - 洛雪通道（`OnlineMusicItem.platform` 以 `lx_` 开头）：走
///   `LxSource.getMusicUrl(item, quality:)`，quality 取值
///   `128k / 320k / flac / flac24bit`；
/// - 插件通道（其余平台）：走 `PluginSource.getMediaUrl(item, type:)`，
///   再透传给插件的 `getMediaSource(songInfo, type)`，type 为 MusicFree
///   规范 `standard / higher / exhigh / lossless / hires`。
///
/// 下载时按歌曲通道弹对应档位，避免传错品质体系导致取不到无损。

/// 洛雪通道可选档位（quality 值）。
const List<String> kLxDownloadQualities = <String>[
  '128k',
  '320k',
  'flac',
  'flac24bit',
];

const Map<String, String> kLxQualityLabels = <String, String>{
  '128k': '标准 128k',
  '320k': '较高 320k',
  'flac': '无损 FLAC',
  'flac24bit': 'Hi-Res 24bit',
};

/// 插件通道可选档位（MusicFree getMediaSource 的 type 值）。
const List<String> kPluginDownloadTypes = <String>[
  'standard',
  'higher',
  'exhigh',
  'lossless',
  'hires',
];

const Map<String, String> kPluginTypeLabels = <String, String>{
  'standard': '标准',
  'higher': '较高',
  'exhigh': '极高',
  'lossless': '无损 FLAC',
  'hires': 'Hi-Res 24bit',
};

/// 弹出下载品质选择。
///
/// [isLx] 为 true 时走洛雪通道档位，否则走插件通道档位。
/// 返回所选档位的值（洛雪返回 quality，插件返回 type）；用户取消返回 null。
Future<String?> showDownloadQualityPicker(
  BuildContext context, {
  required bool isLx,
}) async {
  final AppColors c = context.c;
  final List<String> values =
      isLx ? kLxDownloadQualities : kPluginDownloadTypes;
  final Map<String, String> labels =
      isLx ? kLxQualityLabels : kPluginTypeLabels;

  return showModalBottomSheet<String>(
    context: context,
    backgroundColor: c.surface,
    builder: (BuildContext ctx) => SafeArea(
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.only(top: 8, bottom: 12),
        children: <Widget>[
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 10, 20, 6),
            child: Row(
              children: <Widget>[
                Icon(Icons.high_quality_rounded, size: 20, color: c.accent),
                const SizedBox(width: 8),
                Text('选择下载品质', style: context.t.titleMedium),
              ],
            ),
          ),
          for (final String v in values)
            ListTile(
              leading: Icon(Icons.audiotrack_rounded, color: c.textSecondary),
              title: Text(labels[v] ?? v),
              subtitle: Text(isLx ? '洛雪音源' : '插件音源',
                  style: context.t.bodySmall
                      ?.copyWith(color: c.textTertiary, fontSize: 11)),
              onTap: () => Navigator.pop(ctx, v),
            ),
        ],
      ),
    ),
  );
}
