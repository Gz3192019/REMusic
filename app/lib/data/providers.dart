import 'dart:io';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';

import '../feature/settings/settings_controller.dart';
import 'art/cover_repository.dart';
import 'art/net_art_source.dart';
import 'db/app_database.dart';
import 'library/library_repository.dart';
import 'lyrics/lrc.dart';
import 'lyrics/lyrics_repository.dart';
import 'source/lx_source.dart';
import 'source/plugin_repository.dart';
import 'source/plugin_source.dart';

/// 整个 App 共用一个数据库连接。
///
/// 单独放这里（而不是 feature 里）：音乐库、播放器、封面缓存都要用，
/// 播放器不该反过来依赖音乐库的控制器文件。
final Provider<AppDatabase> databaseProvider = Provider<AppDatabase>((Ref ref) {
  final AppDatabase db = AppDatabase();
  ref.onDispose(db.close);
  return db;
});

final Provider<LibraryRepository> libraryRepositoryProvider =
    Provider<LibraryRepository>((Ref ref) {
  return LibraryRepository(ref.watch(databaseProvider));
});

final Provider<CoverRepository> coverRepositoryProvider =
    Provider<CoverRepository>((Ref ref) {
  return CoverRepository(
    ref.watch(databaseProvider),
    cacheDir: () async {
      final Directory support = await getApplicationSupportDirectory();
      return Directory('${support.path}/covers');
    },
    netArtSource: const NetArtSource(),
    // 读设置实时值：用户在设置页关掉联网补齐，下一首歌立刻就不联网。
    netArtEnabled: () async => ref.read(netArtEnabledProvider),
  );
});

/// 某首歌的封面。取不到就是「没有封面」，不是错误 —— 界面回落到派生色块。
final FutureProviderFamily<CoverInfo, String> coverProvider =
    FutureProvider.family<CoverInfo, String>((Ref ref, String path) {
  return ref.watch(coverRepositoryProvider).load(path).catchError(
        (Object e, StackTrace st) {
      // 兜底：任何异常都绝不挂掉封面 Future —— 取不到封面就返回占位，
      // 否则 UI 永远显示色块。
      return const CoverInfo(isFallback: true);
    });
});

final Provider<LyricsRepository> lyricsRepositoryProvider =
    Provider<LyricsRepository>((Ref ref) {
  final LibraryRepository repo = ref.watch(libraryRepositoryProvider);
  return LyricsRepository(
    netArtSource: const NetArtSource(),
    netArtEnabled: () async => ref.read(netLyricEnabledProvider),
    // 联网搜歌词需要 title/artist，按路径回库查一次。
    lookupTrack: (String path) async {
      final Map<String, TrackRow> found =
          await repo.tracksByPaths(<String>[path]);
      return found[path];
    },
  );
});

/// 音乐源插件仓库：下载 / 安装 / 管理。
final Provider<PluginRepository> pluginRepositoryProvider =
    Provider<PluginRepository>((Ref ref) {
  return PluginRepository(ref.watch(databaseProvider));
});

/// 在线音乐源（聚合所有启用插件）。
final Provider<PluginSource> pluginSourceProvider =
    Provider<PluginSource>((Ref ref) {
  return PluginSource(ref.watch(pluginRepositoryProvider));
});

/// 洛雪音源：内置 5 平台搜索 + 用户导入的洛雪脚本取流。
final Provider<LxSource> lxSourceProvider = Provider<LxSource>((Ref ref) {
  final LxSource source = LxSource();
  ref.onDispose(source.dispose);
  return source;
});

/// 已安装插件列表。
final StreamProvider<List<PluginRow>> pluginsProvider =
    StreamProvider<List<PluginRow>>((Ref ref) {
  return ref.watch(pluginRepositoryProvider).watchPlugins();
});

/// 某首歌的歌词。null = 确实没有歌词（不是还在加载）。
final AutoDisposeFutureProviderFamily<Lyrics?, String> lyricsProvider =
    AutoDisposeFutureProviderFamily<Lyrics?, String>((Ref ref, String path) {
  return ref.watch(lyricsRepositoryProvider).load(path);
});
