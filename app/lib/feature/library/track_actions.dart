import 'package:audio_service/audio_service.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/widgets/cover.dart';
import '../../data/db/app_database.dart';
import '../../data/providers.dart';
import '../player/player_controller.dart';
import 'library_groups.dart';

/// 长按 / 点「更多」时弹出的曲目操作。
///
/// 只放真正会用的动作。找不到「下一首播放」是因为播放队列由 just_audio
/// 整体管理，插入单曲要重建整个队列 —— 在它可靠之前不放进界面。
Future<void> showTrackActions(
  BuildContext context,
  WidgetRef ref,
  TrackRow track,
) {
  final bool favorite =
      (ref.read(favoriteTracksProvider).valueOrNull ?? const <String>{})
          .contains(track.path);

  return showModalBottomSheet<void>(
    context: context,
    builder: (BuildContext sheetContext) {
      final AppColors c = sheetContext.c;
      return SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: <Widget>[
            Padding(
              padding: const EdgeInsets.fromLTRB(Insets.page, 0, Insets.page, 12),
              child: Row(
                children: <Widget>[
                  TrackCover(
                    path: track.path,
                    title: track.title,
                    size: 48,
                    radius: Radii.sm,
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Text(
                          track.title.trim().isEmpty
                              ? track.path.split('/').last
                              : track.title,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: sheetContext.t.titleMedium,
                        ),
                        const SizedBox(height: 2),
                        Text(
                          track.artist.trim().isEmpty ? '未知艺术家' : track.artist,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: sheetContext.t.bodySmall
                              ?.copyWith(color: c.textTertiary),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            Divider(color: c.hairline, height: 1),
            _Action(
              icon: Icons.play_arrow_rounded,
              label: '播放',
              onTap: () {
                Navigator.of(sheetContext).pop();
                ref.read(playerControllerProvider).playTracks(<TrackRow>[track], 0);
              },
            ),
            _Action(
              icon: favorite ? Icons.favorite : Icons.favorite_border,
              label: favorite ? '取消收藏' : '收藏',
              tint: favorite ? c.danger : null,
              onTap: () {
                Navigator.of(sheetContext).pop();
                ref.read(playerControllerProvider).toggleFavorite(track.path, favorite);
              },
            ),
            _Action(
              icon: Icons.info_outline,
              label: '歌曲信息',
              onTap: () {
                Navigator.of(sheetContext).pop();
                showTrackDetails(context, track);
              },
            ),
            _Action(
              icon: Icons.delete_outline,
              label: '从库中删除',
              tint: c.danger,
              onTap: () async {
                Navigator.of(sheetContext).pop();
                final bool? ok = await _confirmDelete(context, track);
                if (ok != true) return;
                // 删之前先看是不是当前在播这首：是的话先切走，
                // 避免 _player 还指着被删的源。
                final MediaItem? current =
                    ref.read(currentItemProvider).valueOrNull;
                if (current?.id == track.path) {
                  await ref.read(playerControllerProvider).next();
                }
                await ref.read(libraryRepositoryProvider).deleteTrack(track.path);
                ref.invalidate(allTracksProvider);
                if (!context.mounted) return;
                ScaffoldMessenger.of(context).showSnackBar(
                  SnackBar(
                    content: Text(
                      '已从库中删除：'
                      '${track.title.isEmpty ? track.path.split('/').last : track.title}',
                    ),
                  ),
                );
              },
            ),
            const SizedBox(height: 8),
          ],
        ),
      );
    },
  );
}

Future<bool?> _confirmDelete(BuildContext context, TrackRow track) {
  return showDialog<bool>(
    context: context,
    builder: (BuildContext ctx) {
      final AppColors c = ctx.c;
      return AlertDialog(
        title: const Text('从库中删除？'),
        content: Text(
          '这只会从数据库移除「'
          '${track.title.isEmpty ? track.path.split('/').last : track.title}」的记录，'
          '不会删除源文件。\n'
          '${track.source == 'unlocked' ? '它是从加密文件解锁出来的副本：连文件一起删，免得占着缓存。' : '下次重新扫描会再次发现它。'}',
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(false),
            child: const Text('取消'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: c.danger,
              foregroundColor: Colors.white,
            ),
            onPressed: () => Navigator.of(ctx).pop(true),
            child: const Text('删除'),
          ),
        ],
      );
    },
  );
}

class _Action extends StatelessWidget {
  const _Action({
    required this.icon,
    required this.label,
    required this.onTap,
    this.tint,
  });

  final IconData icon;
  final String label;
  final VoidCallback onTap;
  final Color? tint;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      leading: Icon(icon, size: 22, color: tint ?? context.c.textSecondary),
      title: Text(label, style: context.t.bodyLarge),
      onTap: onTap,
      visualDensity: VisualDensity.compact,
    );
  }
}

