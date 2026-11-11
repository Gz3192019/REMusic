import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../feature/charts/charts_page.dart';
import '../feature/folders/folders_page.dart';
import '../feature/library/collection_pages.dart';
import '../feature/library/home_page.dart';
import '../feature/library/search_page.dart';
import '../feature/library/songs_page.dart';
import '../feature/player/player_page.dart';
import '../feature/source/lx_source_page.dart';
import '../feature/source/plugin_market_page.dart';
import '../feature/settings/settings_page.dart';
import 'shell.dart';
import 'theme.dart';

final Provider<GoRouter> routerProvider = Provider<GoRouter>((Ref ref) {
  return GoRouter(
    initialLocation: '/',
    routes: <RouteBase>[
      StatefulShellRoute.indexedStack(
        builder: (BuildContext context, GoRouterState state,
                StatefulNavigationShell navigationShell) =>
            AppShell(shell: navigationShell),
        branches: <StatefulShellBranch>[
          StatefulShellBranch(
            routes: <RouteBase>[
              GoRoute(
                path: '/',
                builder: (BuildContext context, GoRouterState state) =>
                    const LibraryHomePage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: <RouteBase>[
              GoRoute(
                path: '/folders',
                builder: (BuildContext context, GoRouterState state) =>
                    const FoldersPage(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: <RouteBase>[
              GoRoute(
                path: '/settings',
                builder: (BuildContext context, GoRouterState state) =>
                    const SettingsPage(),
              ),
            ],
          ),
        ],
      ),
      GoRoute(
        path: '/songs',
        builder: (BuildContext context, GoRouterState state) =>
            const SongsPage(),
      ),
      GoRoute(
        path: '/charts',
        builder: (BuildContext context, GoRouterState state) =>
            const ChartsPage(),
      ),
      GoRoute(
        path: '/search',
        builder: (BuildContext context, GoRouterState state) =>
            const SearchPage(),
      ),
      GoRoute(
        path: '/album',
        builder: (BuildContext context, GoRouterState state) {
          final String? raw = state.uri.queryParameters['name'];
          return AlbumPage(name: raw ?? '');
        },
      ),
      GoRoute(
        path: '/folder',
        builder: (BuildContext context, GoRouterState state) {
          final String? raw = state.uri.queryParameters['path'];
          return FolderTracksPage(path: raw ?? '');
        },
      ),
      GoRoute(
        path: '/plugins',
        builder: (BuildContext context, GoRouterState state) =>
            const PluginMarketPage(),
      ),
      GoRoute(
        path: '/lx-source',
        builder: (BuildContext context, GoRouterState state) =>
            const LxSourcePage(),
      ),
      GoRoute(
        path: '/player',
        pageBuilder: (BuildContext context, GoRouterState state) =>
            CustomTransitionPage<void>(
          key: state.pageKey,
          child: const PlayerPage(),
          transitionsBuilder: (
            BuildContext context,
            Animation<double> animation,
            Animation<double> secondary,
            Widget child,
          ) {
            // 整页一起进来 / 一起退出：位移、缩放、淡出共用一条时间轴。
            // 之前是「半屏大幅上滑 + 进出两条不同曲线」，返回时背景与
            // 封面各自处在不同进度，加上跨路由 Hero 就会一抽一抽的。
            // 现在幅度收小、进出时长对称，页面像一张卡片轻轻落下/收起。
            final Animation<double> move = CurvedAnimation(
              parent: animation,
              curve: Motion.emphasized,
              reverseCurve: Motion.standard,
            );
            final Animation<double> fade = CurvedAnimation(
              parent: animation,
              curve: const Interval(0.0, 0.62, curve: Curves.easeOut),
              reverseCurve: const Interval(0.28, 1.0, curve: Curves.easeIn),
            );
            return FadeTransition(
              opacity: fade,
              child: SlideTransition(
                position: Tween<Offset>(
                  begin: const Offset(0, 0.09),
                  end: Offset.zero,
                ).animate(move),
                child: ScaleTransition(
                  scale: Tween<double>(begin: 0.975, end: 1.0).animate(move),
                  alignment: Alignment.bottomCenter,
                  child: child,
                ),
              ),
            );
          },
          transitionDuration: Motion.normal,
          reverseTransitionDuration: Motion.normal,
          barrierDismissible: false,
        ),
      ),
    ],
  );
});
