import 'dart:io';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:audio_service/audio_service.dart';
import 'package:drift/native.dart';
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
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

/// 出效果图的小工具（不是断言测试）。
///
/// 这台机器没有连真机，没法截图看界面。这个文件把页面渲染成 PNG，
/// 放在 `preview/` 下，人工看一眼有没有排版问题：
///
/// ```bash
/// UI_PREVIEW=1 flutter test test/ui_preview_test.dart
/// ```
///
/// 不带 `UI_PREVIEW=1` 时整组测试直接跳过，不参与常规测试统计。
void main() {
  final bool enabled = Platform.environment['UI_PREVIEW'] == '1';
  if (!enabled) {
    test('界面预览（默认跳过，设 UI_PREVIEW=1 生成 PNG）', () {});
    return;
  }

  late AppDatabase db;
  late LibraryRepository repo;

  setUpAll(() async {
    // flutter_test 默认字体把所有字符画成方块。加载系统的等线当默认字体，
    // 至少中文能正常显示；图标仍是方块（测试环境没有 Material Icons 字体），
    // 看排版够用。
    final Uint8List bytes = File('C:/Windows/Fonts/Deng.ttf').readAsBytesSync();
    await ui.loadFontFromList(bytes, fontFamily: 'Preview');
  });

  setUp(() {
    db = AppDatabase(NativeDatabase.memory());
    repo = LibraryRepository(db);
  });

  tearDown(() async => db.close());

  testWidgets('首页（深色）', (tester) async {
    await _pumpHome(tester, db, repo, dark: true);
    await _capture(tester, 'home-dark');
  });

  testWidgets('首页（浅色）', (tester) async {
    await _pumpHome(tester, db, repo, dark: false);
    await _capture(tester, 'home-light');
  });

  testWidgets('播放页（深色）', (tester) async {
    await _pumpPlayer(tester, db, repo);
    await _capture(tester, 'player-dark');
  });
}

List<TrackRow> _tracks() {
  final DateTime now = DateTime(2026, 11, 2);
  TrackRow make(int i, String title, String artist, String album,
          {bool favorite = false, int plays = 0}) =>
      TrackRow(
        path: '/storage/emulated/0/Music/$title.flac',
        title: title,
        artist: artist,
        album: album,
        albumArtist: '',
        genre: '',
        trackNumber: i + 1,
        discNumber: 1,
        year: 2003,
        durationMs: 200000 + i * 21000,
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
        favorite: favorite,
        favoriteAt: favorite ? now : null,
        playCount: plays,
        lastPlayedAt: plays > 0 ? now : null,
        coverState: 0,
      );

  return <TrackRow>[
    make(0, '晴天', '周杰伦', '叶惠美', favorite: true, plays: 42),
    make(1, '富士山下', '陈奕迅', "What's Going On...?", plays: 7),
    make(2, '漠河舞厅', '柳爽', '冬眠'),
    make(3, '孤勇者', '陈奕迅', '孤勇者', plays: 3),
    make(4, '夜曲', '周杰伦', '十一月的萧邦'),
    make(5, '稻香', '周杰伦', '魔杰座', favorite: true),
    make(6, '起风了', '买辣椒也用券', '起风了'),
    make(7, '光年之外', '邓紫棋', '光年之外'),
  ];
}

ThemeData _withFont(ThemeData base) =>
    base.copyWith(textTheme: base.textTheme.apply(fontFamily: 'Preview'));

