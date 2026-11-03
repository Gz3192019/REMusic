import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/library/track_draft.dart';
import 'package:remusic/data/library/track_probe.dart';

import 'support/audio_fixtures.dart';

void main() {
  late Directory tmp;

  setUp(() {
    tmp = Directory.systemTemp.createTempSync('remusic_probe_');
  });

  tearDown(() {
    if (tmp.existsSync()) tmp.deleteSync(recursive: true);
  });

  test('FLAC：标签与时长都按容器字段解析', () {
    final File f = writeFlacFixture(
      '${tmp.path}/a.flac',
      title: '晴天',
      artist: '周杰伦',
      album: '叶惠美',
      seconds: 180,
    );

    final TrackDraft? draft = probeTrack(f.path);
    expect(draft, isNotNull);
    expect(draft!.title, '晴天');
    expect(draft.artist, '周杰伦');
    expect(draft.album, '叶惠美');
    expect(draft.codec, 'flac');
    expect(draft.sampleRate, 44100);
    expect(draft.durationMs, closeTo(180000, 100));
    expect(draft.sizeBytes, f.lengthSync());
    expect(draft.searchKey.contains('晴天'), isTrue);
    expect(draft.searchKey.contains('周杰伦'), isTrue);
  });

  test('MP3：ID3v2.3 文本帧被读出来，时长按码率估算', () {
    final File f = writeMp3Fixture(
      '${tmp.path}/b.mp3',
      title: 'Sunny Day',
      artist: 'Jay Chou',
      album: 'Ye Hui Mei',
      frames: 40,
    );

    final TrackDraft? draft = probeTrack(f.path);
    expect(draft, isNotNull);
    expect(draft!.title, 'Sunny Day');
    expect(draft.artist, 'Jay Chou');
    expect(draft.album, 'Ye Hui Mei');
    expect(draft.codec, 'mp3');
    expect(draft.sampleRate, 44100);
    // 40 帧 * 417 字节 @128kbps ≈ 1.04 s
    expect(draft.durationMs, closeTo(1042, 40));
  });

  test('没有标签时用「艺术家 - 标题」文件名兜底', () {
    final File f = writeFlacFixture(
      '${tmp.path}/周杰伦 - 晴天.flac',
      title: '',
      artist: '',
      album: '',
    );

    final TrackDraft? draft = probeTrack(f.path);
    expect(draft, isNotNull);
    expect(draft!.title, '晴天');
    expect(draft.artist, '周杰伦');
  });

  test('不是音频的文件返回 null，不抛异常', () {
    final File txt = File('${tmp.path}/note.txt')..writeAsStringSync('hello');
    expect(probeTrack(txt.path), isNull);

    final File fake = File('${tmp.path}/broken.mp3')
      ..writeAsBytesSync(List<int>.filled(64, 0x00));
    final TrackDraft? draft = probeTrack(fake.path);
    // 扩展名说它是 mp3：解析失败也要收录，让用户能在列表里看到并自己决定删不删。
    expect(draft, isNotNull);
    expect(draft!.title, 'broken');
    expect(draft.durationMs, 0);
  });

  test('路径不存在时返回 null', () {
    expect(probeTrack('${tmp.path}/nope.mp3'), isNull);
  });
}
