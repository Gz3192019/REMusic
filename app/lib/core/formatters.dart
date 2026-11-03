/// 纯展示用的格式化函数，不依赖 Flutter，方便单测。
library;

String formatBytes(int bytes) {
  if (bytes < 1024) return '$bytes B';
  const units = <String>['KB', 'MB', 'GB', 'TB'];
  var value = bytes / 1024;
  var unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit++;
  }
  final digits = value >= 100 ? 0 : 1;
  return '${value.toStringAsFixed(digits)} ${units[unit]}';
}

/// `m:ss`，超过一小时变 `h:mm:ss`。未知时长（0）显示 `--:--`。
String formatDuration(int milliseconds) {
  if (milliseconds <= 0) return '--:--';
  final totalSeconds = milliseconds ~/ 1000;
  final seconds = totalSeconds % 60;
  final minutes = (totalSeconds ~/ 60) % 60;
  final hours = totalSeconds ~/ 3600;
  final ss = seconds.toString().padLeft(2, '0');
  if (hours == 0) return '$minutes:$ss';
  final mm = minutes.toString().padLeft(2, '0');
  return '$hours:$mm:$ss';
}

/// 音乐库头部用的粗略总时长：「12 小时 34 分」。
String formatTotalDuration(int milliseconds) {
  if (milliseconds <= 0) return '0 分钟';
  final totalMinutes = milliseconds ~/ 60000;
  final hours = totalMinutes ~/ 60;
  final minutes = totalMinutes % 60;
  if (hours == 0) return '$minutes 分钟';
  if (minutes == 0) return '$hours 小时';
  return '$hours 小时 $minutes 分';
}

String formatDate(DateTime? value) {
  if (value == null) return '—';
  final local = value.toLocal();
  final m = local.month.toString().padLeft(2, '0');
  final d = local.day.toString().padLeft(2, '0');
  return '${local.year}-$m-$d';
}

/// 码率通常以 bps 存储，展示成 kbps。
String formatBitrate(int? bitsPerSecond) {
  if (bitsPerSecond == null || bitsPerSecond <= 0) return '—';
  final kbps = (bitsPerSecond / 1000).round();
  return '$kbps kbps';
}

String formatSampleRate(int? hz) {
  if (hz == null || hz <= 0) return '—';
  final khz = hz / 1000;
  return '${khz.toStringAsFixed(khz >= 100 ? 1 : 1)} kHz';
}
