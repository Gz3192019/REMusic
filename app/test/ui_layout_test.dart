import 'package:audio_service/audio_service.dart';
import 'package:drift/native.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/app/shell.dart';
import 'package:remusic/app/theme.dart';
import 'package:remusic/data/art/cover_repository.dart';
import 'package:remusic/data/db/app_database.dart';
import 'package:remusic/data/library/library_repository.dart';
import 'package:remusic/data/providers.dart';
import 'package:remusic/feature/library/home_page.dart';
import 'package:remusic/feature/library/library_controller.dart';
import 'package:remusic/feature/library/library_groups.dart';
import 'package:remusic/feature/player/mini_player.dart';
import 'package:remusic/feature/player/player_controller.dart';
import 'package:remusic/feature/player/player_page.dart';

/// 界面在真实机型尺寸下「画得出来」的守门测试。
///
/// widget test 默认画布 800×600，跟手机形状差太远 —— 竖向排布（播放页）
/// 和小屏（360×640）的溢出经常在默认画布上看不出来。这里把三种常见尺寸
/// 都过一遍：一旦有 RenderFlex overflow，`tester.takeException()` 就会抓到。
/// 另外补了浅色、大字体、折叠顶栏滚动与底栏/悬浮胶囊的守门。
void main() {
  const List<Size> sizes = <Size>[
    Size(360, 640), // 小屏 Android
    Size(393, 852), // 主流 6.1"
    Size(430, 932), // 大屏
  ];

  late AppDatabase db;
  late LibraryRepository repo;

  setUp(() {
    db = AppDatabase(NativeDatabase.memory());
    repo = LibraryRepository(db);
  });

  tearDown(() async => db.close());

  List<TrackRow> sampleTracks() {
    final DateTime now = DateTime(2026, 11, 2);
    TrackRow make(int i, String title, String artist, String album) => TrackRow(
          path: '/storage/emulated/0/Music/$title.flac',
          title: title,
          artist: artist,
          album: album,
          albumArtist: '',
          genre: '',
          trackNumber: i + 1,
          discNumber: 1,
          year: 2003,
          durationMs: 200000 + i * 15000,
          bitrate: 900000,
          sampleRate: 44100,
          sizeBytes: 24 * 1024 * 1024,
          codec: 'flac',
          folder: '/storage/emulated/0/Music',
          searchKey: '$title $artist $album'.toLowerCase(),
          missing: false,
          fileModifiedAt: now,
          addedAt: now,
          source: 'local',
          originPath: null,
          originSize: null,
          originMtimeSec: null,
          favorite: i == 0,
          favoriteAt: i == 0 ? now : null,
          playCount: i,
          lastPlayedAt: i == 0 ? now : null,
          coverState: 0,
        );

    return <TrackRow>[
      make(0, '晴天', '周杰伦', '叶惠美'),
      make(1, '富士山下', '陈奕迅', "What's Going On...?"),
      make(2, '漠河舞厅', '柳爽', '冬眠'),
    ];
  }

  Future<void> setSize(WidgetTester tester, Size size) async {
    tester.view.devicePixelRatio = 1.0;
    tester.view.physicalSize = size;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
  }

  for (final Size size in sizes) {
    testWidgets('首页 ${size.width}x${size.height} 不溢出', (tester) async {
      await setSize(tester, size);

      await tester.pumpWidget(_wrap(
        db,
        repo,
        tracks: sampleTracks(),
      ));
      // 让 stream provider 的首帧落下来。
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 50));

      expect(tester.takeException(), isNull);
      expect(find.text('音乐库'), findsOneWidget);
    });

    testWidgets('播放页 ${size.width}x${size.height} 不溢出', (tester) async {
      await setSize(tester, size);

      const MediaItem item = MediaItem(
        id: '/storage/emulated/0/Music/晴天.flac',
        title: '晴天',
        artist: '周杰伦',
        album: '叶惠美',
        duration: Duration(milliseconds: 269000),
      );

      await tester.pumpWidget(_wrap(
        db,
        repo,
        tracks: sampleTracks(),
        item: item,
        playing: true,
        position: const Duration(seconds: 96),
        duration: const Duration(milliseconds: 269000),
      ));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 50));

      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('浅色主题首页不溢出', (tester) async {
    await setSize(tester, const Size(393, 852));
    await tester.pumpWidget(_wrap(
      db,
      repo,
      tracks: sampleTracks(),
      themeMode: ThemeMode.light,
    ));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));
    expect(tester.takeException(), isNull);
    expect(find.text('音乐库'), findsOneWidget);
  });

  testWidgets('大字体 1.5x 首页不溢出', (tester) async {
    await setSize(tester, const Size(393, 852));
    await tester.pumpWidget(_wrap(
      db,
      repo,
      tracks: sampleTracks(),
      textScale: 1.5,
    ));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));
    expect(tester.takeException(), isNull);
    expect(find.text('音乐库'), findsOneWidget);
  });

  testWidgets('折叠顶栏：滚动后标题仍钉在顶栏上', (tester) async {
    await setSize(tester, const Size(393, 852));
    await tester.pumpWidget(_wrap(db, repo, tracks: sampleTracks()));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));

    await tester.drag(find.byType(CustomScrollView), const Offset(0, -260));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 120));

    expect(tester.takeException(), isNull);
    expect(find.text('音乐库'), findsOneWidget);
    expect(find.byIcon(Icons.search), findsOneWidget);
  });

  testWidgets('圆角底栏与悬浮胶囊在小屏不溢出', (tester) async {
    await setSize(tester, const Size(360, 640));
    const MediaItem item = MediaItem(
      id: '/storage/emulated/0/Music/晴天.flac',
      title: '晴天',
      artist: '周杰伦',
      duration: Duration(milliseconds: 269000),
    );
    await tester.pumpWidget(_wrap(
      db,
      repo,
      tracks: sampleTracks(),
      item: item,
      playing: true,
      home: const _BottomHarness(),
    ));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));

    expect(tester.takeException(), isNull);
    expect(find.text('音乐库'), findsOneWidget);
    expect(find.text('文件夹'), findsOneWidget);
    expect(find.text('设置'), findsOneWidget);
    expect(find.text('晴天'), findsOneWidget);
  });

  testWidgets('胶囊固定居中、贴边底栏只做上两角圆角且不遮挡胶囊', (tester) async {
    await setSize(tester, const Size(360, 640));
    const MediaItem item = MediaItem(
      id: '/storage/emulated/0/Music/晴天.flac',
      title: '晴天',
      artist: '周杰伦',
      duration: Duration(milliseconds: 269000),
    );
    await tester.pumpWidget(_wrap(
      db,
      repo,
      tracks: sampleTracks(),
      item: item,
      playing: true,
      home: const _BottomHarness(),
    ));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 60));

    final Finder capsule = find.byType(MiniPlayer);
    final Finder bar = find.byType(AppBottomBar);

    // 底栏贴满宽度，胶囊严格居中，且完全落在底栏上方。
    expect(tester.getSize(bar).width, moreOrLessEquals(360, epsilon: 0.6));
    expect(tester.getCenter(capsule).dx, moreOrLessEquals(180, epsilon: 0.6));
    expect(tester.getRect(capsule).bottom,
        lessThan(tester.getRect(bar).top));
    // 12dp 呼吸：既不贴死，也不会被底栏盖住。
    expect(tester.getRect(bar).top - tester.getRect(capsule).bottom,
        moreOrLessEquals(12, epsilon: 0.6));

    final ClipRRect clip = tester.widget<ClipRRect>(
      find.descendant(of: bar, matching: find.byType(ClipRRect)).first,
    );
    final BorderRadius radius = clip.borderRadius as BorderRadius;
    expect(radius.topLeft.x, greaterThan(0));
    expect(radius.topRight.x, greaterThan(0));
    expect(radius.bottomLeft.x, 0);
    expect(radius.bottomRight.x, 0);

    // 横向拖动不再有吸附：位置恒定。
    await tester.drag(capsule, const Offset(48, 0));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    expect(tester.getCenter(capsule).dx, moreOrLessEquals(180, epsilon: 0.6));
    expect(tester.takeException(), isNull);
  });

  testWidgets('全部歌曲与网络歌单排在继续听与专辑之前', (tester) async {
    // 画布给足高度，让四个区块都进入视口（CustomScrollView 只 build 可见 sliver）。
    await setSize(tester, const Size(393, 1600));
    await tester.pumpWidget(_wrap(db, repo, tracks: sampleTracks()));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    final Finder songs = find.text('全部歌曲');
    final Finder charts = find.text('网络歌单');
    final Finder albums = find.text('专辑');
    // 「继续听 / 最近添加」取决于有没有播放记录，两种标题都认。
    final Finder shelf = find.byWidgetPredicate(
      (Widget w) => w is Text && (w.data == '继续听' || w.data == '最近添加'),
    );
    expect(songs, findsOneWidget);
    expect(charts, findsOneWidget);
    expect(shelf, findsOneWidget);
    expect(albums, findsOneWidget);
    expect(tester.getCenter(songs).dy, lessThan(tester.getCenter(charts).dy));
    expect(tester.getCenter(charts).dy, lessThan(tester.getCenter(shelf).dy));
    expect(tester.getCenter(shelf).dy, lessThan(tester.getCenter(albums).dy));
    expect(tester.takeException(), isNull);
  });
}

