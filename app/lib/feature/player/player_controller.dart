import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:audio_service/audio_service.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/art/cover_repository.dart';
import '../../data/db/app_database.dart';
import '../../data/library/library_repository.dart';
import '../../data/player/media_item_mapper.dart';
import '../../data/player/playback_service.dart';
import '../../data/providers.dart';

/// 在线音源的 MediaItem 用播放 URL 当 id（见 media_item_mapper.dart），
/// 本地曲目则是文件路径。断点续播只认后者。
bool _isOnlineId(String id) {
  final Uri? uri = Uri.tryParse(id);
  return uri != null && (uri.scheme == 'http' || uri.scheme == 'https');
}

/// 播放引擎实例。由 `main()` 初始化后 override；
/// 为 null 表示当前环境没有后台播放能力（桌面 / 测试），UI 就隐藏播放器。
final Provider<PlaybackService?> playbackServiceProvider =
    Provider<PlaybackService?>((Ref ref) => null);

// ---------------------------------------------------------------- 状态流

final StreamProvider<MediaItem?> currentItemProvider =
    StreamProvider<MediaItem?>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.currentItem ?? Stream<MediaItem?>.value(null);
});

final StreamProvider<bool> playingProvider = StreamProvider<bool>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.playingStream ?? Stream<bool>.value(false);
});

final StreamProvider<Duration> playbackPositionProvider =
    StreamProvider<Duration>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.positionStream ?? Stream<Duration>.value(Duration.zero);
});

final StreamProvider<Duration?> playbackDurationProvider =
    StreamProvider<Duration?>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.durationStream ?? Stream<Duration?>.value(null);
});

final StreamProvider<PlayerRepeat> repeatProvider =
    StreamProvider<PlayerRepeat>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.repeatStream ?? Stream<PlayerRepeat>.value(PlayerRepeat.off);
});

final StreamProvider<bool> shuffleProvider = StreamProvider<bool>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.shuffleStream ?? Stream<bool>.value(false);
});

final StreamProvider<double> speedProvider = StreamProvider<double>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.speedStream ?? Stream<double>.value(1.0);
});

final StreamProvider<double> volumeProvider = StreamProvider<double>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.volumeStream ?? Stream<double>.value(1.0);
});

final StreamProvider<double> pitchProvider = StreamProvider<double>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.pitchStream ?? Stream<double>.value(1.0);
});

/// 响度增强目标增益（dB）。非 Android 或未启用音效时为 0。
final StreamProvider<double> loudnessGainProvider =
    StreamProvider<double>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.loudnessGainStream ?? Stream<double>.value(0);
});

/// 睡眠定时倒计时。每秒 tick 一次，让 UI 显示「还剩几分几秒」。
/// 没有 sleepAt 时返回 0，UI 显示"未设定"。
final StreamProvider<Duration?> sleepCountdownProvider =
    StreamProvider<Duration?>((Ref ref) {
  final PlayerController controller = ref.watch(playerControllerProvider);
  final DateTime? at = controller.sleepDeadline;
  if (at == null) return Stream<Duration?>.value(null);
  return Stream<Duration?>.periodic(
    const Duration(seconds: 1),
    (_) {
      final DateTime? deadline = controller.sleepDeadline;
      if (deadline == null) return null;
      final Duration left = deadline.difference(DateTime.now());
      return left.isNegative ? Duration.zero : left;
    },
  );
});

final StreamProvider<List<MediaItem>> playbackQueueProvider =
    StreamProvider<List<MediaItem>>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.queue ?? Stream<List<MediaItem>>.value(const <MediaItem>[]);
});

/// 播放中出的问题（文件被删 / 损坏）。界面订阅后弹一次提示。
final StreamProvider<PlaybackProblem> playbackProblemsProvider =
    StreamProvider<PlaybackProblem>((Ref ref) {
  final PlaybackService? service = ref.watch(playbackServiceProvider);
  return service?.problems ?? const Stream<PlaybackProblem>.empty();
});

