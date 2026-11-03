import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart' show rootBundle;
import 'package:path_provider/path_provider.dart';

import 'lx_sandbox.dart';
import 'lx_searchers.dart';
import 'music_item.dart';

/// 内置洛雪音源脚本（打包进 APK 的 asset，无需运行时下载）。
class BuiltinLxSource {
  const BuiltinLxSource(this.key, this.name, this.asset, this.desc);

  /// 稳定标识（sixyin 等），用于界面高亮与日志。
  final String key;
  final String name;
  final String asset;
  final String desc;
}

/// 内置 5 个洛雪音源。选择依据：
/// - 来自 wzh15802/lxmusic（洛雪音源社区合集仓库，940★）；
/// - Node 模拟 REMusic 的 globalThis.lx 沙箱桥逐源实测「能加载并声明音源」
///   （2026-11-02 验证：长青SVIP/星海/聚合API/全豆要/肥猫 均通过）；
/// - 覆盖网易云(we)/QQ音乐(tx)/酷我(kw)/酷狗(kg)/咪咕(mg)/荔枝(kg)/本地(local)，
///   五平台覆盖互补；
/// - 均不依赖外部服务器做初始化（内置即用，取流时联网）。
///
/// 说明：六音 sixyin v1.2.1-encrypt 虽为社区最活跃源，但实测其初始化强依赖
/// 外部服务器 www.hibai.cn 获取音源信息（且 URL 拼接存在 [object Object] 问题），
/// 与「内置稳定、不依赖第三方初始化」的定位相悖，故未纳入。
///
/// 脚本由第三方维护，可能随上游接口调整失效 —— 失效时到洛雪社区
/// （wzh15802/lxmusic）拉取最新版替换 asset 重新打包即可。
const List<BuiltinLxSource> builtinLxSources = <BuiltinLxSource>[
  BuiltinLxSource(
    'changqing',
    '长青SVIP ChangQing',
    'assets/lx_sources/changqing.js',
    'SVIP 聚合音源 v1.2.0，支持无损，覆盖 kg/tx/wy/kw/mg',
  ),
  BuiltinLxSource(
    'xinghai',
    '星海 XingHai',
    'assets/lx_sources/xinghai.js',
    '多平台聚合 v2.3.13，覆盖 wy/tx/kg/kw/mg',
  ),
  BuiltinLxSource(
    'juhe',
    '聚合API JuHe',
    'assets/lx_sources/juhe.js',
    '聚合接口 v2.0.0，理论可听全平台无损，覆盖 tx/wy/kg/kw/mg',
  ),
  BuiltinLxSource(
    'quandou',
    '全豆要 Quandou',
    'assets/lx_sources/quandou.js',
    '聚合音源 v9.3，覆盖 wy/tx/kw/kg/mg/qsvip',
  ),
  BuiltinLxSource(
    'feimao',
    '肥猫不肥 FeiMao',
    'assets/lx_sources/feimao.js',
    '多平台聚合，覆盖 kw/kg/tx/wy/mg/local',
  ),
];

/// 洛雪音源统一入口。
///
/// 搜索走内置的 5 平台 Dart 实现（明文 GET、无加密），
/// 取流 / 歌词 / 封面走用户导入的洛雪脚本（QuickJS 沙箱里跑）。
///
/// 两者解耦：没有导入脚本时也能搜（只差「播放」这一环），
/// 导入脚本后补上取流能力。
class LxSource {
  LxSource();

  final LxSearchers _searchers = const LxSearchers();
  LxSandbox? _sandbox;
  Directory? _resolvedDir;

  Future<Directory> _dir() async {
    if (_resolvedDir != null) return _resolvedDir!;
    final Directory support = await getApplicationSupportDirectory();
    final Directory dir = Directory('${support.path}/lx_source');
    if (!dir.existsSync()) dir.createSync(recursive: true);
    return _resolvedDir = dir;
  }

  Future<File> _scriptFile() async {
    final Directory dir = await _dir();
    return File('${dir.path}/source.js');
  }

  // ---------------------------------------------------------------- 脚本管理

  /// 是否已导入洛雪脚本。
  Future<bool> hasScript() async {
    final File f = await _scriptFile();
    return f.existsSync() && f.lengthSync() > 0;
  }

  /// 导入（覆盖）洛雪脚本。返回 null 表示成功，否则错误信息。
  Future<String?> importScript(String jsContent) async {
    if (jsContent.trim().isEmpty) return '脚本内容为空';
    try {
      final File f = await _scriptFile();
      await f.writeAsString(jsContent, flush: true);
      _invalidate();
      return null;
    } catch (e) {
      debugPrint('导入洛雪脚本失败：$e');
      return '导入失败：$e';
    }
  }

  /// 启用一个内置洛雪音源：从打包的 asset 读取脚本并导入（无需网络）。
  /// 返回 null 表示成功，否则错误信息。
  Future<String?> importBuiltin(BuiltinLxSource src) async {
    try {
      final String js = await rootBundle.loadString(src.asset);
      return await importScript(js);
    } catch (e) {
      debugPrint('读取内置音源失败（${src.key}）：$e');
      return '读取内置音源失败：$e';
    }
  }