/// 只渲染外壳底部：与 AppShell 同一套定位（居中 + 底栏高度避让）。
class _BottomHarness extends StatelessWidget {
  const _BottomHarness();

  static void _noop(int _) {}

  @override
  Widget build(BuildContext context) {
    final double width = MediaQuery.sizeOf(context).width;
    final double capsuleWidth = (width - 32).clamp(0.0, 360.0);
    return Scaffold(
      extendBody: true,
      body: Stack(
        children: <Widget>[
          Positioned.fill(child: const SizedBox.expand()),
          Positioned(
            left: 0,
            right: 0,
            bottom: AppShell.capsuleBottomOf(context),
            child: Center(
              child: SizedBox(
                width: capsuleWidth,
                child: const MiniPlayer(padBottom: false, floating: true),
              ),
            ),
          ),
        ],
      ),
      bottomNavigationBar: const AppBottomBar(index: 0, onSelect: _noop),
    );
  }
}

Widget _wrap(
  AppDatabase db,
  LibraryRepository repo, {
  List<TrackRow>? tracks,
  MediaItem? item,
  bool playing = false,
  Duration position = Duration.zero,
  Duration? duration,
  ThemeMode themeMode = ThemeMode.dark,
  double textScale = 1.0,
  Widget? home,
}) {
  final List<TrackRow> list = tracks ?? const <TrackRow>[];
  final LibraryStats stats = LibraryStats(
    trackCount: list.length,
    totalDurationMs: list.fold<int>(0, (int s, TrackRow t) => s + t.durationMs),
  );

  return ProviderScope(
    overrides: <Override>[
      databaseProvider.overrideWithValue(db),
      libraryRepositoryProvider.overrideWithValue(repo),
      importControllerProvider.overrideWith((Ref ref) => _NoAutoSync(repo)),
      allTracksProvider
          .overrideWith((Ref ref) => Stream<List<TrackRow>>.value(list)),
      libraryStatsProvider
          .overrideWith((Ref ref) => Stream<LibraryStats>.value(stats)),
      libraryFoldersProvider.overrideWith(
          (Ref ref) => Stream<List<FolderRow>>.value(const <FolderRow>[])),
      favoriteTracksProvider.overrideWith(
          (Ref ref) => Stream<Set<String>>.value(const <String>{})),
      coverProvider.overrideWith(
          (Ref ref, String path) => Future<CoverInfo>.value(CoverInfo.empty)),
      if (item != null)
        currentItemProvider
            .overrideWith((Ref ref) => Stream<MediaItem?>.value(item)),
      playingProvider.overrideWith((Ref ref) => Stream<bool>.value(playing)),
      playbackPositionProvider
          .overrideWith((Ref ref) => Stream<Duration>.value(position)),
      playbackDurationProvider
          .overrideWith((Ref ref) => Stream<Duration?>.value(duration)),
    ],
    child: MaterialApp(
      theme: buildLightTheme(),
      darkTheme: buildDarkTheme(),
      themeMode: themeMode,
      builder: (BuildContext context, Widget? child) => MediaQuery(
        data: MediaQuery.of(context)
            .copyWith(textScaler: TextScaler.linear(textScale)),
        child: child ?? const SizedBox.shrink(),
      ),
      home:
          home ?? (item == null ? const LibraryHomePage() : const PlayerPage()),
    ),
  );
}

class _NoAutoSync extends ImportController {
  _NoAutoSync(super.repo);

  @override
  Future<void> autoSync() async {}
}
