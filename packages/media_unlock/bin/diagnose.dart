#!/usr/bin/env dart
/// 加密音乐样本诊断（只读，绝不改动原文件）。
///
/// 用法（在 packages/media_unlock 目录下执行）：
///   dart run bin/diagnose.dart <样本文件> [--ekey KEY]
///
/// 输出：文件大小 / 头尾字节 / 容器判定 / 尾部元数据 / 两次解密尝试 /
/// 明确结论。用于判断一首歌是「已经有能力解」「缺外部 EKey」还是
///「全新的私有容器，需要逆向」。
library;

import 'dart:io';
import 'dart:typed_data';

import 'package:media_unlock/media_unlock.dart';

void main(List<String> argv) {
  if (argv.isEmpty || argv.contains('-h') || argv.contains('--help')) {
    stdout.writeln('用法: dart run bin/diagnose.dart <样本文件> [--ekey KEY]');
    return;
  }

  String? path;
  String? ekey;
  for (int i = 0; i < argv.length; i++) {
    final String a = argv[i];
    if (a == '--ekey') {
      if (i + 1 < argv.length) ekey = argv[++i];
    } else if (!a.startsWith('-')) {
      path ??= a;
    }
  }
  if (path == null) {
    stderr.writeln('缺少样本路径');
    exit(64);
  }

  final File file = File(path);
  if (!file.existsSync()) {
    stderr.writeln('文件不存在: $path');
    exit(66);
  }

  final Uint8List bytes = file.readAsBytesSync();
  final String name = _baseName(path);
  final String ext = _extOf(path);

  stdout.writeln('=== 样本 ===');
  stdout.writeln('路径      : ${file.absolute.path}');
  stdout.writeln('大小      : ${bytes.length} 字节 (${(bytes.length / 1048576).toStringAsFixed(2)} MB)');
  stdout.writeln('扩展名    : $ext');
  stdout.writeln('扩展名受支持: ${allUnlockExtensions.contains(ext)}');
  stdout.writeln('');

  stdout.writeln('=== 头部 64 字节 ===');
  stdout.writeln(_hexDump(bytes, 0, 64));
  stdout.writeln('ascii: ${_ascii(bytes, 0, 64)}');
  stdout.writeln('');

  final int tailStart = bytes.length > 256 ? bytes.length - 256 : 0;
  stdout.writeln('=== 尾部 128 字节 ===');
  stdout.writeln(_hexDump(bytes, bytes.length > 128 ? bytes.length - 128 : 0, 128));
  stdout.writeln('ascii: ${_ascii(bytes, tailStart, 256)}');
  stdout.writeln('');

  FooterInfo? footer;
  String? footerError;
  final int parseStart = bytes.length > 1024 ? bytes.length - 1024 : 0;
  try {
    footer = parseFooter(Uint8List.sublistView(bytes, parseStart));
  } on FooterParseException catch (e) {
    footerError = e.message;
  }

  stdout.writeln('=== 容器判定 ===');
  final String family = looksLikeNcm(bytes)
      ? 'NCM (网易云)'
      : looksLikeKgm(bytes)
          ? 'KGM / VPR (酷狗)'
          : looksLikeXm(bytes)
              ? 'XM (喜马拉雅)'
              : footer != null
                  ? 'QMC (${footer.type.label})'
                  : 'QMC? (未识别到已知尾部)';
  stdout.writeln('家族      : $family');
  if (footerError != null) stdout.writeln('尾部解析  : 异常 $footerError');
  if (footer != null) {
    stdout.writeln('尾部类型  : ${footer.type.label}');
    stdout.writeln('裁剪字节  : ${footer.size}');
    stdout.writeln('内嵌密钥  : ${footer.hasEmbeddedKey ? '有' : '无'}');
    stdout.writeln('media_mid : ${footer.mediaMid ?? '-'}');
    stdout.writeln('文件名    : ${footer.mediaFilename ?? '-'}');
    stdout.writeln('resourceId: ${footer.resourceId ?? '-'}');
  } else {
    stdout.writeln('尾部      : 无（或不是 QMC 尾部）');
  }
  stdout.writeln('');

  stdout.writeln('=== 解密尝试 ===');
  final bool plainOk = _attempt('无外部 EKey', bytes, null, ext, name);
  bool keyOk = false;
  if (ekey != null) {
    keyOk = _attempt('带 --ekey', bytes, ekey, ext, name);
  } else {
    stdout.writeln('[带 --ekey] 未提供，跳过。验证密钥用: '
        'dart run bin/diagnose.dart "$path" --ekey <KEY>');
  }
  stdout.writeln('');

  stdout.writeln('=== 结论 ===');
  if (plainOk) {
    stdout.writeln('这个文件当前算法链路就能解开。若 App 里仍听不了，'
        '问题在「入库 / 缓存 / 播放取路径」而不是解密算法本身。');
  } else if (footer != null && !footer.hasEmbeddedKey) {
    if (keyOk) {
      stdout.writeln('确认是「缺外部 EKey」的 QMC（${footer.type.label}）。'
          '补上 EKey 后能解，需要把密钥按 media_mid / 文件名导入 App 的 ekeys.json。');
    } else if (ekey != null) {
      stdout.writeln('补了 EKey 仍解不开：密钥不匹配，或该文件不是标准 QMC 载荷。'
          '请核对 EKey 对应的 media_mid / 文件名。');
    } else {
      stdout.writeln('QQ 新版 QMC（${footer.type.label}）：密钥不写进文件，'
          '且无 EKey 密钥流恢复未通过音频结构校验（通常是 RC4 长密钥，'
          '或明文缺少可统计的零填充）。App 会记为「需密钥」并跳过，这不是崩溃。'
          '修法：导入 EKey 密钥库，或用 --ekey 验证一条正确密钥。');
      if (footer.mediaMid != null && footer.mediaMid!.isNotEmpty) {
        stdout.writeln('建议采集的键: ${footer.mediaMid}');
      }
    }
  } else {
    stdout.writeln('没有已知尾部，且 QMC v1 静态密钥解出来不是音频。'
        '这通常意味着：① 文件未下载完整；② 已被其它工具改过；'
        '③ 是全新的私有容器（例如新版 mflac0 / mqms 系列），需要按样本逆向新算法。'
        '请把本输出和原文件一起交给开发者。');
  }
}