Future<void> _pumpHome(
  WidgetTester tester,
  AppDatabase db,
  LibraryRepository repo, {
  required bool dark,
}) async {
  tester.view.devicePixelRatio = 1.0;
  tester.view.physicalSize = const Size(393, 852);
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  final List<TrackRow> tracks = _tracks();
  final LibraryStats stats = LibraryStats(
    trackCount: tracks.length,
    totalDurationMs: tracks.fold<int>(0, (int s, TrackRow t) => s + t.durationMs),
  );

  await tester.pumpWidget(
    ProviderScope(
      overrides: <Override>[
        databaseProvider.overrideWithValue(db),
        libraryRepositoryProvider.overrideWithValue(repo),
        importControllerProvider.overrideWith((Ref ref) => _NoAutoSync(repo)),
        allTracksProvider.overrideWith((Ref ref) => Stream<List<TrackRow>>.value(tracks)),
        libraryStatsProvider.overrideWith(
            (Ref ref) => Stream<LibraryStats>.value(stats)),
        libraryFoldersProvider.overrideWith(
            (Ref ref) => Stream<List<FolderRow>>.value(const <FolderRow>[])),
        favoriteTracksProvider.overrideWith((Ref ref) => Stream<Set<String>>.value(
            <String>{for (final TrackRow t in tracks) if (t.favorite) t.path})),
        coverProvider.overrideWith(
            (Ref ref, String path) => Future<CoverInfo>.value(CoverInfo.empty)),
      ],
      child: MaterialApp(
        theme: _withFont(buildLightTheme()),
        darkTheme: _withFont(buildDarkTheme()),
        themeMode: dark ? ThemeMode.dark : ThemeMode.light,
        home: const LibraryHomePage(),
      ),
    ),
  );
  await tester.pump();
  await tester.pumpAndSettle(const Duration(milliseconds: 800));
}

Future<void> _pumpPlayer(
  WidgetTester tester,
  AppDatabase db,
  LibraryRepository repo,
) async {
  tester.view.devicePixelRatio = 1.0;
  tester.view.physicalSize = const Size(393, 852);
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  const MediaItem item = MediaItem(
    id: '/storage/emulated/0/Music/晴天.flac',
    title: '晴天',
    artist: '周杰伦',
    album: '叶惠美',
    duration: Duration(milliseconds: 269000),
  );

  await tester.pumpWidget(
    ProviderScope(
      overrides: <Override>[
        databaseProvider.overrideWithValue(db),
        libraryRepositoryProvider.overrideWithValue(repo),
        importControllerProvider.overrideWith((Ref ref) => _NoAutoSync(repo)),
        allTracksProvider.overrideWith(
            (Ref ref) => Stream<List<TrackRow>>.value(_tracks())),
        libraryStatsProvider.overrideWith(
            (Ref ref) => Stream<LibraryStats>.value(const LibraryStats())),
        libraryFoldersProvider.overrideWith(
            (Ref ref) => Stream<List<FolderRow>>.value(const <FolderRow>[])),
        favoriteTracksProvider.overrideWith(
            (Ref ref) => Stream<Set<String>>.value(const <String>{})),
        coverProvider.overrideWith(
            (Ref ref, String path) => Future<CoverInfo>.value(CoverInfo.empty)),
        currentItemProvider.overrideWith((Ref ref) => Stream<MediaItem?>.value(item)),
        playingProvider.overrideWith((Ref ref) => Stream<bool>.value(true)),
        playbackPositionProvider.overrideWith(
            (Ref ref) => Stream<Duration>.value(const Duration(seconds: 96))),
        playbackDurationProvider.overrideWith(
            (Ref ref) => Stream<Duration?>.value(const Duration(milliseconds: 269000))),
        playbackQueueProvider.overrideWith(
            (Ref ref) => Stream<List<MediaItem>>.value(const <MediaItem>[item])),
      ],
      child: MaterialApp(
        theme: _withFont(buildLightTheme()),
        darkTheme: _withFont(buildDarkTheme()),
        themeMode: ThemeMode.dark,
        home: const PlayerPage(),
      ),
    ),
  );
  await tester.pump();
  await tester.pumpAndSettle(const Duration(milliseconds: 800));
}

Future<void> _capture(WidgetTester tester, String name) async {
  final RenderRepaintBoundary boundary =
      tester.renderObject(find.byType(RepaintBoundary).first);
  await tester.runAsync(() async {
    final ui.Image image = await boundary.toImage(pixelRatio: 2);
    final ByteData? data =
        await image.toByteData(format: ui.ImageByteFormat.png);
    File('preview/$name.png').writeAsBytesSync(data!.buffer.asUint8List());
    image.dispose();
  });
}

class _NoAutoSync extends ImportController {
  _NoAutoSync(super.repo);

  @override
  Future<void> autoSync() async {}
}
