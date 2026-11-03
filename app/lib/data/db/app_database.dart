import 'package:drift/drift.dart';

import '../../core/paths.dart';
import 'package:drift_flutter/drift_flutter.dart';

part 'app_database.g.dart';

/// 音乐库里的曲目。
///
/// 主键用**文件路径**：本地音乐的身份就是路径，M1 阶段没有改名/移动需求，
/// 用路径做主键最省事，也天然去重（重复导入同一目录不会产生副本）。
@DataClassName('TrackRow')
class Tracks extends Table {
  TextColumn get path => text()();

  TextColumn get title => text().withDefault(const Constant(''))();
  TextColumn get artist => text().withDefault(const Constant(''))();
  TextColumn get album => text().withDefault(const Constant(''))();
  TextColumn get albumArtist => text().withDefault(const Constant(''))();
  TextColumn get genre => text().withDefault(const Constant(''))();

  IntColumn get trackNumber => integer().nullable()();
  IntColumn get discNumber => integer().nullable()();
  IntColumn get year => integer().nullable()();

  IntColumn get durationMs => integer().withDefault(const Constant(0))();
  IntColumn get bitrate => integer().nullable()();
  IntColumn get sampleRate => integer().nullable()();
  IntColumn get sizeBytes => integer().withDefault(const Constant(0))();

  /// 小写扩展名，如 `flac`。同时用于展示与「能否播放」判断。
  TextColumn get codec => text().withDefault(const Constant(''))();

  /// 文件所在目录，用于按文件夹浏览 / 删除某个目录的曲目。
  TextColumn get folder => text().withDefault(const Constant(''))();

  /// 搜索用的小写拼接串：标题 + 艺术家 + 专辑 + 原始文件名。
  /// 单列 LIKE 比三列 OR 快，也不必依赖 FTS5。
  TextColumn get searchKey => text().withDefault(const Constant(''))();

  /// 扫描时文件已不存在。不删除记录，保留播放次数等将来数据。
  BoolColumn get missing => boolean().withDefault(const Constant(false))();

  DateTimeColumn get fileModifiedAt => dateTime().nullable()();

  /// 首次入库时间，后续重复扫描不覆盖 —— 用于「最近添加」排序。
  DateTimeColumn get addedAt => dateTime()();

  /// 曲目来源：`local`（可直接播放的文件）或 `unlocked`（从加密文件解出来的副本）。
  TextColumn get source => text().withDefault(const Constant('local'))();

  /// 加密文件的原始路径。`source == 'unlocked'` 时才有值，
  /// 用来判断「原文件没变就不用重新解」以及给用户看「这首歌是哪来的」。
  TextColumn get originPath => text().nullable()();

  /// 原文件大小与修改时间（**秒**）。drift 默认按秒存 DateTime，
  /// 单独存一份毫秒级的原始值反而更容易对不上，这里统一用秒比较。
  IntColumn get originSize => integer().nullable()();
  IntColumn get originMtimeSec => integer().nullable()();

  // ---------------------------------------------------------- 用户数据（M2）
  //
  // 这四列是「用户产生的数据」，不是文件元数据。扫描器的写入是
  // insertOrReplace（整行替换），所以每次 upsert 都必须从旧记录里把它们带回来，
  // 否则一次重新扫描就会把收藏和播放次数清零 —— 见 repository 的 existing 参数。

  BoolColumn get favorite => boolean().withDefault(const Constant(false))();
  DateTimeColumn get favoriteAt => dateTime().nullable()();
  IntColumn get playCount => integer().withDefault(const Constant(0))();
  DateTimeColumn get lastPlayedAt => dateTime().nullable()();

