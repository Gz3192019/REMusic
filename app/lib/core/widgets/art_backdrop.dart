import 'dart:io';
import 'dart:ui' as ui;

import 'package:flutter/material.dart';

import '../design/tokens.dart';

/// 「沉浸封面」背景。
///
/// 结构从下到上：底色 → 封面大图（重度模糊、压暗）→ 强调色光晕 → 底部渐隐到纯底色。
/// 三道叠完之后，文字始终落在足够暗的区域上，不管封面本身是纯白还是纯黑。
///
/// 模糊的图先按 160px 解码再模糊：`ImageFiltered` 的代价跟像素量成正比，
/// 拿原图（可能 2000×2000）去模糊会直接掉帧。
class ArtBackdrop extends StatelessWidget {
  const ArtBackdrop({
    super.key,
    required this.imagePath,
    required this.child,
    this.accent,
    this.blurSigma = 42,
    this.imageOpacity = 0.55,
    this.bottomFade = 0.42,
  });

  final String? imagePath;
  final Widget child;
  final Color? accent;
  final double blurSigma;
  final double imageOpacity;

  /// 底部渐隐占整屏高度的比例。
  final double bottomFade;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final String? path = imagePath;
    final bool hasImage = path != null && File(path).existsSync();

    return Stack(
      fit: StackFit.expand,
      children: <Widget>[
        ColoredBox(color: c.bg),

        if (hasImage)
          Positioned.fill(
            child: RepaintBoundary(
              child: ImageFiltered(
                imageFilter: ui.ImageFilter.blur(
                  sigmaX: blurSigma,
                  sigmaY: blurSigma,
                  tileMode: TileMode.clamp,
                ),
                child: Opacity(
                  opacity: imageOpacity,
                  child: Image.file(
                    File(path),
                    fit: BoxFit.cover,
                    alignment: Alignment.topCenter,
                    filterQuality: FilterQuality.low,
                    cacheWidth: 160,
                    gaplessPlayback: true,
                    errorBuilder: (BuildContext _, Object __, StackTrace? ___) =>
                        const SizedBox.shrink(),
                  ),
                ),
              ),
            ),
          ),

        // 强调色光晕：从顶部化开，给整屏定调。
        Positioned.fill(
          child: DecoratedBox(
            decoration: BoxDecoration(
              gradient: RadialGradient(
                center: const Alignment(0, -0.72),
                radius: 1.15,
                colors: <Color>[
                  (accent ?? c.accent).withValues(alpha: hasImage ? 0.30 : 0.22),
                  (accent ?? c.accent).withValues(alpha: 0.04),
                  Colors.transparent,
                ],
                stops: const <double>[0, 0.55, 1],
              ),
            ),
          ),
        ),

        // 底部返回底色，保证控制区文字始终可读。
        Positioned.fill(
          child: DecoratedBox(
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topCenter,
                end: Alignment.bottomCenter,
                colors: <Color>[
                  c.bg.withValues(alpha: 0.18),
                  c.bg.withValues(alpha: 0.0),
                  c.bg.withValues(alpha: 0.55),
                  c.bg.withValues(alpha: 0.94),
                ],
                stops: <double>[0, 0.34, 0.72, 1],
              ),
            ),
          ),
        ),
        child,
      ],
    );
  }
}
