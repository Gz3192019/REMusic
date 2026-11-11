import 'dart:async';

import 'package:audio_service/audio_service.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../../core/widgets/shimmer.dart';
import '../../core/widgets/track_tile.dart';
import '../../data/db/app_database.dart';
import '../../data/player/media_item_mapper.dart';
import '../../data/providers.dart';
import '../../data/source/music_item.dart';
import '../source/download_quality.dart';
import '../player/mini_player.dart';
import '../player/player_controller.dart';
import 'track_actions.dart';

/// 搜索词。和「全部歌曲」的筛选查询分开存：
/// 搜索完返回列表，不该让列表还停在过滤状态。
final StateProvider<String> searchQueryProvider =
    StateProvider<String>((Ref ref) => '');

final StreamProvider<List<TrackRow>> searchResultsProvider =
    StreamProvider<List<TrackRow>>((Ref ref) {
  final String query = ref.watch(searchQueryProvider).trim();
  if (query.isEmpty) return Stream<List<TrackRow>>.value(const <TrackRow>[]);
  return ref.watch(libraryRepositoryProvider).watchTracks(
        query: query,
        sort: TrackSort.titleAsc,
      );
});

/// 统一搜索页：本地 / 洛雪 / 插件源三个 Tab 共用一个搜索框。
///
/// 本地搜曲库（标题/艺术家/专辑/文件名）；洛雪搜内置五平台；
/// 插件源搜已安装启用的 MusicFree 插件。三者合并到这一页，不再单独开页。
class SearchPage extends ConsumerStatefulWidget {
  const SearchPage({super.key});

  @override
  ConsumerState<SearchPage> createState() => _SearchPageState();
}

enum _SearchTab { local, lx, plugin }

class _SearchPageState extends ConsumerState<SearchPage> {
  final TextEditingController _controller = TextEditingController();
  Timer? _debounce;

  _SearchTab _tab = _SearchTab.local;

  Future<List<OnlineMusicItem>>? _onlineFuture;
  List<OnlineMusicItem> _onlineResults = const <OnlineMusicItem>[];
  String _onlineQuery = '';

  @override
  void initState() {
    super.initState();
    // 每次进来都是干净的一次搜索，不继承上次的输入。
    WidgetsBinding.instance.addPostFrameCallback((_) {
      ref.read(searchQueryProvider.notifier).state = '';
    });
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _controller.dispose();
    super.dispose();
  }

  void _onChanged(String value) {
    _debounce?.cancel();
    _debounce = Timer(const Duration(milliseconds: 220), () {
      if (!mounted) return;
      ref.read(searchQueryProvider.notifier).state = value;
      _triggerOnline(value);
    });
  }

  /// 输入或切 Tab 时，按当前 Tab 触发对应的在线搜索。
  void _triggerOnline(String value) {
    final String q = value.trim();
    if (_tab == _SearchTab.local || q.isEmpty) {
      setState(() {
        _onlineFuture = null;
        _onlineResults = const <OnlineMusicItem>[];
        _onlineQuery = q;
      });
      return;
    }
    setState(() {
      _onlineQuery = q;
      _onlineFuture = _runOnline(q);
    });
  }

  Future<List<OnlineMusicItem>> _runOnline(String query) async {
    final List<OnlineMusicItem> out;
    if (_tab == _SearchTab.lx) {
      out = await ref.read(lxSourceProvider).searchAll(query, 1);
    } else {
      out = await ref.read(pluginSourceProvider).search(query, 1);
    }
    if (mounted) setState(() => _onlineResults = out);
    return out;
  }

  void _switchTab(_SearchTab tab) {
    if (_tab == tab) return;
    setState(() => _tab = tab);
    final String q = ref.read(searchQueryProvider).trim();
    if (q.isNotEmpty) _triggerOnline(q);
  }

