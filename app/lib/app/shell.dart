import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../core/design/tokens.dart';
import '../core/widgets/pressable.dart';
import '../feature/player/mini_player.dart';

/// 底部三 Tab 的外壳 + 常驻迷你播放条。
///
/// 用 `StatefulShellRoute.indexedStack`：三个 Tab 各自保留滚动位置和状态，
/// 来回切不会重新建页面（重新建会让列表滚回顶部，这是最烦人的体验之一）。
class AppShell extends StatelessWidget {
  const AppShell({super.key, required this.shell});

  final StatefulNavigationShell shell;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Scaffold(
      backgroundColor: c.bg,
      body: shell,
      bottomNavigationBar: Column(
        mainAxisSize: MainAxisSize.min,
        children: <Widget>[
          const MiniPlayer(padBottom: false),
          AppBottomBar(
            index: shell.currentIndex,
            onSelect: (int index) => shell.goBranch(
              index,
              // 再点一次的当前 Tab：回到这一支的根页面，是移动端通用习惯。
              initialLocation: index == shell.currentIndex,
            ),
          ),
        ],
      ),
    );
  }
}

/// 自绘底部导航。
///
/// 不用 NavigationBar：它的选中态是「胶囊 + 图标填色」，在这个以封面和
/// 强调色为主的界面里显得很重。这里用「图标 + 文字 + 顶部一小段指示条」，
/// 安静但不含糊。
class AppBottomBar extends StatelessWidget {
  const AppBottomBar({
    super.key,
    required this.index,
    required this.onSelect,
  });

  final int index;
  final ValueChanged<int> onSelect;

  static const List<(IconData, IconData, String)> _items =
      <(IconData, IconData, String)>[
    (Icons.library_music_outlined, Icons.library_music_rounded, '音乐库'),
    (Icons.folder_outlined, Icons.folder_rounded, '文件夹'),
    (Icons.settings_outlined, Icons.settings_rounded, '设置'),
  ];

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Container(
      decoration: BoxDecoration(
        color: c.isDark ? c.bg.withValues(alpha: 0.96) : c.bgElevated,
        border: Border(top: BorderSide(color: c.hairline)),
      ),
      child: SafeArea(
        top: false,
        child: SizedBox(
          height: 58,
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
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        children: <Widget>[
          // 顶部指示条：只有选中的才有，靠宽度动画出现而不是突然冒出来。
          AnimatedContainer(
            duration: Motion.normal,
            curve: Motion.spring,
            width: selected ? 18 : 0,
            height: 2.5,
            margin: const EdgeInsets.only(bottom: 6),
            decoration: BoxDecoration(
              color: c.accent,
              borderRadius: BorderRadius.circular(2),
            ),
          ),
          Icon(
            icon,
            size: 21,
            color: selected ? c.accent : c.textTertiary,
          ),
          const SizedBox(height: 3),
          Text(
            label,
            style: context.t.bodySmall?.copyWith(
              fontSize: 10.5,
              height: 1.1,
              color: selected ? c.accent : c.textTertiary,
              fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
            ),
          ),
        ],
      ),
    );
  }
}
