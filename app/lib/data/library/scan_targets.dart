import 'dart:io';

import '../../core/paths.dart';

/// 自动扫描的默认目录。
///
/// 为什么是硬编码而不是问系统要：Android 没有「列出所有音乐目录」的 API。
/// 各家音乐 App 的下载目录是事实标准，直接列出来逐个判断存在性，
/// 比让用户一个个手动添加省事得多；用户手动加的目录会再加进这个集合。
const List<String> _androidCandidates = <String>[
  '/storage/emulated/0/Music',
  '/storage/emulated/0/Download',
  // QQ 音乐（新旧版本落点不同）
  '/storage/emulated/0/qqmusic',
  '/storage/emulated/0/qqmusic/song',
  '/storage/emulated/0/Android/media/com.tencent.qqmusic',
  // 酷狗
  '/storage/emulated/0/kgmusic',
  '/storage/emulated/0/kgmusic/download',
  // 网易云
  '/storage/emulated/0/cloudmusic',
  '/storage/emulated/0/cloudmusic/Music',
  '/storage/emulated/0/netease',
  // 小米 / 其他系统自带播放器
  '/storage/emulated/0/MIUI/music',
  '/storage/emulated/0/Music/download',
];

/// 探测本机上真实存在的默认音乐目录。
///
/// 非 Android 平台返回空表：桌面端只认用户手动添加的目录。
Future<List<String>> discoverDefaultRoots() async {
  if (!Platform.isAndroid) return const <String>[];
  final List<String> found = <String>[];
  for (final String candidate in _androidCandidates) {
    try {
      if (Directory(candidate).existsSync()) found.add(candidate);
    } on FileSystemException {
      continue;
    }
  }
  return pruneNested(found);
}

/// 去掉被别的根目录包含的子目录：
/// `/qqmusic` 已经覆盖 `/qqmusic/song`，两个都扫等于把同一批文件解析两遍。
List<String> pruneNested(List<String> roots) {
  final List<String> normalized = <String>[];
  for (final String raw in roots) {
    final String path = normalizePath(raw.trim());
    if (path.isEmpty) continue;
    normalized.add(path.endsWith('/') ? path.substring(0, path.length - 1) : path);
  }
  normalized.sort((String a, String b) => a.length.compareTo(b.length));

  final List<String> kept = <String>[];
  for (final String candidate in normalized) {
    final String prefix = pathPrefix(candidate);
    final bool covered = kept.any((String parent) => prefix.startsWith(pathPrefix(parent)));
    if (!covered) kept.add(candidate);
  }
  return kept;
}

/// 把「数据库里已保存的目录」和「默认目录」合并成一次扫描计划。
List<String> buildScanPlan({
  required List<String> savedRoots,
  required List<String> defaultRoots,
}) {
  return pruneNested(<String>[...savedRoots, ...defaultRoots]);
}
