import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:path_provider/path_provider.dart';

import '../db/app_database.dart';
import 'plugin_market.dart';

/// 插件仓库：下载、安装、卸载、启用/禁用，把 JS 文件落地到应用缓存目录。
///
/// 插件 JS 文件本体放 `支持目录/plugins/<name>.js`，元数据（版本/源 URL/开关）
/// 存 Drift 的 `plugins` 表。卸载只删记录 + 文件，不影响曲库。
class PluginRepository {
  PluginRepository(this._db, {PluginMarket? market})
      : _market = market ?? const PluginMarket();

  final AppDatabase _db;
  final PluginMarket _market;

  Directory? _resolvedDir;

  Future<Directory> _dir() async {
    if (_resolvedDir != null) return _resolvedDir!;
    final Directory support = await getApplicationSupportDirectory();
    final Directory dir = Directory('${support.path}/plugins');
    if (!dir.existsSync()) dir.createSync(recursive: true);
    return _resolvedDir = dir;
  }

  Future<File> _fileFor(String name) async {
    final Directory dir = await _dir();
    return File('${dir.path}/$name.js');
  }

  // ---------------------------------------------------------------- 市场

  Future<List<MarketPlugin>> fetchMarket() => _market.fetchList();

  // ---------------------------------------------------------------- 安装 / 更新 / 卸载

  /// 安装或更新一个插件：下载 JS 到缓存目录，写元数据。
  ///
  /// 返回错误信息；null 表示成功。
  Future<String?> install(MarketPlugin plugin) async {
    if (plugin.url.isEmpty || plugin.name.isEmpty) {
      return '插件缺少下载地址';
    }
    try {
      final String? js = await _download(plugin.url);
      if (js == null || js.trim().isEmpty) {
        return '下载失败：${plugin.name}';
      }
      final File file = await _fileFor(plugin.name);
      await file.writeAsString(js, flush: true);
      await _db.upsertPlugin(
        name: plugin.name,
        version: plugin.version,
        url: plugin.url,
        localPath: file.path,
        enabled: true,
      );
      return null;
    } catch (e) {
      debugPrint('安装插件失败（${plugin.name}）：$e');
      return '安装失败：$e';
    }
  }

  Future<void> uninstall(String name) async {
    try {
      final File file = await _fileFor(name);
      if (file.existsSync()) file.deleteSync();
    } catch (_) {
      // 文件删不掉不影响卸载记录。
    }
    await _db.deletePlugin(name);
  }

  /// 导入一个本地自定义插件 JS 文件。
  ///
  /// 从脚本头部注释解析 `@name` / `@version` / `@description`（MusicFree
  /// 插件通用格式）；解析不出插件名则返回错误，由界面让用户手动补名。
  /// 返回错误信息；null 表示成功。
  Future<String?> importLocal(String js, {String? fallbackName}) async {
    if (js.trim().isEmpty) return '插件内容为空';
    final Map<String, String> meta = _parsePluginMeta(js);
    String name = meta['name']?.trim() ?? '';
    if (name.isEmpty) name = (fallbackName ?? '').trim();
    if (name.isEmpty) return '无法从插件头部解析出插件名（需有 @name 注释）';
    final String safeName =
        name.replaceAll(RegExp(r'[\\/:*?"<>|]'), '_').trim();
    if (safeName.isEmpty) return '插件名非法';
    final String version = meta['version']?.trim() ?? '';
    try {
      final File file = await _fileFor(safeName);
      await file.writeAsString(js, flush: true);
      await _db.upsertPlugin(
        name: safeName,
        version: version,
        url: 'local:$safeName',
        localPath: file.path,
        enabled: true,
      );
      return null;
    } catch (e) {
      debugPrint('导入本地插件失败（$safeName）：$e');
      return '导入失败：$e';
    }
  }

  /// 从插件 JS 头部注释解析 @name/@version/@description 等元信息。
  static Map<String, String> _parsePluginMeta(String js) {
    final Map<String, String> out = <String, String>{};
    final RegExp re = RegExp(
      r'@(name|version|description|author|homepage)\s*[:：]?\s*(.+)',
      multiLine: true,
    );
    for (final RegExpMatch m in re.allMatches(js)) {
      final String k = m.group(1)!;
      final String v = m.group(2)!.trim();
      if (v.isNotEmpty && !v.startsWith('@')) {
        out.putIfAbsent(k, () => v);
      }
    }
    return out;
  }

  Future<void> setEnabled(String name, bool enabled) =>
      _db.setPluginEnabled(name, enabled);

  /// 从一个插件 JS 下载地址导入自定义插件。
  ///
  /// 下载后用 [importLocal] 落盘 + 写库（复用它的 @name 解析与同名处理）。
  /// 返回错误信息；null 表示成功。
  Future<String?> importFromUrl(String url) async {
    final String trimmed = url.trim();
    if (trimmed.isEmpty) return '请输入插件地址';
    if (!trimmed.startsWith('http://') && !trimmed.startsWith('https://')) {
      return '地址需以 http:// 或 https:// 开头';
    }
    final String? js = await _download(trimmed);
    if (js == null || js.trim().isEmpty) {
      return '下载失败，请检查地址是否可访问';
    }
    return importLocal(js);
  }

  // ---------------------------------------------------------------- 查询

  Stream<List<PluginRow>> watchPlugins() => _db.watchPlugins();

  Future<List<PluginRow>> allPlugins() => _db.allPlugins();

  Future<PluginRow?> pluginByName(String name) => _db.pluginByName(name);

  /// 读插件 JS 文本。不存在返回 null。
  Future<String?> readSource(String name) async {
    try {
      final File file = await _fileFor(name);
      if (!file.existsSync()) return null;
      return await file.readAsString();
    } catch (e) {
      debugPrint('读插件源码失败（$name）：$e');
      return null;
    }
  }

  Future<String?> _download(String url) async {
    try {
      final HttpClient client = HttpClient()
        ..connectionTimeout = const Duration(seconds: 15)
        ..idleTimeout = const Duration(seconds: 15);
      final HttpClientRequest req = await client.getUrl(Uri.parse(url));
      req.headers.set(
        HttpHeaders.userAgentHeader,
        'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36',
      );
      final HttpClientResponse resp = await req.close();
      if (resp.statusCode < 200 || resp.statusCode >= 300) {
        await resp.drain<List<int>>(const <int>[]);
        client.close();
        return null;
      }
      final String text = await utf8.decoder.bind(resp).join();
      client.close();
      return text;
    } catch (e) {
      debugPrint('下载插件失败（$url）：$e');
      return null;
    }
  }
}