  // ---------------------------------------------------------- 派生数据（M4）
  //
  // 封面与强调色是「读一次算一次很贵」的派生数据：解析内嵌图要读几 MB，
  // 量化主色要解码一次位图。算过就记下来，换设备重扫也不会重复算。
  //
  // coverState：0 = 还没查过，1 = 查过但没有封面，2 = 有封面。
  // 有了它，没封面的歌不会被每次进页面都重新解析一遍。
  IntColumn get coverState => integer().withDefault(const Constant(0))();

  /// 封面量化出的主色，ARGB int。`null` 表示还没算过。
  IntColumn get accent => integer().nullable()();

  @override
  Set<Column<Object>> get primaryKey => <Column<Object>>{path};
}

/// 键值偏好。主题模式、上次同步时间这类零散设置，不值得为每一项建一张表。
@DataClassName('PrefRow')
class Prefs extends Table {
  TextColumn get key => text()();
  TextColumn get value => text()();

  @override
  Set<Column<Object>> get primaryKey => <Column<Object>>{key};
}

/// 断点续播：整个播放队列 + 当前曲目 + 位置，序列化成一行。
///
/// 只存 payload 一列而不是拆成队列表：队列最多几千条，读的时候反序列化一次即可，
/// 拆表反而要处理「整队重写」的并发问题。
@DataClassName('PlayerSessionRow')
class PlayerSessions extends Table {
  /// 固定 1，永远只有一行。
  IntColumn get id => integer()();
  TextColumn get payload => text().withDefault(const Constant(''))();
  DateTimeColumn get updatedAt => dateTime()();

  @override
  Set<Column<Object>> get primaryKey => <Column<Object>>{id};
}


/// 用户添加的音乐根目录。
@DataClassName('FolderRow')
class MusicFolders extends Table {
  TextColumn get path => text()();
  TextColumn get name => text().withDefault(const Constant(''))();
  DateTimeColumn get addedAt => dateTime()();
  DateTimeColumn get lastScanAt => dateTime().nullable()();

  @override
  Set<Column<Object>> get primaryKey => <Column<Object>>{path};
}

/// 已安装的音乐源插件（MusicFree 协议）。
///
/// 插件本身是一个 CommonJS 模块的 JS 文件，这里只记元数据；
/// JS 文件本体放在应用缓存目录 `plugins/<name>.js`。
@DataClassName('PluginRow')
class Plugins extends Table {
  /// 插件名（market 里的 `name`），唯一标识。
  TextColumn get name => text()();

  /// 安装时的版本号，判断要不要提示更新。
  TextColumn get version => text().withDefault(const Constant(''))();

  /// 远程源 URL，插件市场里的 `url` 字段。
  TextColumn get url => text().withDefault(const Constant(''))();

  /// 本地 JS 文件路径。
  TextColumn get localPath => text().withDefault(const Constant(''))();

  BoolColumn get enabled => boolean().withDefault(const Constant(true))();
  DateTimeColumn get installedAt => dateTime()();

  @override
  Set<Column<Object>> get primaryKey => <Column<Object>>{name};
}

/// 排序方式。放在数据层，UI 只传枚举。
enum TrackSort {
  titleAsc('标题'),
  artistAsc('艺术家'),
  albumAsc('专辑'),
  durationDesc('时长'),
  addedDesc('最近添加');

  const TrackSort(this.label);

  final String label;
}

/// 列表筛选。`recent` 不看 `TrackSort`，固定按最后播放时间倒序。
enum LibraryFilter {
  all('全部'),
  favorites('收藏'),
  recent('最近播放');

  const LibraryFilter(this.label);

  final String label;
}

class LibraryStats {
  const LibraryStats({this.trackCount = 0, this.totalDurationMs = 0});

  final int trackCount;
  final int totalDurationMs;
}

@DriftDatabase(tables: <Type>[Tracks, MusicFolders, PlayerSessions, Prefs, Plugins])
class AppDatabase extends _$AppDatabase {
  AppDatabase([QueryExecutor? executor])
      : super(executor ??
            driftDatabase(
              name: 'remusic',
              native: const DriftNativeOptions(shareAcrossIsolates: true),
            ));

