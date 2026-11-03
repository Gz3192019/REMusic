import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/art/cover_repository.dart';
import '../../data/providers.dart';
import '../design/accent.dart';
import '../design/tokens.dart';

/// 专辑封面。有内嵌图就显示图，没有就用「派生色渐变 + 首字」占位。
///
/// 占位不是灰色方块：颜色由路径哈希决定，同一首歌永远同一个色，
/// 换一首歌整屏色调都会跟着换 —— 这样「没有封面」的库也不会看起来像半成品。
class TrackCover extends ConsumerWidget {
  const TrackCover({
    super.key,
    required this.path,
    required this.title,
    this.size = 52,
    this.radius = 12,
    this.heroTag,
    this.glow = false,
    this.showBorder = true,
    this.width,
    this.height,
  });

  final String path;
  final String title;
  final double size;
  final double radius;
  final Object? heroTag;
  final bool glow;
  final bool showBorder;

  /// 非正方形封面（横向卡片）时单独指定。
  final double? width;
  final double? height;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final CoverInfo? info = ref.watch(coverProvider(path)).valueOrNull;
    // 诊断：UI 是否因为拿不到封面信息而回落占位色块。
    if (info != null && !info.hasArt) {
      debugPrint('COVER_UI_PLACEHOLDER title=$title isFallback=${info.isFallback}');
    }
    return CoverImage(
      info: info,
      seedKey: path,
      title: title,
      size: size,
      radius: radius,
      heroTag: heroTag,
      glow: glow,
      showBorder: showBorder,
      width: width,
      height: height,
    );
  }
}

/// 纯展示版本：不查 provider，调用方已经把 [CoverInfo] 拿到手时用它，
/// 避免在列表里为一个已知结果的封面再建一个 provider。
class CoverImage extends StatelessWidget {
  const CoverImage({
    super.key,
    required this.info,
    required this.seedKey,
    required this.title,
    this.size = 52,
    this.radius = 12,
    this.heroTag,
    this.glow = false,
    this.showBorder = true,
    this.width,
    this.height,
  });

  final CoverInfo? info;
  final String seedKey;
  final String title;
  final double size;
  final double radius;
  final Object? heroTag;
  final bool glow;
  final bool showBorder;
  final double? width;
  final double? height;

  @override
  Widget build(BuildContext context) {
    final double w = width ?? size;
    final double h = height ?? size;
    final Color seed = info?.accent ?? Accent.seedForKey(seedKey);
    final double dpr = MediaQuery.maybeDevicePixelRatioOf(context) ?? 2;

    Widget content;
    final String? artPath = info?.bytesPath;
    if (artPath != null) {
      content = Image.file(
        File(artPath),
        fit: BoxFit.cover,
        width: w,
        height: h,
        filterQuality: FilterQuality.medium,
        cacheWidth: (w * dpr).round().clamp(64, 1024),
        gaplessPlayback: true,
        errorBuilder: (BuildContext context, Object error, StackTrace? stack) {
          debugPrint('封面图加载失败：$artPath error=$error');
          return _Placeholder(seed: seed, title: title, width: w, height: h);
        },
      );
    } else {
      content = _Placeholder(seed: seed, title: title, width: w, height: h);
    }

    Widget cover = ClipRRect(
      borderRadius: BorderRadius.circular(radius),
      child: SizedBox(width: w, height: h, child: content),
    );

    if (showBorder) {
      cover = DecoratedBox(
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(radius),
          border: Border.all(color: context.c.hairline, width: 0.8),
        ),
        child: cover,
      );
    }

    if (glow) {
      cover = DecoratedBox(
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(radius),
          boxShadow: <BoxShadow>[
            BoxShadow(
              color: seed.withValues(alpha: 0.34),
              blurRadius: 46,
              spreadRadius: -6,
              offset: const Offset(0, 18),
            ),
          ],
        ),
        child: cover,
      );
    }

    if (heroTag != null) {
      // 播放页的封面要参与 Hero 过渡，Hero 自带隔离，不再额外包 RepaintBoundary。
      cover = Hero(tag: heroTag!, child: cover);
    } else {
      // 列表里的封面包一层 RepaintBoundary：滚动/主色变化时避免整张图重光栅化。
      cover = RepaintBoundary(child: cover);
    }
    return cover;
  }
}

class _Placeholder extends StatelessWidget {
  const _Placeholder({
    required this.seed,
    required this.title,
    required this.width,
    required this.height,
  });

  final Color seed;
  final String title;
  final double width;
  final double height;

  @override
  Widget build(BuildContext context) {
    final HSLColor hsl = HSLColor.fromColor(seed);
    final Color top = hsl
        .withLightness((hsl.lightness + 0.06).clamp(0.0, 1.0))
        .withSaturation((hsl.saturation * 0.85).clamp(0.0, 1.0))
        .toColor();
    final Color bottom = hsl
        .withLightness((hsl.lightness - 0.22).clamp(0.0, 1.0))
        .toColor();

    final String initial = title.trim().isEmpty
        ? '♪'
        : title.trim().characters.first.toUpperCase();
    final double shortest = width < height ? width : height;

    return DecoratedBox(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: <Color>[top, bottom],
        ),
      ),
      child: Stack(
        fit: StackFit.expand,
        children: <Widget>[
          // 一层极淡的斜向高光，避免纯色块看起来像「加载失败」。
          Positioned(
            left: -width * 0.25,
            top: -height * 0.45,
            child: Container(
              width: width * 1.1,
              height: height * 1.1,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: <Color>[
                    Colors.white.withValues(alpha: 0.22),
                    Colors.white.withValues(alpha: 0),
                  ],
                ),
              ),
            ),
          ),
          Center(
            child: Text(
              initial,
              style: TextStyle(
                fontSize: shortest * 0.42,
                height: 1,
                fontWeight: FontWeight.w700,
                color: Colors.white.withValues(alpha: 0.92),
                letterSpacing: -1,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
