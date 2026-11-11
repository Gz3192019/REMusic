import 'package:audio_service/audio_service.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../../data/player/media_item_mapper.dart';
import '../../data/providers.dart';
import '../../data/source/music_item.dart';
import '../player/player_controller.dart';
import 'download_quality.dart';

/// 在线音乐源搜索页。
///
/// 已安装且启用的插件提供音源；输入关键词 → 各插件并发搜 → 结果拼成一个列表。
/// 点一首歌先拿真实播放地址，再交给播放器（在线 URL 走 just_audio 的 uri 源）。
class SourceSearchPage extends ConsumerStatefulWidget {
  const SourceSearchPage({super.key});

  @override
  ConsumerState<SourceSearchPage> createState() => _SourceSearchPageState();
}

class _SourceSearchPageState extends ConsumerState<SourceSearchPage> {
  final TextEditingController _controller = TextEditingController();

  Future<List<OnlineMusicItem>>? _searchFuture;
  List<OnlineMusicItem> _results = const <OnlineMusicItem>[];
  String _query = '';

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _search(String query) {
    setState(() {
      _query = query.trim();
      if (_query.isEmpty) {
        _searchFuture = null;
        _results = const <OnlineMusicItem>[];
        return;
      }
      _searchFuture = _run(query);
    });
  }

  Future<List<OnlineMusicItem>> _run(String query) async {
    final List<OnlineMusicItem> out =
        await ref.read(pluginSourceProvider).search(query, 1);
    if (mounted) {
      setState(() => _results = out);
    }
    return out;
  }

  Future<void> _play(OnlineMusicItem item) async {
    // 拿真实播放地址（插件异步返回）。
    ScaffoldMessenger.of(context)
        .showSnackBar(const SnackBar(content: Text('正在获取播放地址…')));
    final String? url = await ref.read(pluginSourceProvider).getMediaUrl(item);
    if (!mounted) return;
    ScaffoldMessenger.of(context).hideCurrentSnackBar();
    if (url == null || url.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('这个音源拿不到播放地址')),
      );
      return;
    }
    final MediaItem mediaItem = mediaItemOfOnline(item, url);
    await ref
        .read(playerControllerProvider)
        .playMediaItems(<MediaItem>[mediaItem], 0);
  }

  /// 下载一首在线音乐到本地「下载」目录并入库（可到本地音乐库播放）。
  Future<void> _download(OnlineMusicItem item) async {
    // 在线搜索页只走插件通道（MusicFree type 品质体系）。
    final String? type = await showDownloadQualityPicker(context, isLx: false);
    if (type == null || !mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(const SnackBar(content: Text('正在获取下载地址…')));
    final String? url =
        await ref.read(pluginSourceProvider).getMediaUrl(item, type: type);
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

    return Scaffold(
      appBar: AppBar(
        titleSpacing: 0,
        title: TextField(
          controller: _controller,
          autofocus: true,
          textInputAction: TextInputAction.search,
          onChanged: _search,
          onSubmitted: _search,
          style: context.t.bodyLarge?.copyWith(color: c.text),
          decoration: InputDecoration(
            hintText: '在线搜索歌名 / 歌手 / 专辑',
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
                      _search('');
                    },
                    child: Icon(Icons.close, size: 18, color: c.textTertiary),
                  ),
          ),
        ),
        actions: const <Widget>[SizedBox(width: 12)],
      ),
      body: _buildBody(context),
    );
  }

  Widget _buildBody(BuildContext context) {
    final AppColors c = context.c;
    if (_query.isEmpty) {
      return EmptyState(
        icon: Icons.cloud_queue,
        title: '在线搜索',
        message: '需要先在「音乐源插件」页安装并启用插件。'
            '结果来自各音源的公开可播内容。',
        compact: true,
      );
    }
    final Future<List<OnlineMusicItem>>? future = _searchFuture;
    if (future == null) {
      return const Center(child: CircularProgressIndicator());
    }

    return FutureBuilder<List<OnlineMusicItem>>(
      future: future,
      builder: (BuildContext context, AsyncSnapshot<List<OnlineMusicItem>> snap) {
        if (snap.connectionState == ConnectionState.waiting) {
          return const Center(child: CircularProgressIndicator());
        }
        final List<OnlineMusicItem> results = _results;
        if (results.isEmpty) {
          return EmptyState(
            icon: Icons.search_off,
            title: '没有找到「$_query」',
            message: '换个关键词，或确认插件已启用且网络正常。',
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
                  return _ResultTile(
                    item: item,
                    onTap: () => _play(item),
                    onDownload: () => _download(item),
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

class _ResultTile extends StatelessWidget {
  const _ResultTile({
    required this.item,
    required this.onTap,
    required this.onDownload,
  });

  final OnlineMusicItem item;
  final VoidCallback onTap;
  final VoidCallback onDownload;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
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
                      item.platform,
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

/// 在线封面。有 URL 就加载网络图，没有回落派生色块。
class _Artwork extends ConsumerWidget {
  const _Artwork({required this.item});

  final OnlineMusicItem item;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final String url = item.artwork;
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