  @override
  int get schemaVersion => 5;

  @override
  MigrationStrategy get migration => MigrationStrategy(
        onUpgrade: (Migrator m, int from, int to) async {
          // v1 -> v2：加密文件自动解锁，需要记住「这条记录是从哪个加密文件解出来的」。
          if (from < 2) {
            await m.addColumn(tracks, tracks.source);
            await m.addColumn(tracks, tracks.originPath);
            await m.addColumn(tracks, tracks.originSize);
            await m.addColumn(tracks, tracks.originMtimeSec);
          }
          // v2 -> v3：收藏、播放次数、最后播放时间，以及断点续播表。
          if (from < 3) {
            await m.addColumn(tracks, tracks.favorite);
            await m.addColumn(tracks, tracks.favoriteAt);
            await m.addColumn(tracks, tracks.playCount);
            await m.addColumn(tracks, tracks.lastPlayedAt);
            await m.createTable(playerSessions);
            await customStatement(
                'CREATE INDEX IF NOT EXISTS idx_tracks_last_played '
                'ON tracks(last_played_at)');
          }
          // v3 -> v4：封面缓存状态、封面主色，以及键值偏好表。
          if (from < 4) {
            await m.addColumn(tracks, tracks.coverState);
            await m.addColumn(tracks, tracks.accent);
            await m.createTable(prefs);
          }
          // v4 -> v5：音乐源插件表（MusicFree 协议）。
          if (from < 5) {
            await m.createTable(plugins);
          }
        },
        onCreate: (Migrator m) async {
          await m.createAll();
          // 列表默认按「未丢失 + 排序」查询，把三列常用过滤/排序列建上索引。
          await customStatement(
              'CREATE INDEX IF NOT EXISTS idx_tracks_artist ON tracks(artist)');
          await customStatement(
              'CREATE INDEX IF NOT EXISTS idx_tracks_album ON tracks(album)');
          await customStatement(
              'CREATE INDEX IF NOT EXISTS idx_tracks_added ON tracks(added_at)');
          await customStatement(
              'CREATE INDEX IF NOT EXISTS idx_tracks_folder ON tracks(folder)');
          await customStatement(
              'CREATE INDEX IF NOT EXISTS idx_tracks_last_played '
              'ON tracks(last_played_at)');
        },
      );

  // ---------------------------------------------------------------- 写入

  /// 批量插入/更新。冲突按主键（路径）覆盖，但 **addedAt 由调用方带原值**，
  /// 保证重复扫描不会把「最近添加」全刷成今天。
  Future<void> upsertTracks(List<TracksCompanion> rows) {
    if (rows.isEmpty) return Future<void>.value();
    return batch((Batch b) {
      b.insertAll(tracks, rows, mode: InsertMode.insertOrReplace);
    });
  }

  // ---------------------------------------------------------------- 偏好

  Future<String?> readPref(String key) async {
    final PrefRow? row = await (select(prefs)
          ..where((Prefs p) => p.key.equals(key))
          ..limit(1))
        .getSingleOrNull();
    return row?.value;
  }

  Future<void> writePref(String key, String value) => into(prefs).insertOnConflictUpdate(
        PrefRow(key: key, value: value),
      );

  // ---------------------------------------------------------------- 插件

  /// 安装 / 更新一个插件（按 name 主键 upsert）。
  Future<void> upsertPlugin({
    required String name,
    required String version,
    required String url,
    required String localPath,
    bool enabled = true,
  }) {
    return into(plugins).insertOnConflictUpdate(
      PluginRow(
        name: name,
        version: version,
        url: url,
        localPath: localPath,
        enabled: enabled,
        installedAt: DateTime.now(),
      ),
    );
  }

  Future<void> deletePlugin(String name) async {
    await (delete(plugins)..where((Plugins p) => p.name.equals(name))).go();
  }

