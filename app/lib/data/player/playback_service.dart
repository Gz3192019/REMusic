import 'dart:async';
import 'dart:io' show Platform;

import 'package:audio_service/audio_service.dart';
import 'package:audio_session/audio_session.dart';
import 'package:flutter/foundation.dart' show immutable, kIsWeb;
import 'package:just_audio/just_audio.dart';

import '../library/audio_files.dart';

/// 播放失败（文件被删、格式不支持、缓存被清掉……）。UI 收到后弹提示即可。
class PlaybackProblem {
  const PlaybackProblem(this.message, {this.path});

  final String message;
  final String? path;

  @override
  String toString() => 'PlaybackProblem($message)';
}

/// 循环方式。不直接把 just_audio 的 `LoopMode` 抛给 UI，避免界面层依赖播放库。
enum PlayerRepeat {
  off('顺序播放'),
  all('列表循环'),
  one('单曲循环');

  const PlayerRepeat(this.label);

  final String label;

  LoopMode get loopMode => switch (this) {
        PlayerRepeat.off => LoopMode.off,
        PlayerRepeat.all => LoopMode.all,
        PlayerRepeat.one => LoopMode.one,
      };

  static PlayerRepeat of(LoopMode mode) => switch (mode) {
        LoopMode.off => PlayerRepeat.off,
        LoopMode.all => PlayerRepeat.all,
        LoopMode.one => PlayerRepeat.one,
      };
}

/// 播放模式的互斥状态机（纯 Dart，不碰 just_audio，方便单测）。
///
/// 循环与随机是「同一件事的两种播放顺序」，只能有一个生效：
/// - 切到任意循环档（列表/单曲）→ 随机关掉；
/// - 打开随机 → 循环退回顺序；
/// - 关掉随机 / 循环回到顺序 → 另一个保持关闭。
/// 从通知栏 / 蓝牙下发的 setRepeatMode / setShuffleMode 也走这里，
/// 不会出现「界面互斥、系统按键却把两个都打开」。
@immutable
class PlayModeState {
  const PlayModeState(this.repeat, this.shuffle);

  final PlayerRepeat repeat;
  final bool shuffle;

  /// 不变量：循环与随机不会同时为真。
  bool get mutuallyExclusive => repeat == PlayerRepeat.off || !shuffle;

  PlayModeState cycleRepeat() {
    final PlayerRepeat next = switch (repeat) {
      PlayerRepeat.off => PlayerRepeat.all,
      PlayerRepeat.all => PlayerRepeat.one,
      PlayerRepeat.one => PlayerRepeat.off,
    };
    return PlayModeState(next, false);
  }

  PlayModeState toggleShuffle() {
    final bool next = !shuffle;
    return PlayModeState(next ? PlayerRepeat.off : repeat, next);
  }

  PlayModeState withRepeat(PlayerRepeat value) => PlayModeState(value, false);

  PlayModeState withShuffle(bool value) =>
      PlayModeState(value ? PlayerRepeat.off : repeat, value);
}

/// 播放引擎。
///
/// 继承 [BaseAudioHandler] 是为了拿到系统那一套（MediaSession）：通知栏、锁屏、
/// 耳机按键、蓝牙、Android Auto 都通过它下发指令，所以**所有播放控制都必须写在
/// 这个类里**，UI 只能调用这里的方法 —— 否则从通知栏点的「下一首」和界面点的
/// 就会走两条不同的路径。
class PlaybackService extends BaseAudioHandler with QueueHandler, SeekHandler {
  PlaybackService({bool enableAudioEffects = true}) {
    // 均衡器 / 响度增强通过 AudioPipeline 注入，必须和 _player 同一次构造。
    // 非 Android（桌面测试、将来 iOS）不创建，AudioPipeline 会忽略空列表。
    if (enableAudioEffects && !kIsWeb && Platform.isAndroid) {
      _equalizer = AndroidEqualizer();
      _loudness = AndroidLoudnessEnhancer();
    }
    _player = AudioPlayer(
      audioPipeline: AudioPipeline(
        androidAudioEffects: <AndroidAudioEffect>[
          if (_equalizer != null) _equalizer!,
          if (_loudness != null) _loudness!,
        ],
      ),
    );

    _player.playbackEventStream.map(_transformEvent).pipe(playbackState);
    _player.errorStream.listen(_onError);
    _player.currentIndexStream.listen(_onIndexChanged);
    _player.processingStateStream.listen(_onProcessingState);
    _player.shuffleModeEnabledStream.listen((bool enabled) {
      playbackState.add(playbackState.value.copyWith(
        shuffleMode: enabled
            ? AudioServiceShuffleMode.all
            : AudioServiceShuffleMode.none,
      ));
    });

    // 拔耳机 / 蓝牙断开就暂停，别突然用外放接着响。
    unawaited(_watchNoisy());
  }

