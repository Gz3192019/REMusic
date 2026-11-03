import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/db/app_database.dart';
import '../../data/providers.dart';

/// 主题模式。默认深色：这个 App 的界面是为「夜里戴着耳机」设计的，
/// 浅色主题是给白天户外用的备选。
final StateNotifierProvider<ThemeModeController, ThemeMode> themeModeProvider =
    StateNotifierProvider<ThemeModeController, ThemeMode>((Ref ref) {
  return ThemeModeController(ref.watch(databaseProvider));
});

class ThemeModeController extends StateNotifier<ThemeMode> {
  ThemeModeController(this._db) : super(ThemeMode.dark) {
    _restore();
  }

  final AppDatabase _db;
  static const String _key = 'theme_mode';

  Future<void> _restore() async {
    try {
      final String? saved = await _db.readPref(_key);
      if (!mounted || saved == null) return;
      final ThemeMode mode = ThemeMode.values.firstWhere(
        (ThemeMode m) => m.name == saved,
        orElse: () => ThemeMode.dark,
      );
      state = mode;
    } catch (e) {
      debugPrint('读取主题设置失败：$e');
    }
  }

  Future<void> set(ThemeMode mode) async {
    if (state == mode) return;
    state = mode;
    try {
      await _db.writePref(_key, mode.name);
    } catch (e) {
      debugPrint('保存主题设置失败：$e');
    }
  }
}

/// 一个布尔偏好。给「联网补齐封面/歌词」「省电模式」这种二态开关用 ——
/// 它们只需要 on/off，没必要各自写一个 StateNotifier。
class BoolPrefNotifier extends StateNotifier<bool> {
  BoolPrefNotifier(this._db, this._key, bool defaultValue)
      : super(defaultValue) {
    _restore();
  }

  final AppDatabase _db;
  final String _key;

  Future<void> _restore() async {
    try {
      final String? saved = await _db.readPref(_key);
      if (!mounted || saved == null) return;
      state = saved == '1' || saved == 'true';
    } catch (e) {
      debugPrint('读取布尔设置($_key)失败：$e');
    }
  }

  Future<void> set(bool value) async {
    if (state == value) return;
    state = value;
    try {
      await _db.writePref(_key, value ? '1' : '0');
    } catch (e) {
      debugPrint('保存布尔设置($_key)失败：$e');
    }
  }
}

final StateNotifierProvider<BoolPrefNotifier, bool> netArtEnabledProvider =
    StateNotifierProvider<BoolPrefNotifier, bool>((Ref ref) {
  return BoolPrefNotifier(ref.watch(databaseProvider), 'net_art', true);
});

final StateNotifierProvider<BoolPrefNotifier, bool> netLyricEnabledProvider =
    StateNotifierProvider<BoolPrefNotifier, bool>((Ref ref) {
  return BoolPrefNotifier(ref.watch(databaseProvider), 'net_lyric', true);
});

/// 设置页展示的一行统计：库里有几首、几个目录、占用多少。
class StorageUsage {
  const StorageUsage({
    required this.coverBytes,
    required this.unlockBytes,
    required this.coverFiles,
    required this.unlockFiles,
  });

  final int coverBytes;
  final int unlockBytes;
  final int coverFiles;
  final int unlockFiles;
}

/// 缓存占用。切换进设置页时算一次，清理后手动刷新。
final FutureProvider<StorageUsage> storageUsageProvider =
    FutureProvider<StorageUsage>((Ref ref) async {
  final CacheSize cover =
      await _measure(ref, cover: true);
  final CacheSize unlock =
      await _measure(ref, cover: false);
  return StorageUsage(
    coverBytes: cover.bytes,
    unlockBytes: unlock.bytes,
    coverFiles: cover.files,
    unlockFiles: unlock.files,
  );
});

class CacheSize {
  const CacheSize(this.bytes, this.files);

  final int bytes;
  final int files;
}

Future<CacheSize> _measure(
  Ref ref, {
  required bool cover,
}) async {
  try {
    if (cover) {
      final Directory dir = await ref.read(coverRepositoryProvider).cacheDir();
      return _sizeOf(dir);
    }
    final Directory dir = await ref.read(libraryRepositoryProvider).unlockDir();
    return _sizeOf(dir);
  } catch (e) {
    debugPrint('统计缓存大小失败：$e');
    return const CacheSize(0, 0);
  }
}

CacheSize _sizeOf(Directory dir) {
  if (!dir.existsSync()) return const CacheSize(0, 0);
  int bytes = 0;
  int files = 0;
  try {
    for (final FileSystemEntity entity in dir.listSync(recursive: true)) {
      if (entity is File) {
        bytes += entity.lengthSync();
        files++;
      }
    }
  } catch (_) {
    // 目录里正被写入的文件读不到就跳过，统计不精确但不该报错。
  }
  return CacheSize(bytes, files);
}
