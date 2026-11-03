import 'package:flutter/material.dart';

import '../design/tokens.dart';

/// 骨架屏的流光。
///
/// 加载态最忌讳「转圈 + 空白」，那等于告诉用户「我也不知道要多久」。
/// 用与真实内容同尺寸的骨架占位，页面不会在加载完成的瞬间跳一下。
class Shimmer extends StatefulWidget {
  const Shimmer({super.key, required this.child});

  final Widget child;

  @override
  State<Shimmer> createState() => _ShimmerState();
}

class _ShimmerState extends State<Shimmer> with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1400),
  )..repeat();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return AnimatedBuilder(
      animation: _controller,
      builder: (BuildContext context, Widget? child) {
        return ShaderMask(
          blendMode: BlendMode.srcATop,
          shaderCallback: (Rect bounds) {
            final double slide = _controller.value * 2 - 1;
            return LinearGradient(
              begin: Alignment(-1 + slide * 2, -0.4),
              end: Alignment(1 + slide * 2, 0.4),
              colors: <Color>[
                c.surface,
                c.surfaceHigh,
                c.surface,
              ],
              stops: const <double>[0.1, 0.5, 0.9],
            ).createShader(bounds);
          },
          child: child,
        );
      },
      child: widget.child,
    );
  }
}

/// 一块圆角骨架。
class SkeletonBox extends StatelessWidget {
  const SkeletonBox({
    super.key,
    this.width,
    this.height = 14,
    this.radius = Radii.xs,
    this.shape = BoxShape.rectangle,
  });

  final double? width;
  final double height;
  final double radius;
  final BoxShape shape;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: width,
      height: height,
      decoration: BoxDecoration(
        color: context.c.surface,
        shape: shape,
        borderRadius:
            shape == BoxShape.circle ? null : BorderRadius.circular(radius),
      ),
    );
  }
}

/// 列表骨架：跟真实行同高，避免加载完成后页面跳动。
class ListSkeleton extends StatelessWidget {
  const ListSkeleton({super.key, this.rows = 8, this.rowHeight = 64});

  final int rows;
  final double rowHeight;

  @override
  Widget build(BuildContext context) {
    return Shimmer(
      child: Column(
        children: <Widget>[
          for (int i = 0; i < rows; i++)
            Padding(
              padding: const EdgeInsets.symmetric(
                horizontal: Insets.page,
                vertical: 8,
              ),
              child: Row(
                children: <Widget>[
                  SkeletonBox(
                    width: rowHeight - 16,
                    height: rowHeight - 16,
                    radius: Radii.sm,
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        SkeletonBox(width: 160 + (i % 3) * 32, height: 13),
                        const SizedBox(height: 8),
                        SkeletonBox(width: 96, height: 10),
                      ],
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// 卡片网格骨架（首页专辑区加载时用）。
class GridSkeleton extends StatelessWidget {
  const GridSkeleton({super.key, this.items = 4});

  final int items;

  @override
  Widget build(BuildContext context) {
    return Shimmer(
      child: Row(
        children: <Widget>[
          for (int i = 0; i < items; i++)
            Expanded(
              child: Padding(
                padding: EdgeInsets.only(right: i == items - 1 ? 0 : 12),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    const AspectRatio(
                      aspectRatio: 1,
                      child: SkeletonBox(height: double.infinity, radius: Radii.md),
                    ),
                    const SizedBox(height: 10),
                    SkeletonBox(width: 80, height: 12),
                    const SizedBox(height: 6),
                    SkeletonBox(width: 48, height: 10),
                  ],
                ),
              ),
            ),
        ],
      ),
    );
  }
}