  late final AudioPlayer _player;

  /// 均衡器。只有 Android + 未禁用音效时才有值。
  AndroidEqualizer? _equalizer;

  /// 响度增强（把人声/整体响度抬到目标增益）。Android 专属。
  AndroidLoudnessEnhancer? _loudness;

  // ------------------------------------------------------------------ 淡入淡出
  //
  // just_audio 没有内置 fade，这里用「定时逼近音量」实现：播放从 0 淡入到目标音量，
  // 暂停先把音量淡到 0 再真正 pause。_fadeSeq 是代数计数，每次开始一段 fade 就 +1，
  // 循环里发现代数变了立刻退出 —— 用户连续点播放/暂停时，旧的那段 fade 直接作废。

  bool _fadeEnabled = false;
  Duration _fadeDuration = const Duration(milliseconds: 400);
  int _fadeSeq = 0;

  final StreamController<PlaybackProblem> _problems =
      StreamController<PlaybackProblem>.broadcast();

  /// 播放过程中出的问题（不中断队列，UI 只提示）。
  Stream<PlaybackProblem> get problems => _problems.stream;

  // ------------------------------------------------------------ 给 UI 读的状态

  Stream<MediaItem?> get currentItem => mediaItem;

  Stream<Duration> get positionStream => _player.positionStream;

  Stream<Duration?> get durationStream => _player.durationStream;

  Stream<bool> get playingStream => _player.playingStream;

  Stream<bool> get shuffleStream => _player.shuffleModeEnabledStream;

  Stream<PlayerRepeat> get repeatStream =>
      _player.loopModeStream.map(PlayerRepeat.of);

  /// 播放速度。just_audio 内部会同时改 pitch 不变（除非显式 setPitch）。
  Stream<double> get speedStream => _player.speedStream;

  /// 音量 0..1。给"音量条"用，目前 UI 没暴露，但接口先留好。
  Stream<double> get volumeStream => _player.volumeStream;

  /// 音调（pitch）。1.0 是原调，0.5 低八度，2.0 高八度。
  Stream<double> get pitchStream => _player.pitchStream;

  /// 响度增强的目标增益（dB）。只有 Android + 启用音效时有值。
  Stream<double>? get loudnessGainStream => _loudness?.targetGainStream;

  Duration get position => _player.position;

  bool get playing => _player.playing;

  bool get shuffle => _player.shuffleModeEnabled;

  PlayerRepeat get repeat => PlayerRepeat.of(_player.loopMode);

  double get speed => _player.speed;

  double get volume => _player.volume;

  double get pitch => _player.pitch;

  int? get currentIndex => _player.currentIndex;

  /// 当前队列（顺序 = 建立队列时的顺序，跟随机播放的实际顺序无关）。
  List<MediaItem> get items => queue.value;

  /// 当前曲目（同步读，给「切歌时立刻判断该不该记播放」用）。
  MediaItem? get currentItemValue => mediaItem.value;

  // ---------------------------------------------------------------- 队列操作

  /// 建立新队列并播放（[autoplay] 为 false 时只加载，用于启动时恢复上次进度）。
  Future<void> playAll(
    List<MediaItem> items, {
    int index = 0,
    Duration position = Duration.zero,
    bool autoplay = true,
  }) async {
    if (items.isEmpty) return;
    final int safeIndex =
        index < 0 ? 0 : (index >= items.length ? items.length - 1 : index);

    queue.add(items);
    mediaItem.add(items[safeIndex]);

    try {
      await _player.setAudioSources(
        <AudioSource>[
          for (final MediaItem item in items) _audioSourceOf(item),
        ],
        initialIndex: safeIndex,
        initialPosition: position,
        preload: true,
      );
    } on PlayerException catch (e) {
      _report('打不开这个文件：${e.message ?? e.code}', items[safeIndex].id);
      return;
    } on PlayerInterruptedException {
      // 用户在加载过程中又点了别的歌，属于正常竞态，不提示。
      return;
    } catch (e) {
      _report('播放失败：$e', items[safeIndex].id);
      return;
    }

    if (autoplay) {
      // play() 要等到播放结束才 complete，这里不能 await。
      unawaited(_player.play());
    }
  }

