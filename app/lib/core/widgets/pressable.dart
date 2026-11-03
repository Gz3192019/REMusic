import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../design/tokens.dart';

/// 可按压的东西：按下缩到 0.97，松手弹回。
///
/// Material 的 InkWell 在深色 + 大圆角卡片上几乎看不出涟漪，
/// 而「按下去有反馈」是触屏上最基本的安全感，所以这里统一用缩放 + 触感。
class Pressable extends StatefulWidget {
  const Pressable({
    super.key,
    required this.child,
    this.onTap,
    this.onLongPress,
    this.scale = 0.97,
    this.haptic = true,
    this.behavior = HitTestBehavior.opaque,
    this.borderRadius,
  });

  final Widget child;
  final VoidCallback? onTap;
  final VoidCallback? onLongPress;
  final double scale;
  final bool haptic;
  final HitTestBehavior behavior;
  final BorderRadius? borderRadius;

  @override
  State<Pressable> createState() => _PressableState();
}

class _PressableState extends State<Pressable> {
  bool _down = false;

  bool get _enabled => widget.onTap != null || widget.onLongPress != null;

  void _set(bool value) {
    if (!_enabled || _down == value) return;
    setState(() => _down = value);
  }

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: widget.behavior,
      onTapDown: (_) => _set(true),
      onTapCancel: () => _set(false),
      onTapUp: (_) => _set(false),
      onTap: widget.onTap == null
          ? null
          : () {
              if (widget.haptic) HapticFeedback.selectionClick();
              widget.onTap!.call();
            },
      onLongPress: widget.onLongPress == null
          ? null
          : () {
              if (widget.haptic) HapticFeedback.mediumImpact();
              widget.onLongPress!.call();
            },
      child: AnimatedScale(
        scale: _down ? widget.scale : 1,
        duration: Motion.instant,
        curve: Motion.standard,
        child: widget.child,
      ),
    );
  }
}

/// 圆形图标按钮。播放器底部一排小按钮用它，统一尺寸与按压反馈。
class SoftIconButton extends StatelessWidget {
  const SoftIconButton({
    super.key,
    required this.icon,
    this.onTap,
    this.size = 44,
    this.iconSize = 22,
    this.color,
    this.background,
    this.active = false,
    this.tooltip,
  });

  final IconData icon;
  final VoidCallback? onTap;
  final double size;
  final double iconSize;
  final Color? color;
  final Color? background;
  final bool active;
  final String? tooltip;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final Color fg = active ? c.accent : (color ?? c.textSecondary);
    final Color bg = background ??
        (active ? c.accentSoft : Colors.transparent);

    final Widget button = Pressable(
      onTap: onTap,
      borderRadius: BorderRadius.circular(size),
      child: AnimatedContainer(
        duration: Motion.quick,
        curve: Motion.standard,
        width: size,
        height: size,
        decoration: BoxDecoration(color: bg, shape: BoxShape.circle),
        alignment: Alignment.center,
        child: AnimatedSwitcher(
          duration: Motion.instant,
          child: Icon(
            icon,
            key: ValueKey<IconData>(icon),
            size: iconSize,
            color: fg,
          ),
        ),
      ),
    );

    if (tooltip == null) return button;
    return Tooltip(message: tooltip!, child: button);
  }
}
