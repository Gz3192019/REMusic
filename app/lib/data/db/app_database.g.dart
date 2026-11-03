// GENERATED CODE - DO NOT MODIFY BY HAND

part of 'app_database.dart';

// ignore_for_file: type=lint
class $TracksTable extends Tracks with TableInfo<$TracksTable, TrackRow> {
  @override
  final GeneratedDatabase attachedDatabase;
  final String? _alias;
  $TracksTable(this.attachedDatabase, [this._alias]);
  static const VerificationMeta _pathMeta = const VerificationMeta('path');
  @override
  late final GeneratedColumn<String> path = GeneratedColumn<String>(
      'path', aliasedName, false,
      type: DriftSqlType.string, requiredDuringInsert: true);
  static const VerificationMeta _titleMeta = const VerificationMeta('title');
  @override
  late final GeneratedColumn<String> title = GeneratedColumn<String>(
      'title', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _artistMeta = const VerificationMeta('artist');
  @override
  late final GeneratedColumn<String> artist = GeneratedColumn<String>(
      'artist', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _albumMeta = const VerificationMeta('album');
  @override
  late final GeneratedColumn<String> album = GeneratedColumn<String>(
      'album', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _albumArtistMeta =
      const VerificationMeta('albumArtist');
  @override
  late final GeneratedColumn<String> albumArtist = GeneratedColumn<String>(
      'album_artist', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _genreMeta = const VerificationMeta('genre');
  @override
  late final GeneratedColumn<String> genre = GeneratedColumn<String>(
      'genre', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _trackNumberMeta =
      const VerificationMeta('trackNumber');
  @override
  late final GeneratedColumn<int> trackNumber = GeneratedColumn<int>(
      'track_number', aliasedName, true,
      type: DriftSqlType.int, requiredDuringInsert: false);
  static const VerificationMeta _discNumberMeta =
      const VerificationMeta('discNumber');
  @override
  late final GeneratedColumn<int> discNumber = GeneratedColumn<int>(
      'disc_number', aliasedName, true,
      type: DriftSqlType.int, requiredDuringInsert: false);
  static const VerificationMeta _yearMeta = const VerificationMeta('year');
  @override
  late final GeneratedColumn<int> year = GeneratedColumn<int>(
      'year', aliasedName, true,
      type: DriftSqlType.int, requiredDuringInsert: false);
  static const VerificationMeta _durationMsMeta =
      const VerificationMeta('durationMs');
  @override
  late final GeneratedColumn<int> durationMs = GeneratedColumn<int>(
      'duration_ms', aliasedName, false,
      type: DriftSqlType.int,
      requiredDuringInsert: false,
      defaultValue: const Constant(0));
  static const VerificationMeta _bitrateMeta =
      const VerificationMeta('bitrate');
  @override
  late final GeneratedColumn<int> bitrate = GeneratedColumn<int>(
      'bitrate', aliasedName, true,
      type: DriftSqlType.int, requiredDuringInsert: false);
  static const VerificationMeta _sampleRateMeta =
      const VerificationMeta('sampleRate');
  @override
  late final GeneratedColumn<int> sampleRate = GeneratedColumn<int>(
      'sample_rate', aliasedName, true,
      type: DriftSqlType.int, requiredDuringInsert: false);
  static const VerificationMeta _sizeBytesMeta =
      const VerificationMeta('sizeBytes');
  @override
  late final GeneratedColumn<int> sizeBytes = GeneratedColumn<int>(
      'size_bytes', aliasedName, false,
      type: DriftSqlType.int,
      requiredDuringInsert: false,
      defaultValue: const Constant(0));
  static const VerificationMeta _codecMeta = const VerificationMeta('codec');
  @override
  late final GeneratedColumn<String> codec = GeneratedColumn<String>(
      'codec', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _folderMeta = const VerificationMeta('folder');
  @override
  late final GeneratedColumn<String> folder = GeneratedColumn<String>(
      'folder', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _searchKeyMeta =
      const VerificationMeta('searchKey');
  @override
  late final GeneratedColumn<String> searchKey = GeneratedColumn<String>(
      'search_key', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _missingMeta =
      const VerificationMeta('missing');
  @override
  late final GeneratedColumn<bool> missing = GeneratedColumn<bool>(
      'missing', aliasedName, false,
      type: DriftSqlType.bool,
      requiredDuringInsert: false,
      defaultConstraints:
          GeneratedColumn.constraintIsAlways('CHECK ("missing" IN (0, 1))'),
      defaultValue: const Constant(false));
  static const VerificationMeta _fileModifiedAtMeta =
      const VerificationMeta('fileModifiedAt');
  @override
  late final GeneratedColumn<DateTime> fileModifiedAt =
      GeneratedColumn<DateTime>('file_modified_at', aliasedName, true,
          type: DriftSqlType.dateTime, requiredDuringInsert: false);
  static const VerificationMeta _addedAtMeta =
      const VerificationMeta('addedAt');
  @override
  late final GeneratedColumn<DateTime> addedAt = GeneratedColumn<DateTime>(
      'added_at', aliasedName, false,
      type: DriftSqlType.dateTime, requiredDuringInsert: true);
  static const VerificationMeta _sourceMeta = const VerificationMeta('source');
  @override
  late final GeneratedColumn<String> source = GeneratedColumn<String>(
      'source', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant('local'));
  static const VerificationMeta _originPathMeta =
      const VerificationMeta('originPath');
  @override
  late final GeneratedColumn<String> originPath = GeneratedColumn<String>(
      'origin_path', aliasedName, true,
      type: DriftSqlType.string, requiredDuringInsert: false);
  static const VerificationMeta _originSizeMeta =
      const VerificationMeta('originSize');
  @override
  late final GeneratedColumn<int> originSize = GeneratedColumn<int>(
      'origin_size', aliasedName, true,
      type: DriftSqlType.int, requiredDuringInsert: false);
  static const VerificationMeta _originMtimeSecMeta =
      const VerificationMeta('originMtimeSec');
  @override
  late final GeneratedColumn<int> originMtimeSec = GeneratedColumn<int>(
      'origin_mtime_sec', aliasedName, true,
      type: DriftSqlType.int, requiredDuringInsert: false);
  static const VerificationMeta _favoriteMeta =
      const VerificationMeta('favorite');
  @override
  late final GeneratedColumn<bool> favorite = GeneratedColumn<bool>(
      'favorite', aliasedName, false,
      type: DriftSqlType.bool,
      requiredDuringInsert: false,
      defaultConstraints:
          GeneratedColumn.constraintIsAlways('CHECK ("favorite" IN (0, 1))'),
      defaultValue: const Constant(false));
  static const VerificationMeta _favoriteAtMeta =
      const VerificationMeta('favoriteAt');
  @override
  late final GeneratedColumn<DateTime> favoriteAt = GeneratedColumn<DateTime>(
      'favorite_at', aliasedName, true,
      type: DriftSqlType.dateTime, requiredDuringInsert: false);
  static const VerificationMeta _playCountMeta =
      const VerificationMeta('playCount');
  @override
  late final GeneratedColumn<int> playCount = GeneratedColumn<int>(
      'play_count', aliasedName, false,
      type: DriftSqlType.int,
      requiredDuringInsert: false,
      defaultValue: const Constant(0));
  static const VerificationMeta _lastPlayedAtMeta =
      const VerificationMeta('lastPlayedAt');
  @override
  late final GeneratedColumn<DateTime> lastPlayedAt = GeneratedColumn<DateTime>(
      'last_played_at', aliasedName, true,
      type: DriftSqlType.dateTime, requiredDuringInsert: false);
  static const VerificationMeta _coverStateMeta =
      const VerificationMeta('coverState');
  @override
  late final GeneratedColumn<int> coverState = GeneratedColumn<int>(
      'cover_state', aliasedName, false,
      type: DriftSqlType.int,
      requiredDuringInsert: false,
      defaultValue: const Constant(0));
  static const VerificationMeta _accentMeta = const VerificationMeta('accent');
  @override
  late final GeneratedColumn<int> accent = GeneratedColumn<int>(
      'accent', aliasedName, true,
      type: DriftSqlType.int, requiredDuringInsert: false);
  @override
  List<GeneratedColumn> get $columns => [
        path,
        title,
        artist,
        album,
        albumArtist,
        genre,
        trackNumber,
        discNumber,
        year,
        durationMs,
        bitrate,
        sampleRate,
        sizeBytes,
        codec,
        folder,
        searchKey,
        missing,
        fileModifiedAt,
        addedAt,
        source,
        originPath,
        originSize,
        originMtimeSec,
        favorite,
        favoriteAt,
        playCount,
        lastPlayedAt,
        coverState,
        accent
      ];
  @override
  String get aliasedName => _alias ?? actualTableName;
  @override
  String get actualTableName => $name;
  static const String $name = 'tracks';
  @override
  VerificationContext validateIntegrity(Insertable<TrackRow> instance,
      {bool isInserting = false}) {
    final context = VerificationContext();
    final data = instance.toColumns(true);
    if (data.containsKey('path')) {
      context.handle(
          _pathMeta, path.isAcceptableOrUnknown(data['path']!, _pathMeta));
    } else if (isInserting) {
      context.missing(_pathMeta);
    }
    if (data.containsKey('title')) {
      context.handle(
          _titleMeta, title.isAcceptableOrUnknown(data['title']!, _titleMeta));
    }
    if (data.containsKey('artist')) {
      context.handle(_artistMeta,
          artist.isAcceptableOrUnknown(data['artist']!, _artistMeta));
    }
    if (data.containsKey('album')) {
      context.handle(
          _albumMeta, album.isAcceptableOrUnknown(data['album']!, _albumMeta));
    }
    if (data.containsKey('album_artist')) {
      context.handle(
          _albumArtistMeta,
          albumArtist.isAcceptableOrUnknown(
              data['album_artist']!, _albumArtistMeta));
    }
    if (data.containsKey('genre')) {
      context.handle(
          _genreMeta, genre.isAcceptableOrUnknown(data['genre']!, _genreMeta));
    }
    if (data.containsKey('track_number')) {
      context.handle(
          _trackNumberMeta,
          trackNumber.isAcceptableOrUnknown(
              data['track_number']!, _trackNumberMeta));
    }
    if (data.containsKey('disc_number')) {
      context.handle(
          _discNumberMeta,
          discNumber.isAcceptableOrUnknown(
              data['disc_number']!, _discNumberMeta));
    }
    if (data.containsKey('year')) {
      context.handle(
          _yearMeta, year.isAcceptableOrUnknown(data['year']!, _yearMeta));
    }
    if (data.containsKey('duration_ms')) {
      context.handle(
          _durationMsMeta,
          durationMs.isAcceptableOrUnknown(
              data['duration_ms']!, _durationMsMeta));
    }
    if (data.containsKey('bitrate')) {
      context.handle(_bitrateMeta,
          bitrate.isAcceptableOrUnknown(data['bitrate']!, _bitrateMeta));
    }
    if (data.containsKey('sample_rate')) {
      context.handle(
          _sampleRateMeta,
          sampleRate.isAcceptableOrUnknown(
              data['sample_rate']!, _sampleRateMeta));
    }
    if (data.containsKey('size_bytes')) {
      context.handle(_sizeBytesMeta,
          sizeBytes.isAcceptableOrUnknown(data['size_bytes']!, _sizeBytesMeta));
    }
    if (data.containsKey('codec')) {
      context.handle(
          _codecMeta, codec.isAcceptableOrUnknown(data['codec']!, _codecMeta));
    }
    if (data.containsKey('folder')) {
      context.handle(_folderMeta,
          folder.isAcceptableOrUnknown(data['folder']!, _folderMeta));
    }
    if (data.containsKey('search_key')) {
      context.handle(_searchKeyMeta,
          searchKey.isAcceptableOrUnknown(data['search_key']!, _searchKeyMeta));
    }
    if (data.containsKey('missing')) {
      context.handle(_missingMeta,
          missing.isAcceptableOrUnknown(data['missing']!, _missingMeta));
    }
    if (data.containsKey('file_modified_at')) {
      context.handle(
          _fileModifiedAtMeta,
          fileModifiedAt.isAcceptableOrUnknown(
              data['file_modified_at']!, _fileModifiedAtMeta));
    }
    if (data.containsKey('added_at')) {
      context.handle(_addedAtMeta,
          addedAt.isAcceptableOrUnknown(data['added_at']!, _addedAtMeta));
    } else if (isInserting) {
      context.missing(_addedAtMeta);
    }
    if (data.containsKey('source')) {
      context.handle(_sourceMeta,
          source.isAcceptableOrUnknown(data['source']!, _sourceMeta));
    }
    if (data.containsKey('origin_path')) {
      context.handle(
          _originPathMeta,
          originPath.isAcceptableOrUnknown(
              data['origin_path']!, _originPathMeta));
    }
    if (data.containsKey('origin_size')) {
      context.handle(
          _originSizeMeta,
          originSize.isAcceptableOrUnknown(
              data['origin_size']!, _originSizeMeta));
    }
    if (data.containsKey('origin_mtime_sec')) {
      context.handle(
          _originMtimeSecMeta,
          originMtimeSec.isAcceptableOrUnknown(
              data['origin_mtime_sec']!, _originMtimeSecMeta));
    }
    if (data.containsKey('favorite')) {
      context.handle(_favoriteMeta,
          favorite.isAcceptableOrUnknown(data['favorite']!, _favoriteMeta));
    }
    if (data.containsKey('favorite_at')) {
      context.handle(
          _favoriteAtMeta,
          favoriteAt.isAcceptableOrUnknown(
              data['favorite_at']!, _favoriteAtMeta));
    }
    if (data.containsKey('play_count')) {
      context.handle(_playCountMeta,
          playCount.isAcceptableOrUnknown(data['play_count']!, _playCountMeta));
    }
    if (data.containsKey('last_played_at')) {
      context.handle(
          _lastPlayedAtMeta,
          lastPlayedAt.isAcceptableOrUnknown(
              data['last_played_at']!, _lastPlayedAtMeta));
    }
    if (data.containsKey('cover_state')) {
      context.handle(
          _coverStateMeta,
          coverState.isAcceptableOrUnknown(
              data['cover_state']!, _coverStateMeta));
    }
    if (data.containsKey('accent')) {
      context.handle(_accentMeta,
          accent.isAcceptableOrUnknown(data['accent']!, _accentMeta));
    }
    return context;
  }

  @override
  Set<GeneratedColumn> get $primaryKey => {path};
  @override
  TrackRow map(Map<String, dynamic> data, {String? tablePrefix}) {
    final effectivePrefix = tablePrefix != null ? '$tablePrefix.' : '';
    return TrackRow(
      path: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}path'])!,
      title: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}title'])!,
      artist: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}artist'])!,
      album: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}album'])!,
      albumArtist: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}album_artist'])!,
      genre: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}genre'])!,
      trackNumber: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}track_number']),
      discNumber: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}disc_number']),
      year: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}year']),
      durationMs: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}duration_ms'])!,
      bitrate: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}bitrate']),
      sampleRate: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}sample_rate']),
      sizeBytes: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}size_bytes'])!,
      codec: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}codec'])!,
      folder: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}folder'])!,
      searchKey: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}search_key'])!,
      missing: attachedDatabase.typeMapping
          .read(DriftSqlType.bool, data['${effectivePrefix}missing'])!,
      fileModifiedAt: attachedDatabase.typeMapping.read(
          DriftSqlType.dateTime, data['${effectivePrefix}file_modified_at']),
      addedAt: attachedDatabase.typeMapping
          .read(DriftSqlType.dateTime, data['${effectivePrefix}added_at'])!,
      source: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}source'])!,
      originPath: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}origin_path']),
      originSize: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}origin_size']),
      originMtimeSec: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}origin_mtime_sec']),
      favorite: attachedDatabase.typeMapping
          .read(DriftSqlType.bool, data['${effectivePrefix}favorite'])!,
      favoriteAt: attachedDatabase.typeMapping
          .read(DriftSqlType.dateTime, data['${effectivePrefix}favorite_at']),
      playCount: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}play_count'])!,
      lastPlayedAt: attachedDatabase.typeMapping.read(
          DriftSqlType.dateTime, data['${effectivePrefix}last_played_at']),
      coverState: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}cover_state'])!,
      accent: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}accent']),
    );
  }

  @override
  $TracksTable createAlias(String alias) {
    return $TracksTable(attachedDatabase, alias);
  }
}

