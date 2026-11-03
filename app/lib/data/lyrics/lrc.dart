import 'package:flutter/foundation.dart';

/// 一行歌词。`time` 是绝对时间轴上的位置（已应用 `[offset:]`）。
@immutable
class LyricLine {
  const LyricLine({required this.time, required this.text, this.translation});

  final Duration time;
  final String text;

  /// 双语歌词的第二行（同时间戳的下一行会被识别成翻译）。
  final String? translation;

  bool get isEmpty => text.trim().isEmpty && (translation ?? '').trim().isEmpty;

  LyricLine withTranslation(String? value) =>
      LyricLine(time: time, text: text, translation: value);

  @override
  String toString() => '${time.inMilliseconds}ms $text';
}

/// 一份歌词。
@immutable
class Lyrics {
  const Lyrics({
    required this.lines,
    required this.synced,
    this.title,
    this.artist,
    this.offset = Duration.zero,
  });

  final List<LyricLine> lines;

  /// 有时间轴才能逐行高亮；纯文本歌词只在界面上平铺显示。
  final bool synced;

  final String? title;
  final String? artist;
  final Duration offset;

  bool get isEmpty => lines.isEmpty;

  static const Lyrics empty = Lyrics(lines: <LyricLine>[], synced: false);

  /// 当前时间点应该高亮哪一行；返回 -1 表示还没到第一行。
  ///
  /// 用二分而不是线性扫描：播放位置每秒变好几次，几千行歌词时线性扫会明显掉帧。
  int indexAt(Duration position) {
    if (lines.isEmpty) return -1;
    final int ms = position.inMilliseconds;
    if (ms < lines.first.time.inMilliseconds) return -1;

    int low = 0;
    int high = lines.length - 1;
    int result = 0;
    while (low <= high) {
      final int mid = (low + high) >> 1;
      if (lines[mid].time.inMilliseconds <= ms) {
        result = mid;
        low = mid + 1;
      } else {
        high = mid - 1;
      }
    }
    return result;
  }
}

final RegExp _metaRe = RegExp(r'^\[(ti|ar|al|by|offset|length|re|ve):(.*)\]$',
    caseSensitive: false);
final RegExp _timeRe = RegExp(r'\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]');

/// 解析 LRC。没有时间轴时退化成纯文本歌词，`synced == false`。
Lyrics parseLrc(String raw) {
  final List<LyricLine> parsed = <LyricLine>[];
  String? title;
  String? artist;
  Duration offset = Duration.zero;
  bool sawTimestamp = false;

  for (final String rawLine in raw.split(RegExp(r'\r\n|\r|\n'))) {
    final String line = rawLine.trim();
    if (line.isEmpty) continue;

    final RegExpMatch? meta = _metaRe.firstMatch(line);
    if (meta != null) {
      final String key = meta.group(1)!.toLowerCase();
      final String value = meta.group(2)!.trim();
      switch (key) {
        case 'ti':
          if (value.isNotEmpty) title = value;
        case 'ar':
          if (value.isNotEmpty) artist = value;
        case 'offset':
          // LRC 规范：正数表示歌词整体延后。
          final int? ms = int.tryParse(value.replaceAll('+', ''));
          if (ms != null) offset = Duration(milliseconds: ms);
      }
      continue;
    }

    // 一行可能挂多个时间戳（副歌复用同一句），全部展开。
    final List<Duration> stamps = <Duration>[];
    for (final RegExpMatch m in _timeRe.allMatches(line)) {
      final int minutes = int.parse(m.group(1)!);
      final int seconds = int.parse(m.group(2)!);
      final String frac = m.group(3) ?? '0';
      // `[00:12.5]` 是 500ms，`[00:12.50]` 是 500ms，`[00:12.500]` 是 500ms。
      final int millis = switch (frac.length) {
        1 => int.parse(frac) * 100,
        2 => int.parse(frac) * 10,
        _ => int.parse(frac.padRight(3, '0').substring(0, 3)),
      };
      stamps.add(Duration(minutes: minutes, seconds: seconds, milliseconds: millis));
    }

    final String text = line.replaceAll(_timeRe, '').trim();
    if (stamps.isEmpty) {
      // 没有时间戳也不是元数据：多半是注释或作者签名，跳过。
      // 整份都没有时间戳的情况由下面 `!sawTimestamp` 分支按纯文本处理。
      continue;
    }

    sawTimestamp = true;
    for (final Duration stamp in stamps) {
      parsed.add(LyricLine(time: stamp, text: text));
    }
  }

  if (!sawTimestamp) {
    final List<String> plain = <String>[
      for (final String rawLine in raw.split(RegExp(r'\r\n|\r|\n')))
        if (rawLine.trim().isNotEmpty) rawLine.trim(),
    ];
    return Lyrics(
      lines: <LyricLine>[
        for (final String text in plain)
          LyricLine(time: Duration.zero, text: text),
      ],
      synced: false,
      title: title,
      artist: artist,
    );
  }

  parsed.sort((LyricLine a, LyricLine b) => a.time.compareTo(b.time));

  // 双语歌词：同一时间戳相邻两行 → 第二行是翻译。
  final List<LyricLine> merged = <LyricLine>[];
  for (final LyricLine line in parsed) {
    if (merged.isNotEmpty && merged.last.time == line.time) {
      final LyricLine prev = merged.removeLast();
      if (prev.translation == null && line.text.isNotEmpty) {
        merged.add(LyricLine(
          time: prev.time,
          text: prev.text,
          translation: line.text,
        ));
        continue;
      }
      merged.add(prev);
      merged.add(line);
      continue;
    }
    merged.add(line);
  }

  final List<LyricLine> shifted = offset == Duration.zero
      ? merged
      : <LyricLine>[
          for (final LyricLine line in merged)
            LyricLine(
              time: line.time + offset,
              text: line.text,
              translation: line.translation,
            ),
        ];

  return Lyrics(
    lines: shifted,
    synced: true,
    title: title,
    artist: artist,
    offset: offset,
  );
}