/// 歌曲信息：文件层的全部事实。
///
/// 这个页面是给「想知道这首歌到底从哪来」的人看的 ——
/// 加密来源、原文件路径、编码、真实码率，全部摆出来，不做概括。
Future<void> showTrackDetails(BuildContext context, TrackRow track) {
  return showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    builder: (BuildContext sheetContext) {
      final AppColors c = sheetContext.c;
      final TextTheme t = sheetContext.t;
      final String title = track.title.trim().isEmpty
          ? track.path.split('/').last
          : track.title;

      final List<(String, String)> rows = <(String, String)>[
        ('编码', track.codec.toUpperCase().isEmpty ? '—' : track.codec.toUpperCase()),
        ('时长', formatDuration(track.durationMs)),
        ('码率', formatBitrate(track.bitrate)),
        ('采样率', formatSampleRate(track.sampleRate)),
        ('大小', formatBytes(track.sizeBytes)),
        ('专辑', track.album.trim().isEmpty ? '—' : track.album),
        ('艺术家', track.artist.trim().isEmpty ? '—' : track.artist),
        ('音轨', track.trackNumber?.toString() ?? '—'),
        ('年份', track.year?.toString() ?? '—'),
        ('播放次数', '${track.playCount}'),
        ('入库时间', formatDate(track.addedAt)),
        ('最近播放', track.lastPlayedAt == null ? '—' : formatDate(track.lastPlayedAt)),
      ];

      return DraggableScrollableSheet(
        expand: false,
        initialChildSize: 0.72,
        maxChildSize: 0.92,
        minChildSize: 0.4,
        builder: (BuildContext ctx, ScrollController controller) {
          return ListView(
            controller: controller,
            padding: const EdgeInsets.fromLTRB(Insets.page, 0, Insets.page, 24),
            children: <Widget>[
              Row(
                children: <Widget>[
                  TrackCover(
                    path: track.path,
                    title: track.title,
                    size: 64,
                    radius: Radii.md,
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Text(title, style: t.titleLarge, maxLines: 2),
                        const SizedBox(height: 4),
                        Text(
                          track.artist.trim().isEmpty ? '未知艺术家' : track.artist,
                          style: t.bodySmall?.copyWith(color: c.textTertiary),
                        ),
                        if (track.source == 'unlocked') ...<Widget>[
                          const SizedBox(height: 8),
                          Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 8,
                              vertical: 3,
                            ),
                            decoration: BoxDecoration(
                              color: c.accentSoft,
                              borderRadius: BorderRadius.circular(Radii.xs),
                            ),
                            child: Text(
                              '从加密文件解锁',
                              style: t.bodySmall?.copyWith(
                                color: c.accent,
                                fontSize: 11,
                              ),
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 22),
              for (final (String label, String value) in rows)
                Padding(
                  padding: const EdgeInsets.only(bottom: 10),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
                      SizedBox(
                        width: 72,
                        child: Text(
                          label,
                          style: t.bodySmall?.copyWith(color: c.textTertiary),
                        ),
                      ),
                      Expanded(
                        child: Text(
                          value,
                          style: t.bodyMedium?.copyWith(
                            color: c.text,
                            fontFeatures: kTabularFigures,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              const SizedBox(height: 8),
              Text('文件', style: t.labelSmall?.copyWith(color: c.textTertiary)),
              const SizedBox(height: 6),
              SelectableText(
                track.path,
                style: t.bodySmall?.copyWith(color: c.textSecondary),
              ),
              if (track.originPath != null) ...<Widget>[
                const SizedBox(height: 12),
                Text(
                  '原始加密文件',
                  style: t.labelSmall?.copyWith(color: c.textTertiary),
                ),
                const SizedBox(height: 6),
                SelectableText(
                  track.originPath!,
                  style: t.bodySmall?.copyWith(color: c.textSecondary),
                ),
              ],
            ],
          );
        },
      );
    },
  );
}
