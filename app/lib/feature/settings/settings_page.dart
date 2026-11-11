import 'dart:io';
import 'dart:typed_data';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/presets.dart';
import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/log_service.dart';
import '../../core/widgets/collapsing_header.dart';
import '../../core/widgets/pressable.dart';
import '../../data/art/monet_palette.dart';
import '../../data/db/app_database.dart';
import '../../data/library/ekey_store.dart';
import '../../data/library/folder_picker.dart';
import '../library/library_controller.dart';
import '../library/library_groups.dart';
import '../player/accent_provider.dart';
import '../player/audio_effects.dart';
import '../player/sound_effect_controller.dart';
import 'accent_settings.dart';
import 'settings_controller.dart';
import 'spatial_settings.dart';
import 'package:go_router/go_router.dart';

/// 设置：把「这 App 到底做了什么」摊开给用户看。
///
/// 本地音乐播放器最容易让人心里没底的地方是：扫了哪些目录、权限给没给、
/// 解密出来的文件占了多大空间。这些都放在这里，能点、能改、能清。
class SettingsPage extends ConsumerWidget {
  const SettingsPage({super.key});

  // 注意：这里显示的是「关于」页的版本号，改 pubspec.yaml 的 version 时要同步改这里。
  // 动态读取需要 package_info_plus，但它与 file_picker（导入插件用）在 Windows 下
  // 的 win32 版本互斥，故保留硬编码，保持两处一致即可。
  static const String version = '0.10.17';

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final ThemeMode mode = ref.watch(themeModeProvider);
    final AccentSettings accent = ref.watch(accentSettingsProvider);
    final SpatialSettings spatial = ref.watch(spatialSettingsProvider);
    final SoundEffectState sound = ref.watch(soundEffectProvider);
    final bool netArt = ref.watch(netArtEnabledProvider);
    final bool netLyric = ref.watch(netLyricEnabledProvider);
    final List<FolderRow> folders =
        ref.watch(libraryFoldersProvider).valueOrNull ?? const <FolderRow>[];
    final LibraryStats stats =
        ref.watch(libraryStatsProvider).valueOrNull ?? const LibraryStats();
    final int albums = ref.watch(albumGroupsProvider).length;

