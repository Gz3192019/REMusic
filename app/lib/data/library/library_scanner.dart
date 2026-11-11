import 'dart:async';
import 'dart:io';
import 'dart:isolate';

import 'audio_files.dart';
import 'ekey_store.dart' show ekeyStorePath, loadEkeyStore;
import 'encrypted_files.dart';
import 'track_draft.dart';
import 'track_probe.dart';

/// 已入库文件的指纹：用来跳过「大小和修改时间都没变」的文件。
///
/// 对普通音频 [key] 就是文件路径；对加密文件 [key] 是**加密文件**的路径，
/// [path] 是库里的记录路径（缓存里的解密产物）。
class KnownFile {
  const KnownFile({
    required this.key,
    required this.path,
    required this.size,
    required this.mtimeSec,
  });

  final String key;
  final String path;
  final int size;
  final int mtimeSec;
}

/// 扫描过程中的事件。
sealed class ScanEvent {
  const ScanEvent();
}

final class ScanDiscovered extends ScanEvent {
  const ScanDiscovered(this.total);

  final int total;
}

final class ScanFound extends ScanEvent {
  const ScanFound({
    required this.processed,
    required this.total,
    required this.track,
  });

  final int processed;
  final int total;
  final TrackDraft track;
}

/// 库里已有且没变化：不用重新解析，但要把它算作「还在」，避免被标 missing。
final class ScanUnchanged extends ScanEvent {
  const ScanUnchanged({
    required this.processed,
    required this.total,
    required this.path,
  });

  final int processed;
  final int total;
  final String path;
}

/// 单个文件的问题（解不开 / 需要外部密钥 / 读失败）。不中断整次扫描。
final class ScanIssue extends ScanEvent {
  const ScanIssue({
    required this.processed,
    required this.total,
    required this.path,
    required this.message,
    required this.needsKey,
  });

  final int processed;
  final int total;
  final String path;
  final String message;

  /// true = 算法层面缺密钥（QQ 新版 STag / MusicEx），不算错误。
  final bool needsKey;
}

final class ScanFinished extends ScanEvent {
  const ScanFinished({
    required this.total,
    required this.failed,
    required this.elapsedMs,
  });

  final int total;
  final int failed;
  final int elapsedMs;
}

class ScanException implements Exception {
  const ScanException(this.message);

  final String message;

  @override
  String toString() => message;
}

/// 目录扫描器：遍历 + 读标签 + 解加密文件，全部在独立 isolate 里跑。
///
/// 为什么放 isolate：1000 首大约 1~3 秒的同步 IO，再叠上解密，
/// 放在主 isolate 上会把滚动列表卡成幻灯片；放出去以后主线程只负责
/// 收结果、写库、刷新 UI。
///
/// 为什么只用**一个** worker：瓶颈是闪存随机读而不是 CPU，
/// 多 worker 抢同一块盘反而更慢，还多一份 isolate 启动开销。
class LibraryScanner {
  const LibraryScanner({this.useIsolate = true});

  /// 是否放进独立 isolate 里跑。
  ///
  /// 真机上必须为 true（否则扫大目录会卡住 UI）。
  /// 但 Flutter 的 widget test 用的是 fake async，`Isolate.spawn` 会把
  /// 整个测试的事件循环拖死 —— 所以测试里传 false，同 isolate 同步跑完。
  final bool useIsolate;

  /// 单个目录树最多收录的文件数，防止误选根目录把手机扫穿。
  static const int maxFiles = 50000;

