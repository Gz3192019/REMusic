import 'dart:async';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/db/app_database.dart';
import '../../data/library/folder_picker.dart';
import '../../data/library/library_repository.dart';
import '../../data/library/scan_targets.dart';
import '../../data/providers.dart';

// 这两个 provider 定义在 data/providers.dart（播放器也要用），
// 这里 re-export 一下，老的 import 路径（含测试）不用改。
export '../../data/providers.dart' show databaseProvider, libraryRepositoryProvider;

/// 搜索词（已由 UI 做过输入防抖）。
final StateProvider<String> libraryQueryProvider =
    StateProvider<String>((Ref ref) => '');

final StateProvider<TrackSort> librarySortProvider =
    StateProvider<TrackSort>((Ref ref) => TrackSort.titleAsc);

final StateProvider<LibraryFilter> libraryFilterProvider =
    StateProvider<LibraryFilter>((Ref ref) => LibraryFilter.all);

final StreamProvider<List<TrackRow>> libraryTracksProvider =
    StreamProvider<List<TrackRow>>((Ref ref) {
  final LibraryRepository repo = ref.watch(libraryRepositoryProvider);
  final String query = ref.watch(libraryQueryProvider);
  final TrackSort sort = ref.watch(librarySortProvider);
  final LibraryFilter filter = ref.watch(libraryFilterProvider);
  return repo.watchTracks(query: query, sort: sort, filter: filter);
});

final StreamProvider<LibraryStats> libraryStatsProvider =
    StreamProvider<LibraryStats>((Ref ref) {
  return ref.watch(libraryRepositoryProvider).watchStats();
});

final StreamProvider<List<FolderRow>> libraryFoldersProvider =
    StreamProvider<List<FolderRow>>((Ref ref) {
  return ref.watch(libraryRepositoryProvider).watchFolders();
});

class ImportState {
  const ImportState({
    this.progress,
    this.running = false,
    this.message,
    this.planSize = 0,
    this.step = 0,
    this.addedTotal = 0,
    this.updatedTotal = 0,
    this.needsKeyTotal = 0,
    this.allFilesAccess = true,
  });

  final ImportProgress? progress;
  final bool running;
  final String? message;

  /// 本轮计划扫描几个目录 / 当前第几个。
  final int planSize;
  final int step;

  /// 跨目录累计值（一次同步会扫多个目录）。
  final int addedTotal;
  final int updatedTotal;
  final int needsKeyTotal;

  /// 是否有「所有文件访问权限」。没有的话加密文件读不到，UI 要提示。
  final bool allFilesAccess;

  ImportState copyWith({
    ImportProgress? progress,
    bool? running,
    String? message,
    int? planSize,
    int? step,
    int? addedTotal,
    int? updatedTotal,
    int? needsKeyTotal,
    bool? allFilesAccess,
    bool clearMessage = false,
  }) {
    return ImportState(
      progress: progress ?? this.progress,
      running: running ?? this.running,
      message: clearMessage ? null : (message ?? this.message),
      planSize: planSize ?? this.planSize,
      step: step ?? this.step,
      addedTotal: addedTotal ?? this.addedTotal,
      updatedTotal: updatedTotal ?? this.updatedTotal,
      needsKeyTotal: needsKeyTotal ?? this.needsKeyTotal,
      allFilesAccess: allFilesAccess ?? this.allFilesAccess,
    );
  }
}

/// 驱动扫描：单目录导入、全量同步（启动自动跑一次）、重新扫描。
class ImportController extends StateNotifier<ImportState> {
  ImportController(this._repo) : super(const ImportState());

  final LibraryRepository _repo;
  StreamSubscription<ImportProgress>? _sub;

  /// 当前这次导入的完成信号。取消扫描或 dispose 时也必须 complete，
  /// 否则 `_importOne` 里的 `await done.future` 会永远挂着，
  /// `state.running` 再也不会归 false（后续扫描全被 `_run` 静默丢弃）。
  Completer<_FolderResult>? _done;

  bool _autoSynced = false;

  /// 扫一个目录（用户手动添加 / 手动输入路径时用）。
  Future<void> importFolder(String root) async {
    await _run(<String>[root]);
  }