class TrackRow extends DataClass implements Insertable<TrackRow> {
  final String path;
  final String title;
  final String artist;
  final String album;
  final String albumArtist;
  final String genre;
  final int? trackNumber;
  final int? discNumber;
  final int? year;
  final int durationMs;
  final int? bitrate;
  final int? sampleRate;
  final int sizeBytes;

  /// 小写扩展名，如 `flac`。同时用于展示与「能否播放」判断。
  final String codec;

  /// 文件所在目录，用于按文件夹浏览 / 删除某个目录的曲目。
  final String folder;

  /// 搜索用的小写拼接串：标题 + 艺术家 + 专辑 + 原始文件名。
  /// 单列 LIKE 比三列 OR 快，也不必依赖 FTS5。
  final String searchKey;

  /// 扫描时文件已不存在。不删除记录，保留播放次数等将来数据。
  final bool missing;
  final DateTime? fileModifiedAt;

  /// 首次入库时间，后续重复扫描不覆盖 —— 用于「最近添加」排序。
  final DateTime addedAt;

  /// 曲目来源：`local`（可直接播放的文件）或 `unlocked`（从加密文件解出来的副本）。
  final String source;

  /// 加密文件的原始路径。`source == 'unlocked'` 时才有值，
  /// 用来判断「原文件没变就不用重新解」以及给用户看「这首歌是哪来的」。
  final String? originPath;

  /// 原文件大小与修改时间（**秒**）。drift 默认按秒存 DateTime，
  /// 单独存一份毫秒级的原始值反而更容易对不上，这里统一用秒比较。
  final int? originSize;
  final int? originMtimeSec;
  final bool favorite;
  final DateTime? favoriteAt;
  final int playCount;
  final DateTime? lastPlayedAt;
  final int coverState;

