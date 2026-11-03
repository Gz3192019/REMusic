import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/core/formatters.dart';

void main() {
  test('formatBytes', () {
    expect(formatBytes(0), '0 B');
    expect(formatBytes(1023), '1023 B');
    expect(formatBytes(1024), '1.0 KB');
    expect(formatBytes(1536), '1.5 KB');
    expect(formatBytes(5 * 1024 * 1024), '5.0 MB');
    expect(formatBytes(120 * 1024 * 1024), '120 MB');
  });

  test('formatDuration', () {
    expect(formatDuration(0), '--:--');
    expect(formatDuration(-1), '--:--');
    expect(formatDuration(5000), '0:05');
    expect(formatDuration(65000), '1:05');
    expect(formatDuration(3725000), '1:02:05');
  });

  test('formatTotalDuration', () {
    expect(formatTotalDuration(0), '0 分钟');
    expect(formatTotalDuration(45 * 60000), '45 分钟');
    expect(formatTotalDuration(2 * 3600 * 1000), '2 小时');
    expect(formatTotalDuration(90 * 60000), '1 小时 30 分');
  });

  test('formatBitrate / formatSampleRate', () {
    expect(formatBitrate(null), '—');
    expect(formatBitrate(128000), '128 kbps');
    expect(formatBitrate(320000), '320 kbps');
    expect(formatSampleRate(null), '—');
    expect(formatSampleRate(44100), '44.1 kHz');
  });

  test('formatDate', () {
    expect(formatDate(null), '—');
    expect(formatDate(DateTime(2026, 3, 7)), '2026-03-07');
  });
}
