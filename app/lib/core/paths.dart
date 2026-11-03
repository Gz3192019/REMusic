/// 路径工具。不依赖 Flutter / drift，任何层都能用。
library;

/// 路径统一用正斜杠。
///
/// Windows 上 `Directory.listSync()` 给出的是反斜杠，而用户手输、目录选择器、
/// 测试里拼出来的可能是正斜杠或混着写；两种混着入库，
/// `LIKE 'prefix%'` 就匹配不上 —— 按目录删除、检测「消失的曲目」都会失灵。
/// 入库前统一成 `/`，之后所有比较都不用再考虑分隔符。
String normalizePath(String path) => path.replaceAll('\\', '/');

/// 目录前缀，带结尾分隔符，避免 `/Music` 误匹配 `/Music2`。
String pathPrefix(String dir) {
  final String normalized = normalizePath(dir);
  return normalized.endsWith('/') ? normalized : '$normalized/';
}