  Stream<ScanEvent> scan(
    String root, {
    /// 解密产物的落盘目录。为空时遇到加密文件只能报「不可用」。
    String cacheDir = '',

    /// 已入库指纹，用于跳过没变化的文件。
    List<KnownFile> known = const <KnownFile>[],
  }) {
    if (!Directory(root).existsSync()) {
      throw ScanException('目录不存在：$root');
    }

    if (!useIsolate) {
      return _scanInline(root, cacheDir: cacheDir, known: known);
    }

    final ReceivePort resultPort = ReceivePort();
    final ReceivePort errorPort = ReceivePort();
    final Stopwatch sw = Stopwatch();
    Isolate? worker;
    bool finished = false;

    late final StreamController<ScanEvent> sc;

    void shutdown({Object? error}) {
      if (finished) return;
      finished = true;
      if (error != null) {
        sc.addError(error);
      }
      resultPort.close();
      errorPort.close();
      worker?.kill(priority: Isolate.immediate);
      sc.close();
    }

    sc = StreamController<ScanEvent>(
      onListen: () async {
        sw.start();
        try {
          worker = await Isolate.spawn<_ScanRequest>(
            _scanWorker,
            _ScanRequest(
              root: root,
              cacheDir: cacheDir,
              known: known,
              send: resultPort.sendPort,
            ),
            onError: errorPort.sendPort,
            debugName: 'remusic-library-scan',
          );
        } catch (e) {
          shutdown(error: ScanException('无法启动扫描任务：$e'));
        }
      },
      onCancel: () => shutdown(),
    );

    resultPort.listen((Object? message) {
      if (finished || message is! List<Object?>) return;
      final int seq = message.length > 1 ? message[1] as int : 0;
      final int total = message.length > 2 ? message[2] as int : 0;
      switch (message[0] as String) {
        case 'discovered':
          sc.add(ScanDiscovered(total));
        case 'track':
          sc.add(ScanFound(
            processed: seq,
            total: total,
            track: message[3] as TrackDraft,
          ));
        case 'unchanged':
          sc.add(ScanUnchanged(
            processed: seq,
            total: total,
            path: message[3] as String,
          ));
        case 'issue':
          sc.add(ScanIssue(
            processed: seq,
            total: total,
            path: message[3] as String,
            message: message[4] as String,
            needsKey: message[5] as bool,
          ));
        case 'error':
          sc.addError(ScanException(message[1] as String));
        case 'done':
          sw.stop();
          sc.add(ScanFinished(
            total: message[1] as int,
            failed: message[2] as int,
            elapsedMs: sw.elapsedMilliseconds,
          ));
          shutdown();
      }
    });

    errorPort.listen((Object? message) {
      final String text = message is List && message.isNotEmpty
          ? '${message.first}'
          : '$message';
      shutdown(error: ScanException('扫描任务异常退出：$text'));
    });

    return sc.stream;
  }

  /// 同 isolate 扫描：事件走同一个 StreamController，行为与 isolate 版一致。
  Stream<ScanEvent> _scanInline(
    String root, {
    required String cacheDir,
    required List<KnownFile> known,
  }) {
    final StreamController<ScanEvent> controller = StreamController<ScanEvent>();
    final Stopwatch watch = Stopwatch();
    bool closed = false;

    void emit(List<Object?> message) {
      if (closed) return;
      final String kind = message[0] as String;
      if (kind == 'done') {
        watch.stop();
        controller.add(ScanFinished(
          total: message[1] as int,
          failed: message[2] as int,
          elapsedMs: watch.elapsedMilliseconds,
        ));
        closed = true;
        controller.close();
        return;
      }
      if (kind == 'error') {
        controller.addError(ScanException(message[1] as String));
        return;
      }
      final ScanEvent? event = _decode(message);
      if (event != null) controller.add(event);
    }

    controller.onListen = () {
      watch.start();
      // 用 microtask 起，让调用方先拿到 Stream 再开始（与 isolate 版的时序一致）
      scheduleMicrotask(() {
        try {
          _scanFiles(root, cacheDir: cacheDir, known: known, send: emit);
        } catch (e) {
          if (!closed) {
            controller.addError(ScanException('扫描失败：$e'));
            closed = true;
            controller.close();
          }
        }
      });
    };
    controller.onCancel = () {
      closed = true;
    };
    return controller.stream;
  }
}

/// 把 isolate / 同 isolate 两条通道共用的消息格式转成事件。
ScanEvent? _decode(List<Object?> message) {
  final int seq = message.length > 1 ? message[1] as int : 0;
  final int total = message.length > 2 ? message[2] as int : 0;
  switch (message[0] as String) {
    case 'discovered':
      return ScanDiscovered(total);
    case 'track':
      return ScanFound(
        processed: seq,
        total: total,
        track: message[3] as TrackDraft,
      );
    case 'unchanged':
      return ScanUnchanged(processed: seq, total: total, path: message[3] as String);
    case 'issue':
      return ScanIssue(
        processed: seq,
        total: total,
        path: message[3] as String,
        message: message[4] as String,
        needsKey: message[5] as bool,
      );
  }
  return null;
}

class _ScanRequest {
  const _ScanRequest({
    required this.root,
    required this.cacheDir,
    required this.known,
    required this.send,
  });

  final String root;
  final String cacheDir;
  final List<KnownFile> known;
  final SendPort send;
}

/// isolate 入口。只做遍历 / 读标签 / 解密，不碰数据库、不碰 Flutter。
void _scanWorker(_ScanRequest request) {
  _scanFiles(
    request.root,
    cacheDir: request.cacheDir,
    known: request.known,
    send: request.send.send,
  );
}