  /// 单曲播放但保留队列（例如在搜索结果里点了一首）。
  Future<void> playAt(int index) async {
    if (index < 0 || index >= queue.value.length) return;
    await _player.seek(Duration.zero, index: index);
    mediaItem.add(queue.value[index]);
    unawaited(_player.play());
  }

  /// 本地文件走 file，http(s) 走 uri（在线音乐源的 URL）。
  static AudioSource _audioSourceOf(MediaItem item) {
    final String id = item.id;
    if (id.startsWith('http://') || id.startsWith('https://')) {
      return AudioSource.uri(Uri.parse(id), tag: item);
    }
    return AudioSource.file(id);
  }

  @override
  Future<void> skipToNext() async {
    if (queue.value.isEmpty) return;
    // seekToNext 会遵守「列表循环」和「随机播放」的当前顺序。
    final int? idx = _player.currentIndex;
    if (idx == null) return;
    if (_player.loopMode == LoopMode.off &&
        !_player.shuffleModeEnabled &&
        idx + 1 >= queue.value.length) {
      // 已经是最后一首且不循环：停在结尾，别静默回到第一首。
      await _player.pause();
      await _player.seek(_player.duration ?? Duration.zero);
      return;
    }
    await _player.seekToNext();
    unawaited(_player.play());
  }

  @override
  Future<void> skipToPrevious() async {
    if (queue.value.isEmpty) return;
    // 播了 3 秒以上先回到歌曲开头，这是播放器的通用习惯（防止误触）。
    if (_player.position > const Duration(seconds: 3)) {
      await _player.seek(Duration.zero);
      return;
    }
    await _player.seekToPrevious();
    unawaited(_player.play());
  }

  @override
  Future<void> skipToQueueItem(int index) => playAt(index);

  @override
  Future<void> play() async {
    if (_player.processingState == ProcessingState.completed) {
      await _player.seek(Duration.zero, index: _player.currentIndex ?? 0);
    }
    if (_fadeEnabled) {
      // 淡入：先把音量压到 0，开始播放后平滑拉回目标音量。
      await _player.setVolume(0);
      unawaited(_player.play());
      unawaited(_fadeTo(1.0));
    } else {
      unawaited(_player.play());
    }
  }

  @override
  Future<void> pause() async {
    if (_fadeEnabled && _player.playing) {
      // 淡出：先把音量平滑降到 0，再真正暂停，最后把音量恢复回目标值，
      // 这样下次播放时不会从 0 开始。
      await _fadeTo(0);
      await _player.pause();
      await _player.setVolume(1.0);
    } else {
      await _player.pause();
    }
  }

  /// 平滑地把音量从当前值过渡到 [target]。每次调用让之前那段 fade 作废。
  Future<void> _fadeTo(double target) async {
    final int seq = ++_fadeSeq;
    final double from = _player.volume;
    final double to = target.clamp(0.0, 1.0);
    if ((from - to).abs() < 0.005) return;

    final int frames = (_fadeDuration.inMilliseconds / 20).ceil().clamp(1, 60);
    final Duration step =
        Duration(milliseconds: _fadeDuration.inMilliseconds ~/ frames);
    for (int i = 1; i <= frames; i++) {
      if (seq != _fadeSeq) return; // 有新 fade 了，这段作废。
      final double t = i / frames;
      // ease-out：前半快、后半慢，听起来更自然。
      final double eased = 1 - (1 - t) * (1 - t);
      final double v = from + (to - from) * eased;
      await _player.setVolume(v.clamp(0.0, 1.0));
      if (i < frames) await Future<void>.delayed(step);
    }
  }

  @override
  Future<void> seek(Duration position) => _player.seek(position);

  @override
  Future<void> stop() async {
    await _player.stop();
    await super.stop();
  }

  PlayModeState get _mode => PlayModeState(repeat, shuffle);

  /// 把模式一次性写进引擎。先设 loop 再设 shuffle，避免中间态被
  /// shuffleModeEnabledStream 抢先推给 MediaSession。
  Future<void> _applyMode(PlayModeState mode) async {
    await _player.setLoopMode(mode.repeat.loopMode);
    await _player.setShuffleModeEnabled(mode.shuffle);
  }

  @override
  Future<void> setRepeatMode(AudioServiceRepeatMode repeatMode) async {
    final PlayerRepeat next = switch (repeatMode) {
      AudioServiceRepeatMode.one => PlayerRepeat.one,
      AudioServiceRepeatMode.all ||
      AudioServiceRepeatMode.group =>
        PlayerRepeat.all,
      AudioServiceRepeatMode.none => PlayerRepeat.off,
    };
    await _applyMode(_mode.withRepeat(next));
  }

