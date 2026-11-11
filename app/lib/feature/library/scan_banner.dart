import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/pressable.dart';
import '../../data/library/library_repository.dart';
import 'library_controller.dart';

/// 扫描进度条。
///
/// 只在「正在扫」或「刚扫完」时出现，扫完自动收起 —— 常驻的进度条会变成噪音。
/// 数字全部来自真实事件流，不做假动画。
class ScanBanner extends ConsumerWidget {
  const ScanBanner({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ImportState state = ref.watch(importControllerProvider);
    final ImportProgress? p = state.progress;
    if (p == null) return const SizedBox.shrink();

    final AppColors c = context.c;
    final bool running = state.running;
    final bool failed = p.phase == ImportPhase.failed;
    final Color tone = failed ? c.danger : c.accent;

    final String headline = switch (p.phase) {
      ImportPhase.discovering => '正在遍历目录…',
      ImportPhase.probing =>
        p.discovered > 0 ? '读取标签 ${p.processed}/${p.discovered}' : '读取标签…',
      ImportPhase.writing => '写入数据库…',
      ImportPhase.done =>
        '扫描完成 · 新增 ${state.addedTotal} · 更新 ${state.updatedTotal}',
      ImportPhase.failed => p.message ?? '扫描中断',
    };

    final String? folderHint = state.planSize > 1
        ? '第 ${state.step}/${state.planSize} 个目录'
        : (p.root.isEmpty ? null : p.root);

    return AnimatedSize(
      duration: Motion.normal,
      curve: Motion.standard,
      alignment: Alignment.topCenter,
      child: Container(
        margin: const EdgeInsets.fromLTRB(Insets.page, 2, Insets.page, 6),
        padding: const EdgeInsets.fromLTRB(14, 12, 10, 12),
        decoration: BoxDecoration(
          color: tone.withValues(alpha: 0.09),
          // 反馈横幅统一走气泡尾角：左下收小，暗示「系统在提示你」。
          borderRadius: Radii.bubbleIncoming,
          border: Border.all(
            color: c.hairline.withValues(alpha: 0.55),
            width: 0.5,
          ),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Row(
              children: <Widget>[
                Icon(
                  failed
                      ? Icons.error_outline
                      : (running ? Icons.sync : Icons.check_circle_outline),
                  size: 16,
                  color: tone,
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    headline,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: context.t.bodySmall?.copyWith(color: c.text),
                  ),
                ),
                if (running)
                  Pressable(
                    onTap: () =>
                        ref.read(importControllerProvider.notifier).cancel(),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 8),
                      child: Text(
                        '取消',
                        style: context.t.labelLarge?.copyWith(color: tone),
                      ),
                    ),
                  )
                else
                  Pressable(
                    onTap: () => ref
                        .read(importControllerProvider.notifier)
                        .resetBanner(),
                    child: const Padding(
                      padding: EdgeInsets.all(4),
                      child: Icon(Icons.close, size: 16),
                    ),
                  ),
              ],
            ),
            if (running) ...<Widget>[
              const SizedBox(height: 10),
              ClipRRect(
                borderRadius: BorderRadius.circular(2),
                child: LinearProgressIndicator(
                  value: p.discovered == 0 ? null : p.fraction,
                  minHeight: 3,
                  backgroundColor: c.hairline,
                ),
              ),
            ],
            const SizedBox(height: 8),
            Wrap(
              spacing: 10,
              runSpacing: 4,
              children: <Widget>[
                if (folderHint != null) _Stat(folderHint),
                if (state.addedTotal > 0) _Stat('新增 ${state.addedTotal}'),
                if (state.updatedTotal > 0) _Stat('更新 ${state.updatedTotal}'),
                if (p.unchanged > 0) _Stat('未变 ${p.unchanged}'),
                if (state.needsKeyTotal > 0)
                  _Stat('需密钥 ${state.needsKeyTotal}', color: c.accent),
                if (p.elapsedMs > 0)
                  _Stat('${(p.elapsedMs / 1000).toStringAsFixed(1)}s'),
              ],
            ),
            if (!state.allFilesAccess)
              Padding(
                padding: const EdgeInsets.only(top: 6),
                child: Text(
                  '未授权「所有文件访问」，加密音乐可能读不到',
                  style: context.t.bodySmall?.copyWith(color: c.danger),
                ),
              ),
          ],
        ),
      ),
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat(this.text, {this.color});

  final String text;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    return Text(
      text,
      style: context.t.bodySmall?.copyWith(
        color: color ?? context.c.textTertiary,
        fontSize: 11.5,
      ),
    );
  }
}
