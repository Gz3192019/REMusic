import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:media_unlock/media_unlock.dart';
import 'package:remusic/data/library/ekey_store.dart';

void main() {
  group('normalizeEkeyKey', () {
    test('去品质标记、扩展名与空白', () {
      expect(normalizeEkeyKey('我的纸飞机 [mqms2].mflac0'), '我的纸飞机');
      expect(normalizeEkeyKey(' 003ABC.MFLAC '), '003abc');
      expect(normalizeEkeyKey('Track (HQ).mgg0'), 'track');
    });
  });

  group('loadEkeyStore', () {
    late Directory tmp;
    late String path;

    setUp(() {
      tmp = Directory.systemTemp.createTempSync('remusic-ekey-test');
      path = '${tmp.path}${Platform.pathSeparator}ekeys.json';
    });
    tearDown(() {
      if (tmp.existsSync()) tmp.deleteSync(recursive: true);
    });

    void write(Object payload) =>
        File(path).writeAsStringSync(jsonEncode(payload), flush: true);

    test('文件不存在返回空表', () {
      expect(loadEkeyStore(path), isEmpty);
    });

    test('简单 map', () {
      write(<String, String>{'003abc': 'KEY1', 'Track [mqms2].mflac0': 'KEY2'});
      final Map<String, String> store = loadEkeyStore(path);
      expect(store['003abc'], 'KEY1');
      expect(store['track'], 'KEY2');
    });

    test('keys / ekeys 容器与嵌套对象', () {
      write(<String, Object>{
        'keys': <String, Object>{
          '003abc': 'KEY1',
          '004def': <String, String>{'ekey': 'KEY2'},
        },
      });
      final Map<String, String> store = loadEkeyStore(path);
      expect(store['003abc'], 'KEY1');
      expect(store['004def'], 'KEY2');
    });

    test('list of objects（洛雪 / QQ 导出常见）', () {
      write(<Object>[
        <String, String>{'mediaMid': '003abc', 'ekey': 'KEY1'},
        <String, String>{'filename': 'Track.mflac0', 'key': 'KEY2'},
      ]);
      final Map<String, String> store = loadEkeyStore(path);
      expect(store['003abc'], 'KEY1');
      expect(store['track'], 'KEY2');
    });

    test('坏 JSON 返回空表，不抛异常', () {
      File(path).writeAsStringSync('{ not json', flush: true);
      expect(loadEkeyStore(path), isEmpty);
    });

    test('saveEkeyStore 写回后能再读出来', () {
      final int n = saveEkeyStore(path, <String, String>{'abc': 'KEY'});
      expect(n, 1);
      expect(loadEkeyStore(path)['abc'], 'KEY');
    });
  });

  group('lookupEkey', () {
    const Map<String, String> store = <String, String>{
      '003abc': 'KEY-BY-MID',
      '我的纸飞机': 'KEY-BY-NAME',
      '*': 'KEY-DEFAULT',
    };

    test('优先按 media_mid 命中', () {
      const FooterInfo footer = FooterInfo(
        size: 32,
        type: FooterType.stag,
        mediaMid: '003ABC',
        mediaFilename: '我的纸飞机.mflac0',
      );
      expect(lookupEkey(store, footer: footer), 'KEY-BY-MID');
    });

    test('mid 不命中时按尾部文件名命中', () {
      const FooterInfo footer = FooterInfo(
        size: 32,
        type: FooterType.musicEx,
        mediaMid: 'unknown',
        mediaFilename: '我的纸飞机.mflac0',
      );
      expect(lookupEkey(store, footer: footer), 'KEY-BY-NAME');
    });

    test('都不命中时回落通用默认键', () {
      expect(
        lookupEkey(store, inputName: '别的歌.mflac0'),
        'KEY-DEFAULT',
      );
    });

    test('空表返回 null', () {
      expect(lookupEkey(const <String, String>{}), isNull);
    });
  });

  group('端到端：STag 样本补密钥后可解', () {
    test('probeFooter → lookupEkey → MediaUnlocker', () {
      const String base = '../packages/media_unlock/test/data';
      final File sample = File('$base/e_stag.mflac');
      final File expected = File('$base/e_stag.mflac.expected');
      final File vectors = File('../packages/media_unlock/test/vectors.json');
      expect(sample.existsSync(), isTrue,
          reason: 'flutter test 工作目录应为 app/');

      final Uint8List blob = sample.readAsBytesSync();
      final FooterInfo? footer = probeFooter(blob);
      expect(footer, isNotNull);
      expect(footer!.type, FooterType.stag);
      expect(footer.hasEmbeddedKey, isFalse);
      expect(footer.mediaMid, isNotNull);

      final Map<String, dynamic> v =
          jsonDecode(vectors.readAsStringSync()) as Map<String, dynamic>;
      final String ek = (v['ekey'] as List)
          .cast<Map<String, dynamic>>()
          .firstWhere((Map<String, dynamic> e) => e['name'] == 'v1-map')['ekey']
          as String;

      final Map<String, String> store = <String, String>{
        normalizeEkeyKey(footer.mediaMid!): ek,
      };
      final String? hit = lookupEkey(
        store,
        footer: footer,
        inputName: 'e_stag.mflac',
      );
      expect(hit, ek);

      final UnlockResult r = const MediaUnlocker().decrypt(
        blob,
        ekey: hit,
        extHint: 'mflac',
        inputName: 'e_stag.mflac',
      );
      final Uint8List want = expected.readAsBytesSync();
      expect(r.bytes.length, want.length);
      bool same = true;
      for (int i = 0; i < want.length; i++) {
        if (r.bytes[i] != want[i]) {
          same = false;
          break;
        }
      }
      expect(same, isTrue, reason: '补上 EKey 后明文应与官方向量逐字节一致');
    });
  });
}