  /// 取一条在线音乐的播放地址（洛雪走 LxSource，插件走 PluginSource）。
  Future<String?> _resolveUrl(OnlineMusicItem item) async {
    return item.platform.startsWith('lx_')
        ? await ref.read(lxSourceProvider).getMusicUrl(item)
        : await ref.read(pluginSourceProvider).getMediaUrl(item);
  }

  Future<void> _playOnline(OnlineMusicItem item) async {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(const SnackBar(content: Text('正在获取播放地址…')));
    final String? url = await _resolveUrl(item);
    if (!mounted) return;
    ScaffoldMessenger.of(context).hideCurrentSnackBar();
    if (url == null || url.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('这个音源拿不到播放地址（可能需导入脚本或音源失效）')),
      );
      return;
    }
    final MediaItem mediaItem = mediaItemOfOnline(item, url);
    await ref
        .read(playerControllerProvider)
        .playMediaItems(<MediaItem>[mediaItem], 0);
  }

  /// 把一首在线音乐下载到本地「下载」目录并入库。
  Future<void> _download(OnlineMusicItem item) async {
    // 按歌曲通道弹对应品质：洛雪走 quality 档，插件走 MusicFree type 档。
    final bool isLx = item.platform.startsWith('lx_');
    final String? q = await showDownloadQualityPicker(context, isLx: isLx);
    if (q == null || !mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(const SnackBar(content: Text('正在获取下载地址…')));
    final String? url = isLx
        ? await ref.read(lxSourceProvider).getMusicUrl(item, quality: q)
        : await ref.read(pluginSourceProvider).getMediaUrl(item, type: q);
    if (!mounted) return;
    ScaffoldMessenger.of(context).hideCurrentSnackBar();
    if (url == null || url.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('这个音源拿不到播放地址，无法下载')),
      );
      return;
    }
    final String? err = await ref
        .read(libraryRepositoryProvider)
        .downloadOnline(item, url);
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(err ?? '已下载：${item.title}')));
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final String query = ref.watch(searchQueryProvider).trim();

    return Scaffold(
      appBar: AppBar(
        titleSpacing: 0,
        title: TextField(
          controller: _controller,
          autofocus: true,
          textInputAction: TextInputAction.search,
          onChanged: _onChanged,
          style: context.t.bodyLarge?.copyWith(color: c.text),
          decoration: InputDecoration(
            hintText: '歌名、艺术家、专辑或文件名',
            filled: false,
            border: InputBorder.none,
            enabledBorder: InputBorder.none,
            focusedBorder: InputBorder.none,
            contentPadding: EdgeInsets.zero,
            suffixIcon: _controller.text.isEmpty
                ? null
                : Pressable(
                    onTap: () {
                      _controller.clear();
                      _onChanged('');
                    },
                    child: Icon(Icons.close, size: 18, color: c.textTertiary),
                  ),
          ),
        ),
        actions: const <Widget>[SizedBox(width: 12)],
      ),
      body: Column(
        children: <Widget>[
          _TabBar(selected: _tab, onChanged: _switchTab),
          Expanded(child: _buildBody(query)),
        ],
      ),
      bottomNavigationBar: const MiniPlayer(),
    );
  }

  Widget _buildBody(String query) {
    if (query.isEmpty) {
      return EmptyState(
        icon: Icons.search,
        title: '搜索音乐',
        message: _tab == _SearchTab.local
            ? '本地搜曲库：歌名、艺术家、专辑名、文件名。加密文件用原文件名也能搜到。'
            : _tab == _SearchTab.lx
                ? '洛雪搜索：内置网易云 / QQ / 酷我 / 酷狗 / 咪咕五平台。'
                : '插件源搜索：结果来自你已安装启用的 MusicFree 音源插件。',
        compact: true,
      );
    }

    if (_tab == _SearchTab.local) {
      return _LocalResults(query: query);
    }

    return _OnlineResults(
      query: query,
      onlineQuery: _onlineQuery,
      future: _onlineFuture,
      results: _onlineResults,
      onPlay: _playOnline,
      onDownload: _download,
    );
  }
}

