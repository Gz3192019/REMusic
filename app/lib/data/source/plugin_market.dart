import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';

/// 音乐源插件市场。
///
/// 数据源是 MusicFree 的公开插件仓库的 `plugins.json`：一个
/// `{ desc, plugins: [{name, url, version}] }`。
/// 只读、只下载 JS 文件，不执行任何第三方逻辑 —— 执行发生在独立的
/// QuickJS 沙箱里（见 [JsSandbox]）。
///
/// 同时订阅两个市场：
/// - `maotoumao/MusicFreePlugins`：MusicFree 官方插件仓库；
/// - `qwerwhr/musicfree-plugins`：社区订阅源（76 个插件，覆盖更全）。
class MarketPlugin {
  const MarketPlugin({
    required this.name,
    required this.url,
    required this.version,
    this.desc = '',
  });

  final String name;
  final String url;
  final String version;
  final String desc;
}

class PluginMarket {
  const PluginMarket();

  /// 插件市场的原始 JSON。主源 GitHub raw，失败时回落镜像
  /// （国内网络 GitHub raw 经常不稳，maotoumao 用 gitee、qwerwhr 用 jsdelivr）。
  /// 两个市场都会拉取，合并去重后一并返回。
  static const List<String> _sources = <String>[
    // MusicFree 官方（maotoumao/MusicFreePlugins）
    'https://raw.githubusercontent.com/maotoumao/MusicFreePlugins/master/plugins.json',
    'https://gitee.com/maotoumao/MusicFreePlugins/raw/master/plugins.json',
    // 社区订阅源（qwerwhr/musicfree-plugins，76 个插件）
    'https://raw.githubusercontent.com/qwerwhr/musicfree-plugins/main/plugins.json',
    'https://cdn.jsdelivr.net/gh/qwerwhr/musicfree-plugins@main/plugins.json',
  ];

  /// 插件仓库的 plugins.json 没有每个插件独立的描述，这里给已知插件补一份
  /// 中文说明 + 类型，让用户在安装前知道这个插件是干嘛的、要不要装。
  static const Map<String, (String, String)> _descriptions =
      <String, (String, String)>{
    'Audiomack': ('音乐平台', '欧美独立/说唱音乐聚合'),
    '歌词网': ('歌词', '歌词千寻类纯歌词源，不含播放'),
    '歌词千寻': ('歌词', '纯歌词源，不含播放'),
    'Navidrome': ('自建服务', '需自建 Navidrome 服务并配置地址'),
    'suno': ('AI 音乐', 'Suno AI 生成音乐'),
    'udio': ('AI 音乐', 'Udio AI 生成音乐'),
    '猫耳FM': ('有声/广播剧', '猫耳 FM 广播剧、有声内容'),
    '快手': ('短视频音乐', '快手平台音乐'),
    '音悦台': ('MV/音乐', '音悦台 MV 与音乐'),
    'Youtube': ('视频音乐', 'YouTube 音乐（需能访问）'),
    'bilibili': ('视频音乐', 'B 站视频音乐'),
    'WebDAV': ('自建服务', '需自建 WebDAV 并配置地址'),
  };

  /// 取某插件的描述；未知插件给「在线音源」兜底。
  static String descriptionFor(String name) {
    final (String, String)? hit = _descriptions[name];
    if (hit == null) return '在线音源（第三方插件）';
    return '${hit.$1} · ${hit.$2}';
  }

  Future<List<MarketPlugin>> fetchList() async {
    // 并行拉取所有市场源（官方 + 社区），各自失败不影响其他，合并去重。
    final List<String?> bodies = await Future.wait(
      <Future<String?>>[for (final String url in _sources) _get(url)],
    );

    final List<MarketPlugin> merged = <MarketPlugin>[];
    final Set<String> seen = <String>{};
    for (final String? body in bodies) {
      if (body == null || body.trim().isEmpty) continue;
      try {
        final Object? decoded = jsonDecode(body);
        if (decoded is! Map) continue;
        final String desc = '${decoded['desc'] ?? ''}';
        final Object? list = decoded['plugins'];
        if (list is! List) continue;
        for (final Object? entry in list) {
          if (entry is! Map) continue;
          final MarketPlugin p = MarketPlugin(
            name: '${entry['name'] ?? ''}',
            url: '${entry['url'] ?? ''}',
            version: '${entry['version'] ?? ''}',
            desc: desc,
          );
          // 以 name+url 去重：同名但不同 url（官方 vs 社区）都保留。
          if (seen.add('${p.name}\u0000${p.url}')) merged.add(p);
        }
      } catch (e) {
        debugPrint('解析插件市场失败：$e');
      }
    }
    return merged;
  }

  Future<String?> _get(String url) async {
    try {
      final HttpClient client = HttpClient()
        ..connectionTimeout = const Duration(seconds: 8)
        ..idleTimeout = const Duration(seconds: 8);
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
      debugPrint('拉插件市场失败（$url）：$e');
      return null;
    }
  }
}