  /// 封面量化出的主色，ARGB int。`null` 表示还没算过。
  final int? accent;
  const TrackRow(
      {required this.path,
      required this.title,
      required this.artist,
      required this.album,
      required this.albumArtist,
      required this.genre,
      this.trackNumber,
      this.discNumber,
      this.year,
      required this.durationMs,
      this.bitrate,
      this.sampleRate,
      required this.sizeBytes,
      required this.codec,
      required this.folder,
      required this.searchKey,
      required this.missing,
      this.fileModifiedAt,
      required this.addedAt,
      required this.source,
      this.originPath,
      this.originSize,
      this.originMtimeSec,
      required this.favorite,
      this.favoriteAt,
      required this.playCount,
      this.lastPlayedAt,
      required this.coverState,
      this.accent});
  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    map['path'] = Variable<String>(path);
    map['title'] = Variable<String>(title);
    map['artist'] = Variable<String>(artist);
    map['album'] = Variable<String>(album);
    map['album_artist'] = Variable<String>(albumArtist);
    map['genre'] = Variable<String>(genre);
    if (!nullToAbsent || trackNumber != null) {
      map['track_number'] = Variable<int>(trackNumber);
    }
    if (!nullToAbsent || discNumber != null) {
      map['disc_number'] = Variable<int>(discNumber);
    }
    if (!nullToAbsent || year != null) {
      map['year'] = Variable<int>(year);
    }
    map['duration_ms'] = Variable<int>(durationMs);
    if (!nullToAbsent || bitrate != null) {
      map['bitrate'] = Variable<int>(bitrate);
    }
    if (!nullToAbsent || sampleRate != null) {
      map['sample_rate'] = Variable<int>(sampleRate);
    }
    map['size_bytes'] = Variable<int>(sizeBytes);
    map['codec'] = Variable<String>(codec);
    map['folder'] = Variable<String>(folder);
    map['search_key'] = Variable<String>(searchKey);
    map['missing'] = Variable<bool>(missing);
    if (!nullToAbsent || fileModifiedAt != null) {
      map['file_modified_at'] = Variable<DateTime>(fileModifiedAt);
    }
    map['added_at'] = Variable<DateTime>(addedAt);
    map['source'] = Variable<String>(source);
    if (!nullToAbsent || originPath != null) {
      map['origin_path'] = Variable<String>(originPath);
    }
    if (!nullToAbsent || originSize != null) {
      map['origin_size'] = Variable<int>(originSize);
    }
    if (!nullToAbsent || originMtimeSec != null) {
      map['origin_mtime_sec'] = Variable<int>(originMtimeSec);
    }
    map['favorite'] = Variable<bool>(favorite);
    if (!nullToAbsent || favoriteAt != null) {
      map['favorite_at'] = Variable<DateTime>(favoriteAt);
    }
    map['play_count'] = Variable<int>(playCount);
    if (!nullToAbsent || lastPlayedAt != null) {
      map['last_played_at'] = Variable<DateTime>(lastPlayedAt);
    }
    map['cover_state'] = Variable<int>(coverState);
    if (!nullToAbsent || accent != null) {
      map['accent'] = Variable<int>(accent);
    }
    return map;
  }

  TracksCompanion toCompanion(bool nullToAbsent) {
    return TracksCompanion(
      path: Value(path),
      title: Value(title),
      artist: Value(artist),
      album: Value(album),
      albumArtist: Value(albumArtist),
      genre: Value(genre),
      trackNumber: trackNumber == null && nullToAbsent
          ? const Value.absent()
          : Value(trackNumber),
      discNumber: discNumber == null && nullToAbsent
          ? const Value.absent()
          : Value(discNumber),
      year: year == null && nullToAbsent ? const Value.absent() : Value(year),
      durationMs: Value(durationMs),
      bitrate: bitrate == null && nullToAbsent
          ? const Value.absent()
          : Value(bitrate),
      sampleRate: sampleRate == null && nullToAbsent
          ? const Value.absent()
          : Value(sampleRate),
      sizeBytes: Value(sizeBytes),
      codec: Value(codec),
      folder: Value(folder),
      searchKey: Value(searchKey),
      missing: Value(missing),
      fileModifiedAt: fileModifiedAt == null && nullToAbsent
          ? const Value.absent()
          : Value(fileModifiedAt),
      addedAt: Value(addedAt),
      source: Value(source),
      originPath: originPath == null && nullToAbsent
          ? const Value.absent()
          : Value(originPath),
      originSize: originSize == null && nullToAbsent
          ? const Value.absent()
          : Value(originSize),
      originMtimeSec: originMtimeSec == null && nullToAbsent
          ? const Value.absent()
          : Value(originMtimeSec),
      favorite: Value(favorite),
      favoriteAt: favoriteAt == null && nullToAbsent
          ? const Value.absent()
          : Value(favoriteAt),
      playCount: Value(playCount),
      lastPlayedAt: lastPlayedAt == null && nullToAbsent
          ? const Value.absent()
          : Value(lastPlayedAt),
      coverState: Value(coverState),
      accent:
          accent == null && nullToAbsent ? const Value.absent() : Value(accent),
    );
  }

  factory TrackRow.fromJson(Map<String, dynamic> json,
      {ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return TrackRow(
      path: serializer.fromJson<String>(json['path']),
      title: serializer.fromJson<String>(json['title']),
      artist: serializer.fromJson<String>(json['artist']),
      album: serializer.fromJson<String>(json['album']),
      albumArtist: serializer.fromJson<String>(json['albumArtist']),
      genre: serializer.fromJson<String>(json['genre']),
      trackNumber: serializer.fromJson<int?>(json['trackNumber']),
      discNumber: serializer.fromJson<int?>(json['discNumber']),
      year: serializer.fromJson<int?>(json['year']),
      durationMs: serializer.fromJson<int>(json['durationMs']),
      bitrate: serializer.fromJson<int?>(json['bitrate']),
      sampleRate: serializer.fromJson<int?>(json['sampleRate']),
      sizeBytes: serializer.fromJson<int>(json['sizeBytes']),
      codec: serializer.fromJson<String>(json['codec']),
      folder: serializer.fromJson<String>(json['folder']),
      searchKey: serializer.fromJson<String>(json['searchKey']),
      missing: serializer.fromJson<bool>(json['missing']),
      fileModifiedAt: serializer.fromJson<DateTime?>(json['fileModifiedAt']),
      addedAt: serializer.fromJson<DateTime>(json['addedAt']),
      source: serializer.fromJson<String>(json['source']),
      originPath: serializer.fromJson<String?>(json['originPath']),
      originSize: serializer.fromJson<int?>(json['originSize']),
      originMtimeSec: serializer.fromJson<int?>(json['originMtimeSec']),
      favorite: serializer.fromJson<bool>(json['favorite']),
      favoriteAt: serializer.fromJson<DateTime?>(json['favoriteAt']),
      playCount: serializer.fromJson<int>(json['playCount']),
      lastPlayedAt: serializer.fromJson<DateTime?>(json['lastPlayedAt']),
      coverState: serializer.fromJson<int>(json['coverState']),
      accent: serializer.fromJson<int?>(json['accent']),
    );
  }
  @override
  Map<String, dynamic> toJson({ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return <String, dynamic>{
      'path': serializer.toJson<String>(path),
      'title': serializer.toJson<String>(title),
      'artist': serializer.toJson<String>(artist),
      'album': serializer.toJson<String>(album),
      'albumArtist': serializer.toJson<String>(albumArtist),
      'genre': serializer.toJson<String>(genre),
      'trackNumber': serializer.toJson<int?>(trackNumber),
      'discNumber': serializer.toJson<int?>(discNumber),
      'year': serializer.toJson<int?>(year),
      'durationMs': serializer.toJson<int>(durationMs),
      'bitrate': serializer.toJson<int?>(bitrate),
      'sampleRate': serializer.toJson<int?>(sampleRate),
      'sizeBytes': serializer.toJson<int>(sizeBytes),
      'codec': serializer.toJson<String>(codec),
      'folder': serializer.toJson<String>(folder),
      'searchKey': serializer.toJson<String>(searchKey),
      'missing': serializer.toJson<bool>(missing),
      'fileModifiedAt': serializer.toJson<DateTime?>(fileModifiedAt),
      'addedAt': serializer.toJson<DateTime>(addedAt),
      'source': serializer.toJson<String>(source),
      'originPath': serializer.toJson<String?>(originPath),
      'originSize': serializer.toJson<int?>(originSize),
      'originMtimeSec': serializer.toJson<int?>(originMtimeSec),
      'favorite': serializer.toJson<bool>(favorite),
      'favoriteAt': serializer.toJson<DateTime?>(favoriteAt),
      'playCount': serializer.toJson<int>(playCount),
      'lastPlayedAt': serializer.toJson<DateTime?>(lastPlayedAt),
      'coverState': serializer.toJson<int>(coverState),
      'accent': serializer.toJson<int?>(accent),
    };
  }

  TrackRow copyWith(
          {String? path,
          String? title,
          String? artist,
          String? album,
          String? albumArtist,
          String? genre,
          Value<int?> trackNumber = const Value.absent(),
          Value<int?> discNumber = const Value.absent(),
          Value<int?> year = const Value.absent(),
          int? durationMs,
          Value<int?> bitrate = const Value.absent(),
          Value<int?> sampleRate = const Value.absent(),
          int? sizeBytes,
          String? codec,
          String? folder,
          String? searchKey,
          bool? missing,
          Value<DateTime?> fileModifiedAt = const Value.absent(),
          DateTime? addedAt,
          String? source,
          Value<String?> originPath = const Value.absent(),
          Value<int?> originSize = const Value.absent(),
          Value<int?> originMtimeSec = const Value.absent(),
          bool? favorite,
          Value<DateTime?> favoriteAt = const Value.absent(),
          int? playCount,
          Value<DateTime?> lastPlayedAt = const Value.absent(),
          int? coverState,
          Value<int?> accent = const Value.absent()}) =>
      TrackRow(
        path: path ?? this.path,
        title: title ?? this.title,
        artist: artist ?? this.artist,
        album: album ?? this.album,
        albumArtist: albumArtist ?? this.albumArtist,
        genre: genre ?? this.genre,
        trackNumber: trackNumber.present ? trackNumber.value : this.trackNumber,
        discNumber: discNumber.present ? discNumber.value : this.discNumber,
        year: year.present ? year.value : this.year,
        durationMs: durationMs ?? this.durationMs,
        bitrate: bitrate.present ? bitrate.value : this.bitrate,
        sampleRate: sampleRate.present ? sampleRate.value : this.sampleRate,
        sizeBytes: sizeBytes ?? this.sizeBytes,
        codec: codec ?? this.codec,
        folder: folder ?? this.folder,
        searchKey: searchKey ?? this.searchKey,
        missing: missing ?? this.missing,
        fileModifiedAt:
            fileModifiedAt.present ? fileModifiedAt.value : this.fileModifiedAt,
        addedAt: addedAt ?? this.addedAt,
        source: source ?? this.source,
        originPath: originPath.present ? originPath.value : this.originPath,
        originSize: originSize.present ? originSize.value : this.originSize,
        originMtimeSec:
            originMtimeSec.present ? originMtimeSec.value : this.originMtimeSec,
        favorite: favorite ?? this.favorite,
        favoriteAt: favoriteAt.present ? favoriteAt.value : this.favoriteAt,
        playCount: playCount ?? this.playCount,
        lastPlayedAt:
            lastPlayedAt.present ? lastPlayedAt.value : this.lastPlayedAt,
        coverState: coverState ?? this.coverState,
        accent: accent.present ? accent.value : this.accent,
      );
  TrackRow copyWithCompanion(TracksCompanion data) {
    return TrackRow(
      path: data.path.present ? data.path.value : this.path,
      title: data.title.present ? data.title.value : this.title,
      artist: data.artist.present ? data.artist.value : this.artist,
      album: data.album.present ? data.album.value : this.album,
      albumArtist:
          data.albumArtist.present ? data.albumArtist.value : this.albumArtist,
      genre: data.genre.present ? data.genre.value : this.genre,
      trackNumber:
          data.trackNumber.present ? data.trackNumber.value : this.trackNumber,
      discNumber:
          data.discNumber.present ? data.discNumber.value : this.discNumber,
      year: data.year.present ? data.year.value : this.year,
      durationMs:
          data.durationMs.present ? data.durationMs.value : this.durationMs,
      bitrate: data.bitrate.present ? data.bitrate.value : this.bitrate,
      sampleRate:
          data.sampleRate.present ? data.sampleRate.value : this.sampleRate,
      sizeBytes: data.sizeBytes.present ? data.sizeBytes.value : this.sizeBytes,
      codec: data.codec.present ? data.codec.value : this.codec,
      folder: data.folder.present ? data.folder.value : this.folder,
      searchKey: data.searchKey.present ? data.searchKey.value : this.searchKey,
      missing: data.missing.present ? data.missing.value : this.missing,
      fileModifiedAt: data.fileModifiedAt.present
          ? data.fileModifiedAt.value
          : this.fileModifiedAt,
      addedAt: data.addedAt.present ? data.addedAt.value : this.addedAt,
      source: data.source.present ? data.source.value : this.source,
      originPath:
          data.originPath.present ? data.originPath.value : this.originPath,
      originSize:
          data.originSize.present ? data.originSize.value : this.originSize,
      originMtimeSec: data.originMtimeSec.present
          ? data.originMtimeSec.value
          : this.originMtimeSec,
      favorite: data.favorite.present ? data.favorite.value : this.favorite,
      favoriteAt:
          data.favoriteAt.present ? data.favoriteAt.value : this.favoriteAt,
      playCount: data.playCount.present ? data.playCount.value : this.playCount,
      lastPlayedAt: data.lastPlayedAt.present
          ? data.lastPlayedAt.value
          : this.lastPlayedAt,
      coverState:
          data.coverState.present ? data.coverState.value : this.coverState,
      accent: data.accent.present ? data.accent.value : this.accent,
    );
  }

  @override
  String toString() {
    return (StringBuffer('TrackRow(')
          ..write('path: $path, ')
          ..write('title: $title, ')
          ..write('artist: $artist, ')
          ..write('album: $album, ')
          ..write('albumArtist: $albumArtist, ')
          ..write('genre: $genre, ')
          ..write('trackNumber: $trackNumber, ')
          ..write('discNumber: $discNumber, ')
          ..write('year: $year, ')
          ..write('durationMs: $durationMs, ')
          ..write('bitrate: $bitrate, ')
          ..write('sampleRate: $sampleRate, ')
          ..write('sizeBytes: $sizeBytes, ')
          ..write('codec: $codec, ')
          ..write('folder: $folder, ')
          ..write('searchKey: $searchKey, ')
          ..write('missing: $missing, ')
          ..write('fileModifiedAt: $fileModifiedAt, ')
          ..write('addedAt: $addedAt, ')
          ..write('source: $source, ')
          ..write('originPath: $originPath, ')
          ..write('originSize: $originSize, ')
          ..write('originMtimeSec: $originMtimeSec, ')
          ..write('favorite: $favorite, ')
          ..write('favoriteAt: $favoriteAt, ')
          ..write('playCount: $playCount, ')
          ..write('lastPlayedAt: $lastPlayedAt, ')
          ..write('coverState: $coverState, ')
          ..write('accent: $accent')
          ..write(')'))
        .toString();
  }

  @override
  int get hashCode => Object.hashAll([
        path,
        title,
        artist,
        album,
        albumArtist,
        genre,
        trackNumber,
        discNumber,
        year,
        durationMs,
        bitrate,
        sampleRate,
        sizeBytes,
        codec,
        folder,
        searchKey,
        missing,
        fileModifiedAt,
        addedAt,
        source,
        originPath,
        originSize,
        originMtimeSec,
        favorite,
        favoriteAt,
        playCount,
        lastPlayedAt,
        coverState,
        accent
      ]);
  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      (other is TrackRow &&
          other.path == this.path &&
          other.title == this.title &&
          other.artist == this.artist &&
          other.album == this.album &&
          other.albumArtist == this.albumArtist &&
          other.genre == this.genre &&
          other.trackNumber == this.trackNumber &&
          other.discNumber == this.discNumber &&
          other.year == this.year &&
          other.durationMs == this.durationMs &&
          other.bitrate == this.bitrate &&
          other.sampleRate == this.sampleRate &&
          other.sizeBytes == this.sizeBytes &&
          other.codec == this.codec &&
          other.folder == this.folder &&
          other.searchKey == this.searchKey &&
          other.missing == this.missing &&
          other.fileModifiedAt == this.fileModifiedAt &&
          other.addedAt == this.addedAt &&
          other.source == this.source &&
          other.originPath == this.originPath &&
          other.originSize == this.originSize &&
          other.originMtimeSec == this.originMtimeSec &&
          other.favorite == this.favorite &&
          other.favoriteAt == this.favoriteAt &&
          other.playCount == this.playCount &&
          other.lastPlayedAt == this.lastPlayedAt &&
          other.coverState == this.coverState &&
          other.accent == this.accent);
}

class TracksCompanion extends UpdateCompanion<TrackRow> {
  final Value<String> path;
  final Value<String> title;
  final Value<String> artist;
  final Value<String> album;
  final Value<String> albumArtist;
  final Value<String> genre;
  final Value<int?> trackNumber;
  final Value<int?> discNumber;
  final Value<int?> year;
  final Value<int> durationMs;
  final Value<int?> bitrate;
  final Value<int?> sampleRate;
  final Value<int> sizeBytes;
  final Value<String> codec;
  final Value<String> folder;
  final Value<String> searchKey;
  final Value<bool> missing;
  final Value<DateTime?> fileModifiedAt;
  final Value<DateTime> addedAt;
  final Value<String> source;
  final Value<String?> originPath;
  final Value<int?> originSize;
  final Value<int?> originMtimeSec;
  final Value<bool> favorite;
  final Value<DateTime?> favoriteAt;
  final Value<int> playCount;
  final Value<DateTime?> lastPlayedAt;
  final Value<int> coverState;
  final Value<int?> accent;
  final Value<int> rowid;
  const TracksCompanion({
    this.path = const Value.absent(),
    this.title = const Value.absent(),
    this.artist = const Value.absent(),
    this.album = const Value.absent(),
    this.albumArtist = const Value.absent(),
    this.genre = const Value.absent(),
    this.trackNumber = const Value.absent(),
    this.discNumber = const Value.absent(),
    this.year = const Value.absent(),
    this.durationMs = const Value.absent(),
    this.bitrate = const Value.absent(),
    this.sampleRate = const Value.absent(),
    this.sizeBytes = const Value.absent(),
    this.codec = const Value.absent(),
    this.folder = const Value.absent(),
    this.searchKey = const Value.absent(),
    this.missing = const Value.absent(),
    this.fileModifiedAt = const Value.absent(),
    this.addedAt = const Value.absent(),
    this.source = const Value.absent(),
    this.originPath = const Value.absent(),
    this.originSize = const Value.absent(),
    this.originMtimeSec = const Value.absent(),
    this.favorite = const Value.absent(),
    this.favoriteAt = const Value.absent(),
    this.playCount = const Value.absent(),
    this.lastPlayedAt = const Value.absent(),
    this.coverState = const Value.absent(),
    this.accent = const Value.absent(),
    this.rowid = const Value.absent(),
  });
  TracksCompanion.insert({
    required String path,
    this.title = const Value.absent(),
    this.artist = const Value.absent(),
    this.album = const Value.absent(),
    this.albumArtist = const Value.absent(),
    this.genre = const Value.absent(),
    this.trackNumber = const Value.absent(),
    this.discNumber = const Value.absent(),
    this.year = const Value.absent(),
    this.durationMs = const Value.absent(),
    this.bitrate = const Value.absent(),
    this.sampleRate = const Value.absent(),
    this.sizeBytes = const Value.absent(),
    this.codec = const Value.absent(),
    this.folder = const Value.absent(),
    this.searchKey = const Value.absent(),
    this.missing = const Value.absent(),
    this.fileModifiedAt = const Value.absent(),
    required DateTime addedAt,
    this.source = const Value.absent(),
    this.originPath = const Value.absent(),
    this.originSize = const Value.absent(),
    this.originMtimeSec = const Value.absent(),
    this.favorite = const Value.absent(),
    this.favoriteAt = const Value.absent(),
    this.playCount = const Value.absent(),
    this.lastPlayedAt = const Value.absent(),
    this.coverState = const Value.absent(),
    this.accent = const Value.absent(),
    this.rowid = const Value.absent(),
  })  : path = Value(path),
        addedAt = Value(addedAt);
  static Insertable<TrackRow> custom({
    Expression<String>? path,
    Expression<String>? title,
    Expression<String>? artist,
    Expression<String>? album,
    Expression<String>? albumArtist,
    Expression<String>? genre,
    Expression<int>? trackNumber,
    Expression<int>? discNumber,
    Expression<int>? year,
    Expression<int>? durationMs,
    Expression<int>? bitrate,
    Expression<int>? sampleRate,
    Expression<int>? sizeBytes,
    Expression<String>? codec,
    Expression<String>? folder,
    Expression<String>? searchKey,
    Expression<bool>? missing,
    Expression<DateTime>? fileModifiedAt,
    Expression<DateTime>? addedAt,
    Expression<String>? source,
    Expression<String>? originPath,
    Expression<int>? originSize,
    Expression<int>? originMtimeSec,
    Expression<bool>? favorite,
    Expression<DateTime>? favoriteAt,
    Expression<int>? playCount,
    Expression<DateTime>? lastPlayedAt,
    Expression<int>? coverState,
    Expression<int>? accent,
    Expression<int>? rowid,
  }) {
    return RawValuesInsertable({
      if (path != null) 'path': path,
      if (title != null) 'title': title,
      if (artist != null) 'artist': artist,
      if (album != null) 'album': album,
      if (albumArtist != null) 'album_artist': albumArtist,
      if (genre != null) 'genre': genre,
      if (trackNumber != null) 'track_number': trackNumber,
      if (discNumber != null) 'disc_number': discNumber,
      if (year != null) 'year': year,
      if (durationMs != null) 'duration_ms': durationMs,
      if (bitrate != null) 'bitrate': bitrate,
      if (sampleRate != null) 'sample_rate': sampleRate,
      if (sizeBytes != null) 'size_bytes': sizeBytes,
      if (codec != null) 'codec': codec,
      if (folder != null) 'folder': folder,
      if (searchKey != null) 'search_key': searchKey,
      if (missing != null) 'missing': missing,
      if (fileModifiedAt != null) 'file_modified_at': fileModifiedAt,
      if (addedAt != null) 'added_at': addedAt,
      if (source != null) 'source': source,
      if (originPath != null) 'origin_path': originPath,
      if (originSize != null) 'origin_size': originSize,
      if (originMtimeSec != null) 'origin_mtime_sec': originMtimeSec,
      if (favorite != null) 'favorite': favorite,
      if (favoriteAt != null) 'favorite_at': favoriteAt,
      if (playCount != null) 'play_count': playCount,
      if (lastPlayedAt != null) 'last_played_at': lastPlayedAt,
      if (coverState != null) 'cover_state': coverState,
      if (accent != null) 'accent': accent,
      if (rowid != null) 'rowid': rowid,
    });
  }

  TracksCompanion copyWith(
      {Value<String>? path,
      Value<String>? title,
      Value<String>? artist,
      Value<String>? album,
      Value<String>? albumArtist,
      Value<String>? genre,
      Value<int?>? trackNumber,
      Value<int?>? discNumber,
      Value<int?>? year,
      Value<int>? durationMs,
      Value<int?>? bitrate,
      Value<int?>? sampleRate,
      Value<int>? sizeBytes,
      Value<String>? codec,
      Value<String>? folder,
      Value<String>? searchKey,
      Value<bool>? missing,
      Value<DateTime?>? fileModifiedAt,
      Value<DateTime>? addedAt,
      Value<String>? source,
      Value<String?>? originPath,
      Value<int?>? originSize,
      Value<int?>? originMtimeSec,
      Value<bool>? favorite,
      Value<DateTime?>? favoriteAt,
      Value<int>? playCount,
      Value<DateTime?>? lastPlayedAt,
      Value<int>? coverState,
      Value<int?>? accent,
      Value<int>? rowid}) {
    return TracksCompanion(
      path: path ?? this.path,
      title: title ?? this.title,
      artist: artist ?? this.artist,
      album: album ?? this.album,
      albumArtist: albumArtist ?? this.albumArtist,
      genre: genre ?? this.genre,
      trackNumber: trackNumber ?? this.trackNumber,
      discNumber: discNumber ?? this.discNumber,
      year: year ?? this.year,
      durationMs: durationMs ?? this.durationMs,
      bitrate: bitrate ?? this.bitrate,
      sampleRate: sampleRate ?? this.sampleRate,
      sizeBytes: sizeBytes ?? this.sizeBytes,
      codec: codec ?? this.codec,
      folder: folder ?? this.folder,
      searchKey: searchKey ?? this.searchKey,
      missing: missing ?? this.missing,
      fileModifiedAt: fileModifiedAt ?? this.fileModifiedAt,
      addedAt: addedAt ?? this.addedAt,
      source: source ?? this.source,
      originPath: originPath ?? this.originPath,
      originSize: originSize ?? this.originSize,
      originMtimeSec: originMtimeSec ?? this.originMtimeSec,
      favorite: favorite ?? this.favorite,
      favoriteAt: favoriteAt ?? this.favoriteAt,
      playCount: playCount ?? this.playCount,
      lastPlayedAt: lastPlayedAt ?? this.lastPlayedAt,
      coverState: coverState ?? this.coverState,
      accent: accent ?? this.accent,
      rowid: rowid ?? this.rowid,
    );
  }

  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    if (path.present) {
      map['path'] = Variable<String>(path.value);
    }
    if (title.present) {
      map['title'] = Variable<String>(title.value);
    }
    if (artist.present) {
      map['artist'] = Variable<String>(artist.value);
    }
    if (album.present) {
      map['album'] = Variable<String>(album.value);
    }
    if (albumArtist.present) {
      map['album_artist'] = Variable<String>(albumArtist.value);
    }
    if (genre.present) {
      map['genre'] = Variable<String>(genre.value);
    }
    if (trackNumber.present) {
      map['track_number'] = Variable<int>(trackNumber.value);
    }
    if (discNumber.present) {
      map['disc_number'] = Variable<int>(discNumber.value);
    }
    if (year.present) {
      map['year'] = Variable<int>(year.value);
    }
    if (durationMs.present) {
      map['duration_ms'] = Variable<int>(durationMs.value);
    }
    if (bitrate.present) {
      map['bitrate'] = Variable<int>(bitrate.value);
    }
    if (sampleRate.present) {
      map['sample_rate'] = Variable<int>(sampleRate.value);
    }
    if (sizeBytes.present) {
      map['size_bytes'] = Variable<int>(sizeBytes.value);
    }
    if (codec.present) {
      map['codec'] = Variable<String>(codec.value);
    }
    if (folder.present) {
      map['folder'] = Variable<String>(folder.value);
    }
    if (searchKey.present) {
      map['search_key'] = Variable<String>(searchKey.value);
    }
    if (missing.present) {
      map['missing'] = Variable<bool>(missing.value);
    }
    if (fileModifiedAt.present) {
      map['file_modified_at'] = Variable<DateTime>(fileModifiedAt.value);
    }
    if (addedAt.present) {
      map['added_at'] = Variable<DateTime>(addedAt.value);
    }
    if (source.present) {
      map['source'] = Variable<String>(source.value);
    }
    if (originPath.present) {
      map['origin_path'] = Variable<String>(originPath.value);
    }
    if (originSize.present) {
      map['origin_size'] = Variable<int>(originSize.value);
    }
    if (originMtimeSec.present) {
      map['origin_mtime_sec'] = Variable<int>(originMtimeSec.value);
    }
    if (favorite.present) {
      map['favorite'] = Variable<bool>(favorite.value);
    }
    if (favoriteAt.present) {
      map['favorite_at'] = Variable<DateTime>(favoriteAt.value);
    }
    if (playCount.present) {
      map['play_count'] = Variable<int>(playCount.value);
    }
    if (lastPlayedAt.present) {
      map['last_played_at'] = Variable<DateTime>(lastPlayedAt.value);
    }
    if (coverState.present) {
      map['cover_state'] = Variable<int>(coverState.value);
    }
    if (accent.present) {
      map['accent'] = Variable<int>(accent.value);
    }
    if (rowid.present) {
      map['rowid'] = Variable<int>(rowid.value);
    }
    return map;
  }

  @override
  String toString() {
    return (StringBuffer('TracksCompanion(')
          ..write('path: $path, ')
          ..write('title: $title, ')
          ..write('artist: $artist, ')
          ..write('album: $album, ')
          ..write('albumArtist: $albumArtist, ')
          ..write('genre: $genre, ')
          ..write('trackNumber: $trackNumber, ')
          ..write('discNumber: $discNumber, ')
          ..write('year: $year, ')
          ..write('durationMs: $durationMs, ')
          ..write('bitrate: $bitrate, ')
          ..write('sampleRate: $sampleRate, ')
          ..write('sizeBytes: $sizeBytes, ')
          ..write('codec: $codec, ')
          ..write('folder: $folder, ')
          ..write('searchKey: $searchKey, ')
          ..write('missing: $missing, ')
          ..write('fileModifiedAt: $fileModifiedAt, ')
          ..write('addedAt: $addedAt, ')
          ..write('source: $source, ')
          ..write('originPath: $originPath, ')
          ..write('originSize: $originSize, ')
          ..write('originMtimeSec: $originMtimeSec, ')
          ..write('favorite: $favorite, ')
          ..write('favoriteAt: $favoriteAt, ')
          ..write('playCount: $playCount, ')
          ..write('lastPlayedAt: $lastPlayedAt, ')
          ..write('coverState: $coverState, ')
          ..write('accent: $accent, ')
          ..write('rowid: $rowid')
          ..write(')'))
        .toString();
  }
}