  @override
  Future<void> setShuffleMode(AudioServiceShuffleMode shuffleMode) async {
    await _applyMode(
      _mode.withShuffle(shuffleMode != AudioServiceShuffleMode.none),
    );
  }

  // ------------------------------------------------------------ 界面用的开关

  Future<void> cycleRepeat() async => _applyMode(_mode.cycleRepeat());

  Future<void> toggleShuffle() async => _applyMode(_mode.toggleShuffle());

  @override
  Future<void> setSpeed(double speed) => _player.setSpeed(speed);

  Future<void> setVolume(double v) => _player.setVolume(v.clamp(0.0, 1.0));

  // ------------------------------------------------------------ 音效（音调 / 淡入淡出 / 均衡器 / 响度）

  /// 音调。1.0 原调。iOS/macOS 支持；Android 的 ExoPlayer 也能做（Sonic）。
  Future<void> setPitch(double pitch) =>
      _player.setPitch(pitch.clamp(0.5, 2.0));

  /// 淡入淡出开关。
  Future<void> setFadeEnabled(bool enabled) async {
    _fadeEnabled = enabled;
    // 关掉时如果正在半路 fade，直接跳到 1.0 并作废当前段。
    if (!enabled) {
      _fadeSeq++;
      await _player.setVolume(1.0);
    }
  }

  Future<void> setFadeDuration(Duration duration) async {
    _fadeDuration =
        Duration(milliseconds: duration.inMilliseconds.clamp(100, 3000));
  }

  bool get fadeEnabled => _fadeEnabled;

  Duration get fadeDuration => _fadeDuration;

  /// 均衡器是否可用（Android + 启用了音效）。
  bool get equalizerAvailable => _equalizer != null;

  /// 拉均衡器参数（各频段中心频率 + 增益范围）。非 Android 或还没连上平台返回 null。
  ///
  /// 加超时：桌面测试环境（FLUTTER_TEST）下平台永远不激活，`parameters`
  /// 那个 Completer 不会 complete，不能无限等。
  Future<AndroidEqualizerParameters?> equalizerParameters() async {
    final AndroidEqualizer? eq = _equalizer;
    if (eq == null) return null;
    try {
      return await eq.parameters.timeout(const Duration(seconds: 3));
    } catch (_) {
      return null;
    }
  }

  /// 设某个频段的增益（dB）。
  Future<void> setEqualizerBandGain(int bandIndex, double gain) async {
    final AndroidEqualizer? eq = _equalizer;
    if (eq == null) return;
    try {
      final AndroidEqualizerParameters params =
          await eq.parameters.timeout(const Duration(seconds: 3));
      if (bandIndex < 0 || bandIndex >= params.bands.length) {
        return;
      }
      await params.bands[bandIndex].setGain(gain);
    } catch (_) {
      // 平台还没就绪或参数拿不到，静默跳过。
    }
  }

  /// 均衡器整体开关。
  Future<void> setEqualizerEnabled(bool enabled) async {
    await _equalizer?.setEnabled(enabled);
  }

  /// 响度增强开关。
  Future<void> setLoudnessEnabled(bool enabled) async {
    await _loudness?.setEnabled(enabled);
  }

  /// 响度增强目标增益（dB）。
  Future<void> setLoudnessGain(double gainDb) async {
    await _loudness?.setTargetGain(gainDb);
  }

  bool get loudnessAvailable => _loudness != null;

  /// 从队列里移除一首。当前正在播的那首被移除时自动跳到下一首（或上一首）。
  ///
  /// just_audio 的 [AudioPlayer.removeAudioSourceAt] 会保持 audio source 的连续性，
  /// 比自己拆 setAudioSources 重建要快得多（重建会让队列里所有未播放的歌重新 preload）。
  Future<void> removeAt(int index) async {
    final List<MediaItem> items = queue.value;
    if (index < 0 || index >= items.length) return;
    final int? current = _player.currentIndex;
    final bool isCurrent = current == index;

    if (isCurrent) {
      // 当前播放的不能直接 remove：先把播放指针挪开。
      if (index + 1 < items.length) {
        await _player.seekToNext();
      } else if (index > 0) {
        await _player.seekToPrevious();
      } else {
        // 队列就这一首：停掉再清。
        await _player.stop();
      }
    }
    await _player.removeAudioSourceAt(index);
    // 同步更新对外暴露的 queue（BaseAudioHandler 的 queue 是 ValueStream）。
    final List<MediaItem> remaining = List<MediaItem>.of(items)
      ..removeAt(index);
    queue.add(remaining);
    if (remaining.isEmpty) {
      mediaItem.add(null);
    }
  }

