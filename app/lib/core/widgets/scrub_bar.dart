import 'package:flutter/material.dart';

import '../design/tokens.dart';
import '../formatters.dart';

/// 可拖动的播放进度条。
///
/// 不用 Material 的 Slider：它的拇指、轨道高度、拖动态与这个界面不搭，
/// 而且拖动时手指下的时间气泡要自己做。这里画一条自定义轨道，
/// 拖动时把进度「冻住」在手指下、松手才 seek ——
/// 否则每一帧都 seek，播放器会一直重新缓冲。
class ScrubBar extends StatefulWidget {
  const ScrubBar({
    super.key,
    required this.position,
    required this.duration,
    required this.onSeek,
    this.accent,
    this.enabled = true,
  });

  final Duration position;
  final Duration duration;
  final ValueChanged<Duration> onSeek;
  final Color? accent;
  final bool enabled;

  @override
  State<ScrubBar> createState() => _ScrubBarState();
}

class _ScrubBarState extends State<ScrubBar> {
  double? _dragFraction;
  bool _dragging = false;

  bool get _interactive =>
      widget.enabled && widget.duration.inMilliseconds > 0;

  double get _fraction {
    if (_dragFraction != null) return _dragFraction!;
    final int total = widget.duration.inMilliseconds;
    if (total <= 0) return 0;
    return (widget.position.inMilliseconds / total).clamp(0.0, 1.0);
  }

  Duration get _previewPosition => Duration(
        milliseconds: (widget.duration.inMilliseconds * _fraction).round(),
      );

  void _updateFromLocal(double dx, double width) {
    if (!_interactive || width <= 0) return;
    setState(() {
      _dragging = true;
      _dragFraction = (dx / width).clamp(0.0, 1.0);
    });
  }

  void _finish() {
    if (!_dragging) return;
    final Duration target = _previewPosition;
    setState(() {
      _dragging = false;
      _dragFraction = null;
    });
    widget.onSeek(target);
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final Color accent = widget.accent ?? c.accent;
    final bool enabled = _interactive;

    return LayoutBuilder(
      builder: (BuildContext context, BoxConstraints constraints) {
        final double width = constraints.maxWidth;
        return GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTapDown: enabled
              ? (TapDownDetails d) => _updateFromLocal(d.localPosition.dx, width)
              : null,
          onTapUp: enabled ? (_) => _finish() : null,
          onTapCancel: enabled ? _finish : null,
          onHorizontalDragStart: enabled
              ? (DragStartDetails d) =>
                  _updateFromLocal(d.localPosition.dx, width)
              : null,
          onHorizontalDragUpdate: enabled
              ? (DragUpdateDetails d) =>
                  _updateFromLocal(d.localPosition.dx, width)
              : null,
          onHorizontalDragEnd: enabled ? (_) => _finish() : null,
          onHorizontalDragCancel: enabled ? _finish : null,
          child: SizedBox(
            height: 30,
            child: Stack(
              alignment: Alignment.centerLeft,
              clipBehavior: Clip.none,
              children: <Widget>[
                Container(
                  height: _dragging ? 6 : 4,
                  decoration: BoxDecoration(
                    color: c.hairlineStrong,
                    borderRadius: BorderRadius.circular(3),
                  ),
                ),
                FractionallySizedBox(
                  widthFactor: _fraction,
                  child: Container(
                    height: _dragging ? 6 : 4,
                    decoration: BoxDecoration(
                      gradient: LinearGradient(
                        colors: <Color>[
                          accent.withValues(alpha: enabled ? 0.72 : 0.4),
                          accent.withValues(alpha: enabled ? 1 : 0.55),
                        ],
                      ),
                      borderRadius: BorderRadius.circular(3),
                    ),
                  ),
                ),
                // 拇指只在拖动时出现，静止时保持一条干净的线。
                Positioned(
                  left: (_fraction * width - 6).clamp(0.0, width - 12),
                  child: AnimatedScale(
                    scale: _dragging ? 1 : 0,
                    duration: Motion.instant,
                    curve: Motion.spring,
                    child: Container(
                      width: 12,
                      height: 12,
                      decoration: BoxDecoration(
                        color: Colors.white,
                        shape: BoxShape.circle,
                        boxShadow: <BoxShadow>[
                          BoxShadow(
                            color: accent.withValues(alpha: 0.5),
                            blurRadius: 12,
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
                if (_dragging)
                  Positioned(
                    left: (_fraction * width - 28).clamp(0.0, width - 56),
                    top: -24,
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 8,
                        vertical: 3,
                      ),
                      decoration: BoxDecoration(
                        color: c.surfaceHigh,
                        borderRadius: BorderRadius.circular(Radii.xs),
                      ),
                      child: Text(
                        formatDuration(_previewPosition.inMilliseconds),
                        style: context.t.bodySmall?.copyWith(
                          color: c.text,
                          fontSize: 11,
                          fontFeatures: kTabularFigures,
                        ),
                      ),
                    ),
                  ),
              ],
            ),
          ),
        );
      },
    );
  }
}