class $MusicFoldersTable extends MusicFolders
    with TableInfo<$MusicFoldersTable, FolderRow> {
  @override
  final GeneratedDatabase attachedDatabase;
  final String? _alias;
  $MusicFoldersTable(this.attachedDatabase, [this._alias]);
  static const VerificationMeta _pathMeta = const VerificationMeta('path');
  @override
  late final GeneratedColumn<String> path = GeneratedColumn<String>(
      'path', aliasedName, false,
      type: DriftSqlType.string, requiredDuringInsert: true);
  static const VerificationMeta _nameMeta = const VerificationMeta('name');
  @override
  late final GeneratedColumn<String> name = GeneratedColumn<String>(
      'name', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _addedAtMeta =
      const VerificationMeta('addedAt');
  @override
  late final GeneratedColumn<DateTime> addedAt = GeneratedColumn<DateTime>(
      'added_at', aliasedName, false,
      type: DriftSqlType.dateTime, requiredDuringInsert: true);
  static const VerificationMeta _lastScanAtMeta =
      const VerificationMeta('lastScanAt');
  @override
  late final GeneratedColumn<DateTime> lastScanAt = GeneratedColumn<DateTime>(
      'last_scan_at', aliasedName, true,
      type: DriftSqlType.dateTime, requiredDuringInsert: false);
  @override
  List<GeneratedColumn> get $columns => [path, name, addedAt, lastScanAt];
  @override
  String get aliasedName => _alias ?? actualTableName;
  @override
  String get actualTableName => $name;
  static const String $name = 'music_folders';
  @override
  VerificationContext validateIntegrity(Insertable<FolderRow> instance,
      {bool isInserting = false}) {
    final context = VerificationContext();
    final data = instance.toColumns(true);
    if (data.containsKey('path')) {
      context.handle(
          _pathMeta, path.isAcceptableOrUnknown(data['path']!, _pathMeta));
    } else if (isInserting) {
      context.missing(_pathMeta);
    }
    if (data.containsKey('name')) {
      context.handle(
          _nameMeta, name.isAcceptableOrUnknown(data['name']!, _nameMeta));
    }
    if (data.containsKey('added_at')) {
      context.handle(_addedAtMeta,
          addedAt.isAcceptableOrUnknown(data['added_at']!, _addedAtMeta));
    } else if (isInserting) {
      context.missing(_addedAtMeta);
    }
    if (data.containsKey('last_scan_at')) {
      context.handle(
          _lastScanAtMeta,
          lastScanAt.isAcceptableOrUnknown(
              data['last_scan_at']!, _lastScanAtMeta));
    }
    return context;
  }

  @override
  Set<GeneratedColumn> get $primaryKey => {path};
  @override
  FolderRow map(Map<String, dynamic> data, {String? tablePrefix}) {
    final effectivePrefix = tablePrefix != null ? '$tablePrefix.' : '';
    return FolderRow(
      path: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}path'])!,
      name: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}name'])!,
      addedAt: attachedDatabase.typeMapping
          .read(DriftSqlType.dateTime, data['${effectivePrefix}added_at'])!,
      lastScanAt: attachedDatabase.typeMapping
          .read(DriftSqlType.dateTime, data['${effectivePrefix}last_scan_at']),
    );
  }

  @override
  $MusicFoldersTable createAlias(String alias) {
    return $MusicFoldersTable(attachedDatabase, alias);
  }
}

class FolderRow extends DataClass implements Insertable<FolderRow> {
  final String path;
  final String name;
  final DateTime addedAt;
  final DateTime? lastScanAt;
  const FolderRow(
      {required this.path,
      required this.name,
      required this.addedAt,
      this.lastScanAt});
  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    map['path'] = Variable<String>(path);
    map['name'] = Variable<String>(name);
    map['added_at'] = Variable<DateTime>(addedAt);
    if (!nullToAbsent || lastScanAt != null) {
      map['last_scan_at'] = Variable<DateTime>(lastScanAt);
    }
    return map;
  }

  MusicFoldersCompanion toCompanion(bool nullToAbsent) {
    return MusicFoldersCompanion(
      path: Value(path),
      name: Value(name),
      addedAt: Value(addedAt),
      lastScanAt: lastScanAt == null && nullToAbsent
          ? const Value.absent()
          : Value(lastScanAt),
    );
  }

  factory FolderRow.fromJson(Map<String, dynamic> json,
      {ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return FolderRow(
      path: serializer.fromJson<String>(json['path']),
      name: serializer.fromJson<String>(json['name']),
      addedAt: serializer.fromJson<DateTime>(json['addedAt']),
      lastScanAt: serializer.fromJson<DateTime?>(json['lastScanAt']),
    );
  }
  @override
  Map<String, dynamic> toJson({ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return <String, dynamic>{
      'path': serializer.toJson<String>(path),
      'name': serializer.toJson<String>(name),
      'addedAt': serializer.toJson<DateTime>(addedAt),
      'lastScanAt': serializer.toJson<DateTime?>(lastScanAt),
    };
  }

  FolderRow copyWith(
          {String? path,
          String? name,
          DateTime? addedAt,
          Value<DateTime?> lastScanAt = const Value.absent()}) =>
      FolderRow(
        path: path ?? this.path,
        name: name ?? this.name,
        addedAt: addedAt ?? this.addedAt,
        lastScanAt: lastScanAt.present ? lastScanAt.value : this.lastScanAt,
      );
  FolderRow copyWithCompanion(MusicFoldersCompanion data) {
    return FolderRow(
      path: data.path.present ? data.path.value : this.path,
      name: data.name.present ? data.name.value : this.name,
      addedAt: data.addedAt.present ? data.addedAt.value : this.addedAt,
      lastScanAt:
          data.lastScanAt.present ? data.lastScanAt.value : this.lastScanAt,
    );
  }

  @override
  String toString() {
    return (StringBuffer('FolderRow(')
          ..write('path: $path, ')
          ..write('name: $name, ')
          ..write('addedAt: $addedAt, ')
          ..write('lastScanAt: $lastScanAt')
          ..write(')'))
        .toString();
  }

  @override
  int get hashCode => Object.hash(path, name, addedAt, lastScanAt);
  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      (other is FolderRow &&
          other.path == this.path &&
          other.name == this.name &&
          other.addedAt == this.addedAt &&
          other.lastScanAt == this.lastScanAt);
}

class MusicFoldersCompanion extends UpdateCompanion<FolderRow> {
  final Value<String> path;
  final Value<String> name;
  final Value<DateTime> addedAt;
  final Value<DateTime?> lastScanAt;
  final Value<int> rowid;
  const MusicFoldersCompanion({
    this.path = const Value.absent(),
    this.name = const Value.absent(),
    this.addedAt = const Value.absent(),
    this.lastScanAt = const Value.absent(),
    this.rowid = const Value.absent(),
  });
  MusicFoldersCompanion.insert({
    required String path,
    this.name = const Value.absent(),
    required DateTime addedAt,
    this.lastScanAt = const Value.absent(),
    this.rowid = const Value.absent(),
  })  : path = Value(path),
        addedAt = Value(addedAt);
  static Insertable<FolderRow> custom({
    Expression<String>? path,
    Expression<String>? name,
    Expression<DateTime>? addedAt,
    Expression<DateTime>? lastScanAt,
    Expression<int>? rowid,
  }) {
    return RawValuesInsertable({
      if (path != null) 'path': path,
      if (name != null) 'name': name,
      if (addedAt != null) 'added_at': addedAt,
      if (lastScanAt != null) 'last_scan_at': lastScanAt,
      if (rowid != null) 'rowid': rowid,
    });
  }

  MusicFoldersCompanion copyWith(
      {Value<String>? path,
      Value<String>? name,
      Value<DateTime>? addedAt,
      Value<DateTime?>? lastScanAt,
      Value<int>? rowid}) {
    return MusicFoldersCompanion(
      path: path ?? this.path,
      name: name ?? this.name,
      addedAt: addedAt ?? this.addedAt,
      lastScanAt: lastScanAt ?? this.lastScanAt,
      rowid: rowid ?? this.rowid,
    );
  }

  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    if (path.present) {
      map['path'] = Variable<String>(path.value);
    }
    if (name.present) {
      map['name'] = Variable<String>(name.value);
    }
    if (addedAt.present) {
      map['added_at'] = Variable<DateTime>(addedAt.value);
    }
    if (lastScanAt.present) {
      map['last_scan_at'] = Variable<DateTime>(lastScanAt.value);
    }
    if (rowid.present) {
      map['rowid'] = Variable<int>(rowid.value);
    }
    return map;
  }

  @override
  String toString() {
    return (StringBuffer('MusicFoldersCompanion(')
          ..write('path: $path, ')
          ..write('name: $name, ')
          ..write('addedAt: $addedAt, ')
          ..write('lastScanAt: $lastScanAt, ')
          ..write('rowid: $rowid')
          ..write(')'))
        .toString();
  }
}

class $PlayerSessionsTable extends PlayerSessions
    with TableInfo<$PlayerSessionsTable, PlayerSessionRow> {
  @override
  final GeneratedDatabase attachedDatabase;
  final String? _alias;
  $PlayerSessionsTable(this.attachedDatabase, [this._alias]);
  static const VerificationMeta _idMeta = const VerificationMeta('id');
  @override
  late final GeneratedColumn<int> id = GeneratedColumn<int>(
      'id', aliasedName, false,
      type: DriftSqlType.int, requiredDuringInsert: false);
  static const VerificationMeta _payloadMeta =
      const VerificationMeta('payload');
  @override
  late final GeneratedColumn<String> payload = GeneratedColumn<String>(
      'payload', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _updatedAtMeta =
      const VerificationMeta('updatedAt');
  @override
  late final GeneratedColumn<DateTime> updatedAt = GeneratedColumn<DateTime>(
      'updated_at', aliasedName, false,
      type: DriftSqlType.dateTime, requiredDuringInsert: true);
  @override
  List<GeneratedColumn> get $columns => [id, payload, updatedAt];
  @override
  String get aliasedName => _alias ?? actualTableName;
  @override
  String get actualTableName => $name;
  static const String $name = 'player_sessions';
  @override
  VerificationContext validateIntegrity(Insertable<PlayerSessionRow> instance,
      {bool isInserting = false}) {
    final context = VerificationContext();
    final data = instance.toColumns(true);
    if (data.containsKey('id')) {
      context.handle(_idMeta, id.isAcceptableOrUnknown(data['id']!, _idMeta));
    }
    if (data.containsKey('payload')) {
      context.handle(_payloadMeta,
          payload.isAcceptableOrUnknown(data['payload']!, _payloadMeta));
    }
    if (data.containsKey('updated_at')) {
      context.handle(_updatedAtMeta,
          updatedAt.isAcceptableOrUnknown(data['updated_at']!, _updatedAtMeta));
    } else if (isInserting) {
      context.missing(_updatedAtMeta);
    }
    return context;
  }

  @override
  Set<GeneratedColumn> get $primaryKey => {id};
  @override
  PlayerSessionRow map(Map<String, dynamic> data, {String? tablePrefix}) {
    final effectivePrefix = tablePrefix != null ? '$tablePrefix.' : '';
    return PlayerSessionRow(
      id: attachedDatabase.typeMapping
          .read(DriftSqlType.int, data['${effectivePrefix}id'])!,
      payload: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}payload'])!,
      updatedAt: attachedDatabase.typeMapping
          .read(DriftSqlType.dateTime, data['${effectivePrefix}updated_at'])!,
    );
  }

  @override
  $PlayerSessionsTable createAlias(String alias) {
    return $PlayerSessionsTable(attachedDatabase, alias);
  }
}