bool _attempt(
  String label,
  Uint8List bytes,
  String? key,
  String extHint,
  String inputName,
) {
  try {
    final UnlockResult r = const MediaUnlocker().decrypt(
      bytes,
      ekey: key,
      extHint: extHint,
      inputName: inputName,
    );
    stdout.writeln('[$label] 成功 → ${r.bytes.length} 字节, '
        '输出格式 ${r.extension}, 家族 ${r.format.name}');
    stdout.writeln('  明文前 16 字节: ${_hex(r.bytes, 0, 16)}');
    if (r.log.isNotEmpty) stdout.writeln('  log: ${r.log.join(' | ')}');
    if (r.log.any((String s) => s.contains('恢复 128 字节密钥流'))) {
      stdout.writeln('  → 无 EKey 密钥流恢复：MapCipher 的 128 字节循环密钥流'
          '由明文零填充反推得到，App 扫描时会自动完成，无需导入密钥库。');
    }
    return true;
  } on QmcException catch (e) {
    stdout.writeln('[$label] 失败 [${e.code ?? '-'}] ${e.message.split('\n').first}');
    return false;
  } catch (e) {
    stdout.writeln('[$label] 异常 ${e.runtimeType}: $e');
    return false;
  }
}

String _hex(Uint8List b, int off, int len) {
  final int end = (off + len) > b.length ? b.length : off + len;
  final StringBuffer sb = StringBuffer();
  for (int i = off; i < end; i++) {
    sb.write(b[i].toRadixString(16).padLeft(2, '0'));
    sb.write(' ');
  }
  return sb.toString().trim();
}

String _hexDump(Uint8List b, int off, int len) {
  final int end = (off + len) > b.length ? b.length : off + len;
  final StringBuffer sb = StringBuffer();
  for (int i = off; i < end; i++) {
    sb.write(b[i].toRadixString(16).padLeft(2, '0'));
    sb.write((i - off) % 16 == 15 ? '\n' : ' ');
  }
  return sb.toString().trimRight();
}

String _ascii(Uint8List b, int off, int len) {
  final int end = (off + len) > b.length ? b.length : off + len;
  final StringBuffer sb = StringBuffer();
  for (int i = off; i < end; i++) {
    final int v = b[i];
    sb.write(v >= 0x20 && v < 0x7f ? String.fromCharCode(v) : '.');
  }
  return sb.toString();
}

String _baseName(String p) {
  final String s = p.replaceAll('\\', '/');
  final int i = s.lastIndexOf('/');
  return i < 0 ? s : s.substring(i + 1);
}

String _extOf(String p) {
  final String n = _baseName(p);
  final int i = n.lastIndexOf('.');
  return i < 0 ? '' : n.substring(i + 1).toLowerCase();
}