final StreamProvider<Set<String>> favoriteTracksProvider =
    StreamProvider<Set<String>>((Ref ref) {
  return ref.watch(libraryRepositoryProvider).watchFavoritePaths();
});

/// 按路径取库里的完整记录。播放器只持有 [MediaItem]，
/// 详情面板 / 操作菜单需要码率、来源这些只有数据库才有的事实。
final FutureProviderFamily<TrackRow?, String> trackRowProvider =
    FutureProvider.family<TrackRow?, String>((Ref ref, String path) async {
  final Map<String, TrackRow> found =
      await ref.watch(libraryRepositoryProvider).tracksByPaths(<String>[path]);
  return found[path];
});

final Provider<PlayerController> playerControllerProvider =
    Provider<PlayerController>((Ref ref) {
  final PlayerController controller = PlayerController(
    ref.watch(playbackServiceProvider),
    ref.watch(libraryRepositoryProvider),
    ref.watch(coverRepositoryProvider),
  );
  ref.onDispose(controller.dispose);
  return controller;
});

/// 播放器对外的唯一入口。
///
/// 三层职责分得很清：引擎（[PlaybackService]）只管出声和系统集成，
/// 本类管「听了一次要记进库」「进度要存下来」「启动要接着上次放」，
/// 界面只调用这里的命令、只看上面的 StreamProvider。
class PlayerController {
  PlayerController(this._service, this._repo, this._coverRepo) {
    final PlaybackService? service = _service;
    if (service == null) return;
    _itemSub = service.currentItem.listen((MediaItem? item) {
      if (item != null) {
        _recordIfPlaying(item.id);
        unawaited(_enrichOne(item.id));
      }
    });
    _stateSub = service.playbackState.listen((PlaybackState state) {
      if (state.playing) {
        _recordIfPlaying(service.currentItemValue?.id);
      } else if (state.processingState != AudioProcessingState.loading) {
        // 暂停/播完时把进度落盘一次，杀进程也不会丢位置。
        unawaited(_saveSession());
      }
    });
    _saveTimer = Timer.periodic(
      const Duration(seconds: 5),
      (_) => _saveSession(),
    );
  }

  final PlaybackService? _service;
  final LibraryRepository _repo;
  final CoverRepository _coverRepo;

  StreamSubscription<MediaItem?>? _itemSub;
  StreamSubscription<PlaybackState>? _stateSub;
  Timer? _saveTimer;
  String? _recordedPath;
  bool _disposed = false;

  bool get available => _service != null;

  /// 音效能力探测：这些 getter 直接透传引擎状态，给音效面板判断「能不能用」。
  bool get fadeEnabled => _service?.fadeEnabled ?? false;
  Duration get fadeDuration =>
      _service?.fadeDuration ?? const Duration(milliseconds: 400);
  bool get equalizerAvailable => _service?.equalizerAvailable ?? false;
  bool get loudnessAvailable => _service?.loudnessAvailable ?? false;

  /// 一次播放最多续上多少首。队列存整份 JSON，几千首每 5 秒重写一次太费；
  /// 从当前曲目往后取 500 首，覆盖正常使用足够。
  static const int _maxSavedQueue = 500;

  // ---------------------------------------------------------------- 播放命令

  /// 从 [tracks] 的第 [index] 首开始播，整个列表成为播放队列。
  ///
  /// 列表页点哪首、搜索后点哪首、点「播放全部」，走的都是这一个入口 ——
  /// 队列永远等于用户「当前看到的那一屏」，不会跟界面显示对不上。
  Future<void> playTracks(List<TrackRow> tracks, int index) async {
    final PlaybackService? service = _service;
    if (service == null || tracks.isEmpty) return;
    final List<MediaItem> items = <MediaItem>[
      for (final TrackRow t in tracks) mediaItemOf(t),
    ];
    await service.playAll(items, index: index);
    unawaited(_saveSession(force: true));
  }