class PlayerSessionRow extends DataClass
    implements Insertable<PlayerSessionRow> {
  /// 固定 1，永远只有一行。
  final int id;
  final String payload;
  final DateTime updatedAt;
  const PlayerSessionRow(
      {required this.id, required this.payload, required this.updatedAt});
  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    map['id'] = Variable<int>(id);
    map['payload'] = Variable<String>(payload);
    map['updated_at'] = Variable<DateTime>(updatedAt);
    return map;
  }

  PlayerSessionsCompanion toCompanion(bool nullToAbsent) {
    return PlayerSessionsCompanion(
      id: Value(id),
      payload: Value(payload),
      updatedAt: Value(updatedAt),
    );
  }

  factory PlayerSessionRow.fromJson(Map<String, dynamic> json,
      {ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return PlayerSessionRow(
      id: serializer.fromJson<int>(json['id']),
      payload: serializer.fromJson<String>(json['payload']),
      updatedAt: serializer.fromJson<DateTime>(json['updatedAt']),
    );
  }
  @override
  Map<String, dynamic> toJson({ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return <String, dynamic>{
      'id': serializer.toJson<int>(id),
      'payload': serializer.toJson<String>(payload),
      'updatedAt': serializer.toJson<DateTime>(updatedAt),
    };
  }

  PlayerSessionRow copyWith({int? id, String? payload, DateTime? updatedAt}) =>
      PlayerSessionRow(
        id: id ?? this.id,
        payload: payload ?? this.payload,
        updatedAt: updatedAt ?? this.updatedAt,
      );
  PlayerSessionRow copyWithCompanion(PlayerSessionsCompanion data) {
    return PlayerSessionRow(
      id: data.id.present ? data.id.value : this.id,
      payload: data.payload.present ? data.payload.value : this.payload,
      updatedAt: data.updatedAt.present ? data.updatedAt.value : this.updatedAt,
    );
  }

  @override
  String toString() {
    return (StringBuffer('PlayerSessionRow(')
          ..write('id: $id, ')
          ..write('payload: $payload, ')
          ..write('updatedAt: $updatedAt')
          ..write(')'))
        .toString();
  }

  @override
  int get hashCode => Object.hash(id, payload, updatedAt);
  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      (other is PlayerSessionRow &&
          other.id == this.id &&
          other.payload == this.payload &&
          other.updatedAt == this.updatedAt);
}

class PlayerSessionsCompanion extends UpdateCompanion<PlayerSessionRow> {
  final Value<int> id;
  final Value<String> payload;
  final Value<DateTime> updatedAt;
  const PlayerSessionsCompanion({
    this.id = const Value.absent(),
    this.payload = const Value.absent(),
    this.updatedAt = const Value.absent(),
  });
  PlayerSessionsCompanion.insert({
    this.id = const Value.absent(),
    this.payload = const Value.absent(),
    required DateTime updatedAt,
  }) : updatedAt = Value(updatedAt);
  static Insertable<PlayerSessionRow> custom({
    Expression<int>? id,
    Expression<String>? payload,
    Expression<DateTime>? updatedAt,
  }) {
    return RawValuesInsertable({
      if (id != null) 'id': id,
      if (payload != null) 'payload': payload,
      if (updatedAt != null) 'updated_at': updatedAt,
    });
  }

  PlayerSessionsCompanion copyWith(
      {Value<int>? id, Value<String>? payload, Value<DateTime>? updatedAt}) {
    return PlayerSessionsCompanion(
      id: id ?? this.id,
      payload: payload ?? this.payload,
      updatedAt: updatedAt ?? this.updatedAt,
    );
  }

  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    if (id.present) {
      map['id'] = Variable<int>(id.value);
    }
    if (payload.present) {
      map['payload'] = Variable<String>(payload.value);
    }
    if (updatedAt.present) {
      map['updated_at'] = Variable<DateTime>(updatedAt.value);
    }
    return map;
  }

  @override
  String toString() {
    return (StringBuffer('PlayerSessionsCompanion(')
          ..write('id: $id, ')
          ..write('payload: $payload, ')
          ..write('updatedAt: $updatedAt')
          ..write(')'))
        .toString();
  }
}

class $PrefsTable extends Prefs with TableInfo<$PrefsTable, PrefRow> {
  @override
  final GeneratedDatabase attachedDatabase;
  final String? _alias;
  $PrefsTable(this.attachedDatabase, [this._alias]);
  static const VerificationMeta _keyMeta = const VerificationMeta('key');
  @override
  late final GeneratedColumn<String> key = GeneratedColumn<String>(
      'key', aliasedName, false,
      type: DriftSqlType.string, requiredDuringInsert: true);
  static const VerificationMeta _valueMeta = const VerificationMeta('value');
  @override
  late final GeneratedColumn<String> value = GeneratedColumn<String>(
      'value', aliasedName, false,
      type: DriftSqlType.string, requiredDuringInsert: true);
  @override
  List<GeneratedColumn> get $columns => [key, value];
  @override
  String get aliasedName => _alias ?? actualTableName;
  @override
  String get actualTableName => $name;
  static const String $name = 'prefs';
  @override
  VerificationContext validateIntegrity(Insertable<PrefRow> instance,
      {bool isInserting = false}) {
    final context = VerificationContext();
    final data = instance.toColumns(true);
    if (data.containsKey('key')) {
      context.handle(
          _keyMeta, key.isAcceptableOrUnknown(data['key']!, _keyMeta));
    } else if (isInserting) {
      context.missing(_keyMeta);
    }
    if (data.containsKey('value')) {
      context.handle(
          _valueMeta, value.isAcceptableOrUnknown(data['value']!, _valueMeta));
    } else if (isInserting) {
      context.missing(_valueMeta);
    }
    return context;
  }

  @override
  Set<GeneratedColumn> get $primaryKey => {key};
  @override
  PrefRow map(Map<String, dynamic> data, {String? tablePrefix}) {
    final effectivePrefix = tablePrefix != null ? '$tablePrefix.' : '';
    return PrefRow(
      key: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}key'])!,
      value: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}value'])!,
    );
  }

  @override
  $PrefsTable createAlias(String alias) {
    return $PrefsTable(attachedDatabase, alias);
  }
}

class PrefRow extends DataClass implements Insertable<PrefRow> {
  final String key;
  final String value;
  const PrefRow({required this.key, required this.value});
  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    map['key'] = Variable<String>(key);
    map['value'] = Variable<String>(value);
    return map;
  }

  PrefsCompanion toCompanion(bool nullToAbsent) {
    return PrefsCompanion(
      key: Value(key),
      value: Value(value),
    );
  }

  factory PrefRow.fromJson(Map<String, dynamic> json,
      {ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return PrefRow(
      key: serializer.fromJson<String>(json['key']),
      value: serializer.fromJson<String>(json['value']),
    );
  }
  @override
  Map<String, dynamic> toJson({ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return <String, dynamic>{
      'key': serializer.toJson<String>(key),
      'value': serializer.toJson<String>(value),
    };
  }

  PrefRow copyWith({String? key, String? value}) => PrefRow(
        key: key ?? this.key,
        value: value ?? this.value,
      );
  PrefRow copyWithCompanion(PrefsCompanion data) {
    return PrefRow(
      key: data.key.present ? data.key.value : this.key,
      value: data.value.present ? data.value.value : this.value,
    );
  }

  @override
  String toString() {
    return (StringBuffer('PrefRow(')
          ..write('key: $key, ')
          ..write('value: $value')
          ..write(')'))
        .toString();
  }

  @override
  int get hashCode => Object.hash(key, value);
  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      (other is PrefRow && other.key == this.key && other.value == this.value);
}

class PrefsCompanion extends UpdateCompanion<PrefRow> {
  final Value<String> key;
  final Value<String> value;
  final Value<int> rowid;
  const PrefsCompanion({
    this.key = const Value.absent(),
    this.value = const Value.absent(),
    this.rowid = const Value.absent(),
  });
  PrefsCompanion.insert({
    required String key,
    required String value,
    this.rowid = const Value.absent(),
  })  : key = Value(key),
        value = Value(value);
  static Insertable<PrefRow> custom({
    Expression<String>? key,
    Expression<String>? value,
    Expression<int>? rowid,
  }) {
    return RawValuesInsertable({
      if (key != null) 'key': key,
      if (value != null) 'value': value,
      if (rowid != null) 'rowid': rowid,
    });
  }

  PrefsCompanion copyWith(
      {Value<String>? key, Value<String>? value, Value<int>? rowid}) {
    return PrefsCompanion(
      key: key ?? this.key,
      value: value ?? this.value,
      rowid: rowid ?? this.rowid,
    );
  }

  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    if (key.present) {
      map['key'] = Variable<String>(key.value);
    }
    if (value.present) {
      map['value'] = Variable<String>(value.value);
    }
    if (rowid.present) {
      map['rowid'] = Variable<int>(rowid.value);
    }
    return map;
  }

  @override
  String toString() {
    return (StringBuffer('PrefsCompanion(')
          ..write('key: $key, ')
          ..write('value: $value, ')
          ..write('rowid: $rowid')
          ..write(')'))
        .toString();
  }
}

class $PluginsTable extends Plugins with TableInfo<$PluginsTable, PluginRow> {
  @override
  final GeneratedDatabase attachedDatabase;
  final String? _alias;
  $PluginsTable(this.attachedDatabase, [this._alias]);
  static const VerificationMeta _nameMeta = const VerificationMeta('name');
  @override
  late final GeneratedColumn<String> name = GeneratedColumn<String>(
      'name', aliasedName, false,
      type: DriftSqlType.string, requiredDuringInsert: true);
  static const VerificationMeta _versionMeta =
      const VerificationMeta('version');
  @override
  late final GeneratedColumn<String> version = GeneratedColumn<String>(
      'version', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _urlMeta = const VerificationMeta('url');
  @override
  late final GeneratedColumn<String> url = GeneratedColumn<String>(
      'url', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _localPathMeta =
      const VerificationMeta('localPath');
  @override
  late final GeneratedColumn<String> localPath = GeneratedColumn<String>(
      'local_path', aliasedName, false,
      type: DriftSqlType.string,
      requiredDuringInsert: false,
      defaultValue: const Constant(''));
  static const VerificationMeta _enabledMeta =
      const VerificationMeta('enabled');
  @override
  late final GeneratedColumn<bool> enabled = GeneratedColumn<bool>(
      'enabled', aliasedName, false,
      type: DriftSqlType.bool,
      requiredDuringInsert: false,
      defaultConstraints:
          GeneratedColumn.constraintIsAlways('CHECK ("enabled" IN (0, 1))'),
      defaultValue: const Constant(true));
  static const VerificationMeta _installedAtMeta =
      const VerificationMeta('installedAt');
  @override
  late final GeneratedColumn<DateTime> installedAt = GeneratedColumn<DateTime>(
      'installed_at', aliasedName, false,
      type: DriftSqlType.dateTime, requiredDuringInsert: true);
  @override
  List<GeneratedColumn> get $columns =>
      [name, version, url, localPath, enabled, installedAt];
  @override
  String get aliasedName => _alias ?? actualTableName;
  @override
  String get actualTableName => $name;
  static const String $name = 'plugins';
  @override
  VerificationContext validateIntegrity(Insertable<PluginRow> instance,
      {bool isInserting = false}) {
    final context = VerificationContext();
    final data = instance.toColumns(true);
    if (data.containsKey('name')) {
      context.handle(
          _nameMeta, name.isAcceptableOrUnknown(data['name']!, _nameMeta));
    } else if (isInserting) {
      context.missing(_nameMeta);
    }
    if (data.containsKey('version')) {
      context.handle(_versionMeta,
          version.isAcceptableOrUnknown(data['version']!, _versionMeta));
    }
    if (data.containsKey('url')) {
      context.handle(
          _urlMeta, url.isAcceptableOrUnknown(data['url']!, _urlMeta));
    }
    if (data.containsKey('local_path')) {
      context.handle(_localPathMeta,
          localPath.isAcceptableOrUnknown(data['local_path']!, _localPathMeta));
    }
    if (data.containsKey('enabled')) {
      context.handle(_enabledMeta,
          enabled.isAcceptableOrUnknown(data['enabled']!, _enabledMeta));
    }
    if (data.containsKey('installed_at')) {
      context.handle(
          _installedAtMeta,
          installedAt.isAcceptableOrUnknown(
              data['installed_at']!, _installedAtMeta));
    } else if (isInserting) {
      context.missing(_installedAtMeta);
    }
    return context;
  }

  @override
  Set<GeneratedColumn> get $primaryKey => {name};
  @override
  PluginRow map(Map<String, dynamic> data, {String? tablePrefix}) {
    final effectivePrefix = tablePrefix != null ? '$tablePrefix.' : '';
    return PluginRow(
      name: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}name'])!,
      version: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}version'])!,
      url: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}url'])!,
      localPath: attachedDatabase.typeMapping
          .read(DriftSqlType.string, data['${effectivePrefix}local_path'])!,
      enabled: attachedDatabase.typeMapping
          .read(DriftSqlType.bool, data['${effectivePrefix}enabled'])!,
      installedAt: attachedDatabase.typeMapping
          .read(DriftSqlType.dateTime, data['${effectivePrefix}installed_at'])!,
    );
  }

  @override
  $PluginsTable createAlias(String alias) {
    return $PluginsTable(attachedDatabase, alias);
  }
}

class PluginRow extends DataClass implements Insertable<PluginRow> {
  /// 插件名（market 里的 `name`），唯一标识。
  final String name;

  /// 安装时的版本号，判断要不要提示更新。
  final String version;

  /// 远程源 URL，插件市场里的 `url` 字段。
  final String url;

