import 'package:audio_service/audio_service.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/widgets/collapsing_header.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../../data/player/media_item_mapper.dart';
import '../../data/providers.dart';
import '../../data/source/chart_provider.dart';
import '../../data/source/lx_searchers.dart';
import '../../data/source/lx_source.dart';
import '../../data/source/music_item.dart';
import '../player/player_controller.dart';

/// 网络歌单：猜你喜欢 / 每日热歌 / 每日三十首。
///
/// 数据由可插拔的 ChartSource 提供（默认内置洛雪 5 平台搜索聚合，
/// 可换成自定义 JSON 榜单），按天缓存在应用私有目录。
/// 每首歌都能直接入队播放或下载到本地 Music/remusic 并入库。
class ChartsPage extends ConsumerStatefulWidget {
  const ChartsPage({super.key});

  @override
  ConsumerState<ChartsPage> createState() => _ChartsPageState();
}

class _ChartsPageState extends ConsumerState<ChartsPage> {
  ChartId _id = ChartId.hot;
  late Future<ChartResult> _future;
  int _busy = 0;

  @override
  void initState() {
    super.initState();
    _future = _load();
  }

  Future<ChartResult> _load({bool refresh = false}) {
    return ref.read(chartRepositoryProvider).load(_id, refresh: refresh);
  }

  void _select(ChartId id) {
    if (_id == id) return;
    setState(() {
      _id = id;
      _future = _load();
    });
  }

  void _refresh() {
    setState(() => _future = _load(refresh: true));
  }

