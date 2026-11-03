import 'dart:io';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/services.dart';
import 'package:permission_handler/permission_handler.dart';

/// 当前拿到的存储权限能力。
class LibraryAccess {
  const LibraryAccess({required this.audio, required this.allFiles});

  /// 能读共享存储里的音频文件（mime 为 audio/* 的那些）。
  final bool audio;

  /// 能读任意文件（`MANAGE_EXTERNAL_STORAGE`）。QQ 音乐的 `.mflac` 这类
  /// 加密文件不是 audio/*，只有拿到这个权限才能直接按路径读。
  final bool allFiles;

  bool get hasAny => audio || allFiles;
}

/// 选目录的结果。失败时 `path` 为 null，`message` 说明原因。
class FolderPickResult {
  const FolderPickResult.picked(String this.path) : message = null;
  const FolderPickResult.failed(String this.message) : path = null;

  final String? path;
  final String? message;

  bool get ok => path != null;
}

/// 申请「读音频」权限，可选申请「所有文件访问权限」。
///
/// Android 13 起读共享存储里的音频要 READ_MEDIA_AUDIO，12 及以下是
/// READ_EXTERNAL_STORAGE，两个都声明、都问一遍，按系统实际给的算。
/// [askAllFiles] 为 true 时会跳到系统的「所有文件访问权限」设置页
/// —— 加密音乐的扩展名不在 audio/* 白名单里，没这个权限直接读不到。
Future<LibraryAccess> ensureLibraryAccess({bool askAllFiles = false}) async {
  if (!Platform.isAndroid) {
    return const LibraryAccess(audio: true, allFiles: true);
  }
  try {
    return await _ensureAndroidAccess(askAllFiles: askAllFiles);
  } on MissingPluginException {
    // 测试 / 无插件环境：没有平台通道就当作已授权，让业务逻辑照常跑。
    return const LibraryAccess(audio: true, allFiles: true);
  } on PlatformException {
    return const LibraryAccess(audio: false, allFiles: false);
  }
}

Future<LibraryAccess> _ensureAndroidAccess({required bool askAllFiles}) async {
  bool audio = await Permission.audio.isGranted ||
      await Permission.storage.isGranted;
  if (!audio) {
    final Map<Permission, PermissionStatus> status =
        await <Permission>[Permission.audio, Permission.storage].request();
    audio = status.values.any((PermissionStatus s) => s.isGranted);
  }

  bool allFiles = await Permission.manageExternalStorage.isGranted;
  if (!allFiles && askAllFiles) {
    final PermissionStatus status =
        await Permission.manageExternalStorage.request();
    allFiles = status.isGranted;
  }

  return LibraryAccess(audio: audio, allFiles: allFiles);
}

/// 申请权限并弹系统目录选择器。
///
/// 权限被拒也不阻塞后续操作：还有「手动输入路径」这条兜底。
Future<FolderPickResult> pickMusicFolder() async {
  if (Platform.isAndroid) {
    final LibraryAccess access = await ensureLibraryAccess(askAllFiles: true);
    if (!access.hasAny) {
      return const FolderPickResult.failed(
        '没有读取文件的权限：到「设置 → 应用 → REMusic → 权限」里打开「音乐和音频」后重试',
      );
    }
  }

  try {
    final String? path = await FilePicker.getDirectoryPath(
      dialogTitle: '选择音乐目录',
    );
    if (path == null || path.isEmpty) {
      return const FolderPickResult.failed('已取消');
    }
    return FolderPickResult.picked(path);
  } catch (e) {
    return FolderPickResult.failed('打开目录选择器失败：$e');
  }
}