    return Scaffold(
      body: CustomScrollView(
        physics: const AlwaysScrollableScrollPhysics(
          parent: BouncingScrollPhysics(),
        ),
        slivers: <Widget>[
          SliverPersistentHeader(
            pinned: true,
            delegate: CollapsingHeader(
              title: '设置',
              subtitle: '${stats.trackCount} 首 · $albums 张专辑 · '
                  '${formatTotalDuration(stats.totalDurationMs)}',
              topPadding: MediaQuery.paddingOf(context).top,
              actions: const <Widget>[SizedBox(width: 8)],
            ),
          ),
          SliverToBoxAdapter(
            child: Column(
              children: <Widget>[
                const SizedBox(height: 16),

                // 明暗与主题色分成两个独立分组：它们是两条互不影响的状态，
                // 放同一组里会让人误以为「选了主题色就不能选深色」。
                _Section(
                  title: '明暗模式',
                  children: <Widget>[
                    Padding(
                      padding: const EdgeInsets.fromLTRB(14, 12, 14, 14),
                      child: Row(
                        children: <Widget>[
                          for (final (
                                ThemeMode value,
                                String label,
                                IconData icon
                              ) in <(ThemeMode, String, IconData)>[
                            (ThemeMode.system, '跟随系统', Icons.brightness_auto),
                            (ThemeMode.dark, '深色', Icons.dark_mode_outlined),
                            (ThemeMode.light, '浅色', Icons.light_mode_outlined),
                          ])
                            Expanded(
                              child: Padding(
                                padding: const EdgeInsets.only(right: 8),
                                child: _ThemeOption(
                                  label: label,
                                  icon: icon,
                                  selected: mode == value,
                                  onTap: () => ref
                                      .read(themeModeProvider.notifier)
                                      .set(value),
                                ),
                              ),
                            ),
                        ],
                      ),
                    ),
                    Padding(
                      padding: const EdgeInsets.fromLTRB(14, 0, 14, 14),
                      child: Text(
                        '只决定界面深浅，不会改动下面的主题色。',
                        style: context.t.bodySmall
                            ?.copyWith(color: c.textTertiary),
                      ),
                    ),
                  ],
                ),

                _Section(
                  title: '主题色',
                  children: <Widget>[
                    Padding(
                      padding: const EdgeInsets.fromLTRB(14, 12, 14, 14),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: <Widget>[
                          Text(
                            '整体强调色：按钮、选中态、文字，以及背景/卡片染色都跟着它走。'
                            '与明暗模式互不影响。',
                            style: context.t.bodySmall?.copyWith(
                              color: c.textTertiary,
                              height: 1.45,
                            ),
                          ),
                          const SizedBox(height: 14),
                          Text('取色来源', style: context.t.bodyMedium),
                          const SizedBox(height: 10),
                          Row(
                            children: <Widget>[
                              for (final (
                                    AccentMode m,
                                    String label,
                                    IconData icon
                                  ) in <(AccentMode, String, IconData)>[
                                (
                                  AccentMode.cover,
                                  '跟随封面',
                                  Icons.album_outlined
                                ),
                                (
                                  AccentMode.preset,
                                  '固定色',
                                  Icons.palette_outlined
                                ),
                                (
                                  AccentMode.image,
                                  '图片取色',
                                  Icons.wallpaper_outlined
                                ),
                                (
                                  AccentMode.wallpaper,
                                  '系统壁纸',
                                  Icons.phone_android
                                ),
                              ])
                                Expanded(
                                  child: Padding(
                                    padding: const EdgeInsets.only(right: 6),
                                    child: _ThemeOption(
                                      label: label,
                                      icon: icon,
                                      selected: accent.mode == m,
                                      onTap: () =>
                                          _chooseAccentMode(context, ref, m),
                                    ),
                                  ),
                                ),
                            ],
                          ),
                          if (accent.mode == AccentMode.preset) ...<Widget>[
                            const SizedBox(height: 14),
                            Wrap(
                              spacing: 10,
                              runSpacing: 10,
                              children: <Widget>[
                                for (final AccentPreset p in AccentPresets.all)
                                  _ColorSwatch(
                                    preset: p,
                                    selected: accent.presetId == p.id,
                                    onTap: () => ref
                                        .read(accentSettingsProvider.notifier)
                                        .setPreset(p.id),
                                  ),
                              ],
                            ),
                          ],
                          if (accent.mode == AccentMode.image) ...<Widget>[
                            const SizedBox(height: 14),
                            _Row(
                              icon: Icons.wallpaper_outlined,
                              title: '选择壁纸 / 图片取色',
                              subtitle: accent.imageSeed == null
                                  ? '用 Monet 量化算法从图片里取主色'
                                  : '已取色，点这里可以换一张',
                              onTap: () => _pickAccentImage(context, ref),
                            ),
                          ],
                          if (accent.mode == AccentMode.wallpaper) ...<Widget>[
                            const SizedBox(height: 14),
                            _Row(
                              icon: Icons.colorize_outlined,
                              title: '重新读取系统壁纸主色',
                              subtitle: accent.imageSeed == null
                                  ? '尚未取到，点这里试一次'
                                  : '换壁纸后点这里刷新主题色',
                              onTap: () => _pickWallpaper(context, ref),
                            ),
                          ],
                          const SizedBox(height: 18),
                          Row(
                            children: <Widget>[
                              Text('背景染色', style: context.t.bodyMedium),
                              const Spacer(),
                              Text(
                                '${(accent.tint * 100).round()}%',
                                style: context.t.bodySmall?.copyWith(
                                  color: c.accent,
                                  fontFeatures: kTabularFigures,
                                ),
                              ),
                            ],
                          ),
                          Slider(
                            value: accent.tint,
                            onChanged: (double v) => ref
                                .read(accentSettingsProvider.notifier)
                                .setTint(v),
                          ),
                          Row(
                            mainAxisAlignment: MainAxisAlignment.spaceBetween,
                            children: <Widget>[
                              Text('仅控件着色',
                                  style: context.t.bodySmall?.copyWith(
                                      color: c.textTertiary, fontSize: 11)),
                              Text('整屏带色相',
                                  style: context.t.bodySmall?.copyWith(
                                      color: c.textTertiary, fontSize: 11)),
                            ],
                          ),
                          const SizedBox(height: 12),
                          _TintPreview(colors: c),
                        ],
                      ),
                    ),
                  ],
                ),

                _Section(
                  title: '播放',
                  children: <Widget>[
                    _Row(
                      icon: Icons.tune_rounded,
                      title: '音效广场',
                      subtitle: '一键音效包、均衡器、低音与空间音效',
                      onTap: () => showAudioEffectsSheet(context),
                    ),
                    _Row(
                      icon: Icons.surround_sound_rounded,
                      title: '当前音效',
                      subtitle: sound.isCustom
                          ? '自定义 · 环绕 ${(spatial.strength / 10).round()}% / 低音 ${(spatial.bass / 10).round()}%'
                          : '${sound.preset!.name} · ${spatial.enabled ? '已启用' : '未启用'}',
                      onTap: () => showAudioEffectsSheet(context),
                    ),
                  ],
                ),

                _Section(
                  title: '音乐源',
                  children: <Widget>[
                    _Row(
                      icon: Icons.extension_rounded,
                      title: '音乐源插件',
                      subtitle: '安装 MusicFree 协议的音源插件，结果并入主页搜索',
                      onTap: () => context.push('/plugins'),
                    ),
                    _Row(
                      icon: Icons.music_note_outlined,
                      title: '洛雪音源',
                      subtitle: '内置六音 / 野花两个社区音源，一键导入取流脚本',
                      onTap: () => context.push('/lx-source'),
                    ),
                  ],
                ),

                _Section(
                  title: '音乐目录',
                  children: <Widget>[
                    for (final FolderRow folder in folders)
                      _Row(
                        icon: Icons.folder_outlined,
                        title: folder.name.isEmpty ? folder.path : folder.name,
                        subtitle: folder.path,
                        trailing: Pressable(
                          onTap: () async {
                            await ref
                                .read(libraryRepositoryProvider)
                                .removeFolder(folder.path);
                            ref.invalidate(storageUsageProvider);
                          },
                          child: Padding(
                            padding: const EdgeInsets.all(6),
                            child: Icon(
                              Icons.close,
                              size: 16,
                              color: context.c.textTertiary,
                            ),
                          ),
                        ),
                      ),
                    _Row(
                      icon: Icons.add_circle_outline,
                      title: '添加音乐目录',
                      onTap: () => ref
                          .read(importControllerProvider.notifier)
                          .addFolderInteractive(context),
                    ),
                    _Row(
                      icon: Icons.refresh,
                      title: '重新扫描全部',
                      subtitle: '增量扫描，没变的文件会跳过',
                      onTap: () => ref
                          .read(importControllerProvider.notifier)
                          .rescanAll(),
                    ),
                    _Row(
                      icon: Icons.edit_outlined,
                      title: '手动输入路径',
                      onTap: () => ref
                          .read(importControllerProvider.notifier)
                          .askManualPath(context),
                    ),
                  ],
                ),

                _Section(
                  title: '加密音乐',
                  children: <Widget>[
                    _Row(
                      icon: Icons.vpn_key_outlined,
                      title: '导入 EKey 密钥库',
                      subtitle: '老版 mflac0 多数可无密钥自动恢复；'
                          '解不开的再导入 JSON 密钥库并重建解密缓存',
                      onTap: () => _importEkeyStore(context, ref),
                    ),
                    _Row(
                      icon: Icons.add_link_outlined,
                      title: '手动添加一条密钥',
                      subtitle: '填 media_mid（或文件名）与 EKey，追加到密钥库',
                      onTap: () => _addEkeyEntry(context, ref),
                    ),
                  ],
                ),

                _Section(
                  title: '权限',
                  children: <Widget>[
                    _Row(
                      icon: Icons.music_note_outlined,
                      title: '读取音乐与音频',
                      subtitle: 'Android 13+ 为「音乐和音频」权限',
                      onTap: () => _requestAudio(context),
                    ),
                    _Row(
                      icon: Icons.shield_outlined,
                      title: '所有文件访问权限',
                      subtitle: '加密音乐（.mflac/.ncm 等）的 mime 不是音频，需要它才能直读',
                      onTap: () => _requestAllFiles(context, ref),
                    ),
                  ],
                ),

                _Section(
                  title: '联网补齐',
                  children: <Widget>[
                    _Row(
                      icon: Icons.image_outlined,
                      title: '自动补封面',
                      subtitle: '本地无内嵌封面时，按歌名+艺术家从 QQ 音乐接口拉',
                      trailing: _Switch(
                        value: netArt,
                        onChanged: (bool v) =>
                            ref.read(netArtEnabledProvider.notifier).set(v),
                      ),
                    ),
                    _Row(
                      icon: Icons.lyrics_outlined,
                      title: '自动补歌词',
                      subtitle: '本地无 .lrc 与内嵌歌词时，从 QQ 音乐接口拉，缓存到本地',
                      trailing: _Switch(
                        value: netLyric,
                        onChanged: (bool v) =>
                            ref.read(netLyricEnabledProvider.notifier).set(v),
                      ),
                    ),
                  ],
                ),

                _Section(
                  title: '关于',
                  children: <Widget>[
                    _Row(
                      icon: Icons.info_outline,
                      title: '版本',
                      trailingText: version,
                    ),
                    const _Row(
                      icon: Icons.audiotrack_outlined,
                      title: '支持的格式',
                      subtitle: 'mp3 flac m4a aac ogg opus wav ape wv aiff，'
                          '以及 mflac/mgg/qmc/ncm/kgm/vpr/xm 等加密格式（自动解密）',
                    ),
                    const _Row(
                      icon: Icons.storage_outlined,
                      title: '数据存放',
                      subtitle: '曲库与设置存在应用私有 SQLite，卸载即清除',
                    ),
                    _Row(
                      icon: Icons.bug_report_outlined,
                      title: '导出运行日志',
                      subtitle: '排查真机问题用，导出后发送给开发者',
                      onTap: () => _exportLogs(context),
                    ),
                    _Row(
                      icon: Icons.gavel_outlined,
                      title: '免责声明',
                      subtitle: '本软件仅供个人学习与交流使用，请支持正版音乐',
                      onTap: () => _showDisclaimer(context),
                    ),
                  ],
                ),
                SizedBox(
                  height: 120 + MediaQuery.paddingOf(context).bottom,
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  /// 切换取色来源。只有「系统壁纸」需要走一次原生通道，其余直接落库。
  Future<void> _chooseAccentMode(
    BuildContext context,
    WidgetRef ref,
    AccentMode mode,
  ) async {
    if (mode != AccentMode.wallpaper) {
      await ref.read(accentSettingsProvider.notifier).setMode(mode);
      return;
    }
    await _pickWallpaper(context, ref);
  }

  /// 读系统壁纸主色（WallpaperColors）。读不到仍切到该来源，回落封面色。
  Future<void> _pickWallpaper(BuildContext context, WidgetRef ref) async {
    final bool ok = await applyWallpaperAccent(ref);
    if (!ok) {
      await ref
          .read(accentSettingsProvider.notifier)
          .setMode(AccentMode.wallpaper);
    }
    if (context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(ok ? '已按系统壁纸主色更新主题色' : '系统没返回壁纸主色，暂用封面取色'),
        ),
      );
    }
  }

  /// 选一张壁纸/图片，跑 Monet 量化取主色并立即写到主题种子里。
  Future<void> _pickAccentImage(BuildContext context, WidgetRef ref) async {
    try {
      final List<PlatformFile> files = await FilePicker.pickFiles(
        type: FileType.image,
        dialogTitle: '选择一张壁纸或图片',
      );
      if (files.isEmpty) return;
      final Uint8List bytes = await files.first.readAsBytes();
      final Color? color = await MonetPalette.seedFromImage(bytes);
      if (color == null) {
        if (context.mounted) {
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(content: Text('没能从这张图片里取到颜色')),
          );
        }
        return;
      }
      await ref
          .read(accentSettingsProvider.notifier)
          .setImageSeed(color.toARGB32());
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('已按图片主色更新外观')),
        );
      }
    } catch (e) {
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('取色失败：$e')),
        );
      }
    }
  }

  Future<void> _requestAudio(BuildContext context) async {
    final LibraryAccess access = await ensureLibraryAccess();
    if (!context.mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(access.audio ? '已获得音频读取权限' : '未获得权限，请在系统设置里手动开启'),
      ),
    );
  }

  Future<void> _requestAllFiles(BuildContext context, WidgetRef ref) async {
    final LibraryAccess access = await ensureLibraryAccess(askAllFiles: true);
    if (!context.mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(
          access.allFiles ? '已获得所有文件访问权限，正在重新扫描…' : '未获得权限：加密音乐可能读不到',
        ),
      ),
    );
    if (access.allFiles) {
      await ref.read(importControllerProvider.notifier).rescanAll();
    }
  }

  Future<void> _showDisclaimer(BuildContext context) async {
    await showDialog<void>(
      context: context,
      builder: (BuildContext ctx) => AlertDialog(
        title: const Text('免责声明'),
        content: SingleChildScrollView(
          child: Text(
            'REMusic 是一款本地音乐播放器，仅供个人学习、研究与交流使用。\n\n'
            '· 本软件不提供、不上传、不分发任何受版权保护的音乐内容；\n'
            '· 加密格式解锁仅用于恢复你自己合法持有的本地音乐文件，请勿用于侵犯他人版权；\n'
            '· 在线音源插件与洛雪脚本均来自第三方公开社区，其可用性、内容合法性由源提供方负责；\n'
            '· 请支持正版，尊重音乐创作者的劳动成果。\n\n'
            '使用本软件即表示你同意自行承担一切使用后果。',
            style: Theme.of(ctx).textTheme.bodyMedium,
          ),
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('知道了'),
          ),
        ],
      ),
    );
  }

  /// QQ 新版 QMC 的密钥不写进文件。导入密钥库后删掉旧的解密产物，
  /// 让增量扫描的缓存不命中，重新走一遍带密钥的解密。
  /// 原文件与曲库记录都不动，被删的只是可再生的缓存。
  Future<int> _rebuildUnlockCache(WidgetRef ref) async {
    final Directory dir = await ref.read(libraryRepositoryProvider).unlockDir();
    int removed = 0;
    await for (final FileSystemEntity entity in dir.list(followLinks: false)) {
      if (entity is! File) continue;
      final String name =
          entity.path.split(Platform.pathSeparator).last.toLowerCase();
      if (name == 'ekeys.json' ||
          name.endsWith('.bak') ||
          name.endsWith('.incoming')) {
        continue;
      }
      // 只认本 App 生成的产物：<16 位十六进制 key>.<音频扩展名>。
      if (!RegExp(r'^[0-9a-f]{16}\.[a-z0-9]+$').hasMatch(name)) continue;
      await entity.delete();
      removed++;
    }
    return removed;
  }

  Future<void> _importEkeyStore(BuildContext context, WidgetRef ref) async {
    try {
      final List<PlatformFile> files = await FilePicker.pickFiles(
        type: FileType.custom,
        allowedExtensions: const <String>['json', 'txt'],
        dialogTitle: '选择 EKey 密钥库 (.json)',
      );
      if (files.isEmpty) return;
      final Uint8List bytes = await files.first.readAsBytes();

      final Directory dir =
          await ref.read(libraryRepositoryProvider).unlockDir();
      final String target = ekeyStorePath(dir.path);
      final File dst = File(target);

      // 先解析临时副本，确认有有效条目再覆盖，避免坏 JSON 毁掉旧密钥库。
      final File incoming = File('$target.incoming');
      await incoming.writeAsBytes(bytes, flush: true);
      final Map<String, String> parsed = loadEkeyStore(incoming.path);
      if (parsed.isEmpty) {
        await incoming.delete();
        throw const FormatException('没解析出密钥条目（支持 map / list / keys 容器）');
      }
      if (dst.existsSync()) await dst.copy('$target.bak');
      await dst.writeAsBytes(bytes, flush: true);
      await incoming.delete();

      final int removed = await _rebuildUnlockCache(ref);
      await ref.read(importControllerProvider.notifier).rescanAll();
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text('已导入 ${parsed.length} 条密钥，'
              '重建 $removed 个缓存文件，正在重新扫描'),
        ),
      );
    } catch (e) {
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('导入密钥库失败：$e')),
      );
    }
  }

  Future<void> _addEkeyEntry(BuildContext context, WidgetRef ref) async {
    final TextEditingController idCtrl = TextEditingController();
    final TextEditingController keyCtrl = TextEditingController();
    final bool? ok = await showDialog<bool>(
      context: context,
      builder: (BuildContext ctx) => AlertDialog(
        title: const Text('添加一条 EKey'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: <Widget>[
            TextField(
              controller: idCtrl,
              decoration: const InputDecoration(
                labelText: 'media_mid 或文件名',
                hintText: '留空 = 通用默认密钥',
              ),
            ),
            const SizedBox(height: 12),
            TextField(
              controller: keyCtrl,
              maxLines: 3,
              decoration: const InputDecoration(labelText: 'EKey'),
            ),
          ],
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(false),
            child: const Text('取消'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(true),
            child: const Text('保存并重建'),
          ),
        ],
      ),
    );
    if (ok != true) return;
    final String ek = keyCtrl.text.trim();
    if (ek.isEmpty) {
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('EKey 不能为空')),
        );
      }
      return;
    }
    final String id =
        idCtrl.text.trim().isEmpty ? '*' : normalizeEkeyKey(idCtrl.text);
    try {
      final Directory dir =
          await ref.read(libraryRepositoryProvider).unlockDir();
      final String target = ekeyStorePath(dir.path);
      final Map<String, String> store = loadEkeyStore(target);
      if (File(target).existsSync()) {
        await File(target).copy('$target.bak');
      }
      store[id] = ek;
      saveEkeyStore(target, store);
      final int removed = await _rebuildUnlockCache(ref);
      await ref.read(importControllerProvider.notifier).rescanAll();
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text('已保存 ${store.length} 条密钥，'
              '重建 $removed 个缓存文件，正在重新扫描'),
        ),
      );
    } catch (e) {
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('保存密钥失败：$e')),
      );
    }
  }

  /// 把运行日志导出为用户选择的文件，方便发给开发者排查真机问题。
  Future<void> _exportLogs(BuildContext context) async {
    try {
      final File log = await LogService.instance.logFile();
      final String ts = DateTime.now()
          .toString()
          .split('.')
          .first
          .replaceAll(':', '-')
          .replaceAll(' ', '_');
      final Uint8List bytes = await log.readAsBytes();
      final Uri? out = await FilePicker.saveFile(
        dialogTitle: '保存运行日志',
        fileName: 'remusic-log-$ts.log',
        bytes: bytes,
      );
      if (out == null) return; // 用户取消
      if (!context.mounted) return;
      ScaffoldMessenger.of(context)
          .showSnackBar(SnackBar(content: Text('日志已导出：${out.path}')));
    } catch (e) {
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('导出日志失败：$e')),
      );
    }
  }
}