  /// 本地 JS 文件路径。
  final String localPath;
  final bool enabled;
  final DateTime installedAt;
  const PluginRow(
      {required this.name,
      required this.version,
      required this.url,
      required this.localPath,
      required this.enabled,
      required this.installedAt});
  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    map['name'] = Variable<String>(name);
    map['version'] = Variable<String>(version);
    map['url'] = Variable<String>(url);
    map['local_path'] = Variable<String>(localPath);
    map['enabled'] = Variable<bool>(enabled);
    map['installed_at'] = Variable<DateTime>(installedAt);
    return map;
  }

  PluginsCompanion toCompanion(bool nullToAbsent) {
    return PluginsCompanion(
      name: Value(name),
      version: Value(version),
      url: Value(url),
      localPath: Value(localPath),
      enabled: Value(enabled),
      installedAt: Value(installedAt),
    );
  }

  factory PluginRow.fromJson(Map<String, dynamic> json,
      {ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return PluginRow(
      name: serializer.fromJson<String>(json['name']),
      version: serializer.fromJson<String>(json['version']),
      url: serializer.fromJson<String>(json['url']),
      localPath: serializer.fromJson<String>(json['localPath']),
      enabled: serializer.fromJson<bool>(json['enabled']),
      installedAt: serializer.fromJson<DateTime>(json['installedAt']),
    );
  }
  @override
  Map<String, dynamic> toJson({ValueSerializer? serializer}) {
    serializer ??= driftRuntimeOptions.defaultSerializer;
    return <String, dynamic>{
      'name': serializer.toJson<String>(name),
      'version': serializer.toJson<String>(version),
      'url': serializer.toJson<String>(url),
      'localPath': serializer.toJson<String>(localPath),
      'enabled': serializer.toJson<bool>(enabled),
      'installedAt': serializer.toJson<DateTime>(installedAt),
    };
  }

  PluginRow copyWith(
          {String? name,
          String? version,
          String? url,
          String? localPath,
          bool? enabled,
          DateTime? installedAt}) =>
      PluginRow(
        name: name ?? this.name,
        version: version ?? this.version,
        url: url ?? this.url,
        localPath: localPath ?? this.localPath,
        enabled: enabled ?? this.enabled,
        installedAt: installedAt ?? this.installedAt,
      );
  PluginRow copyWithCompanion(PluginsCompanion data) {
    return PluginRow(
      name: data.name.present ? data.name.value : this.name,
      version: data.version.present ? data.version.value : this.version,
      url: data.url.present ? data.url.value : this.url,
      localPath: data.localPath.present ? data.localPath.value : this.localPath,
      enabled: data.enabled.present ? data.enabled.value : this.enabled,
      installedAt:
          data.installedAt.present ? data.installedAt.value : this.installedAt,
    );
  }

  @override
  String toString() {
    return (StringBuffer('PluginRow(')
          ..write('name: $name, ')
          ..write('version: $version, ')
          ..write('url: $url, ')
          ..write('localPath: $localPath, ')
          ..write('enabled: $enabled, ')
          ..write('installedAt: $installedAt')
          ..write(')'))
        .toString();
  }

  @override
  int get hashCode =>
      Object.hash(name, version, url, localPath, enabled, installedAt);
  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      (other is PluginRow &&
          other.name == this.name &&
          other.version == this.version &&
          other.url == this.url &&
          other.localPath == this.localPath &&
          other.enabled == this.enabled &&
          other.installedAt == this.installedAt);
}

class PluginsCompanion extends UpdateCompanion<PluginRow> {
  final Value<String> name;
  final Value<String> version;
  final Value<String> url;
  final Value<String> localPath;
  final Value<bool> enabled;
  final Value<DateTime> installedAt;
  final Value<int> rowid;
  const PluginsCompanion({
    this.name = const Value.absent(),
    this.version = const Value.absent(),
    this.url = const Value.absent(),
    this.localPath = const Value.absent(),
    this.enabled = const Value.absent(),
    this.installedAt = const Value.absent(),
    this.rowid = const Value.absent(),
  });
  PluginsCompanion.insert({
    required String name,
    this.version = const Value.absent(),
    this.url = const Value.absent(),
    this.localPath = const Value.absent(),
    this.enabled = const Value.absent(),
    required DateTime installedAt,
    this.rowid = const Value.absent(),
  })  : name = Value(name),
        installedAt = Value(installedAt);
  static Insertable<PluginRow> custom({
    Expression<String>? name,
    Expression<String>? version,
    Expression<String>? url,
    Expression<String>? localPath,
    Expression<bool>? enabled,
    Expression<DateTime>? installedAt,
    Expression<int>? rowid,
  }) {
    return RawValuesInsertable({
      if (name != null) 'name': name,
      if (version != null) 'version': version,
      if (url != null) 'url': url,
      if (localPath != null) 'local_path': localPath,
      if (enabled != null) 'enabled': enabled,
      if (installedAt != null) 'installed_at': installedAt,
      if (rowid != null) 'rowid': rowid,
    });
  }

  PluginsCompanion copyWith(
      {Value<String>? name,
      Value<String>? version,
      Value<String>? url,
      Value<String>? localPath,
      Value<bool>? enabled,
      Value<DateTime>? installedAt,
      Value<int>? rowid}) {
    return PluginsCompanion(
      name: name ?? this.name,
      version: version ?? this.version,
      url: url ?? this.url,
      localPath: localPath ?? this.localPath,
      enabled: enabled ?? this.enabled,
      installedAt: installedAt ?? this.installedAt,
      rowid: rowid ?? this.rowid,
    );
  }

  @override
  Map<String, Expression> toColumns(bool nullToAbsent) {
    final map = <String, Expression>{};
    if (name.present) {
      map['name'] = Variable<String>(name.value);
    }
    if (version.present) {
      map['version'] = Variable<String>(version.value);
    }
    if (url.present) {
      map['url'] = Variable<String>(url.value);
    }
    if (localPath.present) {
      map['local_path'] = Variable<String>(localPath.value);
    }
    if (enabled.present) {
      map['enabled'] = Variable<bool>(enabled.value);
    }
    if (installedAt.present) {
      map['installed_at'] = Variable<DateTime>(installedAt.value);
    }
    if (rowid.present) {
      map['rowid'] = Variable<int>(rowid.value);
    }
    return map;
  }

  @override
  String toString() {
    return (StringBuffer('PluginsCompanion(')
          ..write('name: $name, ')
          ..write('version: $version, ')
          ..write('url: $url, ')
          ..write('localPath: $localPath, ')
          ..write('enabled: $enabled, ')
          ..write('installedAt: $installedAt, ')
          ..write('rowid: $rowid')
          ..write(')'))
        .toString();
  }
}

abstract class _$AppDatabase extends GeneratedDatabase {
  _$AppDatabase(QueryExecutor e) : super(e);
  $AppDatabaseManager get managers => $AppDatabaseManager(this);
  late final $TracksTable tracks = $TracksTable(this);
  late final $MusicFoldersTable musicFolders = $MusicFoldersTable(this);
  late final $PlayerSessionsTable playerSessions = $PlayerSessionsTable(this);
  late final $PrefsTable prefs = $PrefsTable(this);
  late final $PluginsTable plugins = $PluginsTable(this);
  @override
  Iterable<TableInfo<Table, Object?>> get allTables =>
      allSchemaEntities.whereType<TableInfo<Table, Object?>>();
  @override
  List<DatabaseSchemaEntity> get allSchemaEntities =>
      [tracks, musicFolders, playerSessions, prefs, plugins];
}

typedef $$TracksTableCreateCompanionBuilder = TracksCompanion Function({
  required String path,
  Value<String> title,
  Value<String> artist,
  Value<String> album,
  Value<String> albumArtist,
  Value<String> genre,
  Value<int?> trackNumber,
  Value<int?> discNumber,
  Value<int?> year,
  Value<int> durationMs,
  Value<int?> bitrate,
  Value<int?> sampleRate,
  Value<int> sizeBytes,
  Value<String> codec,
  Value<String> folder,
  Value<String> searchKey,
  Value<bool> missing,
  Value<DateTime?> fileModifiedAt,
  required DateTime addedAt,
  Value<String> source,
  Value<String?> originPath,
  Value<int?> originSize,
  Value<int?> originMtimeSec,
  Value<bool> favorite,
  Value<DateTime?> favoriteAt,
  Value<int> playCount,
  Value<DateTime?> lastPlayedAt,
  Value<int> coverState,
  Value<int?> accent,
  Value<int> rowid,
});
typedef $$TracksTableUpdateCompanionBuilder = TracksCompanion Function({
  Value<String> path,
  Value<String> title,
  Value<String> artist,
  Value<String> album,
  Value<String> albumArtist,
  Value<String> genre,
  Value<int?> trackNumber,
  Value<int?> discNumber,
  Value<int?> year,
  Value<int> durationMs,
  Value<int?> bitrate,
  Value<int?> sampleRate,
  Value<int> sizeBytes,
  Value<String> codec,
  Value<String> folder,
  Value<String> searchKey,
  Value<bool> missing,
  Value<DateTime?> fileModifiedAt,
  Value<DateTime> addedAt,
  Value<String> source,
  Value<String?> originPath,
  Value<int?> originSize,
  Value<int?> originMtimeSec,
  Value<bool> favorite,
  Value<DateTime?> favoriteAt,
  Value<int> playCount,
  Value<DateTime?> lastPlayedAt,
  Value<int> coverState,
  Value<int?> accent,
  Value<int> rowid,
});

