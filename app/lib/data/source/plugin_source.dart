import 'package:flutter/foundation.dart';

import '../db/app_database.dart';
import 'js_sandbox.dart';
import 'music_item.dart';
import 'plugin_repository.dart';

/// 在线音乐源：聚合所有已启用的插件。
///
/// 每个插件一个 [JsSandbox]（懒加载、缓存），搜索时逐个插件并发调用，
/// 结果按插件顺序拼接。插件的网络请求是同步的（sync_http），
/// 所以这里用 `compute`/isolate 意义不大，直接串行跑。
class PluginSource {
  PluginSource(this._repo);

  final PluginRepository _repo;
  final Map<String, JsSandbox> _sandboxes = <String, JsSandbox>{};

  /// 当前有没有可用的在线音源（至少一个已启用的插件）。
  Future<bool> hasEnabled() async {
    final List<PluginRow> plugins = await _repo.allPlugins();
    return plugins.any((PluginRow p) => p.enabled);
  }

  /// 搜索。返回所有启用插件的结果拼接；单插件失败不拖垮整体。
  Future<List<OnlineMusicItem>> search(String query, int page) async {
    final List<PluginRow> plugins = await _repo.allPlugins();
    final List<OnlineMusicItem> out = <OnlineMusicItem>[];
    for (final PluginRow plugin in plugins) {
      if (!plugin.enabled) continue;
      final JsSandbox? sandbox = await _sandboxFor(plugin);
      if (sandbox == null) continue;
      try {
        final List<OnlineMusicItem> hit =
            await sandbox.search(plugin.name, query, page);
        out.addAll(hit);
      } catch (e) {
        debugPrint('插件 ${plugin.name} 搜索失败：$e');
      }
    }
    return out;
  }

  /// 拿播放地址。委托给 [item.platform] 对应的插件。
  ///
  /// [type] 是 MusicFree 品质档（standard / higher / exhigh / lossless / hires），
  /// 默认 standard，下载时可传更高品质。
  Future<String?> getMediaUrl(OnlineMusicItem item,
      {String type = 'standard'}) async {
    final JsSandbox? sandbox = await _sandboxByName(item.platform);
    if (sandbox == null) return null;
    try {
      return await sandbox.getMediaUrl(item, type: type);
    } catch (e) {
      debugPrint('插件 ${item.platform} 取源失败：$e');
      return null;
    }
  }

  /// 拿歌词。
  Future<String?> getLyric(OnlineMusicItem item) async {
    final JsSandbox? sandbox = await _sandboxByName(item.platform);
    if (sandbox == null) return null;
    try {
      return await sandbox.getLyric(item);
    } catch (e) {
      debugPrint('插件 ${item.platform} 取词失败：$e');
      return null;
    }
  }

  Future<JsSandbox?> _sandboxByName(String name) async {
    final PluginRow? plugin = await _repo.pluginByName(name);
    if (plugin == null || !plugin.enabled) return null;
    return _sandboxFor(plugin);
  }

  Future<JsSandbox?> _sandboxFor(PluginRow plugin) async {
    final JsSandbox? cached = _sandboxes[plugin.name];
    if (cached != null) return cached;

    final String? js = await _repo.readSource(plugin.name);
    if (js == null) return null;

    final JsSandbox sandbox = JsSandbox()..load(js);
    if (!sandbox.loaded) {
      sandbox.dispose();
      return null;
    }
    _sandboxes[plugin.name] = sandbox;
    return sandbox;
  }

  /// 清掉所有沙箱缓存（卸载插件后调用）。
  void invalidate() {
    for (final JsSandbox s in _sandboxes.values) {
      s.dispose();
    }
    _sandboxes.clear();
  }
}