  /// 从 URL 下载并导入洛雪脚本（内置音源的一键安装）。
  ///
  /// 直连失败时自动回落 ghproxy 镜像（国内访问 GitHub raw 常不稳）。
  /// 返回 null 表示成功，否则错误信息。
  Future<String?> installFromUrl(String url) async {
    final String? js = await _download(url) ?? await _download(_mirror(url));
    if (js == null || js.trim().isEmpty) return '下载失败，请检查网络后重试';
    return importScript(js);
  }

  static String _mirror(String url) => 'https://ghproxy.net/$url';

  Future<String?> _download(String url) async {
    final HttpClient client = HttpClient()
      ..connectionTimeout = const Duration(seconds: 20)
      ..idleTimeout = const Duration(seconds: 20);
    try {
      final HttpClientRequest req = await client.getUrl(Uri.parse(url));
      req.headers.set(
        HttpHeaders.userAgentHeader,
        'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36',
      );
      final HttpClientResponse resp = await req.close();
      if (resp.statusCode < 200 || resp.statusCode >= 300) {
        await resp.drain<List<int>>(const <int>[]);
        return null;
      }
      return await utf8.decoder.bind(resp).join();
    } catch (e) {
      debugPrint('下载洛雪脚本失败（$url）：$e');
      return null;
    } finally {
      client.close(force: true);
    }
  }

  Future<void> removeScript() async {
    try {
      final File f = await _scriptFile();
      if (f.existsSync()) f.deleteSync();
    } catch (_) {
      // 删不掉不影响逻辑。
    }
    _invalidate();
  }

  /// 当前脚本的元信息（@name/@version/@author 等）。空表示没导入。
  Map<String, String> get scriptInfo => _sandbox?.scriptInfo ?? const <String, String>{};

  /// 主动加载脚本并返回元信息（用于界面显示，不触发取流）。
  Future<Map<String, String>> scriptMeta() async {
    final LxSandbox? sandbox = await _ensureSandbox();
    return sandbox?.scriptInfo ?? const <String, String>{};
  }

  // ---------------------------------------------------------------- 搜索与取流

  Future<List<OnlineMusicItem>> search(String platform, String keyword, int page) {
    return _searchers.search(platform, keyword, page);
  }

  /// 5 平台并发聚合搜索，单平台失败不拖垮整体。
  Future<List<OnlineMusicItem>> searchAll(String keyword, int page) async {
    final List<List<OnlineMusicItem>> results = await Future.wait(
      <Future<List<OnlineMusicItem>>>[
        for (final String p in LxSearchers.platforms)
          _searchers.search(p, keyword, page),
      ],
    );
    final List<OnlineMusicItem> out = <OnlineMusicItem>[];
    for (final List<OnlineMusicItem> r in results) {
      out.addAll(r);
    }
    return out;
  }

  Future<String?> getMusicUrl(OnlineMusicItem item, {String quality = '320k'}) async {
    final LxSandbox? sandbox = await _ensureSandbox();
    if (sandbox == null) return null;
    return sandbox.getMusicUrl(item, quality: quality);
  }

  Future<String?> getLyric(OnlineMusicItem item) async {
    final LxSandbox? sandbox = await _ensureSandbox();
    if (sandbox == null) return null;
    return sandbox.getLyric(item);
  }

  Future<String?> getPic(OnlineMusicItem item) async {
    final LxSandbox? sandbox = await _ensureSandbox();
    if (sandbox == null) return null;
    return sandbox.getPic(item);
  }

  /// 取流脚本不存在时自动启用的默认内置源。
  ///
  /// 搜索由内置五平台 Dart 实现提供（不依赖脚本），但取流/歌词/封面必须
  /// 有一个脚本。用户没有主动在「洛雪音源」页启用任何内置源时，播放会因
  /// 无脚本而失败（表现为「拿不到播放地址」）——这里在缺脚本时自动导入一个
  /// 覆盖平台最广的内置源（全豆要，wy/tx/kw/kg/mg/qsvip），让固化内置源
  /// 「开箱即用」；用户已在界面启用过脚本则不动，避免覆盖用户的选择。
  static BuiltinLxSource get _defaultSource {
    return builtinLxSources.firstWhere(
      (BuiltinLxSource s) => s.key == 'quandou',
      orElse: () => builtinLxSources.first,
    );
  }

  /// 懒加载并缓存洛雪脚本沙箱。
  Future<LxSandbox?> _ensureSandbox() async {
    final LxSandbox? cached = _sandbox;
    if (cached != null && cached.loaded) return cached;

    final File f = await _scriptFile();
    if (!f.existsSync() || f.lengthSync() == 0) {
      // 缺取流脚本：自动启用默认内置源，再往下加载。
      final String? err = await importBuiltin(_defaultSource);
      if (err != null) {
        debugPrint('自动启用默认内置音源失败：$err');
        return null;
      }
    }
    final String js = await f.readAsString();
    final LxSandbox sandbox = LxSandbox();
    if (!sandbox.load(js)) {
      sandbox.dispose();
      return null;
    }
    _sandbox = sandbox;
    return sandbox;
  }

  void _invalidate() {
    _sandbox?.dispose();
    _sandbox = null;
  }

  void dispose() => _invalidate();
}
