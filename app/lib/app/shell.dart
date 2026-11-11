import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../core/design/tokens.dart';
import '../core/widgets/pressable.dart';
import '../feature/player/mini_player.dart';

/// 底部三 Tab 的外壳 + 常驻悬浮播放胶囊。
///
/// 用 `StatefulShellRoute.indexedStack`：三个 Tab 各自保留滚动位置和状态，
/// 来回切不会重新建页面（重新建会让列表滚回顶部，这是最烦人的体验之一）。
///
/// 胶囊放在 `body` 的 Stack 里，永远水平居中，垂直位置只由底栏高度决定：
/// 不做横向拖动（小幅横向位移既没用又会让胶囊看着不居中），
/// 滚动时只淡出缩小，不再向下位移——向下位移会滑进底栏的绘制区，
/// 看起来就是「胶囊跑到导航栏下面去了」。
class AppShell extends StatefulWidget {
  const AppShell({super.key, required this.shell});

  final StatefulNavigationShell shell;

  /// 胶囊距 body 底部的距离：底栏整高 + 12dp 呼吸。
  /// 单独抽出来是为了让「胶囊永远在底栏之上」这件事可被测试守门。
  static double capsuleBottomOf(BuildContext context) =>
      AppBottomBar.heightOf(context) + 12;

  @override
  State<AppShell> createState() => _AppShellState();
}

class _AppShellState extends State<AppShell> {
  /// 滚动显隐只驱动胶囊自己，不用 setState 重建整个 shell（列表滚动更顺）。
  final ValueNotifier<bool> _capsuleVisible = ValueNotifier<bool>(true);

  void _handleScroll(ScrollNotification n) {
    if (n is ScrollUpdateNotification) {
      final double delta = n.scrollDelta ?? 0;
      if (delta > 5 && _capsuleVisible.value) {
        _capsuleVisible.value = false;
      } else if (delta < -5 && !_capsuleVisible.value) {
        _capsuleVisible.value = true;
      }
    } else if (n is ScrollEndNotification || n is OverscrollNotification) {
      if (!_capsuleVisible.value) _capsuleVisible.value = true;
    }
  }

  @override
  void dispose() {
    _capsuleVisible.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final double width = MediaQuery.sizeOf(context).width;
    const double side = 16;
    final double capsuleWidth = (width - side * 2).clamp(0.0, 360.0);
    final double capsuleBottom = AppShell.capsuleBottomOf(context);

    return Scaffold(
      backgroundColor: c.bg,
      // body 铺到屏幕底：底栏的毛玻璃才有内容可模糊；胶囊的 bottom
      // 因此按「整条底栏高度」计算，正好停在底栏上方 12dp。
      extendBody: true,
      body: Stack(
        children: <Widget>[
          Positioned.fill(
            child: NotificationListener<ScrollNotification>(
              onNotification: (ScrollNotification n) {
                _handleScroll(n);
                return false;
              },
              child: widget.shell,
            ),
          ),
          // left/right 都钉死为 0 + Center：胶囊没有任何横向自由度。
          Positioned(
            left: 0,
            right: 0,
            bottom: capsuleBottom,
            child: Center(
              child: SizedBox(
                width: capsuleWidth,
                child: ValueListenableBuilder<bool>(
                  valueListenable: _capsuleVisible,
                  builder: (BuildContext context, bool visible, Widget? child) {
                    return IgnorePointer(
                      ignoring: !visible,
                      child: AnimatedOpacity(
                        opacity: visible ? 1 : 0,
                        duration: Motion.quick,
                        curve: Motion.standard,
                        child: AnimatedScale(
                          scale: visible ? 1 : 0.94,
                          duration: Motion.quick,
                          curve: Motion.standard,
                          child: child,
                        ),
                      ),
                    );
                  },
                  child: const MiniPlayer(padBottom: false, floating: true),
                ),
              ),
            ),
          ),
        ],
      ),
      bottomNavigationBar: AppBottomBar(
        index: widget.shell.currentIndex,
        onSelect: (int index) => widget.shell.goBranch(
          index,
          // 再点一次的当前 Tab：回到这一支的根页面，是移动端通用习惯。
          initialLocation: index == widget.shell.currentIndex,
        ),
      ),
    );
  }
}