  Future<void> playMediaItems(List<MediaItem> items, int index) async {
    final PlaybackService? service = _service;
    if (service == null || items.isEmpty) return;
    await service.playAll(items, index: index);
    unawaited(_saveSession(force: true));
  }

  Future<void> toggle() async => _service?.togglePlay();

  Future<void> next() async => _service?.skipToNext();

  Future<void> previous() async => _service?.skipToPrevious();

  Future<void> seek(Duration position) async => _service?.seek(position);

  Future<void> jumpTo(int index) async => _service?.playAt(index);

  Future<void> cycleRepeat() async => _service?.cycleRepeat();

  Future<void> toggleShuffle() async => _service?.toggleShuffle();

  Future<void> setSpeed(double speed) async => _service?.setSpeed(speed);

  Future<void> setVolume(double v) async => _service?.setVolume(v);

  Future<void> removeQueueAt(int index) async => _service?.removeAt(index);

  // ---------------------------------------------------------------- 音效

  Future<void> setPitch(double pitch) async => _service?.setPitch(pitch);

  Future<void> setFadeEnabled(bool enabled) async =>
      _service?.setFadeEnabled(enabled);

  Future<void> setFadeDuration(Duration duration) async =>
      _service?.setFadeDuration(duration);

  Future<void> setEqualizerBandGain(int band, double gain) async =>
      _service?.setEqualizerBandGain(band, gain);

  Future<void> setEqualizerEnabled(bool enabled) async =>
      _service?.setEqualizerEnabled(enabled);

  Future<void> setLoudnessEnabled(bool enabled) async =>
      _service?.setLoudnessEnabled(enabled);

  Future<void> setLoudnessGain(double gainDb) async =>
      _service?.setLoudnessGain(gainDb);

  Future<void> toggleFavorite(String path, bool current) =>
      _repo.setFavorite(path, !current);

  // ----------------------------------------------------------------- 睡眠定时

  Timer? _sleepTimer;
  DateTime? _sleepAt;

  /// 当前睡眠定时的截止时间。null = 没设。
  DateTime? get sleepDeadline => _sleepAt;

  /// 启动睡眠定时。`duration` 后到点自动暂停，并播放完当前曲目（可选）。
  ///
  /// 设计取舍：不做"播完当前这首再停"那档 —— 它要求在 onProcessingState
  /// 里再加状态机，复杂度上去了体验差别不大。直接到点 pause，简单可预测。
  void startSleepTimer(Duration duration) {
    _sleepTimer?.cancel();
    _sleepAt = DateTime.now().add(duration);
    _sleepTimer = Timer(duration, () {
      _service?.pause();
      _sleepTimer = null;
      _sleepAt = null;
    });
  }

  void cancelSleepTimer() {
    _sleepTimer?.cancel();
    _sleepTimer = null;
    _sleepAt = null;
  }

  // ---------------------------------------------------------------- 断点续播

  /// 启动时恢复上次的队列、曲目与位置（不自动播放）。
  Future<void> restore() async {
    final PlaybackService? service = _service;
    if (service == null) return;
    try {
      final PlayerSessionRow? row = await _repo.loadSession();
      if (row == null || row.payload.isEmpty) return;
      final Object? decoded = jsonDecode(row.payload);
      if (decoded is! Map) return;

      final List<QueueEntry> saved = <QueueEntry>[
        for (final Object? raw in (decoded['q'] as List<Object?>? ?? const <Object?>[]))
          if (QueueEntry.fromJson(raw) case final QueueEntry entry) entry,
      ];
      if (saved.isEmpty) return;

      // 库里已经没有的曲目（被删 / 目录被移除）直接跳过，队列顺势收缩。
      final Map<String, TrackRow> found = await _repo.tracksByPaths(
        <String>[for (final QueueEntry e in saved) e.path],
      );
      final List<MediaItem> items = <MediaItem>[];
      int index = 0;
      for (int i = 0; i < saved.length; i++) {
        final TrackRow? track = found[saved[i].path];
        if (track == null || track.missing) continue;
        if (i < (decoded['i'] as int? ?? 0)) index++;
        items.add(mediaItemOf(track));
      }
      if (items.isEmpty) return;

      int positionMs = decoded['p'] as int? ?? 0;
      final int durationMs = items[index].duration?.inMilliseconds ?? 0;
      if (durationMs > 0 && positionMs > durationMs - 1000) {
        positionMs = durationMs - 1000;
      }
      if (positionMs < 0) positionMs = 0;

      await service.playAll(
        items,
        index: index,
        position: Duration(milliseconds: positionMs),
        autoplay: false,
      );
    } catch (e) {
      debugPrint('恢复上次播放失败：$e');
    }
  }