  void _toast(String text) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(text)));
  }

  /// 批量取流：4 路并发，逐块解析，拿不到地址的跳过而不是整批失败。
  Future<List<MediaItem>> _resolve(List<OnlineMusicItem> items) async {
    final LxSource lx = ref.read(lxSourceProvider);
    final List<MediaItem> out = <MediaItem>[];
    const int concurrency = 4;
    for (int i = 0; i < items.length; i += concurrency) {
      final List<OnlineMusicItem> chunk =
          items.skip(i).take(concurrency).toList();
      final List<String?> urls = await Future.wait(<Future<String?>>[
        for (final OnlineMusicItem e in chunk) lx.getMusicUrl(e),
      ]);
      for (int j = 0; j < chunk.length; j++) {
        final String? url = urls[j];
        if (url != null && url.isNotEmpty) {
          out.add(mediaItemOfOnline(chunk[j], url));
        }
      }
    }
    return out;
  }

  Future<void> _playOne(OnlineMusicItem item) async {
    _toast('正在获取播放地址…');
    final List<MediaItem> resolved = await _resolve(<OnlineMusicItem>[item]);
    if (resolved.isEmpty) {
      _toast('这个音源拿不到播放地址');
      return;
    }
    await ref.read(playerControllerProvider).playMediaItems(resolved, 0);
    _toast('正在播放：${item.title}');
  }

  Future<void> _playAll(List<OnlineMusicItem> items) async {
    if (items.isEmpty || _busy > 0) return;
    setState(() => _busy = 1);
    _toast('正在解析前 ${items.length > 12 ? 12 : items.length} 首的播放地址…');
    final List<MediaItem> resolved = await _resolve(items.take(12).toList());
    if (mounted) setState(() => _busy = 0);
    if (resolved.isEmpty) {
      _toast('没拿到可播放的地址，检查网络或音源脚本');
      return;
    }
    await ref.read(playerControllerProvider).playMediaItems(resolved, 0);
    _toast('已入队 ${resolved.length} 首');
  }

  Future<void> _downloadOne(OnlineMusicItem item) async {
    final LxSource lx = ref.read(lxSourceProvider);
    _toast('正在获取下载地址…');
    final String? url = await lx.getMusicUrl(item);
    if (url == null || url.isEmpty) {
      _toast('拿不到下载地址');
      return;
    }
    final String? err =
        await ref.read(libraryRepositoryProvider).downloadOnline(item, url);
    _toast(err ?? '已下载：${item.title}');
  }

  Future<void> _downloadAll(List<OnlineMusicItem> items) async {
    if (items.isEmpty || _busy > 0) return;
    setState(() => _busy = 2);
    final LxSource lx = ref.read(lxSourceProvider);
    var ok = 0;
    for (final OnlineMusicItem item in items.take(10)) {
      final String? url = await lx.getMusicUrl(item);
      if (url == null || url.isEmpty) continue;
      final String? err =
          await ref.read(libraryRepositoryProvider).downloadOnline(item, url);
      if (err == null) ok++;
      _toast('下载中… $ok/${items.take(10).length}');
    }
    if (mounted) setState(() => _busy = 0);
    _toast(ok == 0 ? '没有成功下载任何一首（检查音源/权限）' : '已下载 $ok 首');
  }

  Future<void> _editSourceUrl() async {
    final ChartSourceSettings current = ref.read(chartSourceSettingsProvider);
    final TextEditingController controller =
        TextEditingController(text: current.url);
    final String? url = await showDialog<String>(
      context: context,
      builder: (BuildContext ctx) => AlertDialog(
        title: const Text('自定义榜单 JSON'),
        content: TextField(
          controller: controller,
          autofocus: true,
          maxLines: 2,
          decoration: const InputDecoration(
            hintText: 'https://example.com/chart.json?list={id}',
            helperText: '支持 {id} 占位符；JSON 为数组或 {"items":[...]}',
          ),
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('取消'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(controller.text.trim()),
            child: const Text('保存'),
          ),
        ],
      ),
    );
    if (url == null || !mounted) return;
    if (url.isEmpty) {
      await ref.read(chartSourceSettingsProvider.notifier).setBuiltin();
    } else {
      await ref.read(chartSourceSettingsProvider.notifier).setCustom(url);
    }
    setState(() => _future = _load(refresh: true));
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final ChartDefinition def = ChartDefinition.of(_id);
    final ChartSourceSettings source = ref.watch(chartSourceSettingsProvider);

    return Scaffold(
      backgroundColor: c.bg,
      body: CustomScrollView(
        physics: const AlwaysScrollableScrollPhysics(
          parent: BouncingScrollPhysics(),
        ),
        slivers: <Widget>[
          SliverPersistentHeader(
            pinned: true,
            delegate: CollapsingHeader(
              title: '网络歌单',
              subtitle:
                  '${def.title} · ${source.mode == ChartSourceMode.builtin ? '内置洛雪' : '自定义数据源'}',
              topPadding: MediaQuery.paddingOf(context).top,
              actions: <Widget>[
                IconButton(
                  tooltip: '返回',
                  icon: const Icon(Icons.arrow_back_ios_new_rounded, size: 18),
                  onPressed: () => context.pop(),
                ),
                IconButton(
                  tooltip: '刷新',
                  icon: const Icon(Icons.refresh_rounded, size: 21),
                  onPressed: _refresh,
                ),
                PopupMenuButton<String>(
                  icon: const Icon(Icons.more_horiz_rounded, size: 21),
                  onSelected: (String value) async {
                    if (value == 'builtin') {
                      await ref
                          .read(chartSourceSettingsProvider.notifier)
                          .setBuiltin();
                      setState(() => _future = _load(refresh: true));
                    } else if (value == 'custom') {
                      await _editSourceUrl();
                    } else if (value == 'clear') {
                      await ref.read(chartRepositoryProvider).clear();
                      setState(() => _future = _load(refresh: true));
                    }
                  },
                  itemBuilder: (BuildContext ctx) => <PopupMenuEntry<String>>[
                    const PopupMenuItem<String>(
                      value: 'builtin',
                      child: Text('内置洛雪搜索'),
                    ),
                    const PopupMenuItem<String>(
                      value: 'custom',
                      child: Text('自定义 JSON 榜单…'),
                    ),
                    const PopupMenuItem<String>(
                      value: 'clear',
                      child: Text('清空本地缓存'),
                    ),
                  ],
                ),
                const SizedBox(width: 6),
              ],
            ),
          ),
          SliverToBoxAdapter(
            child: Padding(
              padding:
                  const EdgeInsets.fromLTRB(Insets.page, 8, Insets.page, 0),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Row(
                    children: <Widget>[
                      for (final ChartDefinition d in ChartDefinition.all)
                        Expanded(
                          child: Padding(
                            padding: const EdgeInsets.only(right: 8),
                            child: _ChartTab(
                              label: d.title,
                              selected: d.id == _id,
                              onTap: () => _select(d.id),
                            ),
                          ),
                        ),
                    ],
                  ),
                  const SizedBox(height: 12),
                  Text(def.subtitle,
                      style:
                          context.t.bodySmall?.copyWith(color: c.textTertiary)),
                  const SizedBox(height: 12),
                  Row(
                    children: <Widget>[
                      Expanded(
                        child: FilledButton.icon(
                          onPressed: () => _playAllFromFuture(),
                          icon: const Icon(Icons.play_arrow_rounded, size: 20),
                          label: const Text('播放全部'),
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: OutlinedButton.icon(
                          onPressed: () => _downloadAllFromFuture(),
                          icon: const Icon(Icons.download_rounded, size: 18),
                          label: const Text('下载前十首'),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
          SliverToBoxAdapter(
            child: FutureBuilder<ChartResult>(
              future: _future,
              builder: (BuildContext context, AsyncSnapshot<ChartResult> snap) {
                if (snap.connectionState == ConnectionState.waiting) {
                  return const Padding(
                    padding: EdgeInsets.all(48),
                    child: Center(child: CircularProgressIndicator()),
                  );
                }
                final ChartResult? result = snap.data;
                if (snap.hasError || result == null) {
                  return EmptyState(
                    icon: Icons.cloud_off_rounded,
                    title: '歌单没拉到',
                    message: '${snap.error ?? '未知错误'} · 点右上角刷新重试',
                    compact: true,
                  );
                }
                if (result.items.isEmpty) {
                  return const EmptyState(
                    icon: Icons.queue_music_rounded,
                    title: '这张歌单暂时是空的',
                    message: '检查网络、音源脚本，或换一个数据源。',
                    compact: true,
                  );
                }
                return Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Padding(
                      padding: const EdgeInsets.fromLTRB(
                          Insets.page, 14, Insets.page, 4),
                      child: Text(
                        '${result.items.length} 首 · '
                        '${result.fromCache ? '本地缓存' : '刚刚更新'} · '
                        '${result.sourceLabel}',
                        style: context.t.bodySmall
                            ?.copyWith(color: c.textTertiary, fontSize: 11.5),
                      ),
                    ),
                    for (int i = 0; i < result.items.length; i++)
                      _ChartTile(
                        index: i + 1,
                        item: result.items[i],
                        onTap: () => _playOne(result.items[i]),
                        onDownload: () => _downloadOne(result.items[i]),
                      ),
                    SizedBox(
                        height: 140 + MediaQuery.paddingOf(context).bottom),
                  ],
                );
              },
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _playAllFromFuture() async {
    final ChartResult result = await _future;
    await _playAll(result.items);
  }

  Future<void> _downloadAllFromFuture() async {
    final ChartResult result = await _future;
    await _downloadAll(result.items);
  }
}

class _ChartTab extends StatelessWidget {
  const _ChartTab({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: AnimatedContainer(
        duration: Motion.quick,
        padding: const EdgeInsets.symmetric(vertical: 10),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: selected ? c.accentSoft : c.surface,
          borderRadius: BorderRadius.circular(Radii.sm),
          border: Border.all(
            color: selected ? c.accent.withValues(alpha: 0.5) : c.hairline,
          ),
        ),
        child: Text(
          label,
          style: context.t.bodySmall?.copyWith(
            color: selected ? c.accent : c.textSecondary,
            fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
          ),
        ),
      ),
    );
  }
}

class _ChartTile extends StatelessWidget {
  const _ChartTile({
    required this.index,
    required this.item,
    required this.onTap,
    required this.onDownload,
  });

  final int index;
  final OnlineMusicItem item;
  final VoidCallback onTap;
  final VoidCallback onDownload;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 2),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 8),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(Radii.sm),
          ),
          child: Row(
            children: <Widget>[
              SizedBox(
                width: 24,
                child: Text(
                  '$index',
                  textAlign: TextAlign.center,
                  style: context.t.bodySmall?.copyWith(
                    color: c.textTertiary,
                    fontFeatures: kTabularFigures,
                  ),
                ),
              ),
              const SizedBox(width: 6),
              _Artwork(url: item.artwork),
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
                        LxSearchers.platformName(item.platform),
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
              if (item.durationMs > 0)
                Text(
                  formatDuration(item.durationMs),
                  style: context.t.bodySmall?.copyWith(
                    color: c.textTertiary,
                    fontFeatures: kTabularFigures,
                  ),
                ),
              Pressable(
                onTap: onDownload,
                child: Padding(
                  padding: const EdgeInsets.all(8),
                  child: Icon(Icons.download_rounded,
                      size: 19, color: c.textSecondary),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Artwork extends StatelessWidget {
  const _Artwork({required this.url});

  final String url;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    if (url.isEmpty) {
      return Container(
        width: 44,
        height: 44,
        decoration: BoxDecoration(
          color: c.accentSoft,
          borderRadius: BorderRadius.circular(Radii.xs),
        ),
        alignment: Alignment.center,
        child: Icon(Icons.music_note_rounded, color: c.accent, size: 20),
      );
    }
    return ClipRRect(
      borderRadius: BorderRadius.circular(Radii.xs),
      child: Image.network(
        url,
        width: 44,
        height: 44,
        fit: BoxFit.cover,
        errorBuilder: (BuildContext _, Object __, StackTrace? ___) => Container(
          width: 44,
          height: 44,
          color: c.accentSoft,
          alignment: Alignment.center,
          child: Icon(Icons.music_note_rounded, color: c.accent, size: 20),
        ),
      ),
    );
  }
}
