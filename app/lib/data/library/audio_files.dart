/// 能被音乐库收录的文件类型。
///
/// 这里按**扩展名**筛（遍历一个几万文件的目录时，逐文件嗅探文件头太慢）；
/// 真正的格式判定在解密库那一层按文件头做，两者互不影响。
library;

export '../../core/paths.dart' show normalizePath, pathPrefix;

/// 小写扩展名 -> 展示用的编码名。
const Map<String, String> kAudioExtensions = <String, String>{
  'mp3': 'MP3',
  'flac': 'FLAC',
  'm4a': 'AAC',
  'm4b': 'AAC',
  'aac': 'AAC',
  'ogg': 'OGG',
  'oga': 'OGG',
  'opus': 'OPUS',
  'wav': 'WAV',
  'ape': 'APE',
  'wv': 'WavPack',
  'aif': 'AIFF',
  'aiff': 'AIFF',
};

String extensionOf(String path) {
  final String name = baseNameOf(path);
  final int dot = name.lastIndexOf('.');
  return dot < 0 ? '' : name.substring(dot + 1).toLowerCase();
}

String stemOf(String path) {
  final String name = baseNameOf(path);
  final int dot = name.lastIndexOf('.');
  return dot <= 0 ? name : name.substring(0, dot);
}

String baseNameOf(String path) {
  final int idx = path.lastIndexOf(RegExp(r'[\\/]'));
  return idx < 0 ? path : path.substring(idx + 1);
}

String dirNameOf(String path) {
  final int idx = path.lastIndexOf(RegExp(r'[\\/]'));
  if (idx <= 0) return path;
  return path.substring(0, idx);
}

bool isSupportedAudioExt(String ext) => kAudioExtensions.containsKey(ext);

bool isSupportedAudioPath(String path) => isSupportedAudioExt(extensionOf(path));

String codecLabel(String ext) => kAudioExtensions[ext] ?? ext.toUpperCase();