  Future<void> setPluginEnabled(String name, bool enabled) async {
    await (update(plugins)..where((Plugins p) => p.name.equals(name))).write(
      PluginsCompanion(enabled: Value<bool>(enabled)),
    );
  }

  Stream<List<PluginRow>> watchPlugins() => select(plugins).watch();

  Future<List<PluginRow>> allPlugins() => select(plugins).get();

  Future<PluginRow?> pluginByName(String name) async {
    return (select(plugins)..where((Plugins p) => p.name.equals(name)))
        .getSingleOrNull();
  }

  // ---------------------------------------------------------------- 封面缓存

  /// 记下「这首歌查过封面了」以及主色，避免每次进页面都重解析音频文件。
  Future<void> saveCoverInfo(
    String path, {
    required bool hasCover,
    int? accent,
  }) async {
    await (update(tracks)..where((Tracks t) => t.path.equals(path))).write(
      TracksCompanion(
        coverState: Value<int>(hasCover ? 2 : 1),
        accent: accent == null ? const Value<int?>.absent() : Value<int?>(accent),
      ),
    );
  }

  /// 全部曲目的轻量索引，供扫描器判断「哪些文件没变、可以跳过解析」。
  Future<List<TrackRow>> allTracks() => select(tracks).get();

  /// 取某个根目录下已有记录的 `路径 -> 首次入库时间`，供扫描时保留 addedAt。
  Future<Map<String, DateTime>> addedAtUnder(String root) async {
    final String prefix = pathPrefix(root);
    final List<TrackRow> rows = await (select(tracks)
          ..where((Tracks t) => t.path.like('$prefix%')))
        .get();
    return <String, DateTime>{
      for (final TrackRow r in rows) r.path: r.addedAt,
    };
  }

  /// 把已消失的文件标记为 missing（不删记录）。
  /// 物理删除记录。只用于清理「解密缓存产物」这类纯派生数据，
  /// 普通曲目（文件被删）保留 missing 记录，不删。
  Future<int> deleteTracks(List<String> paths) async {
    if (paths.isEmpty) return 0;
    int affected = 0;
    for (int i = 0; i < paths.length; i += 400) {
      final List<String> chunk = paths.sublist(
        i,
        i + 400 > paths.length ? paths.length : i + 400,
      );
      affected +=
          await (delete(tracks)..where((Tracks t) => t.path.isIn(chunk))).go();
    }
    return affected;
  }

  /// 把「这次确实见到了」的记录恢复成未丢失（之前可能被标过 missing）。
  Future<int> clearMissing(List<String> paths) async {
    if (paths.isEmpty) return 0;
    int affected = 0;
    for (int i = 0; i < paths.length; i += 400) {
      final List<String> chunk = paths.sublist(
        i,
        i + 400 > paths.length ? paths.length : i + 400,
      );
      affected += await (update(tracks)
            ..where((Tracks t) => t.path.isIn(chunk) & t.missing.equals(true)))
          .write(const TracksCompanion(
            missing: Value<bool>(false),
            addedAt: Value<DateTime>.absent(),
          ));
    }
    return affected;
  }

  Future<int> markMissing(List<String> paths) async {
    if (paths.isEmpty) return 0;
    int affected = 0;
    // SQLite 的变量上限是 999，分批走。
    for (int i = 0; i < paths.length; i += 400) {
      final List<String> chunk = paths.sublist(
        i,
        i + 400 > paths.length ? paths.length : i + 400,
      );
      affected += await (update(tracks)
            ..where((Tracks t) => t.path.isIn(chunk)))
          .write(const TracksCompanion(
            missing: Value<bool>(true),
            addedAt: Value<DateTime>.absent(),
          ));
    }
    return affected;
  }

  Future<void> addFolder(String path, String name) async {
    await into(musicFolders).insert(
      MusicFoldersCompanion.insert(
        path: path,
        name: Value<String>(name),
        addedAt: DateTime.now(),
      ),
      mode: InsertMode.insertOrReplace,
    );
  }

