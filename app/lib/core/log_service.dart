import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:path_provider/path_provider.dart';

/// 全局运行日志：把业务日志（含封面联网成功/失败、取流、下载等）写入
/// 内部日志文件，供「设置 → 导出日志」一键导出，方便真机排查问题。
///
/// 为什么 override `debugPrint` 而不是另开一套日志 API：
/// 项目里遍布 `debugPrint('联网补齐封面失败…')` 这类日志，release 构建默认
/// 不输出到控制台。这里在启动时把 `debugPrint` 顶层函数重指到本类，让
/// 所有已存在的 debugPrint 调用在 release 下也落盘，无需改动各处日志点。
class LogService {
  LogService._();

  static final LogService instance = LogService._();

  File? _file;
  IOSink? _sink;
  final StringBuffer _buffer = StringBuffer();
  bool _ready = false;

  /// 单文件上限：超过就清空重写，避免日志文件无限膨胀。
  static const int _maxBytes = 512 * 1024;

  /// 缓冲超过该长度才落盘一次，减少 IO。
  static const int _flushThreshold = 8192;

  /// 启动时调用一次：打开日志文件并接管 debugPrint。
  Future<void> init() async {
    try {
      final Directory base = await getApplicationSupportDirectory();
      final Directory logDir = Directory('${base.path}/logs');
      if (!logDir.existsSync()) logDir.createSync(recursive: true);
      final File file = File('${logDir.path}/app.log');
      if (file.existsSync() && file.lengthSync() > _maxBytes) {
        await file.writeAsString('');
      }
      _file = file;
      _sink = file.openWrite(mode: FileMode.append);
      _ready = true;

      // 接管 debugPrint：所有 debugPrint 调用在 release 下也落盘。
      debugPrint = (String? message, {int? wrapWidth}) {
        _write(message ?? '');
      };
      _write('--- app.log started ---');
    } catch (e) {
      debugPrint('LogService.init 失败：$e');
    }
  }

  void _write(String message) {
    if (!_ready) return;
    _buffer.write('${DateTime.now().toIso8601String()}  $message\n');
    if (_buffer.length > _flushThreshold) _flushNow();
  }

  void _flushNow() {
    if (!_ready || _buffer.isEmpty) return;
    final String data = _buffer.toString();
    _buffer.clear();
    try {
      _sink?.write(data);
    } catch (_) {
      // 文件写失败不影响主流程。
    }
  }

  /// 把缓冲写盘并返回日志文件路径。导出日志前调用。
  Future<File> logFile() async {
    _flushNow();
    try {
      await _sink?.flush();
    } catch (_) {}
    return _file!;
  }
}