  /// 启动时自动同步：数据库里已有目录 + 本机探测到的默认音乐目录。
  ///
  /// 只在每次进程启动后跑一次；重复调用直接返回，避免每次回到页面重新扫。
  Future<void> autoSync() async {
    if (_autoSynced) return;
    _autoSynced = true;
    await _run(await _plan());
  }

  /// 手动「重新扫描全部」。
  Future<void> rescanAll() async {
    await _run(await _plan());
  }

  Future<List<String>> _plan() async {
    List<String> saved;
    try {
      saved = (await _repo.watchFolders().first)
          .map((FolderRow f) => f.path)
          .toList();
    } catch (_) {
      saved = const <String>[];
    }
    final List<String> defaults = await discoverDefaultRoots();
    return buildScanPlan(savedRoots: saved, defaultRoots: defaults);
  }

  /// 申请权限 → 逐个目录跑。
  Future<void> _run(List<String> roots) async {
    if (state.running) return;

    final LibraryAccess access =
        await ensureLibraryAccess(askAllFiles: false);
    if (Platform.isAndroid && !access.hasAny) {
      state = state.copyWith(
        running: false,
        allFilesAccess: access.allFiles,
        message: '没有存储权限，扫不到音乐：到「设置 → 应用 → REMusic → 权限」里打开「音乐和音频」',
      );
      return;
    }

    final List<String> plan = pruneNested(roots);
    if (plan.isEmpty) {
      state = state.copyWith(
        running: false,
        allFilesAccess: access.allFiles,
        message: '没有找到可扫描的音乐目录，可以手动添加',
      );
      return;
    }

    state = ImportState(
      running: true,
      planSize: plan.length,
      allFilesAccess: access.allFiles,
      progress: ImportProgress(
        phase: ImportPhase.discovering,
        root: plan.first,
      ),
    );

    int added = 0;
    int updated = 0;
    int needsKey = 0;

    for (int i = 0; i < plan.length; i++) {
      if (!mounted) return;
      state = state.copyWith(
        step: i + 1,
        addedTotal: added,
        updatedTotal: updated,
        needsKeyTotal: needsKey,
      );
      final _FolderResult result = await _importOne(plan[i]);
      added += result.added;
      updated += result.updated;
      needsKey += result.needsKey;
      // 用户点了取消就别继续扫下一个目录
      if (!mounted || !state.running) return;
    }

    if (!mounted) return;
    state = state.copyWith(
      running: false,
      addedTotal: added,
      updatedTotal: updated,
      needsKeyTotal: needsKey,
      message: _summary(added, updated, needsKey),
    );
  }

  Future<_FolderResult> _importOne(String root) async {
    final Completer<_FolderResult> done = Completer<_FolderResult>();
    _done = done;

    _sub = _repo.importFolder(root).listen(
      (ImportProgress p) {
        final ImportProgress merged = _merge(state.progress, p);
        state = state.copyWith(progress: merged, running: p.isRunning);

        if (p.phase == ImportPhase.done) {
          state = state.copyWith(
            running: false,
            progress: merged,
            message: p.message,
          );
          if (!done.isCompleted) {
            done.complete(
              _FolderResult(added: merged.added, updated: merged.updated, needsKey: merged.needsKey),
            );
          }
        } else if (p.phase == ImportPhase.failed) {
          state = state.copyWith(
            running: false,
            progress: merged,
            message: '导入失败：${p.message ?? '未知错误'}',
          );
          if (!done.isCompleted) {
            done.complete(
              _FolderResult(added: merged.added, updated: merged.updated, needsKey: merged.needsKey),
            );
          }
        }
      },
      onError: (Object e) {
        state = state.copyWith(running: false, message: '导入失败：$e');
        if (!done.isCompleted) done.complete(const _FolderResult());
      },
      cancelOnError: true,
    );

    final _FolderResult result = await done.future;
    _done = null;
    return result;
  }

  /// 扫描器只在「发现总数」那一条带 discovered，后续进度条全靠它，
  /// 所以这里把上一次的非零字段合并进来，避免进度条来回跳。
  ImportProgress _merge(ImportProgress? previous, ImportProgress next) {
    if (previous == null) return next;
    return ImportProgress(
      phase: next.phase,
      root: next.root.isEmpty ? previous.root : next.root,
      discovered: next.discovered > 0 ? next.discovered : previous.discovered,
      processed: next.processed > 0 ? next.processed : previous.processed,
      added: next.added,
      updated: next.updated,
      unchanged: next.unchanged,
      missing: next.missing,
      failed: next.failed,
      needsKey: next.needsKey,
      elapsedMs: next.elapsedMs,
      message: next.message,
      issues: next.issues,
    );
  }