class _TabBar extends StatelessWidget {
  const _TabBar({required this.selected, required this.onChanged});

  final _SearchTab selected;
  final ValueChanged<_SearchTab> onChanged;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    const List<(_SearchTab, String)> tabs = <(_SearchTab, String)>[
      (_SearchTab.local, '本地'),
      (_SearchTab.lx, '洛雪'),
      (_SearchTab.plugin, '插件源'),
    ];
    return Padding(
      padding: const EdgeInsets.fromLTRB(Insets.page, 0, Insets.page, 8),
      child: Row(
        children: <Widget>[
          for (final (_SearchTab tab, String label) in tabs) ...<Widget>[
            _Seg(
              label: label,
              selected: selected == tab,
              color: c.accent,
              onTap: () => onChanged(tab),
            ),
            const SizedBox(width: 8),
          ],
        ],
      ),
    );
  }
}

class _Seg extends StatelessWidget {
  const _Seg({
    required this.label,
    required this.selected,
    required this.color,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final Color color;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: AnimatedContainer(
        duration: Motion.quick,
        curve: Motion.standard,
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 7),
        decoration: BoxDecoration(
          color: selected ? c.accentSoft : Colors.transparent,
          borderRadius: BorderRadius.circular(Radii.pill),
          border: Border.all(
            color: selected ? color.withValues(alpha: 0.5) : c.hairline,
          ),
        ),
        child: Text(
          label,
          style: context.t.labelMedium?.copyWith(
            color: selected ? color : c.textTertiary,
            fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
          ),
        ),
      ),
    );
  }
}

class _LocalResults extends ConsumerWidget {
  const _LocalResults({required this.query});

  final String query;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AsyncValue<List<TrackRow>> async = ref.watch(searchResultsProvider);
    final List<TrackRow> results = async.valueOrNull ?? const <TrackRow>[];
    final String? currentPath = ref.watch(currentItemProvider).valueOrNull?.id;
    final bool playing = ref.watch(playingProvider).valueOrNull ?? false;

    if (async.isLoading && async.valueOrNull == null) {
      return const Padding(
        padding: EdgeInsets.only(top: 8),
        child: ListSkeleton(rows: 6),
      );
    }
    if (results.isEmpty) {
      return EmptyState(
        icon: Icons.search_off,
        title: '本地没有找到「$query」',
        message: '换个关键词试试，或者切到「洛雪 / 插件源」在线搜。',
        compact: true,
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: <Widget>[
        Padding(
          padding: const EdgeInsets.fromLTRB(Insets.page, 4, Insets.page, 8),
          child: Text(
            '${results.length} 个结果',
            style: context.t.bodySmall?.copyWith(color: context.c.textTertiary),
          ),
        ),
        Expanded(
          child: ListView.builder(
            padding: const EdgeInsets.only(bottom: 24),
            itemCount: results.length,
            itemBuilder: (BuildContext ctx, int index) {
              final TrackRow track = results[index];
              return TrackTile(
                track: track,
                current: track.path == currentPath,
                playing: playing,
                onTap: () => ref
                    .read(playerControllerProvider)
                    .playTracks(results, index),
                onLongPress: () => showTrackActions(context, ref, track),
              );
            },
          ),
        ),
      ],
    );
  }
}

class _OnlineResults extends StatelessWidget {
  const _OnlineResults({
    required this.query,
    required this.onlineQuery,
    required this.future,
    required this.results,
    required this.onPlay,
    required this.onDownload,
  });