/// 扫描主流程：isolate 版和同 isolate 版共用这一份，避免两边行为漂移。
void _scanFiles(
  String root, {
  required String cacheDir,
  required List<KnownFile> known,
  required void Function(List<Object?>) send,
}) {
  // 密钥库与解密缓存同目录，就在本 isolate 里同步读一次，
  // 避免把整张表塞进 isolate 启动参数。文件不存在时是空表。
  final Map<String, String> ekeys = loadEkeyStore(ekeyStorePath(cacheDir));

  final List<String> files = <String>[];
  try {
    _walk(Directory(root), files, 0);
  } on FileSystemException catch (e) {
    send(<Object?>['error', '无法读取目录：${e.message}']);
    send(<Object?>['done', 0, 0]);
    return;
  }

  files.sort();
  if (files.length > LibraryScanner.maxFiles) {
    files.removeRange(LibraryScanner.maxFiles, files.length);
  }
  send(<Object?>['discovered', 0, files.length]);

  final Map<String, KnownFile> knownByKey = <String, KnownFile>{
    for (final KnownFile k in known) k.key: k,
  };

  int failed = 0;
  for (int i = 0; i < files.length; i++) {
    final String path = files[i];
    final int seq = i + 1;
    final int total = files.length;

    FileStat stat;
    try {
      stat = File(path).statSync();
    } on FileSystemException {
      failed++;
      continue;
    }
    final int size = stat.size;
    final int mtimeSec = stat.modified.millisecondsSinceEpoch ~/ 1000;
    bool encrypted = isEncryptedPath(path);
    if (!encrypted && isSupportedAudioPath(path)) {
      // 被彻底改名成 .flac / .mp3 的 QMC 文件：文件名看不出来，尾部还在。
      encrypted = looksLikeEncryptedTail(path);
    }

    final KnownFile? cached = knownByKey[path];
    if (cached != null &&
        cached.size == size &&
        cached.mtimeSec == mtimeSec &&
        // 加密文件的库记录必须指向缓存产物。若以前被误当明文直接入库
        // （cached.path == 原路径），即使大小时间没变也要重扫一次。
        (!encrypted ||
            (cached.path != path && File(cached.path).existsSync()))) {
      send(<Object?>['unchanged', seq, total, cached.path]);
      continue;
    }

    if (encrypted) {
      if (cacheDir.isEmpty) {
        send(<Object?>[
          'issue', seq, total, path, '没有可用的解密缓存目录', false,
        ]);
        failed++;
        continue;
      }
      final UnlockAttempt attempt = unlockToCache(
        originPath: path,
        cacheDir: cacheDir,
        size: size,
        mtimeSec: mtimeSec,
        ekeys: ekeys,
      );
      switch (attempt) {
        case UnlockedTrack(:final TrackDraft draft):
          send(<Object?>['track', seq, total, draft]);
        case UnlockNeedsKey(:final String message):
          send(<Object?>['issue', seq, total, path, message, true]);
        case UnlockFailed(:final String message):
          send(<Object?>['issue', seq, total, path, message, false]);
          failed++;
      }
      continue;
    }

    final TrackDraft? draft = probeTrack(path);
    if (draft == null) {
      failed++;
      continue;
    }
    send(<Object?>['track', seq, total, draft]);
  }
  send(<Object?>['done', files.length, failed]);
}

void _walk(Directory dir, List<String> out, int depth) {
  if (depth > 16 || out.length >= LibraryScanner.maxFiles) return;

  List<FileSystemEntity> entries;
  try {
    entries = dir.listSync(followLinks: false);
  } on FileSystemException {
    // 单个子目录没权限（Android/data 之类）不该让整次扫描失败。
    return;
  }

  for (final FileSystemEntity entity in entries) {
    if (entity is Directory) {
      final String name = baseNameOf(entity.path);
      if (name.startsWith('.')) continue;
      final String p = entity.path.replaceAll('\\', '/');
      if (p.contains('/Android/data') || p.contains('/Android/obb')) continue;
      _walk(entity, out, depth + 1);
      if (out.length >= LibraryScanner.maxFiles) return;
    } else if (entity is File) {
      if (isSupportedAudioPath(entity.path) || isEncryptedPath(entity.path)) {
        // 统一成正斜杠：增量比对是拿路径当 key，跟数据库里存的必须完全一致，
        // 否则 Windows 上反斜杠会和库里的正斜杠对不上，永远判定「文件变了」。
        out.add(normalizePath(entity.path));
      }
    }
  }
}