/// 贴边底部导航。
///
/// 刻意**不做悬浮导航栏**：没有左右边距、没有整圈圆角、没有描边和投影。
/// 只有左上 / 右上角是圆的，背景一路铺到屏幕底（含手势区），
/// 顶部 20dp 用「透明 → 半透明」的雾透渐变化开，和折叠大标题顶栏的
/// 羽化对称；内容行则抬到安全区里，不被手势条压住。
///
/// 这里**不再做 BackdropFilter**：整条全宽模糊是整屏最贵的一层合成，
/// 而雾透渐变本身已经把层次交代清楚了，模糊的收益远小于代价。
/// 全局只允许胶囊（以及折叠后的顶栏）用真毛玻璃，且两者不同时可见。
class AppBottomBar extends StatelessWidget {
  const AppBottomBar({
    super.key,
    required this.index,
    required this.onSelect,
  });

  final int index;
  final ValueChanged<int> onSelect;

  /// 图标行的高度（不含系统手势区）。
  static const double contentHeight = 56;

  /// 整条底栏占用的高度：图标行 + 系统底部安全区，背景会铺满这段。
  static double heightOf(BuildContext context) =>
      contentHeight + MediaQuery.paddingOf(context).bottom;

  static const List<(IconData, IconData, String)> _items =
      <(IconData, IconData, String)>[
    (Icons.library_music_outlined, Icons.library_music_rounded, '音乐库'),
    (Icons.folder_outlined, Icons.folder_rounded, '文件夹'),
    (Icons.settings_outlined, Icons.settings_rounded, '设置'),
  ];

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final double bottom = MediaQuery.paddingOf(context).bottom;
    final Color base = c.isDark ? c.bgElevated : c.surface;

    return ClipRRect(
      // 只裁上面两个角：下沿是直角，贴着屏幕底边，不像一条悬浮的胶囊。
      borderRadius: const BorderRadius.vertical(top: Radius.circular(Radii.lg)),
      child: Container(
        height: contentHeight + bottom,
        padding: EdgeInsets.only(bottom: bottom),
        decoration: BoxDecoration(
          // 雾透：顶部完全透明，往下才慢慢凝成实色，不出现一条硬分界线。
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: <Color>[
              base.withValues(alpha: 0.0),
              base.withValues(alpha: 0.52),
              // 底部收到接近实色：没有模糊层之后，不能让列表直接穿透底栏。
              base.withValues(alpha: c.isDark ? 0.97 : 0.98),
            ],
            stops: const <double>[0.0, 0.34, 1.0],
          ),
          borderRadius:
              const BorderRadius.vertical(top: Radius.circular(Radii.lg)),
        ),
        child: Stack(
          children: <Widget>[
            // 顶部只留一条 0.5px 的中性极细线，两端渐隐；
            // 不是白色实色描边，也不额外加阴影。
            Positioned(
              left: 0,
              right: 0,
              top: 0,
              child: Container(
                height: 0.5,
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    colors: <Color>[
                      c.hairline.withValues(alpha: 0),
                      c.hairline.withValues(alpha: c.isDark ? 0.35 : 0.55),
                      c.hairline.withValues(alpha: 0),
                    ],
                  ),
                ),
              ),
            ),
            SizedBox(
              height: contentHeight,
              child: Row(
                children: <Widget>[
                  for (int i = 0; i < _items.length; i++)
                    Expanded(
                      child: _TabItem(
                        icon: index == i ? _items[i].$2 : _items[i].$1,
                        label: _items[i].$3,
                        selected: index == i,
                        onTap: () => onSelect(i),
                      ),
                    ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _TabItem extends StatelessWidget {
  const _TabItem({
    required this.icon,
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final IconData icon;
  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      haptic: false,
      behavior: HitTestBehavior.opaque,
      child: Center(
        child: AnimatedContainer(
          duration: Motion.quick,
          curve: Motion.standard,
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
          decoration: BoxDecoration(
            color: selected ? c.accentSoft : Colors.transparent,
            borderRadius: BorderRadius.circular(Radii.pill),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: <Widget>[
              Icon(
                icon,
                size: 20,
                color: selected ? c.accent : c.textTertiary,
              ),
              const SizedBox(width: 6),
              Text(
                label,
                style: context.t.bodySmall?.copyWith(
                  fontSize: 11.5,
                  height: 1.1,
                  color: selected ? c.accent : c.textTertiary,
                  fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
