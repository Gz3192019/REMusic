import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/shimmer.dart';
import '../../core/widgets/section_header.dart';
import '../../data/unlock/unlock_service.dart';
import 'unlock_controller.dart';

/// 独立解密工具页。
///
/// 自动扫描已经把加密音乐在入库时解掉了，这一页留给「我就想单独解一批文件」
/// 的场景：选个目录 → 扫出加密文件 → 解到指定输出目录，全程可见每一步。
class UnlockPage extends ConsumerWidget {
  const UnlockPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final UnlockState state = ref.watch(unlockControllerProvider);

    return Scaffold(
      appBar: AppBar(title: const Text('解密工具')),
      body: ListView(
        padding: EdgeInsets.only(
          top: 8,
          bottom: 120 + MediaQuery.paddingOf(context).bottom,
        ),
        children: <Widget>[
          _InputCard(state: state),
          if (state.scanning)
            const Padding(
              padding: EdgeInsets.symmetric(horizontal: Insets.page),
              child: ListSkeleton(rows: 4),
            )
          else if (state.items.isNotEmpty) ...<Widget>[
            const SectionHeader(title: '待解密', padding: EdgeInsets.zero),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: Insets.page),
              child: _SummaryBar(state: state),
            ),
            const SizedBox(height: 8),
            for (final UnlockItem item in state.items)
              _UnlockRow(
                item: item,
                progress: state.progress[item.path],
                running: state.running,
              ),
          ] else if (!state.scanning)
            const EmptyState(
              icon: Icons.lock_open_outlined,
              title: '还没有选目录',
              message: '填一个含加密音乐的目录路径（.mflac / .ncm / .kgm …），'
                  '点「扫描」会列出所有可解密的文件。',
              compact: true,
            ),
        ],
      ),
      bottomNavigationBar: _ActionBar(state: state),
    );
  }
}

class _InputCard extends ConsumerWidget {
  const _InputCard({required this.state});

  final UnlockState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    return Container(
      margin: const EdgeInsets.fromLTRB(Insets.page, 8, Insets.page, 16),
      padding: const EdgeInsets.all(Insets.lg),
      decoration: BoxDecoration(
        color: c.surface,
        borderRadius: Radii.card,
        border: Border.all(color: c.hairline),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Text('输入', style: context.t.labelSmall?.copyWith(color: c.textTertiary)),
          const SizedBox(height: 8),
          TextField(
            decoration: const InputDecoration(hintText: '目录或文件路径'),
            style: context.t.bodyMedium,
            onChanged: (String value) =>
                ref.read(unlockControllerProvider.notifier).setInputPath(value),
          ),
          const SizedBox(height: 14),
          Text('输出目录', style: context.t.labelSmall?.copyWith(color: c.textTertiary)),
          const SizedBox(height: 8),
          TextField(
            decoration: const InputDecoration(hintText: '留空 = 输入目录下的 unlocked/'),
            style: context.t.bodyMedium,
            onChanged: (String value) =>
                ref.read(unlockControllerProvider.notifier).setOutputDir(value),
          ),
          const SizedBox(height: 14),
          Row(
            children: <Widget>[
              Expanded(
                child: FilledButton.icon(
                  onPressed: state.scanning || state.running
                      ? null
                      : () => ref.read(unlockControllerProvider.notifier).scan(),
                  icon: const Icon(Icons.search_rounded, size: 18),
                  label: const Text('扫描'),
                ),
              ),
              const SizedBox(width: 10),
              TextButton(
                onPressed: state.running
                    ? null
                    : () => ref.read(unlockControllerProvider.notifier).reset(),
                child: const Text('清空'),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _SummaryBar extends StatelessWidget {
  const _SummaryBar({required this.state});

  final UnlockState state;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final List<Widget> chips = <Widget>[
      _Tag('${state.total} 个', color: c.text),
      _Tag(formatBytes(state.totalBytes), color: c.textTertiary),
      if (state.done > 0) _Tag('成功 ${state.done}', color: c.accent),
      if (state.skipped > 0) _Tag('需密钥 ${state.skipped}', color: c.textSecondary),
      if (state.failed > 0) _Tag('失败 ${state.failed}', color: c.danger),
    ];
    return Wrap(spacing: 8, runSpacing: 6, children: chips);
  }
}

class _Tag extends StatelessWidget {
  const _Tag(this.text, {required this.color});

  final String text;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(Radii.xs),
      ),
      child: Text(
        text,
        style: context.t.bodySmall?.copyWith(
          color: color,
          fontSize: 11.5,
          fontFeatures: kTabularFigures,
        ),
      ),
    );
  }
}

class _UnlockRow extends StatelessWidget {
  const _UnlockRow({
    required this.item,
    required this.progress,
    required this.running,
  });

  final UnlockItem item;
  final UnlockProgress? progress;
  final bool running;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final UnlockStage stage = progress?.stage ?? UnlockStage.pending;
    final (IconData icon, Color color, String label) = switch (stage) {
      UnlockStage.pending => (Icons.hourglass_top_outlined, c.textTertiary, '等待'),
      UnlockStage.running => (Icons.sync, c.accent, '解密中'),
      UnlockStage.done => (Icons.check_circle_outline, c.accent, '完成'),
      UnlockStage.skipped => (Icons.vpn_key_outlined, c.textSecondary, '需密钥'),
      UnlockStage.failed => (Icons.error_outline, c.danger, '失败'),
    };

    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: Insets.page, vertical: 4),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        decoration: BoxDecoration(
          color: c.surface,
          borderRadius: Radii.card,
          border: Border.all(color: c.hairline),
        ),
        child: Row(
          children: <Widget>[
            Icon(icon, size: 18, color: color),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Text(
                    item.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: context.t.bodyMedium,
                  ),
                  const SizedBox(height: 2),
                  Text(
                    progress?.formatLabel ??
                        progress?.message ??
                        formatBytes(item.size),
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
            Text(
              label,
              style: context.t.labelLarge?.copyWith(color: color, fontSize: 11.5),
            ),
          ],
        ),
      ),
    );
  }
}

class _ActionBar extends ConsumerWidget {
  const _ActionBar({required this.state});

  final UnlockState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final bool canStart = state.items.isNotEmpty && !state.running && !state.scanning;
    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(Insets.page, 8, Insets.page, 12),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: <Widget>[
            if (state.running)
              Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(3),
                  child: LinearProgressIndicator(
                    value: state.fraction,
                    minHeight: 4,
                  ),
                ),
              ),
            if (state.message != null)
              Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: Text(
                  state.message!,
                  textAlign: TextAlign.center,
                  style: context.t.bodySmall?.copyWith(color: c.textSecondary),
                ),
              ),
            FilledButton.icon(
              onPressed: canStart
                  ? () => ref.read(unlockControllerProvider.notifier).start()
                  : null,
              icon: const Icon(Icons.lock_open_rounded, size: 20),
              label: Text(state.running ? '正在解密…' : '开始解密'),
              style: FilledButton.styleFrom(
                minimumSize: const Size.fromHeight(50),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
