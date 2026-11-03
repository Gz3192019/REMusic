import 'dart:io';
import 'dart:typed_data';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/log_service.dart';
import '../../core/widgets/pressable.dart';
import '../../data/db/app_database.dart';
import '../../data/library/folder_picker.dart';
import '../library/library_controller.dart';
import '../library/library_groups.dart';
import '../player/audio_effects.dart';
import 'settings_controller.dart';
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
  static const String version = '0.10.8';

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final ThemeMode mode = ref.watch(themeModeProvider);
    final bool netArt = ref.watch(netArtEnabledProvider);
    final bool netLyric = ref.watch(netLyricEnabledProvider);
    final List<FolderRow> folders =
        ref.watch(libraryFoldersProvider).valueOrNull ?? const <FolderRow>[];
    final LibraryStats stats =
        ref.watch(libraryStatsProvider).valueOrNull ?? const LibraryStats();
    final int albums = ref.watch(albumGroupsProvider).length;

    return Scaffold(
      body: ListView(
        padding: EdgeInsets.only(
          top: MediaQuery.paddingOf(context).top + 18,
          bottom: 120,
        ),
        children: <Widget>[
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: Insets.page),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Text('设置', style: context.t.displaySmall),
                const SizedBox(height: 6),
                Text(
                  '${stats.trackCount} 首 · $albums 张专辑 · '
                  '${formatTotalDuration(stats.totalDurationMs)}',
                  style: context.t.bodyMedium?.copyWith(color: c.textTertiary),
                ),
              ],
            ),
          ),
          const SizedBox(height: 24),

          _Section(
            title: '外观',
            children: <Widget>[
              Padding(
                padding: const EdgeInsets.fromLTRB(14, 12, 14, 14),
                child: Row(
                  children: <Widget>[
                    for (final (ThemeMode value, String label, IconData icon)
                        in <(ThemeMode, String, IconData)>[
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
                            onTap: () =>
                                ref.read(themeModeProvider.notifier).set(value),
                          ),
                        ),
                      ),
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
                title: '音效与均衡器',
                subtitle: '淡入淡出、音调、响度增强、均衡器',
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
                onTap: () =>
                    ref.read(importControllerProvider.notifier).rescanAll(),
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
                subtitle:
                    'mp3 flac m4a aac ogg opus wav ape wv aiff，'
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
        ],
      ),
    );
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
          access.allFiles
              ? '已获得所有文件访问权限，正在重新扫描…'
              : '未获得权限：加密音乐可能读不到',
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
