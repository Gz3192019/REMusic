import 'dart:convert';
import 'dart:io';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../../data/db/app_database.dart';
import '../../data/providers.dart';
import '../../data/source/plugin_market.dart';

/// 音乐源插件市场。
///
/// 从 MusicFree 的公开插件仓库拉列表，安装 / 卸载 / 开关。
/// 也支持从本地手动导入自定义插件 JS（右上角上传按钮）。
/// 安装后的插件在「在线搜索」页提供音源。
class PluginMarketPage extends ConsumerStatefulWidget {
  const PluginMarketPage({super.key});

  @override
  ConsumerState<PluginMarketPage> createState() => _PluginMarketPageState();
}

class _PluginMarketPageState extends ConsumerState<PluginMarketPage> {
  Future<List<MarketPlugin>>? _marketFuture;

  @override
  void initState() {
    super.initState();
    _marketFuture = _load();
  }

  Future<List<MarketPlugin>> _load() =>
      ref.read(pluginRepositoryProvider).fetchMarket();

  void _refresh() {
    setState(() => _marketFuture = _load());
  }

  void _toast(String msg) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(msg)));
  }

  /// 手动导入本地自定义插件 JS。
  Future<void> _importLocal() async {
    try {
      final List<PlatformFile> files = await FilePicker.pickFiles(
        type: FileType.custom,
        allowedExtensions: const <String>['js'],
        dialogTitle: '选择自定义插件 (.js)',
      );
      if (files.isEmpty) return;
      final PlatformFile file = files.first;

      String content = '';
      final String? path = file.path;
      if (path != null) {
        content = await File(path).readAsString();
      } else {
        content = utf8.decode(await file.readAsBytes());
      }
      if (content.trim().isEmpty) {
        _toast('插件内容为空');
        return;
      }

      String? err =
          await ref.read(pluginRepositoryProvider).importLocal(content);
      if (err != null) {
        // 头部没有 @name：让用户手动补名再导入。
        final String? fallback = await _promptName();
        if (fallback == null || fallback.trim().isEmpty) return;
        err = await ref
            .read(pluginRepositoryProvider)
            .importLocal(content, fallbackName: fallback.trim());
      }
      _toast(err ?? '已导入自定义插件');
      _refresh();
    } catch (e) {
      _toast('导入插件失败：$e');
    }
  }

  Future<String?> _promptName() {
    final TextEditingController ctrl = TextEditingController();
    return showDialog<String>(
      context: context,
      builder: (BuildContext ctx) => AlertDialog(
        title: const Text('插件头部没有 @name'),
        content: TextField(
          controller: ctrl,
          autofocus: true,
          decoration: const InputDecoration(hintText: '输入插件名称'),
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('取消'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, ctrl.text.trim()),
            child: const Text('导入'),
          ),
        ],
      ),
    ).then((String? v) {
      ctrl.dispose();
      return v;
    });
  }

  /// 从插件 JS 下载地址导入（free 等第三方插件通常只给链接）。
  Future<void> _importFromUrl() async {
    final TextEditingController ctrl = TextEditingController();
    final String? url = await showDialog<String>(
      context: context,
      builder: (BuildContext ctx) => AlertDialog(
        title: const Text('从地址导入插件'),
        content: TextField(
          controller: ctrl,
          autofocus: true,
          keyboardType: TextInputType.url,
          decoration: const InputDecoration(
            hintText: 'https://.../xxx.js',
            helperText: '粘贴插件 .js 下载地址，将自动解析插件名',
          ),
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('取消'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, ctrl.text.trim()),
            child: const Text('导入'),
          ),
        ],
      ),
    ).then((String? v) {
      ctrl.dispose();
      return v;
    });

    if (url == null || url.isEmpty) return;
    final String? err =
        await ref.read(pluginRepositoryProvider).importFromUrl(url);
    if (!mounted) return;
    _toast(err ?? '已导入自定义插件');
    if (err == null) _refresh();
  }

  Widget _usageBanner(AppColors c) {
    return Container(
      margin: const EdgeInsets.fromLTRB(Insets.page, 12, Insets.page, 0),
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
      decoration: BoxDecoration(
        color: c.accentSoft,
        borderRadius: Radii.card,
      ),
      child: Row(
        children: <Widget>[
          Icon(Icons.info_outline, size: 16, color: c.accent),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              '安装并启用后，到主页搜索 →「插件源」Tab 搜在线音乐。'
              '歌词 / 自建类插件不含播放，音乐类才可播放。',
              style: context.t.bodySmall?.copyWith(
                color: c.textSecondary,
                fontSize: 11.5,
                height: 1.4,
              ),
            ),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final List<PluginRow> installed =
        ref.watch(pluginsProvider).valueOrNull ?? const <PluginRow>[];

    return Scaffold(
      appBar: AppBar(
        title: const Text('音乐源插件'),
        actions: <Widget>[
          PopupMenuButton<String>(
            icon: Icon(Icons.add_rounded, size: 22, color: c.textSecondary),
            tooltip: '添加自定义插件',
            onSelected: (String v) {
              if (v == 'local') _importLocal();
              if (v == 'url') _importFromUrl();
            },
            itemBuilder: (BuildContext ctx) => <PopupMenuEntry<String>>[
              const PopupMenuItem<String>(
                value: 'local',
                child: ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: Icon(Icons.upload_file_rounded),
                  title: Text('导入本地文件'),
                  subtitle: Text('选择 .js 文件'),
                  dense: true,
                ),
              ),
              const PopupMenuItem<String>(
                value: 'url',
                child: ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: Icon(Icons.link_rounded),
                  title: Text('从地址导入'),
                  subtitle: Text('粘贴插件下载链接'),
                  dense: true,
                ),
              ),
            ],
          ),
        ],
      ),
      body: Column(
        children: <Widget>[
          _usageBanner(c),
          if (installed.isNotEmpty)
            Padding(
              padding: const EdgeInsets.fromLTRB(Insets.page, 12, Insets.page, 4),
              child: Row(
                children: <Widget>[
                  Text('已安装 ${installed.length} 个',
                      style: context.t.labelSmall?.copyWith(color: c.textTertiary)),
                ],
              ),
            ),
          Expanded(
            child: RefreshIndicator(
              onRefresh: () async {
                _refresh();
                await _marketFuture;
              },
              child: FutureBuilder<List<MarketPlugin>>(
                future: _marketFuture,
                builder: (BuildContext context,
                    AsyncSnapshot<List<MarketPlugin>> snap) {
                  if (snap.connectionState == ConnectionState.waiting) {
                    return const Center(child: CircularProgressIndicator());
                  }
                  if (snap.hasError || snap.data == null) {
                    return EmptyState(
                      icon: Icons.cloud_off,
                      title: '拉不到插件列表',
                      message: '网络不可用，或插件仓库地址变了。下拉重试。',
                      actionLabel: '重试',
                      onAction: _refresh,
                    );
                  }
                  final List<MarketPlugin> market = snap.data!;
                  if (market.isEmpty) {
                    return EmptyState(
                      icon: Icons.extension_off,
                      title: '插件仓库是空的',
                      message: '下拉重试。',
                    );
                  }
                  final Map<String, PluginRow> byName = <String, PluginRow>{
                    for (final PluginRow p in installed) p.name: p,
                  };
                  return ListView.builder(
                    padding: const EdgeInsets.only(bottom: 32),
                    itemCount: market.length,
                    itemBuilder: (BuildContext context, int index) {
                      final MarketPlugin plugin = market[index];
                      final PluginRow? existing = byName[plugin.name];
                      return _PluginTile(
                        plugin: plugin,
                        installed: existing,
                      );
                    },
                  );
                },
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _PluginTile extends ConsumerWidget {
  const _PluginTile({required this.plugin, required this.installed});

  final MarketPlugin plugin;
  final PluginRow? installed;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final bool isInstalled = installed != null;
    final bool enabled = installed?.enabled ?? false;

    return Container(
      margin: const EdgeInsets.fromLTRB(Insets.page, 4, Insets.page, 4),
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      decoration: BoxDecoration(
        color: c.surface,
        borderRadius: Radii.card,
        border: Border.all(color: c.hairline),
      ),
      child: Row(
        children: <Widget>[
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(
              color: c.accentSoft,
              borderRadius: BorderRadius.circular(Radii.sm),
            ),
            child: Icon(Icons.extension_rounded, color: c.accent, size: 20),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Text(plugin.name, style: context.t.titleMedium),
                const SizedBox(height: 2),
                Text(
                  PluginMarket.descriptionFor(plugin.name),
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: context.t.bodySmall?.copyWith(
                    color: c.textTertiary,
                    fontSize: 11.5,
                  ),
                ),
              ],
            ),
          ),
          if (isInstalled)
            _MiniSwitch(
              value: enabled,
              onChanged: (bool v) => ref
                  .read(pluginRepositoryProvider)
                  .setEnabled(plugin.name, v),
            ),
          const SizedBox(width: 8),
          if (isInstalled)
            Pressable(
              onTap: () => ref
                  .read(pluginRepositoryProvider)
                  .uninstall(plugin.name),
              child: Padding(
                padding: const EdgeInsets.all(6),
                child: Icon(Icons.delete_outline, size: 20, color: c.danger),
              ),
            )
          else
            FilledButton(
              onPressed: () => _install(context, ref, plugin),
              style: FilledButton.styleFrom(
                minimumSize: const Size(0, 36),
                padding: const EdgeInsets.symmetric(horizontal: 14),
              ),
              child: const Text('安装'),
            ),
        ],
      ),
    );
  }

  Future<void> _install(
    BuildContext context,
    WidgetRef ref,
    MarketPlugin plugin,
  ) async {
    ScaffoldMessenger.of(context)
        .showSnackBar(const SnackBar(content: Text('正在下载插件…')));
    final String? err =
        await ref.read(pluginRepositoryProvider).install(plugin);
    if (!context.mounted) return;
    final String msg = err ?? '已安装 ${plugin.name}';
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(msg)));
  }
}

class _MiniSwitch extends StatelessWidget {
  const _MiniSwitch({required this.value, required this.onChanged});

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
        width: 44,
        height: 26,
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
          width: 20,
          height: 20,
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
