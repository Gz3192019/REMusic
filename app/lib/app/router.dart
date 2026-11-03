import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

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
            // 从底部整页推上来，比 Material 默认的横向滑入更像「把播放页请上来」。
            final CurvedAnimation enter = CurvedAnimation(
              parent: animation,
              curve: Motion.emphasized,
              reverseCurve: Motion.standard,
            );
            return FadeTransition(
              opacity: enter,
              child: SlideTransition(
                position: Tween<Offset>(
                  begin: const Offset(0, 0.5),
                  end: Offset.zero,
                ).animate(enter),
                child: child,
              ),
            );
          },
          transitionDuration: Motion.slow,
          reverseTransitionDuration: Motion.normal,
          barrierDismissible: false,
        ),
      ),
    ],
  );
});
