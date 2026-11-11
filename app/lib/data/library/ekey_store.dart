import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:media_unlock/media_unlock.dart'
    show FooterInfo, FooterParseException, parseFooter;

import 'audio_files.dart' show normalizePath, stemOf;

/// QQ 新版 QMC（STag / MusicEx）把密钥留在服务端或客户端本地库里，
/// 文件本身不带 EKey。`QmcDecryptor` 早就支持外部 `ekey`，但自动扫描
/// 以前写死传 null，导致这类文件永远被判「需密钥」而进不了库。
///
/// 这一层补上「密钥库」：一个 JSON 文件放在解密缓存目录里，扫描 isolate
/// 同步读取，按 media_mid / 文件名 / 通用默认键匹配，把命中的 EKey 注入
/// 解密调用。文件不存在时返回空表，行为与以前完全一致。

/// 密钥库固定路径（与解锁缓存同目录，扫描时无需跨 isolate 传 Map）。
String ekeyStorePath(String cacheDir) =>
    normalizePath('$cacheDir/ekeys.json');

/// 归一化匹配键：小写、去品质标记、去扩展名、去空白。
///
/// QQ 音乐下载名常带 `[mqms2]`、`(HQ)` 之类后缀，而密钥库里的键一般是
/// media_mid 或纯文件名；两端都归一化后才能对上。
String normalizeEkeyKey(String raw) {
  String s = raw.trim().toLowerCase();
  s = s.replaceAll(RegExp(r'\[[^\]]*\]'), '');
  s = s.replaceAll(RegExp(r'\([^)]*\)'), '');
  final int dot = s.lastIndexOf('.');
  if (dot > 0) s = s.substring(0, dot);
  return s.replaceAll(RegExp(r'\s+'), '');
}

/// 读取密钥库。任何解析错误都当空表处理 —— 一个坏 JSON 不该让整次扫描失败。
///
/// 兼容四类常见导出形状：
///   `{"mid 或文件名": "EKey 字符串", ...}`
///   `{"keys": {...}}` / `{"ekeys": {...}}` / `{"data": {...}}`
///   `[{"mediaMid":"...","ekey":"..."}, ...]`
///   `{"mid": {"ekey": "..."}, ...}`
Map<String, String> loadEkeyStore(String path) {
  final Map<String, String> out = <String, String>{};
  final File file = File(path);
  if (!file.existsSync()) return out;
  try {
    final String text = utf8.decode(file.readAsBytesSync(), allowMalformed: true);
    _ingest(jsonDecode(text), out);
  } on Object {
    return <String, String>{};
  }
  return out;
}

const Set<String> _containers = <String>{
  'keys', 'ekeys', 'data', 'list', 'items', 'songs', 'tracks',
};

void _ingest(Object? node, Map<String, String> out) {
  if (node is Map) {
    for (final MapEntry<dynamic, dynamic> entry in node.entries) {
      final String key = entry.key.toString();
      final Object? value = entry.value;
      if (_containers.contains(key.toLowerCase())) {
        if (value is! String) _ingest(value, out);
        continue;
      }
      if (value is String && value.trim().isNotEmpty) {
        out[normalizeEkeyKey(key)] = value.trim();
      } else if (value is Map) {
        final Object? ek = value['ekey'] ?? value['key'] ?? value['EKey'];
        if (ek is String && ek.trim().isNotEmpty) {
          out[normalizeEkeyKey(key)] = ek.trim();
        }
      }
    }
  } else if (node is List) {
    for (final Object? item in node) {
      if (item is! Map) continue;
      final Object? id = item['mediaMid'] ??
          item['media_mid'] ??
          item['mid'] ??
          item['filename'] ??
          item['fileName'] ??
          item['name'] ??
          item['id'];
      final Object? ek = item['ekey'] ?? item['key'] ?? item['EKey'];
      if (id != null && ek is String && ek.trim().isNotEmpty) {
        out[normalizeEkeyKey(id.toString())] = ek.trim();
      }
    }
  }
}

/// 从文件字节里读 QMC 尾部元数据（与 QmcDecryptor 用同样的尾部窗口）。
FooterInfo? probeFooter(Uint8List data) {
  final int start = data.length > 1024 ? data.length - 1024 : 0;
  try {
    return parseFooter(Uint8List.sublistView(data, start));
  } on FooterParseException {
    return null;
  } on RangeError {
    return null;
  }
}

/// 按优先级查密钥：media_mid → 尾部文件名 → 输入文件名 → 资源 ID → 通用默认。
String? lookupEkey(
  Map<String, String> store, {
  FooterInfo? footer,
  String? inputName,
}) {
  if (store.isEmpty) return null;
  final List<String> candidates = <String>[];
  if (footer != null) {
    if (footer.mediaMid != null && footer.mediaMid!.isNotEmpty) {
      candidates.add(footer.mediaMid!);
    }
    if (footer.mediaFilename != null && footer.mediaFilename!.isNotEmpty) {
      candidates.add(footer.mediaFilename!);
      candidates.add(stemOf(footer.mediaFilename!));
    }
    if (footer.resourceId != null) candidates.add('${footer.resourceId}');
  }
  if (inputName != null && inputName.isNotEmpty) {
    candidates.add(inputName);
    candidates.add(stemOf(inputName));
  }
  for (final String raw in candidates) {
    final String? hit = store[normalizeEkeyKey(raw)];
    if (hit != null) return hit;
  }
  return store['*'] ?? store['default'] ?? store['_default'];
}

/// 把密钥库写回磁盘，返回条目数。写入始终用「简单 map」形状，方便手工编辑。
int saveEkeyStore(String path, Map<String, String> store) {
  final File file = File(path);
  file.parent.createSync(recursive: true);
  file.writeAsStringSync(
    const JsonEncoder.withIndent('  ').convert(store),
    flush: true,
  );
  return store.length;
}