  Future<void> touchFolder(String path) async {
    await (update(musicFolders)..where((MusicFolders f) => f.path.equals(path)))
        .write(MusicFoldersCompanion(lastScanAt: Value<DateTime>(DateTime.now())));
  }

  /// 移除目录时连带删掉该目录下的全部曲目记录（文件本身不动）。
  Future<int> removeFolder(String path) async {
    final String prefix = pathPrefix(path);
    final int removed = await (delete(tracks)
          ..where((Tracks t) => t.path.like('$prefix%')))
        .go();
    await (delete(musicFolders)..where((MusicFolders f) => f.path.equals(path)))
        .go();
    return removed;
  }

  // ---------------------------------------------------------------- 读取

  Stream<List<TrackRow>> watchTracks({
    String query = '',
    TrackSort sort = TrackSort.titleAsc,
    LibraryFilter filter = LibraryFilter.all,
    int limit = 5000,
  }) {
    final SimpleSelectStatement<$TracksTable, TrackRow> stmt = select(tracks);
    stmt.where((Tracks t) => t.missing.equals(false));
    final String q = query.trim().toLowerCase();
    if (q.isNotEmpty) {
      stmt.where((Tracks t) => t.searchKey.contains(q));
    }

    if (filter == LibraryFilter.favorites) {
      stmt.where((Tracks t) => t.favorite.equals(true));
    } else if (filter == LibraryFilter.recent) {
      // 「最近播放」只看听过的，顺序固定按最后播放时间，用户选的排序在这里没意义。
      stmt.where((Tracks t) => t.lastPlayedAt.isNotNull());
      stmt.orderBy(<OrderingTerm Function($TracksTable)>[
        ($TracksTable t) => OrderingTerm(
              expression: t.lastPlayedAt,
              mode: OrderingMode.desc,
            ),
      ]);
      stmt.limit(limit);
      return stmt.watch();
    }

    switch (sort) {
      case TrackSort.titleAsc:
        stmt.orderBy(<OrderingTerm Function($TracksTable)>[
          ($TracksTable t) => OrderingTerm(
                expression: t.title.collate(Collate.noCase),
                mode: OrderingMode.asc,
              ),
          ($TracksTable t) => OrderingTerm(expression: t.artist),
        ]);
      case TrackSort.artistAsc:
        stmt.orderBy(<OrderingTerm Function($TracksTable)>[
          ($TracksTable t) => OrderingTerm(
                expression: t.artist.collate(Collate.noCase),
                mode: OrderingMode.asc,
              ),
          ($TracksTable t) => OrderingTerm(expression: t.album),
          ($TracksTable t) => OrderingTerm(expression: t.trackNumber),
        ]);
      case TrackSort.albumAsc:
        stmt.orderBy(<OrderingTerm Function($TracksTable)>[
          ($TracksTable t) => OrderingTerm(
                expression: t.album.collate(Collate.noCase),
                mode: OrderingMode.asc,
              ),
          ($TracksTable t) => OrderingTerm(expression: t.discNumber),
          ($TracksTable t) => OrderingTerm(expression: t.trackNumber),
        ]);
      case TrackSort.durationDesc:
        stmt.orderBy(<OrderingTerm Function($TracksTable)>[
          ($TracksTable t) => OrderingTerm(
                expression: t.durationMs,
                mode: OrderingMode.desc,
              ),
        ]);
      case TrackSort.addedDesc:
        stmt.orderBy(<OrderingTerm Function($TracksTable)>[
          ($TracksTable t) => OrderingTerm(
                expression: t.addedAt,
                mode: OrderingMode.desc,
              ),
        ]);
    }
    stmt.limit(limit);
    return stmt.watch();
  }

