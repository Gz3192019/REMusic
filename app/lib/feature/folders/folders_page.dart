import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../library/library_controller.dart';
import '../library/library_groups.dart';
import '../library/scan_banner.dart';

/// 文件夹 tab：按目录看自己的库。
///
/// 本地音乐的用户经常是「按来源」记歌的（这个文件夹是从 QQ 音乐下的、
/// 那个是朋友拷的），按目录浏览比按专辑更符合他们的心智。
class FoldersPage extends ConsumerWidget {
  const FoldersPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final List<FolderGroup> groups = ref.watch(folderGroupsProvider);
    final bool loading = ref.watch(allTracksProvider).valueOrNull == null;

    return Scaffold(
      body: RefreshIndicator(
        onRefresh: () =>
            ref.read(importControllerProvider.notifier).rescanAll(),
        edgeOffset: 90,
        child: CustomScrollView(
          physics: const AlwaysScrollableScrollPhysics(
            parent: BouncingScrollPhysics(),
          ),
          slivers: <Widget>[
            SliverToBoxAdapter(
              child: Padding(
                padding: EdgeInsets.fromLTRB(
                  Insets.page,
                  MediaQuery.paddingOf(context).top + 18,
                  Insets.page,
                  6,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Text('文件夹', style: context.t.displaySmall),
                    const SizedBox(height: 6),
                    Text(
                      groups.isEmpty
                          ? '还没有扫描到任何目录'
                          : '${groups.length} 个目录 · '
                              '${groups.fold<int>(0, (int s, FolderGroup g) => s + g.count)} 首',
                      style: context.t.bodyMedium
                          ?.copyWith(color: c.textTertiary),
                    ),
                  ],
                ),
              ),
            ),
            const SliverToBoxAdapter(child: ScanBanner()),
            if (loading)
              const SliverFillRemaining(
                hasScrollBody: false,
                child: Center(child: CircularProgressIndicator()),
              )
            else if (groups.isEmpty)
              SliverFillRemaining(
                hasScrollBody: false,
                child: EmptyState(
                  icon: Icons.folder_open,
                  title: '还没有目录',
                  message: '添加一个音乐文件夹，扫描一次之后这里会按目录分组显示。',
                  actionLabel: '添加音乐目录',
                  onAction: () => ref
                      .read(importControllerProvider.notifier)
                      .addFolderInteractive(context),
                ),
              )
            else
              SliverList.builder(
                itemCount: groups.length,
                itemBuilder: (BuildContext ctx, int index) =>
                    _FolderRow(group: groups[index]),
              ),
            SliverToBoxAdapter(
              child: SizedBox(
                height: 120 + MediaQuery.paddingOf(context).bottom,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _FolderRow extends StatelessWidget {
  const _FolderRow({required this.group});

  final FolderGroup group;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: () =>
          context.push('/folder?path=${Uri.encodeComponent(group.path)}'),
      child: Container(
        margin: const EdgeInsets.fromLTRB(Insets.page, 4, Insets.page, 4),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
        decoration: BoxDecoration(
          color: c.surface,
          borderRadius: Radii.card,
          border: Border.all(color: c.hairline),
        ),
        child: Row(
          children: <Widget>[
            Container(
              width: 44,
              height: 44,
              decoration: BoxDecoration(
                color: c.accentSoft,
                borderRadius: BorderRadius.circular(Radii.sm),
              ),
              child: Icon(Icons.folder_rounded, color: c.accent, size: 22),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Text(
                    group.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: context.t.titleMedium,
                  ),
                  const SizedBox(height: 3),
                  Text(
                    group.parentPath,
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
            const SizedBox(width: 10),
            Text(
              '${group.count} 首',
              style: context.t.bodySmall?.copyWith(
                color: c.textTertiary,
                fontFeatures: kTabularFigures,
              ),
            ),
            const SizedBox(width: 4),
            Icon(Icons.chevron_right, size: 18, color: c.textTertiary),
          ],
        ),
      ),
    );
  }
}