class _Section extends StatelessWidget {
  const _Section({required this.title, required this.children});

  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Padding(
      padding: const EdgeInsets.only(bottom: 22),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Padding(
            padding: const EdgeInsets.fromLTRB(Insets.page + 4, 0, 0, 8),
            child: Text(
              title,
              style: context.t.labelSmall?.copyWith(
                color: c.textTertiary,
                letterSpacing: 1.2,
              ),
            ),
          ),
          Container(
            margin: const EdgeInsets.symmetric(horizontal: Insets.page),
            decoration: BoxDecoration(
              color: c.surface,
              borderRadius: Radii.card,
              border: Border.all(color: c.hairline),
            ),
            child: Column(
              children: <Widget>[
                for (int i = 0; i < children.length; i++) ...<Widget>[
                  if (i > 0)
                    Padding(
                      padding: const EdgeInsets.only(left: 52),
                      child: Divider(color: c.hairline, height: 1),
                    ),
                  children[i],
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row({
    required this.icon,
    required this.title,
    this.subtitle,
    this.trailing,
    this.trailingText,
    this.onTap,
  });

  final IconData icon;
  final String title;
  final String? subtitle;
  final Widget? trailing;
  final String? trailingText;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final Widget content = Padding(
      padding: const EdgeInsets.fromLTRB(14, 12, 12, 12),
      child: Row(
        children: <Widget>[
          Icon(icon, size: 20, color: c.textSecondary),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Text(title, style: context.t.bodyLarge),
                if (subtitle != null) ...<Widget>[
                  const SizedBox(height: 3),
                  Text(
                    subtitle!,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: context.t.bodySmall?.copyWith(
                      color: c.textTertiary,
                      fontSize: 11.5,
                    ),
                  ),
                ],
              ],
            ),
          ),
          if (trailingText != null)
            Text(
              trailingText!,
              style: context.t.bodySmall?.copyWith(color: c.textTertiary),
            ),
          if (trailing != null) trailing!,
          if (onTap != null && trailing == null)
            Icon(Icons.chevron_right, size: 18, color: c.textTertiary),
        ],
      ),
    );

    if (onTap == null) return content;
    return Pressable(onTap: onTap, child: content);
  }
}

/// 色板里的一枚色块。选中时加一圈描边和色晕，不用文字也能看出当前项。
/// 主题色染色的即时预览：页面底 / 卡片 / 强调色三层一起看。
class _TintPreview extends StatelessWidget {
  const _TintPreview({required this.colors});

