import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/source/chart_provider.dart';
import 'package:remusic/data/source/music_item.dart';

class _FakeSource implements ChartSource {
  _FakeSource(this.items);

  List<OnlineMusicItem> items;
  int calls = 0;

  @override
  String get label => '测试源';

  @override
  Future<List<OnlineMusicItem>> load(ChartId id, DateTime day) async {
    calls++;
    return items;
  }
}

OnlineMusicItem _item(String title) => OnlineMusicItem(
      platform: 'tx',
      id: 'id-$title',
      title: title,
      artist: '测试歌手',
      album: '测试专辑',
      artwork: 'https://example.com/$title.jpg',
      durationMs: 213000,
      raw: <String, dynamic>{
        'songmid': 'id-$title',
        'strMediaMid': '002abc',
      },
    );

void main() {
  late Directory dir;

  setUp(() => dir = Directory.systemTemp.createTempSync('remusic_charts_'));
  tearDown(() {
    if (dir.existsSync()) dir.deleteSync(recursive: true);
  });

  ChartRepository repo(_FakeSource source) =>
      ChartRepository(source, cacheDir: () async => dir);

  test('OnlineMusicItem 序列化保留完整 raw（取流要用）', () {
    final OnlineMusicItem a = _item('东风破');
    final OnlineMusicItem b = OnlineMusicItem.fromJson(a.toJson());
    expect(b.title, a.title);
    expect(b.artist, a.artist);
    expect(b.durationMs, a.durationMs);
    expect(b.raw['strMediaMid'], '002abc');
  });

  test('三张榜单的定义齐全', () {
    expect(ChartDefinition.all.length, 3);
    expect(ChartDefinition.of(ChartId.guess).title, '猜你喜欢');
    expect(ChartDefinition.of(ChartId.hot).title, '每日热歌');
    expect(ChartDefinition.of(ChartId.daily30).title, '每日三十首');
  });

  test('首次加载写缓存，二次加载直接读缓存不联网', () async {
    final _FakeSource source = _FakeSource(<OnlineMusicItem>[_item('A')]);
    final ChartResult first = await repo(source).load(ChartId.hot);
    expect(first.fromCache, isFalse);
    expect(first.items.length, 1);
    expect(source.calls, 1);

    // 换一个 Repository 实例读同一目录，模拟下次打开 App。
    final ChartResult second = await repo(source).load(ChartId.hot);
    expect(second.fromCache, isTrue);
    expect(second.items.first.title, 'A');
    expect(second.items.first.raw['strMediaMid'], '002abc');
    expect(source.calls, 1);
  });

  test('refresh=true 强制重拉并覆盖缓存', () async {
    final _FakeSource source = _FakeSource(<OnlineMusicItem>[_item('A')]);
    await repo(source).load(ChartId.hot);
    source.items = <OnlineMusicItem>[_item('B'), _item('C')];
    final ChartResult fresh = await repo(source).load(
      ChartId.hot,
      refresh: true,
    );
    expect(fresh.fromCache, isFalse);
    expect(fresh.items.length, 2);
    expect(source.calls, 2);

    final ChartResult cached = await repo(source).load(ChartId.hot);
    expect(cached.items.length, 2);
  });

  test('联网返回空时回退最近一次缓存', () async {
    final _FakeSource source = _FakeSource(<OnlineMusicItem>[_item('A')]);
    await repo(source).load(ChartId.hot);
    source.items = const <OnlineMusicItem>[];
    final ChartResult fallback = await repo(source).load(
      ChartId.hot,
      refresh: true,
    );
    expect(fallback.fromCache, isTrue);
    expect(fallback.items.single.title, 'A');
  });

  test('清空缓存后重新联网', () async {
    final _FakeSource source = _FakeSource(<OnlineMusicItem>[_item('A')]);
    final ChartRepository r = repo(source);
    await r.load(ChartId.daily30);
    await r.clear();
    final ChartResult after = await r.load(ChartId.daily30);
    expect(after.fromCache, isFalse);
    expect(source.calls, 2);
  });
}
