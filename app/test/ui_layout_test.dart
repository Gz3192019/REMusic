import 'package:audio_service/audio_service.dart';
import 'package:drift/native.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/app/theme.dart';
import 'package:remusic/data/art/cover_repository.dart';
import 'package:remusic/data/db/app_database.dart';
import 'package:remusic/data/library/library_repository.dart';
import 'package:remusic/data/providers.dart';
import 'package:remusic/feature/library/home_page.dart';
import 'package:remusic/feature/library/library_controller.dart';
import 'package:remusic/feature/library/library_groups.dart';
import 'package:remusic/feature/player/player_controller.dart';
import 'package:remusic/feature/player/player_page.dart';

/// 界面在真实机型尺寸下「画得出来」的守门测试。
///
/// widget test 默认画布 800×600，跟手机形状差太远 —— 竖向排布（播放页）
/// 和小屏（360×640）的溢出经常在默认画布上看不出来。这里把三种常见尺寸
/// 都过一遍：一旦有 RenderFlex overflow，`tester.takeException()` 就会抓到。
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

  for (final Size size in sizes) {
    testWidgets('首页 ${size.width}x${size.height} 不溢出', (tester) async {
      tester.view.devicePixelRatio = 1.0;
      tester.view.physicalSize = size;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);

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
      tester.view.physicalSize = size * tester.view.devicePixelRatio;
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);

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
}

Widget _wrap(
  AppDatabase db,
  LibraryRepository repo, {
  List<TrackRow>? tracks,
  MediaItem? item,
  bool playing = false,
  Duration position = Duration.zero,
  Duration? duration,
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
      allTracksProvider.overrideWith((Ref ref) => Stream<List<TrackRow>>.value(list)),
      libraryStatsProvider.overrideWith(
          (Ref ref) => Stream<LibraryStats>.value(stats)),
      libraryFoldersProvider.overrideWith(
          (Ref ref) => Stream<List<FolderRow>>.value(const <FolderRow>[])),
      favoriteTracksProvider.overrideWith(
          (Ref ref) => Stream<Set<String>>.value(const <String>{})),
      coverProvider.overrideWith(
          (Ref ref, String path) => Future<CoverInfo>.value(CoverInfo.empty)),
      if (item != null) currentItemProvider.overrideWith((Ref ref) => Stream<MediaItem?>.value(item)),
      playingProvider.overrideWith((Ref ref) => Stream<bool>.value(playing)),
      playbackPositionProvider.overrideWith(
          (Ref ref) => Stream<Duration>.value(position)),
      playbackDurationProvider.overrideWith(
          (Ref ref) => Stream<Duration?>.value(duration)),
    ],
    child: MaterialApp(
      theme: buildLightTheme(),
      darkTheme: buildDarkTheme(),
      themeMode: ThemeMode.dark,
      home: item == null ? const LibraryHomePage() : const PlayerPage(),
    ),
  );
}

class _NoAutoSync extends ImportController {
  _NoAutoSync(super.repo);

  @override
  Future<void> autoSync() async {}
}