  final AppColors colors;

  @override
  Widget build(BuildContext context) {
    final AppColors c = colors;
    return ClipRRect(
      borderRadius: BorderRadius.circular(Radii.sm),
      child: Container(
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(
          color: c.bg,
          border: Border.all(color: c.hairline),
          borderRadius: BorderRadius.circular(Radii.sm),
        ),
        child: Row(
          children: <Widget>[
            Container(
              width: 38,
              height: 38,
              decoration: BoxDecoration(
                color: c.accent,
                borderRadius: BorderRadius.circular(Radii.xs),
              ),
              alignment: Alignment.center,
              child:
                  Icon(Icons.play_arrow_rounded, size: 20, color: c.onAccent),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Container(
                padding:
                    const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                decoration: BoxDecoration(
                  color: c.surface,
                  borderRadius: BorderRadius.circular(Radii.xs),
                  border: Border.all(color: c.hairline),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Text('卡片底色',
                        style: context.t.bodySmall?.copyWith(color: c.text)),
                    const SizedBox(height: 2),
                    Text('背景、分割线与文字共用同一色相',
                        style: context.t.bodySmall
                            ?.copyWith(color: c.textTertiary, fontSize: 10.5)),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _ColorSwatch extends StatelessWidget {
  const _ColorSwatch({
    required this.preset,
    required this.selected,
    required this.onTap,
  });

  final AccentPreset preset;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Semantics(
      label: preset.label,
      selected: selected,
      button: true,
      child: Pressable(
        onTap: onTap,
        child: AnimatedContainer(
          duration: Motion.quick,
          width: 40,
          height: 40,
          decoration: BoxDecoration(
            color: preset.seed,
            shape: BoxShape.circle,
            border: Border.all(
              color: selected ? c.text : Colors.white.withValues(alpha: 0.28),
              width: selected ? 2.5 : 1,
            ),
            boxShadow: selected
                ? <BoxShadow>[
                    BoxShadow(
                      color: preset.seed.withValues(alpha: 0.55),
                      blurRadius: 12,
                    ),
                  ]
                : null,
          ),
          alignment: Alignment.center,
          child: selected
              ? const Icon(Icons.check_rounded, size: 20, color: Colors.white)
              : null,
        ),
      ),
    );
  }
}

class _ThemeOption extends StatelessWidget {
  const _ThemeOption({
    required this.label,
    required this.icon,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final IconData icon;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: AnimatedContainer(
        duration: Motion.quick,
        curve: Motion.standard,
        padding: const EdgeInsets.symmetric(vertical: 14),
        decoration: BoxDecoration(
          color: selected ? c.accentSoft : Colors.transparent,
          borderRadius: BorderRadius.circular(Radii.sm),
          border: Border.all(
            color: selected ? c.accent.withValues(alpha: 0.5) : c.hairline,
          ),
        ),
        child: Column(
          children: <Widget>[
            Icon(icon, size: 20, color: selected ? c.accent : c.textSecondary),
            const SizedBox(height: 6),
            Text(
              label,
              style: context.t.bodySmall?.copyWith(
                color: selected ? c.accent : c.textSecondary,
                fontSize: 11.5,
                fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// 行内开关。比 Material Switch 节省横向空间，跟设置行的 _Row 拼在一起更自然。
class _Switch extends StatelessWidget {
  const _Switch({required this.value, required this.onChanged});

  final bool value;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: () => onChanged(!value),
      haptic: true,
      child: AnimatedContainer(
        duration: Motion.quick,
        curve: Motion.standard,
        width: 46,
        height: 28,
        padding: const EdgeInsets.all(3),
        decoration: BoxDecoration(
          color: value ? c.accent : c.surfaceHigh,
          borderRadius: BorderRadius.circular(Radii.pill),
          border: Border.all(
            color: value ? Colors.transparent : c.hairlineStrong,
          ),
        ),
        alignment: value ? Alignment.centerRight : Alignment.centerLeft,
        child: Container(
          width: 22,
          height: 22,
          decoration: BoxDecoration(
            color: Colors.white,
            shape: BoxShape.circle,
            boxShadow: <BoxShadow>[
              BoxShadow(
                color: Colors.black.withValues(alpha: 0.18),
                blurRadius: 6,
                offset: const Offset(0, 2),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
