#!/usr/bin/env dart
/// 命令行批处理：把一个目录里所有 QMC 加密音乐解密成普通音频。
///
/// 用法：
///   dart run bin/media_unlock.dart <文件或目录> [-o 输出目录] [--ekey KEY] [--dry]
///
/// 默认输出到输入目录下的 `unlocked/`，不改动原始文件。
library;

import 'dart:io';

import 'package:media_unlock/media_unlock.dart';

Future<void> main(List<String> argv) async {
  final args = _parseArgs(argv);
  if (args == null) {
    _usage();
    exit(64);
  }

  final target = FileSystemEntity.typeSync(args.input);
  if (target == FileSystemEntityType.notFound) {
    stderr.writeln('路径不存在: ${args.input}');
    exit(66);
  }

  final inputs = <File>[];
  if (target == FileSystemEntityType.directory) {
    final dir = Directory(args.input);
    await for (final e in dir.list(recursive: true, followLinks: false)) {
      if (e is! File) continue;
      final ext = _extOf(e.path);
      if (allUnlockExtensions.contains(ext)) inputs.add(e);
    }
    inputs.sort((a, b) => a.path.compareTo(b.path));
  } else {
    inputs.add(File(args.input));
  }

  if (inputs.isEmpty) {
    stdout.writeln('没有找到可解密的文件（支持: ${allUnlockExtensions.join(' ')}）');
    return;
  }

  final outDir = Directory(args.output ??
      '${target == FileSystemEntityType.directory ? args.input : File(args.input).parent.path}${Platform.pathSeparator}unlocked');

  stdout.writeln('发现 ${inputs.length} 个文件 → 输出到 ${outDir.path}');
  if (args.dryRun) {
    for (final f in inputs) {
      stdout.writeln('  [dry] ${f.path}');
    }
    return;
  }

  const decryptor = MediaUnlocker();
  var ok = 0;
  var skipped = 0;
  final failures = <String>[];

  for (var i = 0; i < inputs.length; i++) {
    final f = inputs[i];
    final label = '[${i + 1}/${inputs.length}] ${_nameOf(f.path)}';
    final sw = Stopwatch()..start();
    try {
      final out = await decryptor.decryptFile(
        f,
        outputDir: outDir,
        ekey: args.ekey,
      );
      sw.stop();
      ok++;
      final size = await out.length();
      stdout.writeln('$label  →  ${_nameOf(out.path)}  '
          '(${(size / 1024 / 1024).toStringAsFixed(1)} MB, ${sw.elapsedMilliseconds} ms)');
    } on QmcException catch (e) {
      sw.stop();
      if (e.code == kErrNoEmbeddedKey) {
        skipped++;
        stdout.writeln('$label  [无内嵌密钥] ${e.message.split('\n').first}');
      } else {
        failures.add('${f.path}: ${e.message}');
        stdout.writeln('$label  [失败] ${e.message.split('\n').first}');
      }
      if (e.code == kErrNoEmbeddedKey) {
        // 详细信息只在需要时展开，避免刷屏
        stdout.writeln('     ${e.message.split('\n').skip(1).join('\n     ')}');
      }
    } catch (e) {
      sw.stop();
      failures.add('${f.path}: $e');
      stdout.writeln('$label  [异常] $e');
    }
  }

  stdout.writeln('\n完成: 成功 $ok / 需密钥 $skipped / 失败 ${failures.length}');
  if (failures.isNotEmpty) {
    stdout.writeln('失败明细:');
    for (final f in failures) {
      stdout.writeln('  - $f');
    }
    exitCode = 1;
  }
}

class _Args {
  _Args(this.input, this.output, this.ekey, this.dryRun);
  final String input;
  final String? output;
  final String? ekey;
  final bool dryRun;
}

_Args? _parseArgs(List<String> argv) {
  String? input;
  String? output;
  String? ekey;
  var dry = false;
  for (var i = 0; i < argv.length; i++) {
    final a = argv[i];
    switch (a) {
      case '-o':
      case '--output':
        if (i + 1 >= argv.length) return null;
        output = argv[++i];
      case '--ekey':
        if (i + 1 >= argv.length) return null;
        ekey = argv[++i];
      case '--dry':
      case '--dry-run':
        dry = true;
      case '-h':
      case '--help':
        return null;
      default:
        if (a.startsWith('-')) return null;
        input ??= a;
    }
  }
  if (input == null) return null;
  return _Args(input, output, ekey, dry);
}

void _usage() {
  stdout.writeln('''
用法: dart run bin/media_unlock.dart <文件或目录> [选项]

  -o, --output <目录>   输出目录（默认 <输入>/unlocked）
  --ekey <EKEY>        手动指定 EKey（用于没有内嵌密钥的文件）
  --dry                只列出将要处理的文件，不解密
  -h, --help           显示帮助

支持格式: ${allUnlockExtensions.join(', ')}
''');
}

String _extOf(String path) {
  final name = _nameOf(path);
  final dot = name.lastIndexOf('.');
  return dot < 0 ? '' : name.substring(dot + 1).toLowerCase();
}

String _nameOf(String path) {
  final i = path.lastIndexOf(Platform.pathSeparator);
  return i < 0 ? path : path.substring(i + 1);
}