  final String query;
  final String onlineQuery;
  final Future<List<OnlineMusicItem>>? future;
  final List<OnlineMusicItem> results;
  final ValueChanged<OnlineMusicItem> onPlay;
  final ValueChanged<OnlineMusicItem> onDownload;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    if (future == null || onlineQuery.isEmpty) {
      return const Center(child: CircularProgressIndicator());
    }
    return FutureBuilder<List<OnlineMusicItem>>(
      future: future,
      builder: (BuildContext context, AsyncSnapshot<List<OnlineMusicItem>> snap) {
        if (snap.connectionState == ConnectionState.waiting) {
          return const Center(child: CircularProgressIndicator());
        }
        if (results.isEmpty) {
          return EmptyState(
            icon: Icons.search_off,
            title: '没有找到「$query」',
            message: '换个关键词，或检查网络与插件/脚本是否已启用。',
            compact: true,
          );
        }
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Padding(
              padding: const EdgeInsets.fromLTRB(Insets.page, 4, Insets.page, 8),
              child: Text(
                '${results.length} 个结果',
                style: context.t.bodySmall?.copyWith(color: c.textTertiary),
              ),
            ),
            Expanded(
              child: ListView.builder(
                padding: const EdgeInsets.only(bottom: 24),
                itemCount: results.length,
                itemBuilder: (BuildContext context, int index) {
                  final OnlineMusicItem item = results[index];
                  return _OnlineTile(
                    item: item,
                    onTap: () => onPlay(item),
                    onDownload: () => onDownload(item),
                  );
                },
              ),
            ),
          ],
        );
      },
    );
  }
}

class _OnlineTile extends StatelessWidget {
  const _OnlineTile({
    required this.item,
    required this.onTap,
    required this.onDownload,
  });

  final OnlineMusicItem item;
  final VoidCallback onTap;
  final VoidCallback onDownload;

  static const Map<String, String> _platformLabel = <String, String>{
    'lx_wy': '网易云',
    'lx_tx': 'QQ音乐',
    'lx_kw': '酷我',
    'lx_kg': '酷狗',
    'lx_mg': '咪咕',
  };

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final String label = _platformLabel[item.platform] ?? item.platform;
    return Pressable(
      onTap: onTap,
      child: Container(
        margin: const EdgeInsets.symmetric(horizontal: 12, vertical: 2),
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 8),
        decoration: BoxDecoration(
          color: Colors.transparent,
          borderRadius: BorderRadius.circular(Radii.sm),
        ),
        child: Row(
          children: <Widget>[
            _Artwork(item: item),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Text(
                    item.title,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: context.t.titleSmall,
                  ),
                  const SizedBox(height: 2),
                  Text(
                    <String>[
                      if (item.artist.isNotEmpty) item.artist,
                      label,
                    ].join(' · '),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: context.t.bodySmall?.copyWith(
                      color: c.textTertiary,
                      fontSize: 11.5,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 8),
            if (item.durationMs > 0)
              Text(
                formatDuration(item.durationMs),
                style: context.t.bodySmall?.copyWith(
                  color: c.textTertiary,
                  fontFeatures: kTabularFigures,
                ),
              ),
            const SizedBox(width: 2),
            Pressable(
              onTap: onDownload,
              haptic: true,
              child: Padding(
                padding: const EdgeInsets.all(6),
                child: Icon(Icons.download_rounded,
                    size: 19, color: c.textSecondary),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _Artwork extends StatelessWidget {
  const _Artwork({required this.item});

  final OnlineMusicItem item;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final String url = item.artwork;
    final Widget fallback = Container(
      width: 44,
      height: 44,
      decoration: BoxDecoration(
        color: c.accentSoft,
        borderRadius: BorderRadius.circular(Radii.xs),
      ),
      alignment: Alignment.center,
      child: Icon(Icons.music_note_rounded, color: c.accent, size: 20),
    );
    if (url.isEmpty) return fallback;
    return ClipRRect(
      borderRadius: BorderRadius.circular(Radii.xs),
      child: Image.network(
        url,
        width: 44,
        height: 44,
        fit: BoxFit.cover,
        errorBuilder: (BuildContext _, Object __, StackTrace? ___) => fallback,
      ),
    );
  }
}
