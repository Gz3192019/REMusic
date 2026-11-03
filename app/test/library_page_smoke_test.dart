import 'package:drift/native.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/app/theme.dart';
import 'package:remusic/data/db/app_database.dart';
import 'package:remusic/data/library/library_repository.dart';
import 'package:remusic/feature/library/home_page.dart';
import 'package:remusic/feature/library/library_controller.dart';
import 'package:remusic/feature/library/library_groups.dart';
import 'package:remusic/feature/player/player_controller.dart';

/// 只验证「首页能不能被画出来」：所有数据源都换成固定值，
/// 不碰 drift 的查询流（它需要真实事件循环，widget test 的 fake async 推不动）。
void main() {
  testWidgets('空态能渲染，不依赖数据库', (WidgetTester tester) async {
    final AppDatabase db = AppDatabase(NativeDatabase.memory());
    addTearDown(db.close);
    final LibraryRepository repo = LibraryRepository(db);

    await tester.pumpWidget(
      ProviderScope(
        overrides: <Override>[
          databaseProvider.overrideWithValue(db),
          libraryRepositoryProvider.overrideWithValue(repo),
          importControllerProvider
              .overrideWith((Ref ref) => _NoAutoSync(repo)),
          allTracksProvider.overrideWith(
              (Ref ref) => Stream<List<TrackRow>>.value(const <TrackRow>[])),
          libraryStatsProvider.overrideWith(
              (Ref ref) => Stream<LibraryStats>.value(const LibraryStats())),
          libraryFoldersProvider.overrideWith(
              (Ref ref) => Stream<List<FolderRow>>.value(const <FolderRow>[])),
          favoriteTracksProvider.overrideWith(
              (Ref ref) => Stream<Set<String>>.value(const <String>{})),
        ],
        child: MaterialApp(
          theme: buildDarkTheme(),
          home: const LibraryHomePage(),
        ),
      ),
    );
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 30));

    expect(find.text('这里还没有音乐'), findsOneWidget);
    expect(find.text('添加音乐目录'), findsOneWidget);
  });
}

/// 启动时自动扫描会碰真实文件系统和权限通道，widget test 里一律跳过。
class _NoAutoSync extends ImportController {
  _NoAutoSync(super.repo);

  @override
  Future<void> autoSync() async {}
}
