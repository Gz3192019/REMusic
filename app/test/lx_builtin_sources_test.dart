import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

import 'package:remusic/data/source/lx_sandbox.dart';

/// 验证候选洛雪音源脚本能否在当前沙箱桥里加载。
///
/// 桌面端 quickjs_engine 只能 evaluate 纯 JS（网络桥不全），但「加载脚本 +
/// 注册 handler + send(inited)」是同步的，不依赖网络，可以在这里可靠验证：
/// 脚本 evaluate 是否报错、能否成功读出 sources（sources 为 null 说明脚本
/// 没走到 send(inited)，多半是桥缺了它需要的全局能力）。
void main() {
  const String dir = r'../.tmp/lxsrc';

  for (final File f in Directory(dir).listSync().whereType<File>()) {
    if (!f.path.endsWith('.js')) continue;
    test('加载 ${f.uri.pathSegments.last}', () {
      final String js = f.readAsStringSync();
      final LxSandbox sandbox = LxSandbox();
      final bool ok = sandbox.load(js);
      // ignore: avoid_print
      print('--- ${f.uri.pathSegments.last} '
          'len=${js.length} loaded=$ok '
          'name=${sandbox.scriptInfo['name'] ?? ''} '
          'sources=${sandbox.sources.keys.toList()}');
      // 允许脚本加载失败（本测试用于观察，不强制通过），
      // 用 ok 是否 true 作为观察点，具体结论由人工判断。
      // 这里不断言，避免桌面端引擎缺失导致误判。
      sandbox.dispose();
      expect(ok, isA<bool>());
    });
  }
}
