import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import 'core/api/lifepilot_api.dart';
import 'core/api/models.dart';
import 'core/ui/theme.dart';
import 'core/ui/widgets.dart';
import 'features/account/account.dart';
import 'features/account/notice_screen.dart';
import 'features/account/session_ended_screen.dart';
import 'features/account/starting_screen.dart';
import 'features/home/home_screen.dart';
import 'features/privacy/activity_screen.dart';
import 'features/privacy/consent_screen.dart';
import 'features/privacy/delete_screen.dart';
import 'features/privacy/privacy_screen.dart';
import 'features/profile/profile_screen.dart';
import 'features/status/status_screen.dart';
import 'features/welcome/welcome_screen.dart';
import 'features/you/sign_in_details_screen.dart';
import 'features/you/you_screen.dart';
import 'l10n/app_texts.dart';

class LifePilotApp extends ConsumerWidget {
  const LifePilotApp({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return MaterialApp.router(
      onGenerateTitle: (context) => context.texts.appName,
      theme: lifePilotTheme(Brightness.light),
      darkTheme: lifePilotTheme(Brightness.dark),
      localizationsDelegates: AppTexts.localizationsDelegates,
      supportedLocales: AppTexts.supportedLocales,
      routerConfig: ref.watch(routerProvider),
      builder: (context, child) => SessionEndedCover(child: child!),
    );
  }
}

/// Where the user must be instead of [location], or null if it is fine.
String? redirectFor(AppStage stage, String location) {
  final allowed = switch (stage) {
    AppStage.starting => const ['/starting'],
    AppStage.signedOut => const ['/welcome', '/notice', '/status'],
    AppStage.notice => const ['/notice'],
    AppStage.profileSetUp => const ['/profile-set-up'],
    AppStage.ready => null,
  };
  if (allowed != null) {
    return allowed.contains(location) ? null : allowed.first;
  }
  const signedInPlaces = ['/home', '/you', '/status'];
  return signedInPlaces.any(location.startsWith) ? null : '/home';
}

final routerProvider = Provider<GoRouter>((ref) {
  final stage = ValueNotifier(ref.read(stageProvider));
  ref
    ..listen(stageProvider, (_, next) => stage.value = next)
    ..onDispose(stage.dispose);
  final router = GoRouter(
    initialLocation: '/starting',
    refreshListenable: stage,
    redirect: (_, state) => redirectFor(stage.value, state.matchedLocation),
    routes: [
      GoRoute(path: '/starting', builder: (_, _) => const StartingScreen()),
      GoRoute(path: '/welcome', builder: (_, _) => const WelcomeScreen()),
      GoRoute(path: '/notice', builder: (_, _) => const NoticeScreen()),
      GoRoute(
        path: '/profile-set-up',
        builder: (_, _) => const ProfileScreen(setUp: true),
      ),
      if (!kReleaseMode)
        GoRoute(
          path: '/status',
          builder: (_, _) => Consumer(
            builder: (_, ref, _) =>
                StatusScreen(api: ref.watch(systemApiProvider)),
          ),
        ),
      StatefulShellRoute.indexedStack(
        builder: (_, _, shell) => _Tabs(shell: shell),
        branches: [
          StatefulShellBranch(
            routes: [
              GoRoute(path: '/home', builder: (_, _) => const HomeScreen()),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/you',
                builder: (_, _) => const YouScreen(),
                routes: [
                  GoRoute(
                    path: 'profile',
                    builder: (_, state) => ProfileScreen(
                      startWith: state.uri.queryParameters['mode'] == 'player'
                          ? Mode.player
                          : null,
                    ),
                  ),
                  GoRoute(
                    path: 'sign-in',
                    builder: (_, _) => const SignInDetailsScreen(),
                  ),
                  GoRoute(
                    path: 'privacy',
                    builder: (_, _) => const PrivacyScreen(),
                    routes: [
                      GoRoute(
                        path: 'allow/:purpose',
                        builder: (_, state) => ConsentScreen(
                          purpose: state.pathParameters['purpose']!,
                        ),
                      ),
                      GoRoute(
                        path: 'activity',
                        builder: (_, _) => const ActivityScreen(),
                      ),
                      GoRoute(
                        path: 'delete',
                        builder: (_, _) => const DeleteScreen(),
                      ),
                    ],
                  ),
                ],
              ),
            ],
          ),
        ],
      ),
    ],
  );
  ref.onDispose(router.dispose);
  return router;
});

class _Tabs extends StatelessWidget {
  const _Tabs({required this.shell});

  final StatefulNavigationShell shell;

  @override
  Widget build(BuildContext context) {
    final texts = context.texts;
    return Scaffold(
      body: shell,
      bottomNavigationBar: NavigationBar(
        selectedIndex: shell.currentIndex,
        onDestinationSelected: (index) =>
            shell.goBranch(index, initialLocation: index == shell.currentIndex),
        destinations: [
          NavigationDestination(
            icon: const Icon(Icons.home_outlined),
            selectedIcon: const Icon(Icons.home),
            label: texts.tabHome,
          ),
          NavigationDestination(
            icon: const Icon(Icons.person_outline),
            selectedIcon: const Icon(Icons.person),
            label: texts.tabYou,
          ),
        ],
      ),
    );
  }
}