  Future<void> togglePlay() async {
    if (_player.playing) {
      await pause();
    } else {
      await play();
    }
  }

  /// 给队列里 [id] 那项补/改封面 URI，并刷新通知栏封面。
  ///
  /// 本地歌曲建立队列时 artUri 还是空的（封面要现场提取 / 联网补齐，
  /// 只有 UI 真显示时才会生成封面文件），封面文件就绪后调用这个把
  /// `artUri` 回填到 MediaItem —— 通知栏 / 锁屏的封面就是读这个字段。
  /// 队列里那项已经有封面（在线歌曲自带 artUri）时直接跳过，不覆盖。
  Future<void> setArtworkFor(String id, Uri artUri) async {
    final List<MediaItem> items = queue.value;
    int index = -1;
    for (int i = 0; i < items.length; i++) {
      if (items[i].id == id) {
        index = i;
        break;
      }
    }
    if (index < 0) return;
    if (items[index].artUri != null) return; // 已有封面，不动。
    final MediaItem updated = items[index].copyWith(artUri: artUri);
    final List<MediaItem> next = List<MediaItem>.of(items);
    next[index] = updated;
    queue.add(next);
    if (mediaItem.value?.id == id) mediaItem.add(updated);
  }

  Future<void> disposePlayer() async {
    await _problems.close();
    await _player.dispose();
  }

  // ------------------------------------------------------------------ 内部

  void _report(String message, [String? path]) {
    if (_problems.isClosed) return;
    _problems.add(PlaybackProblem(message, path: path));
  }

  /// 耳机被拔掉时系统会发 becoming noisy，自己处理一次：
  /// just_audio 只管音频焦点打断，不管这个。
  Future<void> _watchNoisy() async {
    try {
      final AudioSession session = await AudioSession.instance;
      session.becomingNoisyEventStream.listen((_) {
        if (_player.playing) unawaited(_player.pause());
      });
    } catch (_) {
      // 没有 audio_session 插件（桌面/测试）就跳过，不影响播放。
    }
  }

  void _onError(PlayerException e) {
    final int? index = e.index;
    final String? path = (index != null && index < queue.value.length)
        ? queue.value[index].id
        : null;
    _report('这首放不了（${e.message ?? '未知错误'}）', path);
  }

  void _onIndexChanged(int? index) {
    if (index == null || index < 0 || index >= queue.value.length) return;
    final MediaItem item = queue.value[index];
    if (mediaItem.value?.id != item.id) mediaItem.add(item);
    playbackState.add(playbackState.value.copyWith(queueIndex: index));
  }

  Future<void> _onProcessingState(ProcessingState state) async {
    if (state != ProcessingState.completed) return;
    if (_player.loopMode != LoopMode.off) return;
    // 队列放完了：停下来并把位置归零，否则再点播放会立刻又「播完」一次。
    await _player.pause();
    await _player.seek(Duration.zero, index: _player.currentIndex ?? 0);
  }

  PlaybackState _transformEvent(PlaybackEvent event) {
    return PlaybackState(
      controls: <MediaControl>[
        MediaControl.skipToPrevious,
        if (_player.playing) MediaControl.pause else MediaControl.play,
        MediaControl.skipToNext,
      ],
      systemActions: const <MediaAction>{MediaAction.seek},
      androidCompactActionIndices: const <int>[0, 1, 2],
      processingState: _processingOf(_player.processingState),
      playing: _player.playing,
      updatePosition: _player.position,
      bufferedPosition: _player.bufferedPosition,
      speed: _player.speed,
      queueIndex: event.currentIndex,
    );
  }
}

AudioProcessingState _processingOf(ProcessingState state) => switch (state) {
      ProcessingState.idle => AudioProcessingState.idle,
      ProcessingState.loading => AudioProcessingState.loading,
      ProcessingState.buffering => AudioProcessingState.buffering,
      ProcessingState.ready => AudioProcessingState.ready,
      ProcessingState.completed => AudioProcessingState.completed,
    };

/// 给 UI 显示「下一首是谁」用。
String displayTitle(MediaItem item) =>
    item.title.trim().isEmpty ? stemOf(item.id) : item.title;