  // ---------------------------------------------------------------- 内部

  /// 给正在播放的那首补通知栏封面。每次切歌（currentItem 变化）都会触发。
  ///
  /// 本地歌曲建立队列时 artUri 是空的（封面要现场提取 / 联网补齐，只有 UI
  /// 真显示时才会生成封面文件），所以通知栏一开始是默认图标。这里等封面
  /// 文件就绪后把 `artUri` 回填给 MediaItem，通知栏 / 锁屏立刻换成正确封面。
  /// 在线歌曲自带 artUri，这里不处理。
  Future<void> _enrichOne(String id) async {
    final PlaybackService? service = _service;
    if (service == null || _disposed) return;
    if (id.startsWith('http://') || id.startsWith('https://')) return;
    try {
      final CoverInfo info = await _coverRepo.load(id);
      final String? bytesPath = info.bytesPath;
      if (bytesPath == null) return;
      if (!File(bytesPath).existsSync()) return;
      await service.setArtworkFor(id, Uri.file(bytesPath));
    } catch (_) {
      // 封面没有就算了，通知栏退回默认图标，不影响播放。
    }
  }

  /// 只有在真的开始播的时候才记一次，避免「加载了但没播」也加播放次数。
  void _recordIfPlaying(String? path) {
    if (path == null || _isOnlineId(path) || _service?.playing != true) return;
    if (_recordedPath == path) return;
    _recordedPath = path;
    unawaited(_repo.recordPlay(path));
    unawaited(_saveSession(force: true));
  }

  Future<void> _saveSession({bool force = false}) async {
    final PlaybackService? service = _service;
    if (service == null || _disposed) return;
    if (!force && !service.playing) return;

    final List<MediaItem> all = service.items;
    if (all.isEmpty) return;
    final int index = (service.currentIndex ?? 0).clamp(0, all.length - 1);

    // 在线歌的 id 是播放 URL，本地库里查不到。若原样写进 session，
    // restore() 的 tracksByPaths 会整批跳过，本地断点被静默清掉。
    // 因此在线条目一律不进断点；当前正在播在线歌时连位置也不写。
    if (_isOnlineId(all[index].id)) return;
    final List<MediaItem> items = <MediaItem>[
      for (final MediaItem item in all)
        if (!_isOnlineId(item.id)) item,
    ];
    if (items.isEmpty) return;

    int localIndex = 0;
    for (int i = 0; i < index; i++) {
      if (!_isOnlineId(all[i].id)) localIndex++;
    }
    localIndex = localIndex.clamp(0, items.length - 1);

    final int from = localIndex > 0 ? localIndex - 1 : 0;
    final int to = (from + _maxSavedQueue) < items.length
        ? from + _maxSavedQueue
        : items.length;

    final String payload = jsonEncode(<String, Object?>{
      'q': <Map<String, Object?>>[
        for (final MediaItem item in items.sublist(from, to))
          QueueEntry.fromMediaItem(item).toJson(),
      ],
      'i': localIndex - from,
      'p': service.position.inMilliseconds,
    });

    try {
      await _repo.saveSession(payload);
    } catch (e) {
      debugPrint('保存播放进度失败：$e');
    }
  }

  void dispose() {
    _disposed = true;
    _saveTimer?.cancel();
    _sleepTimer?.cancel();
    _itemSub?.cancel();
    _stateSub?.cancel();
  }
}
