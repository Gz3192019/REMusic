import 'dart:convert';
import 'dart:io';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/pressable.dart';
import '../../data/providers.dart';
import '../../data/source/lx_source.dart';

/// 洛雪音源脚本管理页。
///
/// 搜索已并入主页统一搜索（内置五平台，不依赖脚本）；
/// 本页只负责「取流脚本」的安装与维护：内置 5 个社区音源（打包进 APK，
/// 点选即启用，无需联网下载），也可以手动导入社区 .js 脚本。
class LxSourcePage extends ConsumerStatefulWidget {
  const LxSourcePage({super.key});

  @override
  ConsumerState<LxSourcePage> createState() => _LxSourcePageState();
}

class _LxSourcePageState extends ConsumerState<LxSourcePage> {
  Map<String, String> _scriptInfo = const <String, String>{};
  bool _hasScript = false;
  bool _loading = false;
  String? _installing;

  @override
  void initState() {
    super.initState();
    _loadScriptState();
  }

  Future<void> _loadScriptState() async {
    setState(() => _loading = true);
    final bool has = await ref.read(lxSourceProvider).hasScript();
    Map<String, String> info = const <String, String>{};
    if (has) {
      info = await ref.read(lxSourceProvider).scriptMeta();
    }
    if (!mounted) return;
    setState(() {
      _hasScript = has;
      _scriptInfo = info;
      _loading = false;
    });
  }

  Future<void> _installBuiltin(BuiltinLxSource src) async {
    if (_installing != null) return;
    setState(() => _installing = src.name);
    _toast('正在启用「${src.name}」…');
    final String? err = await ref.read(lxSourceProvider).importBuiltin(src);
    if (!mounted) return;
    setState(() => _installing = null);
    if (err != null) {
      _toast(err);
    } else {
      _toast('「${src.name}」已启用');
      await _loadScriptState();
    }
  }

  Future<void> _importScript() async {
    try {
      final List<PlatformFile> files = await FilePicker.pickFiles(
        type: FileType.custom,
        allowedExtensions: const <String>['js'],
        dialogTitle: '选择洛雪音源脚本 (.js)',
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
        _toast('脚本内容为空');
        return;
      }

      final String? err = await ref.read(lxSourceProvider).importScript(content);
      if (!mounted) return;
      if (err != null) {
        _toast(err);
      } else {
        _toast('已导入洛雪脚本');
        await _loadScriptState();
      }
    } catch (e) {
      _toast('选择脚本失败：$e');
    }
  }

  Future<void> _removeScript() async {
    await ref.read(lxSourceProvider).removeScript();
    if (!mounted) return;
    _toast('已删除脚本');
    await _loadScriptState();
  }

  void _toast(String msg) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(msg)));
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Scaffold(
      appBar: AppBar(title: const Text('洛雪音源')),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(Insets.page, 8, Insets.page, 24),
        children: <Widget>[
          _statusCard(c),
          const SizedBox(height: 18),
          Text(
            '内置音源',
            style: context.t.labelSmall?.copyWith(
              color: c.textTertiary,
              letterSpacing: 1.2,
            ),
          ),
          const SizedBox(height: 8),
          for (final BuiltinLxSource src in builtinLxSources)
            _builtinCard(context, c, src),
          const SizedBox(height: 18),
          Text(
            '自定义脚本',
            style: context.t.labelSmall?.copyWith(
              color: c.textTertiary,
              letterSpacing: 1.2,
            ),
          ),
          const SizedBox(height: 8),
          _customCard(context, c),
          const SizedBox(height: 16),
          Text(
            '内置 5 个音源（长青SVIP / 星海 / 聚合API / 全豆要 / 肥猫不肥），点「启用」即生效、无需联网。'
            '脚本只负责「取流 / 歌词 / 封面」，搜索由内置五平台提供（已并入主页搜索）。'
            '脚本由第三方维护，若某个音源失效，可换其他内置源，或从洛雪社区（wzh15802/lxmusic）拉最新脚本手动导入。',
            style: context.t.bodySmall?.copyWith(
              color: c.textTertiary,
              fontSize: 11,
              height: 1.5,
            ),
          ),
        ],
      ),
    );
  }

  Widget _statusCard(AppColors c) {
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: c.surface,
        borderRadius: BorderRadius.circular(Radii.md),
        border: Border.all(color: c.hairline),
      ),
      child: Row(
        children: <Widget>[
          Icon(
            _hasScript ? Icons.check_circle_rounded : Icons.info_outline,
            size: 20,
            color: _hasScript ? c.accent : c.textTertiary,
          ),
          const SizedBox(width: 10),
          Expanded(
            child: _loading
                ? const Text('读取中…', style: TextStyle(fontSize: 13))
                : Text(
                    _hasScript
                        ? '当前脚本：${_scriptInfo['name'] ?? '未知'}'
                            '${(_scriptInfo['version'] ?? '').isNotEmpty ? ' v${_scriptInfo['version']}' : ''}'
                        : '尚未安装取流脚本（播放需要）',
                    style: context.t.bodyMedium?.copyWith(
                      color: _hasScript ? c.text : c.textSecondary,
                    ),
                  ),
          ),
          if (_hasScript)
            Pressable(
              onTap: _removeScript,
              child: Padding(
                padding: const EdgeInsets.all(4),
                child: Text(
                  '删除',
                  style: context.t.labelMedium?.copyWith(color: c.danger),
                ),
              ),
            ),
        ],
      ),
    );
  }

  Widget _builtinCard(BuildContext context, AppColors c, BuiltinLxSource src) {
    final bool installing = _installing == src.name;
    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      padding: const EdgeInsets.fromLTRB(14, 12, 12, 12),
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
            child: Icon(Icons.touch_app_rounded, color: c.accent, size: 20),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Text(src.name, style: context.t.titleSmall),
                const SizedBox(height: 2),
                Text(
                  src.desc,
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
          const SizedBox(width: 8),
          FilledButton(
            onPressed: installing ? null : () => _installBuiltin(src),
            style: FilledButton.styleFrom(
              minimumSize: const Size(0, 34),
              padding: const EdgeInsets.symmetric(horizontal: 14),
            ),
            child: Text(installing ? '启用中…' : '启用'),
          ),
        ],
      ),
    );
  }

  Widget _customCard(BuildContext context, AppColors c) {
    return Container(
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: c.surface,
        borderRadius: Radii.card,
        border: Border.all(color: c.hairline),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: <Widget>[
          SizedBox(
            width: double.infinity,
            child: FilledButton.tonalIcon(
              onPressed: _importScript,
              icon: const Icon(Icons.upload_file_rounded, size: 18),
              label: Text(_hasScript ? '重新导入脚本' : '导入洛雪脚本 (.js)'),
            ),
          ),
        ],
      ),
    );
  }
}