  Stream<LibraryStats> watchStats() {
    final Expression<int> cnt = tracks.path.count();
    final Expression<int> total = tracks.durationMs.sum();
    final JoinedSelectStatement<HasResultSet, dynamic> query = selectOnly(tracks)
      ..addColumns(<Expression<Object>>[cnt, total])
      ..where(tracks.missing.equals(false));
    return query.watchSingle().map((TypedResult row) {
      return LibraryStats(
        trackCount: row.read(cnt) ?? 0,
        totalDurationMs: row.read(total) ?? 0,
      );
    });
  }

  Stream<List<FolderRow>> watchFolders() {
    return (select(musicFolders)
          ..orderBy(<OrderingTerm Function($MusicFoldersTable)>[
            ($MusicFoldersTable f) => OrderingTerm(expression: f.addedAt),
          ]))
        .watch();
  }

  Future<List<TrackRow>> tracksUnder(String root) async {
    final String prefix = pathPrefix(root);
    return (select(tracks)..where((Tracks t) => t.path.like('$prefix%'))).get();
  }

  // ------------------------------------------------------------ 用户数据（M2）

  /// 收藏的曲目路径集合。列表页每行都要判断，用 Set 比逐行查快得多。
  Stream<Set<String>> watchFavoritePaths() {
    final JoinedSelectStatement<HasResultSet, dynamic> query =
        selectOnly(tracks)
          ..addColumns(<Expression<Object>>[tracks.path])
          ..where(tracks.favorite.equals(true));
    return query.watch().map((List<TypedResult> rows) => <String>{
          for (final TypedResult r in rows) r.read(tracks.path)!,
        });
  }

  Future<void> setFavorite(String path, bool value) async {
    await (update(tracks)..where((Tracks t) => t.path.equals(path))).write(
      TracksCompanion(
        favorite: Value<bool>(value),
        favoriteAt: Value<DateTime?>(value ? DateTime.now() : null),
      ),
    );
  }

  /// 记一次播放：次数 +1，最后播放时间刷成现在。
  ///
  /// `play_count + 1` 用 SQL 表达式写，避免「读-改-写」在后台播放和 UI 同时更新时丢计数。
  Future<void> recordPlay(String path) async {
    await customUpdate(
      'UPDATE tracks SET play_count = play_count + 1, last_played_at = ? '
      'WHERE path = ?',
      variables: <Variable<Object>>[
        Variable<int>(DateTime.now().millisecondsSinceEpoch ~/ 1000),
        Variable<String>(path),
      ],
      updates: <ResultSetImplementation<dynamic, dynamic>>{tracks},
    );
  }

  /// 按给定顺序取曲目（断点续播还原队列用）。返回的 Map 由调用方按原顺序重排。
  Future<Map<String, TrackRow>> tracksByPaths(List<String> paths) async {
    if (paths.isEmpty) return <String, TrackRow>{};
    final List<TrackRow> rows = <TrackRow>[];
    for (int i = 0; i < paths.length; i += 400) {
      final List<String> chunk = paths.sublist(
        i,
        i + 400 > paths.length ? paths.length : i + 400,
      );
      rows.addAll(
        await (select(tracks)..where((Tracks t) => t.path.isIn(chunk))).get(),
      );
    }
    return <String, TrackRow>{for (final TrackRow r in rows) r.path: r};
  }

  Future<PlayerSessionRow?> loadSession() async {
    return (select(playerSessions)..where((PlayerSessions s) => s.id.equals(1)))
        .getSingleOrNull();
  }

  Future<void> saveSession(String payload) async {
    await into(playerSessions).insert(
      PlayerSessionsCompanion.insert(
        id: const Value<int>(1),
        payload: Value<String>(payload),
        updatedAt: DateTime.now(),
      ),
      mode: InsertMode.insertOrReplace,
    );
  }

  Future<void> clearSession() async {
    await (delete(playerSessions)..where((PlayerSessions s) => s.id.equals(1)))
        .go();
  }
}