class $$TracksTableFilterComposer
    extends Composer<_$AppDatabase, $TracksTable> {
  $$TracksTableFilterComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnFilters<String> get path => $composableBuilder(
      column: $table.path, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get title => $composableBuilder(
      column: $table.title, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get artist => $composableBuilder(
      column: $table.artist, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get album => $composableBuilder(
      column: $table.album, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get albumArtist => $composableBuilder(
      column: $table.albumArtist, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get genre => $composableBuilder(
      column: $table.genre, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get trackNumber => $composableBuilder(
      column: $table.trackNumber, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get discNumber => $composableBuilder(
      column: $table.discNumber, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get year => $composableBuilder(
      column: $table.year, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get durationMs => $composableBuilder(
      column: $table.durationMs, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get bitrate => $composableBuilder(
      column: $table.bitrate, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get sampleRate => $composableBuilder(
      column: $table.sampleRate, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get sizeBytes => $composableBuilder(
      column: $table.sizeBytes, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get codec => $composableBuilder(
      column: $table.codec, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get folder => $composableBuilder(
      column: $table.folder, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get searchKey => $composableBuilder(
      column: $table.searchKey, builder: (column) => ColumnFilters(column));

  ColumnFilters<bool> get missing => $composableBuilder(
      column: $table.missing, builder: (column) => ColumnFilters(column));

  ColumnFilters<DateTime> get fileModifiedAt => $composableBuilder(
      column: $table.fileModifiedAt,
      builder: (column) => ColumnFilters(column));

  ColumnFilters<DateTime> get addedAt => $composableBuilder(
      column: $table.addedAt, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get source => $composableBuilder(
      column: $table.source, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get originPath => $composableBuilder(
      column: $table.originPath, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get originSize => $composableBuilder(
      column: $table.originSize, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get originMtimeSec => $composableBuilder(
      column: $table.originMtimeSec,
      builder: (column) => ColumnFilters(column));

  ColumnFilters<bool> get favorite => $composableBuilder(
      column: $table.favorite, builder: (column) => ColumnFilters(column));

  ColumnFilters<DateTime> get favoriteAt => $composableBuilder(
      column: $table.favoriteAt, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get playCount => $composableBuilder(
      column: $table.playCount, builder: (column) => ColumnFilters(column));

  ColumnFilters<DateTime> get lastPlayedAt => $composableBuilder(
      column: $table.lastPlayedAt, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get coverState => $composableBuilder(
      column: $table.coverState, builder: (column) => ColumnFilters(column));

  ColumnFilters<int> get accent => $composableBuilder(
      column: $table.accent, builder: (column) => ColumnFilters(column));
}

class $$TracksTableOrderingComposer
    extends Composer<_$AppDatabase, $TracksTable> {
  $$TracksTableOrderingComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnOrderings<String> get path => $composableBuilder(
      column: $table.path, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get title => $composableBuilder(
      column: $table.title, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get artist => $composableBuilder(
      column: $table.artist, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get album => $composableBuilder(
      column: $table.album, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get albumArtist => $composableBuilder(
      column: $table.albumArtist, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get genre => $composableBuilder(
      column: $table.genre, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get trackNumber => $composableBuilder(
      column: $table.trackNumber, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get discNumber => $composableBuilder(
      column: $table.discNumber, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get year => $composableBuilder(
      column: $table.year, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get durationMs => $composableBuilder(
      column: $table.durationMs, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get bitrate => $composableBuilder(
      column: $table.bitrate, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get sampleRate => $composableBuilder(
      column: $table.sampleRate, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get sizeBytes => $composableBuilder(
      column: $table.sizeBytes, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get codec => $composableBuilder(
      column: $table.codec, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get folder => $composableBuilder(
      column: $table.folder, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get searchKey => $composableBuilder(
      column: $table.searchKey, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<bool> get missing => $composableBuilder(
      column: $table.missing, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<DateTime> get fileModifiedAt => $composableBuilder(
      column: $table.fileModifiedAt,
      builder: (column) => ColumnOrderings(column));

  ColumnOrderings<DateTime> get addedAt => $composableBuilder(
      column: $table.addedAt, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get source => $composableBuilder(
      column: $table.source, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get originPath => $composableBuilder(
      column: $table.originPath, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get originSize => $composableBuilder(
      column: $table.originSize, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get originMtimeSec => $composableBuilder(
      column: $table.originMtimeSec,
      builder: (column) => ColumnOrderings(column));

  ColumnOrderings<bool> get favorite => $composableBuilder(
      column: $table.favorite, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<DateTime> get favoriteAt => $composableBuilder(
      column: $table.favoriteAt, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get playCount => $composableBuilder(
      column: $table.playCount, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<DateTime> get lastPlayedAt => $composableBuilder(
      column: $table.lastPlayedAt,
      builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get coverState => $composableBuilder(
      column: $table.coverState, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<int> get accent => $composableBuilder(
      column: $table.accent, builder: (column) => ColumnOrderings(column));
}

class $$TracksTableAnnotationComposer
    extends Composer<_$AppDatabase, $TracksTable> {
  $$TracksTableAnnotationComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  GeneratedColumn<String> get path =>
      $composableBuilder(column: $table.path, builder: (column) => column);

  GeneratedColumn<String> get title =>
      $composableBuilder(column: $table.title, builder: (column) => column);

  GeneratedColumn<String> get artist =>
      $composableBuilder(column: $table.artist, builder: (column) => column);

  GeneratedColumn<String> get album =>
      $composableBuilder(column: $table.album, builder: (column) => column);

  GeneratedColumn<String> get albumArtist => $composableBuilder(
      column: $table.albumArtist, builder: (column) => column);

  GeneratedColumn<String> get genre =>
      $composableBuilder(column: $table.genre, builder: (column) => column);

  GeneratedColumn<int> get trackNumber => $composableBuilder(
      column: $table.trackNumber, builder: (column) => column);

  GeneratedColumn<int> get discNumber => $composableBuilder(
      column: $table.discNumber, builder: (column) => column);

  GeneratedColumn<int> get year =>
      $composableBuilder(column: $table.year, builder: (column) => column);

  GeneratedColumn<int> get durationMs => $composableBuilder(
      column: $table.durationMs, builder: (column) => column);

  GeneratedColumn<int> get bitrate =>
      $composableBuilder(column: $table.bitrate, builder: (column) => column);

  GeneratedColumn<int> get sampleRate => $composableBuilder(
      column: $table.sampleRate, builder: (column) => column);

  GeneratedColumn<int> get sizeBytes =>
      $composableBuilder(column: $table.sizeBytes, builder: (column) => column);

  GeneratedColumn<String> get codec =>
      $composableBuilder(column: $table.codec, builder: (column) => column);

  GeneratedColumn<String> get folder =>
      $composableBuilder(column: $table.folder, builder: (column) => column);

  GeneratedColumn<String> get searchKey =>
      $composableBuilder(column: $table.searchKey, builder: (column) => column);

  GeneratedColumn<bool> get missing =>
      $composableBuilder(column: $table.missing, builder: (column) => column);

  GeneratedColumn<DateTime> get fileModifiedAt => $composableBuilder(
      column: $table.fileModifiedAt, builder: (column) => column);

  GeneratedColumn<DateTime> get addedAt =>
      $composableBuilder(column: $table.addedAt, builder: (column) => column);

  GeneratedColumn<String> get source =>
      $composableBuilder(column: $table.source, builder: (column) => column);

  GeneratedColumn<String> get originPath => $composableBuilder(
      column: $table.originPath, builder: (column) => column);

  GeneratedColumn<int> get originSize => $composableBuilder(
      column: $table.originSize, builder: (column) => column);

  GeneratedColumn<int> get originMtimeSec => $composableBuilder(
      column: $table.originMtimeSec, builder: (column) => column);

  GeneratedColumn<bool> get favorite =>
      $composableBuilder(column: $table.favorite, builder: (column) => column);

  GeneratedColumn<DateTime> get favoriteAt => $composableBuilder(
      column: $table.favoriteAt, builder: (column) => column);

  GeneratedColumn<int> get playCount =>
      $composableBuilder(column: $table.playCount, builder: (column) => column);

  GeneratedColumn<DateTime> get lastPlayedAt => $composableBuilder(
      column: $table.lastPlayedAt, builder: (column) => column);

  GeneratedColumn<int> get coverState => $composableBuilder(
      column: $table.coverState, builder: (column) => column);

  GeneratedColumn<int> get accent =>
      $composableBuilder(column: $table.accent, builder: (column) => column);
}

class $$TracksTableTableManager extends RootTableManager<
    _$AppDatabase,
    $TracksTable,
    TrackRow,
    $$TracksTableFilterComposer,
    $$TracksTableOrderingComposer,
    $$TracksTableAnnotationComposer,
    $$TracksTableCreateCompanionBuilder,
    $$TracksTableUpdateCompanionBuilder,
    (TrackRow, BaseReferences<_$AppDatabase, $TracksTable, TrackRow>),
    TrackRow,
    PrefetchHooks Function()> {
  $$TracksTableTableManager(_$AppDatabase db, $TracksTable table)
      : super(TableManagerState(
          db: db,
          table: table,
          createFilteringComposer: () =>
              $$TracksTableFilterComposer($db: db, $table: table),
          createOrderingComposer: () =>
              $$TracksTableOrderingComposer($db: db, $table: table),
          createComputedFieldComposer: () =>
              $$TracksTableAnnotationComposer($db: db, $table: table),
          updateCompanionCallback: ({
            Value<String> path = const Value.absent(),
            Value<String> title = const Value.absent(),
            Value<String> artist = const Value.absent(),
            Value<String> album = const Value.absent(),
            Value<String> albumArtist = const Value.absent(),
            Value<String> genre = const Value.absent(),
            Value<int?> trackNumber = const Value.absent(),
            Value<int?> discNumber = const Value.absent(),
            Value<int?> year = const Value.absent(),
            Value<int> durationMs = const Value.absent(),
            Value<int?> bitrate = const Value.absent(),
            Value<int?> sampleRate = const Value.absent(),
            Value<int> sizeBytes = const Value.absent(),
            Value<String> codec = const Value.absent(),
            Value<String> folder = const Value.absent(),
            Value<String> searchKey = const Value.absent(),
            Value<bool> missing = const Value.absent(),
            Value<DateTime?> fileModifiedAt = const Value.absent(),
            Value<DateTime> addedAt = const Value.absent(),
            Value<String> source = const Value.absent(),
            Value<String?> originPath = const Value.absent(),
            Value<int?> originSize = const Value.absent(),
            Value<int?> originMtimeSec = const Value.absent(),
            Value<bool> favorite = const Value.absent(),
            Value<DateTime?> favoriteAt = const Value.absent(),
            Value<int> playCount = const Value.absent(),
            Value<DateTime?> lastPlayedAt = const Value.absent(),
            Value<int> coverState = const Value.absent(),
            Value<int?> accent = const Value.absent(),
            Value<int> rowid = const Value.absent(),
          }) =>
              TracksCompanion(
            path: path,
            title: title,
            artist: artist,
            album: album,
            albumArtist: albumArtist,
            genre: genre,
            trackNumber: trackNumber,
            discNumber: discNumber,
            year: year,
            durationMs: durationMs,
            bitrate: bitrate,
            sampleRate: sampleRate,
            sizeBytes: sizeBytes,
            codec: codec,
            folder: folder,
            searchKey: searchKey,
            missing: missing,
            fileModifiedAt: fileModifiedAt,
            addedAt: addedAt,
            source: source,
            originPath: originPath,
            originSize: originSize,
            originMtimeSec: originMtimeSec,
            favorite: favorite,
            favoriteAt: favoriteAt,
            playCount: playCount,
            lastPlayedAt: lastPlayedAt,
            coverState: coverState,
            accent: accent,
            rowid: rowid,
          ),
          createCompanionCallback: ({
            required String path,
            Value<String> title = const Value.absent(),
            Value<String> artist = const Value.absent(),
            Value<String> album = const Value.absent(),
            Value<String> albumArtist = const Value.absent(),
            Value<String> genre = const Value.absent(),
            Value<int?> trackNumber = const Value.absent(),
            Value<int?> discNumber = const Value.absent(),
            Value<int?> year = const Value.absent(),
            Value<int> durationMs = const Value.absent(),
            Value<int?> bitrate = const Value.absent(),
            Value<int?> sampleRate = const Value.absent(),
            Value<int> sizeBytes = const Value.absent(),
            Value<String> codec = const Value.absent(),
            Value<String> folder = const Value.absent(),
            Value<String> searchKey = const Value.absent(),
            Value<bool> missing = const Value.absent(),
            Value<DateTime?> fileModifiedAt = const Value.absent(),
            required DateTime addedAt,
            Value<String> source = const Value.absent(),
            Value<String?> originPath = const Value.absent(),
            Value<int?> originSize = const Value.absent(),
            Value<int?> originMtimeSec = const Value.absent(),
            Value<bool> favorite = const Value.absent(),
            Value<DateTime?> favoriteAt = const Value.absent(),
            Value<int> playCount = const Value.absent(),
            Value<DateTime?> lastPlayedAt = const Value.absent(),
            Value<int> coverState = const Value.absent(),
            Value<int?> accent = const Value.absent(),
            Value<int> rowid = const Value.absent(),
          }) =>
              TracksCompanion.insert(
            path: path,
            title: title,
            artist: artist,
            album: album,
            albumArtist: albumArtist,
            genre: genre,
            trackNumber: trackNumber,
            discNumber: discNumber,
            year: year,
            durationMs: durationMs,
            bitrate: bitrate,
            sampleRate: sampleRate,
            sizeBytes: sizeBytes,
            codec: codec,
            folder: folder,
            searchKey: searchKey,
            missing: missing,
            fileModifiedAt: fileModifiedAt,
            addedAt: addedAt,
            source: source,
            originPath: originPath,
            originSize: originSize,
            originMtimeSec: originMtimeSec,
            favorite: favorite,
            favoriteAt: favoriteAt,
            playCount: playCount,
            lastPlayedAt: lastPlayedAt,
            coverState: coverState,
            accent: accent,
            rowid: rowid,
          ),
          withReferenceMapper: (p0) => p0
              .map((e) => (
                    e.readTable<$TracksTable, TrackRow>(table),
                    BaseReferences<_$AppDatabase, $TracksTable, TrackRow>(
                        db, table, e)
                  ))
              .toList(),
          prefetchHooksCallback: null,
        ));
}

typedef $$TracksTableProcessedTableManager = ProcessedTableManager<
    _$AppDatabase,
    $TracksTable,
    TrackRow,
    $$TracksTableFilterComposer,
    $$TracksTableOrderingComposer,
    $$TracksTableAnnotationComposer,
    $$TracksTableCreateCompanionBuilder,
    $$TracksTableUpdateCompanionBuilder,
    (TrackRow, BaseReferences<_$AppDatabase, $TracksTable, TrackRow>),
    TrackRow,
    PrefetchHooks Function()>;
typedef $$MusicFoldersTableCreateCompanionBuilder = MusicFoldersCompanion
    Function({
  required String path,
  Value<String> name,
  required DateTime addedAt,
  Value<DateTime?> lastScanAt,
  Value<int> rowid,
});
typedef $$MusicFoldersTableUpdateCompanionBuilder = MusicFoldersCompanion
    Function({
  Value<String> path,
  Value<String> name,
  Value<DateTime> addedAt,
  Value<DateTime?> lastScanAt,
  Value<int> rowid,
});

class $$MusicFoldersTableFilterComposer
    extends Composer<_$AppDatabase, $MusicFoldersTable> {
  $$MusicFoldersTableFilterComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnFilters<String> get path => $composableBuilder(
      column: $table.path, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get name => $composableBuilder(
      column: $table.name, builder: (column) => ColumnFilters(column));

  ColumnFilters<DateTime> get addedAt => $composableBuilder(
      column: $table.addedAt, builder: (column) => ColumnFilters(column));

  ColumnFilters<DateTime> get lastScanAt => $composableBuilder(
      column: $table.lastScanAt, builder: (column) => ColumnFilters(column));
}

class $$MusicFoldersTableOrderingComposer
    extends Composer<_$AppDatabase, $MusicFoldersTable> {
  $$MusicFoldersTableOrderingComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnOrderings<String> get path => $composableBuilder(
      column: $table.path, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get name => $composableBuilder(
      column: $table.name, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<DateTime> get addedAt => $composableBuilder(
      column: $table.addedAt, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<DateTime> get lastScanAt => $composableBuilder(
      column: $table.lastScanAt, builder: (column) => ColumnOrderings(column));
}

class $$MusicFoldersTableAnnotationComposer
    extends Composer<_$AppDatabase, $MusicFoldersTable> {
  $$MusicFoldersTableAnnotationComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  GeneratedColumn<String> get path =>
      $composableBuilder(column: $table.path, builder: (column) => column);

  GeneratedColumn<String> get name =>
      $composableBuilder(column: $table.name, builder: (column) => column);

  GeneratedColumn<DateTime> get addedAt =>
      $composableBuilder(column: $table.addedAt, builder: (column) => column);

  GeneratedColumn<DateTime> get lastScanAt => $composableBuilder(
      column: $table.lastScanAt, builder: (column) => column);
}

class $$MusicFoldersTableTableManager extends RootTableManager<
    _$AppDatabase,
    $MusicFoldersTable,
    FolderRow,
    $$MusicFoldersTableFilterComposer,
    $$MusicFoldersTableOrderingComposer,
    $$MusicFoldersTableAnnotationComposer,
    $$MusicFoldersTableCreateCompanionBuilder,
    $$MusicFoldersTableUpdateCompanionBuilder,
    (FolderRow, BaseReferences<_$AppDatabase, $MusicFoldersTable, FolderRow>),
    FolderRow,
    PrefetchHooks Function()> {
  $$MusicFoldersTableTableManager(_$AppDatabase db, $MusicFoldersTable table)
      : super(TableManagerState(
          db: db,
          table: table,
          createFilteringComposer: () =>
              $$MusicFoldersTableFilterComposer($db: db, $table: table),
          createOrderingComposer: () =>
              $$MusicFoldersTableOrderingComposer($db: db, $table: table),
          createComputedFieldComposer: () =>
              $$MusicFoldersTableAnnotationComposer($db: db, $table: table),
          updateCompanionCallback: ({
            Value<String> path = const Value.absent(),
            Value<String> name = const Value.absent(),
            Value<DateTime> addedAt = const Value.absent(),
            Value<DateTime?> lastScanAt = const Value.absent(),
            Value<int> rowid = const Value.absent(),
          }) =>
              MusicFoldersCompanion(
            path: path,
            name: name,
            addedAt: addedAt,
            lastScanAt: lastScanAt,
            rowid: rowid,
          ),
          createCompanionCallback: ({
            required String path,
            Value<String> name = const Value.absent(),
            required DateTime addedAt,
            Value<DateTime?> lastScanAt = const Value.absent(),
            Value<int> rowid = const Value.absent(),
          }) =>
              MusicFoldersCompanion.insert(
            path: path,
            name: name,
            addedAt: addedAt,
            lastScanAt: lastScanAt,
            rowid: rowid,
          ),
          withReferenceMapper: (p0) => p0
              .map((e) => (
                    e.readTable<$MusicFoldersTable, FolderRow>(table),
                    BaseReferences<_$AppDatabase, $MusicFoldersTable,
                        FolderRow>(db, table, e)
                  ))
              .toList(),
          prefetchHooksCallback: null,
        ));
}

typedef $$MusicFoldersTableProcessedTableManager = ProcessedTableManager<
    _$AppDatabase,
    $MusicFoldersTable,
    FolderRow,
    $$MusicFoldersTableFilterComposer,
    $$MusicFoldersTableOrderingComposer,
    $$MusicFoldersTableAnnotationComposer,
    $$MusicFoldersTableCreateCompanionBuilder,
    $$MusicFoldersTableUpdateCompanionBuilder,
    (FolderRow, BaseReferences<_$AppDatabase, $MusicFoldersTable, FolderRow>),
    FolderRow,
    PrefetchHooks Function()>;
typedef $$PlayerSessionsTableCreateCompanionBuilder = PlayerSessionsCompanion
    Function({
  Value<int> id,
  Value<String> payload,
  required DateTime updatedAt,
});
typedef $$PlayerSessionsTableUpdateCompanionBuilder = PlayerSessionsCompanion
    Function({
  Value<int> id,
  Value<String> payload,
  Value<DateTime> updatedAt,
});

class $$PlayerSessionsTableFilterComposer
    extends Composer<_$AppDatabase, $PlayerSessionsTable> {
  $$PlayerSessionsTableFilterComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnFilters<int> get id => $composableBuilder(
      column: $table.id, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get payload => $composableBuilder(
      column: $table.payload, builder: (column) => ColumnFilters(column));

  ColumnFilters<DateTime> get updatedAt => $composableBuilder(
      column: $table.updatedAt, builder: (column) => ColumnFilters(column));
}

class $$PlayerSessionsTableOrderingComposer
    extends Composer<_$AppDatabase, $PlayerSessionsTable> {
  $$PlayerSessionsTableOrderingComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnOrderings<int> get id => $composableBuilder(
      column: $table.id, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get payload => $composableBuilder(
      column: $table.payload, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<DateTime> get updatedAt => $composableBuilder(
      column: $table.updatedAt, builder: (column) => ColumnOrderings(column));
}

class $$PlayerSessionsTableAnnotationComposer
    extends Composer<_$AppDatabase, $PlayerSessionsTable> {
  $$PlayerSessionsTableAnnotationComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  GeneratedColumn<int> get id =>
      $composableBuilder(column: $table.id, builder: (column) => column);

  GeneratedColumn<String> get payload =>
      $composableBuilder(column: $table.payload, builder: (column) => column);

  GeneratedColumn<DateTime> get updatedAt =>
      $composableBuilder(column: $table.updatedAt, builder: (column) => column);
}

class $$PlayerSessionsTableTableManager extends RootTableManager<
    _$AppDatabase,
    $PlayerSessionsTable,
    PlayerSessionRow,
    $$PlayerSessionsTableFilterComposer,
    $$PlayerSessionsTableOrderingComposer,
    $$PlayerSessionsTableAnnotationComposer,
    $$PlayerSessionsTableCreateCompanionBuilder,
    $$PlayerSessionsTableUpdateCompanionBuilder,
    (
      PlayerSessionRow,
      BaseReferences<_$AppDatabase, $PlayerSessionsTable, PlayerSessionRow>
    ),
    PlayerSessionRow,
    PrefetchHooks Function()> {
  $$PlayerSessionsTableTableManager(
      _$AppDatabase db, $PlayerSessionsTable table)
      : super(TableManagerState(
          db: db,
          table: table,
          createFilteringComposer: () =>
              $$PlayerSessionsTableFilterComposer($db: db, $table: table),
          createOrderingComposer: () =>
              $$PlayerSessionsTableOrderingComposer($db: db, $table: table),
          createComputedFieldComposer: () =>
              $$PlayerSessionsTableAnnotationComposer($db: db, $table: table),
          updateCompanionCallback: ({
            Value<int> id = const Value.absent(),
            Value<String> payload = const Value.absent(),
            Value<DateTime> updatedAt = const Value.absent(),
          }) =>
              PlayerSessionsCompanion(
            id: id,
            payload: payload,
            updatedAt: updatedAt,
          ),
          createCompanionCallback: ({
            Value<int> id = const Value.absent(),
            Value<String> payload = const Value.absent(),
            required DateTime updatedAt,
          }) =>
              PlayerSessionsCompanion.insert(
            id: id,
            payload: payload,
            updatedAt: updatedAt,
          ),
          withReferenceMapper: (p0) => p0
              .map((e) => (
                    e.readTable<$PlayerSessionsTable, PlayerSessionRow>(table),
                    BaseReferences<_$AppDatabase, $PlayerSessionsTable,
                        PlayerSessionRow>(db, table, e)
                  ))
              .toList(),
          prefetchHooksCallback: null,
        ));
}

typedef $$PlayerSessionsTableProcessedTableManager = ProcessedTableManager<
    _$AppDatabase,
    $PlayerSessionsTable,
    PlayerSessionRow,
    $$PlayerSessionsTableFilterComposer,
    $$PlayerSessionsTableOrderingComposer,
    $$PlayerSessionsTableAnnotationComposer,
    $$PlayerSessionsTableCreateCompanionBuilder,
    $$PlayerSessionsTableUpdateCompanionBuilder,
    (
      PlayerSessionRow,
      BaseReferences<_$AppDatabase, $PlayerSessionsTable, PlayerSessionRow>
    ),
    PlayerSessionRow,
    PrefetchHooks Function()>;
typedef $$PrefsTableCreateCompanionBuilder = PrefsCompanion Function({
  required String key,
  required String value,
  Value<int> rowid,
});
typedef $$PrefsTableUpdateCompanionBuilder = PrefsCompanion Function({
  Value<String> key,
  Value<String> value,
  Value<int> rowid,
});

class $$PrefsTableFilterComposer extends Composer<_$AppDatabase, $PrefsTable> {
  $$PrefsTableFilterComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnFilters<String> get key => $composableBuilder(
      column: $table.key, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get value => $composableBuilder(
      column: $table.value, builder: (column) => ColumnFilters(column));
}

class $$PrefsTableOrderingComposer
    extends Composer<_$AppDatabase, $PrefsTable> {
  $$PrefsTableOrderingComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnOrderings<String> get key => $composableBuilder(
      column: $table.key, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get value => $composableBuilder(
      column: $table.value, builder: (column) => ColumnOrderings(column));
}

class $$PrefsTableAnnotationComposer
    extends Composer<_$AppDatabase, $PrefsTable> {
  $$PrefsTableAnnotationComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  GeneratedColumn<String> get key =>
      $composableBuilder(column: $table.key, builder: (column) => column);

  GeneratedColumn<String> get value =>
      $composableBuilder(column: $table.value, builder: (column) => column);
}

class $$PrefsTableTableManager extends RootTableManager<
    _$AppDatabase,
    $PrefsTable,
    PrefRow,
    $$PrefsTableFilterComposer,
    $$PrefsTableOrderingComposer,
    $$PrefsTableAnnotationComposer,
    $$PrefsTableCreateCompanionBuilder,
    $$PrefsTableUpdateCompanionBuilder,
    (PrefRow, BaseReferences<_$AppDatabase, $PrefsTable, PrefRow>),
    PrefRow,
    PrefetchHooks Function()> {
  $$PrefsTableTableManager(_$AppDatabase db, $PrefsTable table)
      : super(TableManagerState(
          db: db,
          table: table,
          createFilteringComposer: () =>
              $$PrefsTableFilterComposer($db: db, $table: table),
          createOrderingComposer: () =>
              $$PrefsTableOrderingComposer($db: db, $table: table),
          createComputedFieldComposer: () =>
              $$PrefsTableAnnotationComposer($db: db, $table: table),
          updateCompanionCallback: ({
            Value<String> key = const Value.absent(),
            Value<String> value = const Value.absent(),
            Value<int> rowid = const Value.absent(),
          }) =>
              PrefsCompanion(
            key: key,
            value: value,
            rowid: rowid,
          ),
          createCompanionCallback: ({
            required String key,
            required String value,
            Value<int> rowid = const Value.absent(),
          }) =>
              PrefsCompanion.insert(
            key: key,
            value: value,
            rowid: rowid,
          ),
          withReferenceMapper: (p0) => p0
              .map((e) => (
                    e.readTable<$PrefsTable, PrefRow>(table),
                    BaseReferences<_$AppDatabase, $PrefsTable, PrefRow>(
                        db, table, e)
                  ))
              .toList(),
          prefetchHooksCallback: null,
        ));
}

typedef $$PrefsTableProcessedTableManager = ProcessedTableManager<
    _$AppDatabase,
    $PrefsTable,
    PrefRow,
    $$PrefsTableFilterComposer,
    $$PrefsTableOrderingComposer,
    $$PrefsTableAnnotationComposer,
    $$PrefsTableCreateCompanionBuilder,
    $$PrefsTableUpdateCompanionBuilder,
    (PrefRow, BaseReferences<_$AppDatabase, $PrefsTable, PrefRow>),
    PrefRow,
    PrefetchHooks Function()>;
typedef $$PluginsTableCreateCompanionBuilder = PluginsCompanion Function({
  required String name,
  Value<String> version,
  Value<String> url,
  Value<String> localPath,
  Value<bool> enabled,
  required DateTime installedAt,
  Value<int> rowid,
});
typedef $$PluginsTableUpdateCompanionBuilder = PluginsCompanion Function({
  Value<String> name,
  Value<String> version,
  Value<String> url,
  Value<String> localPath,
  Value<bool> enabled,
  Value<DateTime> installedAt,
  Value<int> rowid,
});

class $$PluginsTableFilterComposer
    extends Composer<_$AppDatabase, $PluginsTable> {
  $$PluginsTableFilterComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnFilters<String> get name => $composableBuilder(
      column: $table.name, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get version => $composableBuilder(
      column: $table.version, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get url => $composableBuilder(
      column: $table.url, builder: (column) => ColumnFilters(column));

  ColumnFilters<String> get localPath => $composableBuilder(
      column: $table.localPath, builder: (column) => ColumnFilters(column));

  ColumnFilters<bool> get enabled => $composableBuilder(
      column: $table.enabled, builder: (column) => ColumnFilters(column));

  ColumnFilters<DateTime> get installedAt => $composableBuilder(
      column: $table.installedAt, builder: (column) => ColumnFilters(column));
}

class $$PluginsTableOrderingComposer
    extends Composer<_$AppDatabase, $PluginsTable> {
  $$PluginsTableOrderingComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  ColumnOrderings<String> get name => $composableBuilder(
      column: $table.name, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get version => $composableBuilder(
      column: $table.version, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get url => $composableBuilder(
      column: $table.url, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<String> get localPath => $composableBuilder(
      column: $table.localPath, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<bool> get enabled => $composableBuilder(
      column: $table.enabled, builder: (column) => ColumnOrderings(column));

  ColumnOrderings<DateTime> get installedAt => $composableBuilder(
      column: $table.installedAt, builder: (column) => ColumnOrderings(column));
}

class $$PluginsTableAnnotationComposer
    extends Composer<_$AppDatabase, $PluginsTable> {
  $$PluginsTableAnnotationComposer({
    required super.$db,
    required super.$table,
    super.joinBuilder,
    super.$addJoinBuilderToRootComposer,
    super.$removeJoinBuilderFromRootComposer,
  });
  GeneratedColumn<String> get name =>
      $composableBuilder(column: $table.name, builder: (column) => column);

  GeneratedColumn<String> get version =>
      $composableBuilder(column: $table.version, builder: (column) => column);

  GeneratedColumn<String> get url =>
      $composableBuilder(column: $table.url, builder: (column) => column);

  GeneratedColumn<String> get localPath =>
      $composableBuilder(column: $table.localPath, builder: (column) => column);

  GeneratedColumn<bool> get enabled =>
      $composableBuilder(column: $table.enabled, builder: (column) => column);

  GeneratedColumn<DateTime> get installedAt => $composableBuilder(
      column: $table.installedAt, builder: (column) => column);
}

class $$PluginsTableTableManager extends RootTableManager<
    _$AppDatabase,
    $PluginsTable,
    PluginRow,
    $$PluginsTableFilterComposer,
    $$PluginsTableOrderingComposer,
    $$PluginsTableAnnotationComposer,
    $$PluginsTableCreateCompanionBuilder,
    $$PluginsTableUpdateCompanionBuilder,
    (PluginRow, BaseReferences<_$AppDatabase, $PluginsTable, PluginRow>),
    PluginRow,
    PrefetchHooks Function()> {
  $$PluginsTableTableManager(_$AppDatabase db, $PluginsTable table)
      : super(TableManagerState(
          db: db,
          table: table,
          createFilteringComposer: () =>
              $$PluginsTableFilterComposer($db: db, $table: table),
          createOrderingComposer: () =>
              $$PluginsTableOrderingComposer($db: db, $table: table),
          createComputedFieldComposer: () =>
              $$PluginsTableAnnotationComposer($db: db, $table: table),
          updateCompanionCallback: ({
            Value<String> name = const Value.absent(),
            Value<String> version = const Value.absent(),
            Value<String> url = const Value.absent(),
            Value<String> localPath = const Value.absent(),
            Value<bool> enabled = const Value.absent(),
            Value<DateTime> installedAt = const Value.absent(),
            Value<int> rowid = const Value.absent(),
          }) =>
              PluginsCompanion(
            name: name,
            version: version,
            url: url,
            localPath: localPath,
            enabled: enabled,
            installedAt: installedAt,
            rowid: rowid,
          ),
          createCompanionCallback: ({
            required String name,
            Value<String> version = const Value.absent(),
            Value<String> url = const Value.absent(),
            Value<String> localPath = const Value.absent(),
            Value<bool> enabled = const Value.absent(),
            required DateTime installedAt,
            Value<int> rowid = const Value.absent(),
          }) =>
              PluginsCompanion.insert(
            name: name,
            version: version,
            url: url,
            localPath: localPath,
            enabled: enabled,
            installedAt: installedAt,
            rowid: rowid,
          ),
          withReferenceMapper: (p0) => p0
              .map((e) => (
                    e.readTable<$PluginsTable, PluginRow>(table),
                    BaseReferences<_$AppDatabase, $PluginsTable, PluginRow>(
                        db, table, e)
                  ))
              .toList(),
          prefetchHooksCallback: null,
        ));
}

typedef $$PluginsTableProcessedTableManager = ProcessedTableManager<
    _$AppDatabase,
    $PluginsTable,
    PluginRow,
    $$PluginsTableFilterComposer,
    $$PluginsTableOrderingComposer,
    $$PluginsTableAnnotationComposer,
    $$PluginsTableCreateCompanionBuilder,
    $$PluginsTableUpdateCompanionBuilder,
    (PluginRow, BaseReferences<_$AppDatabase, $PluginsTable, PluginRow>),
    PluginRow,
    PrefetchHooks Function()>;

class $AppDatabaseManager {
  final _$AppDatabase _db;
  $AppDatabaseManager(this._db);
  $$TracksTableTableManager get tracks =>
      $$TracksTableTableManager(_db, _db.tracks);
  $$MusicFoldersTableTableManager get musicFolders =>
      $$MusicFoldersTableTableManager(_db, _db.musicFolders);
  $$PlayerSessionsTableTableManager get playerSessions =>
      $$PlayerSessionsTableTableManager(_db, _db.playerSessions);
  $$PrefsTableTableManager get prefs =>
      $$PrefsTableTableManager(_db, _db.prefs);
  $$PluginsTableTableManager get plugins =>
      $$PluginsTableTableManager(_db, _db.plugins);
}
