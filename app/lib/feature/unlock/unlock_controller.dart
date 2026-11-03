import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/unlock/unlock_service.dart';

class UnlockState {
  const UnlockState({
    this.inputPath = '',
    this.outputDir = '',
    this.items = const <UnlockItem>[],
    this.progress = const <String, UnlockProgress>{},
    this.scanning = false,
    this.running = false,
    this.message,
  });

  final String inputPath;
  final String outputDir;
  final List<UnlockItem> items;

  /// key 是文件路径。
  final Map<String, UnlockProgress> progress;
  final bool scanning;
  final bool running;
  final String? message;

  int get total => items.length;

  int get finished => progress.values
      .where((p) => p.stage != UnlockStage.pending && p.stage != UnlockStage.running)
      .length;

  int get done => progress.values.where((p) => p.stage == UnlockStage.done).length;
  int get skipped => progress.values.where((p) => p.stage == UnlockStage.skipped).length;
  int get failed => progress.values.where((p) => p.stage == UnlockStage.failed).length;

  int get totalBytes => items.fold(0, (sum, i) => sum + i.size);

  double get fraction => total == 0 ? 0 : finished / total;

  UnlockState copyWith({
    String? inputPath,
    String? outputDir,
    List<UnlockItem>? items,
    Map<String, UnlockProgress>? progress,
    bool? scanning,
    bool? running,
    String? message,
    bool clearMessage = false,
  }) {
    return UnlockState(
      inputPath: inputPath ?? this.inputPath,
      outputDir: outputDir ?? this.outputDir,
      items: items ?? this.items,
      progress: progress ?? this.progress,
      scanning: scanning ?? this.scanning,
      running: running ?? this.running,
      message: clearMessage ? null : (message ?? this.message),
    );
  }
}

class UnlockController extends StateNotifier<UnlockState> {
  UnlockController(this._service) : super(const UnlockState());

  final UnlockService _service;

  void setInputPath(String value) => state = state.copyWith(inputPath: value);

  void setOutputDir(String value) => state = state.copyWith(outputDir: value);

  void reset() => state = const UnlockState();

  Future<void> scan() async {
    final path = state.inputPath.trim();
    if (path.isEmpty) {
      state = state.copyWith(message: '先填一个目录或文件路径');
      return;
    }
    state = state.copyWith(scanning: true, clearMessage: true);
    try {
      final items = await _service.scan(path);
      if (!mounted) return;
      state = state.copyWith(
        scanning: false,
        items: items,
        outputDir: state.outputDir.isEmpty ? '$path/unlocked' : state.outputDir,
        progress: {
          for (final i in items) i.path: UnlockProgress(item: i),
        },
        message: items.isEmpty ? '这个目录里没有可解密的文件' : null,
      );
    } on UnlockException catch (e) {
      if (!mounted) return;
      state = state.copyWith(scanning: false, message: e.message);
    }
  }

  Future<void> start() async {
    if (state.running || state.items.isEmpty) return;
    final outDir = state.outputDir.trim().isEmpty
        ? '${state.inputPath.trim()}/unlocked'
        : state.outputDir.trim();
    state = state.copyWith(running: true, clearMessage: true);

    try {
      await for (final p in _service.run(
        items: state.items,
        outputDir: outDir,
      )) {
        if (!mounted) return;
        final next = Map<String, UnlockProgress>.from(state.progress);
        next[p.item.path] = p;
        state = state.copyWith(progress: next);
      }
      if (!mounted) return;
      state = state.copyWith(
        running: false,
        message: '完成：成功 ${state.done} / 需密钥 ${state.skipped} / 失败 ${state.failed}',
      );
    } catch (e) {
      if (!mounted) return;
      state = state.copyWith(running: false, message: '出错了：$e');
    }
  }
}

final unlockServiceProvider = Provider<UnlockService>((ref) => const UnlockService());

final unlockControllerProvider =
    StateNotifierProvider<UnlockController, UnlockState>((ref) {
  return UnlockController(ref.watch(unlockServiceProvider));
});