  String _summary(int added, int updated, int needsKey) {
    final List<String> parts = <String>[
      '新增 $added',
      if (updated > 0) '更新 $updated',
      if (needsKey > 0) '需密钥 $needsKey',
    ];
    return '同步完成：${parts.join(' · ')}';
  }

  Future<void> cancel() async {
    await _sub?.cancel();
    _sub = null;
    // 取消订阅后 listen 不会再发 done/failed 事件，必须在这里把
    // _importOne 正在等待的那个 Completer 收掉，否则 await 永久挂起。
    final Completer<_FolderResult>? done = _done;
    if (done != null && !done.isCompleted) {
      done.complete(const _FolderResult());
    }
    _done = null;
    state = state.copyWith(running: false, message: '已取消扫描');
  }

  /// 点「添加目录」时的完整流程：申请权限 → 系统目录选择器 → 扫描入库。
  ///
  /// 部分机型的 SAF 解析不出真实路径（返回 null），这里不静默失败，
  /// 而是把原因讲清楚，并把「手动输入路径」作为兜底留给用户。
  Future<void> addFolderInteractive(BuildContext context) async {
    final LibraryAccess access = await ensureLibraryAccess();
    final FolderPickResult picked = await pickMusicFolder();
    if (!context.mounted) return;

    if (picked.path == null) {
      final String reason = picked.message?.trim().isNotEmpty == true
          ? picked.message!.trim()
          : (access.audio ? '没有选择目录' : '没有拿到读取音乐的权限');
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          SnackBar(
            content: Text(reason),
            action: SnackBarAction(
              label: '手动输入',
              onPressed: () => askManualPath(context),
            ),
          ),
        );
      return;
    }
    await importFolder(picked.path!);
  }

  /// 手输路径兜底。不信任输入：空、不存在、不是目录都会被挡下来。
  Future<void> askManualPath(BuildContext context) async {
    final TextEditingController text = TextEditingController(
      text: '/storage/emulated/0/Music',
    );
    final String? path = await showDialog<String>(
      context: context,
      builder: (BuildContext ctx) => AlertDialog(
        title: const Text('输入音乐目录'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            TextField(
              controller: text,
              autofocus: true,
              decoration: const InputDecoration(
                hintText: '/storage/emulated/0/Music',
              ),
              onSubmitted: (String value) => Navigator.of(ctx).pop(value),
            ),
            const SizedBox(height: 10),
            Text(
              '目录不存在会提示失败，不会写入任何记录。',
              style: Theme.of(ctx).textTheme.bodySmall,
            ),
          ],
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('取消'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(text.text),
            child: const Text('开始扫描'),
          ),
        ],
      ),
    );
    if (path == null || path.trim().isEmpty) return;

    final String normalized = path.trim().replaceAll('////', '/');
    if (!Directory(normalized).existsSync()) {
      if (!context.mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text('目录不存在：$normalized')));
      return;
    }
    await importFolder(normalized);
  }

  void clearMessage() {
    if (state.message != null) state = state.copyWith(clearMessage: true);
  }

  /// 收起顶部的导入横幅（不影响库里的数据）。
  void resetBanner() {
    state = ImportState(
      running: state.running,
      allFilesAccess: state.allFilesAccess,
    );
  }

  @override
  void dispose() {
    _sub?.cancel();
    final Completer<_FolderResult>? done = _done;
    if (done != null && !done.isCompleted) {
      done.complete(const _FolderResult());
    }
    _done = null;
    super.dispose();
  }
}

class _FolderResult {
  const _FolderResult({this.added = 0, this.updated = 0, this.needsKey = 0});

  final int added;
  final int updated;
  final int needsKey;
}

final StateNotifierProvider<ImportController, ImportState>
    importControllerProvider =
    StateNotifierProvider<ImportController, ImportState>((Ref ref) {
  return ImportController(ref.watch(libraryRepositoryProvider));
});
