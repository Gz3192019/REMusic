import 'dart:ui' show ImageFilter, lerpDouble;

import 'package:flutter/material.dart';

import '../design/tokens.dart';

/// 小米设置页式的折叠大标题。
///
/// 展开时是左下角 34px 大标题 + 一行副标题/统计；上滑时标题平滑缩小并
/// 顶到顶栏正中，副标题淡出，右上角的操作按钮（搜索、更多）始终保留。
/// 背景随折叠进度渐变成半透明毛玻璃，内容从标题后面滚过时会被模糊。
///
/// 底边**没有分割线**：毛玻璃层用一个由上到下「不透明 → 透明」的
/// ShaderMask 羽化，配合背景色渐变，视觉上是顶栏化进内容里，
/// 而不是一条横切页面的硬边（小米设置的观感）。
///
/// 用 [SliverPersistentHeader] 而不是 `SliverAppBar.large`：M3 的 large
/// 折叠后标题默认靠左，这里需要的是「居中 + 毛玻璃 + 操作常驻」这套行为。
class CollapsingHeader extends SliverPersistentHeaderDelegate {
  const CollapsingHeader({
    required this.title,
    required this.subtitle,
    required this.topPadding,
    required this.actions,
    this.trailing,
  });

  final String title;
  final String subtitle;

  /// 状态栏高度，由页面从 MediaQuery 传入（刘海屏与手势条机型差别很大）。
  final double topPadding;

  /// 顶栏右侧常驻操作，折叠后也不消失。
  final List<Widget> actions;

  /// 展开态副标题右侧的补充内容（例如统计 chips）。
  final Widget? trailing;

  static const double _collapsedHeight = 56;
  static const double _expandedHeight = 168;

  @override
  double get minExtent => topPadding + _collapsedHeight;

  @override
  double get maxExtent => topPadding + _expandedHeight;

  @override
  Widget build(
    BuildContext context,
    double shrinkOffset,
    bool overlapsContent,
  ) {
    final AppColors c = context.c;
    final double t = (shrinkOffset / (maxExtent - minExtent)).clamp(0.0, 1.0);
    final double blur = 14 * t;

    return ClipRect(
      child: Stack(
        children: <Widget>[
          // 毛玻璃层：只在开始折叠后才建。展开态 blur=0，此时
          // BackdropFilter 仍会白白开一次 saveLayer；用 collection-if
          // 直接不建，展开时整屏零额外合成层。
          // dstIn 蒙版把整层（模糊 + 背景色）的下沿羽化成透明，
          // 所以内容滚进顶栏是「渐隐」而不是被一条线切断。
          // 折叠时胶囊已随滚动淡出，因此同一帧最多只有一层真毛玻璃。
          if (blur >= 0.5)
            Positioned.fill(
              child: ShaderMask(
                blendMode: BlendMode.dstIn,
                shaderCallback: (Rect bounds) => LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: <Color>[
                    Colors.white,
                    Colors.white,
                    Colors.white.withValues(alpha: 0.82),
                    Colors.white.withValues(alpha: 0),
                  ],
                  stops: const <double>[0, 0.56, 0.78, 1],
                ).createShader(bounds),
                child: BackdropFilter(
                  filter: ImageFilter.blur(sigmaX: blur, sigmaY: blur),
                  child: Container(
                    decoration: BoxDecoration(
                      gradient: LinearGradient(
                        begin: Alignment.topCenter,
                        end: Alignment.bottomCenter,
                        colors: <Color>[
                          c.bg.withValues(alpha: 0.90 * t),
                          c.bg.withValues(alpha: 0.82 * t),
                          c.bg.withValues(alpha: 0.30 * t),
                          c.bg.withValues(alpha: 0),
                        ],
                        stops: const <double>[0, 0.55, 0.82, 1],
                      ),
                    ),
                  ),
                ),
              ),
            ),
          // 大标题：从左下 34px 平滑过渡到居中 20px。
          Positioned.fill(
            child: Align(
              alignment: Alignment.lerp(
                const Alignment(-1, 0.26),
                const Alignment(0, -0.06),
                t,
              )!,
              child: Padding(
                padding: EdgeInsets.only(left: 20 * (1 - t)),
                child: Text(
                  title,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: context.t.displaySmall?.copyWith(
                    fontSize: lerpDouble(34, 20, t) ?? 20,
                    height: 1.15,
                  ),
                ),
              ),
            ),
          ),
          // 副标题与统计：只属于展开态，折叠过程中先于标题淡出。
          Positioned(
            left: 20,
            right: 20,
            bottom: 14,
            child: Opacity(
              opacity: (1 - t * 1.8).clamp(0.0, 1.0),
              child: IgnorePointer(
                child: Row(
                  children: <Widget>[
                    Expanded(
                      child: Text(
                        subtitle,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: context.t.bodyMedium
                            ?.copyWith(color: c.textTertiary),
                      ),
                    ),
                    if (trailing != null) trailing!,
                  ],
                ),
              ),
            ),
          ),
          // 常驻操作：状态栏之下，右边距对齐页面栅格。
          Positioned(
            top: topPadding + 4,
            right: 12,
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: actions,
            ),
          ),
        ],
      ),
    );
  }

  @override
  bool shouldRebuild(covariant CollapsingHeader oldDelegate) => true;
}
