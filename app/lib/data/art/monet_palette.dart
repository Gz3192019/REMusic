import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:flutter/material.dart' show Color;
import 'package:material_color_utilities/material_color_utilities.dart';

/// 从用户选的图片（壁纸）里做 Material You 风格的量化取色。
///
/// 为什么不用现成的 `palette_generator`：它给的是一整组 Swatch，
/// 而这里只需要一个能喂给 `Accent.fromSeed` 的种子色。用官方的
/// Celebi 量化 + Score 打分，和 Android 12 壁纸取色是同一套算法。
class MonetPalette {
  const MonetPalette._();

  /// 把图片缩到 96×96 后取最适合的种子色；解码失败或透明图返回 null。
  static Future<Color?> seedFromImage(Uint8List bytes) async {
    ui.Codec? codec;
    ui.Image? image;
    try {
      codec = await ui.instantiateImageCodec(
        bytes,
        targetWidth: 96,
        targetHeight: 96,
      );
      final ui.FrameInfo frame = await codec.getNextFrame();
      image = frame.image;
      final ByteData? raw =
          await image.toByteData(format: ui.ImageByteFormat.rawRgba);
      if (raw == null) return null;
      final int? argb = await scoreColors(pixelsFromRgba(raw));
      return argb == null ? null : Color(argb);
    } catch (e) {
      return null;
    } finally {
      image?.dispose();
      codec?.dispose();
    }
  }

  /// rawRgba → ARGB 色彩直方图。先按 5 bit 量化每通道，
  /// 避免一张照片产生上万个颜色让量化器变慢；跳过半透明像素。
  static Map<int, int> pixelsFromRgba(ByteData raw) {
    final Map<int, int> counts = <int, int>{};
    for (int i = 0; i + 3 < raw.lengthInBytes; i += 4) {
      if (raw.getUint8(i + 3) < 200) continue;
      final int r = raw.getUint8(i) & 0xF8;
      final int g = raw.getUint8(i + 1) & 0xF8;
      final int b = raw.getUint8(i + 2) & 0xF8;
      final int argb = 0xFF000000 | (r << 16) | (g << 8) | b;
      counts[argb] = (counts[argb] ?? 0) + 1;
    }
    return counts;
  }

  /// 对直方图跑 Celebi 量化 + Score 打分，返回最适合做主题色的 ARGB。
  /// 纯同步，方便单测；`filter: false` 保证灰调壁纸也能取到它自己的颜色，
  /// 而不是被替换成 Google Blue 兜底色。
  static Future<int?> scoreColors(Map<int, int> population) async {
    if (population.isEmpty) return null;
    final QuantizerResult result =
        await QuantizerCelebi().quantize(_expand(population), 8);
    final List<int> scored = Score.score(
      result.colorToCount,
      desired: 3,
      filter: false,
    );
    return scored.isEmpty ? null : scored.first;
  }

  static List<int> _expand(Map<int, int> population) {
    // 大图会被缩到 96×96（9216 像素），直接展开成像素列表最省事。
    final List<int> pixels = <int>[];
    population.forEach((int argb, int count) {
      for (int i = 0; i < count; i++) {
        pixels.add(argb);
      }
    });
    return pixels;
  }
}
