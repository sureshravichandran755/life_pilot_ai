import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lifepilot/app.dart';
import 'package:lifepilot/core/session/session.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fake_services.dart';

/// Criteria 15 and 16 of the M2 spec, checked on every screen.
class _Screen {
  const _Screen(this.name, this.path, {this.prepare, this.then});

  final String name;
  final String? path;
  final void Function(FakeServices)? prepare;
  final Future<void> Function(WidgetTester, ProviderContainer)? then;
}

void _signedIn(FakeServices services) =>
    services.signedInBefore(withProfile: true);

void _signedInWithoutProfile(FakeServices services) =>
    services.signedInBefore();

Future<void> _tap(WidgetTester tester, String text) async {
  await tester.ensureVisible(find.text(text).last);
  await tester.tap(find.text(text).last);
  await settle(tester);
}

final _screens = [
  const _Screen('welcome', null),
  const _Screen('notice', '/notice'),
  _Screen(
    'profile set-up',
    null,
    then: (tester, container) async {
      container.read(routerProvider).go('/notice');
      await settle(tester);
      await _tap(tester, 'I am 18 or over');
      await _tap(tester, 'Agree and continue');
    },
  ),
  const _Screen('home', null, prepare: _signedIn),
  const _Screen(
    'home without a profile',
    null,
    prepare: _signedInWithoutProfile,
  ),
  const _Screen('you', '/you', prepare: _signedIn),
  const _Screen('profile', '/you/profile', prepare: _signedIn),
  _Screen(
    'sport picker',
    '/you/profile',
    prepare: _signedIn,
    then: (tester, _) => _tap(tester, 'Add a sport'),
  ),
  const _Screen('sign-in details', '/you/sign-in', prepare: _signedIn),
  const _Screen('privacy', '/you/privacy', prepare: _signedIn),
  const _Screen(
    'account permission',
    '/you/privacy/allow/account',
    prepare: _signedIn,
  ),
  const _Screen(
    'profile permission',
    '/you/privacy/allow/profile',
    prepare: _signedIn,
  ),
  _Screen(
    'withdrawal question',
    '/you/privacy/allow/profile',
    prepare: _signedIn,
    then: (tester, _) => _tap(tester, 'Withdraw'),
  ),
  const _Screen('activity', '/you/privacy/activity', prepare: _signedIn),
  _Screen(
    'delete account',
    '/you/privacy/delete',
    prepare: _signedIn,
    then: (tester, _) => _tap(tester, "I understand that this can't be undone"),
  ),
  _Screen(
    'ended session',
    '/you',
    prepare: _signedIn,
    then: (tester, container) async {
      await container.read(sessionProvider.notifier).end();
      await settle(tester);
    },
  ),
  _Screen(
    'offline start',
    null,
    prepare: (services) => services
      ..signedInBefore()
      ..coreDown = true,
  ),
  const _Screen('system status', '/status', prepare: _signedIn),
];

void main() {
  Future<void> show(WidgetTester tester, _Screen screen, {Size? size}) async {
    final services = FakeServices();
    screen.prepare?.call(services);
    final container = await services.open(tester, size: size);
    if (screen.path case final path?) {
      container.read(routerProvider).go(path);
      await settle(tester);
    }
    await screen.then?.call(tester, container);
  }

  for (final screen in _screens) {
    for (final brightness in Brightness.values) {
      testWidgets('${screen.name} is accessible, ${brightness.name}', (
        tester,
      ) async {
        tester.platformDispatcher.platformBrightnessTestValue = brightness;
        addTearDown(tester.platformDispatcher.clearPlatformBrightnessTestValue);
        final semantics = tester.ensureSemantics();
        await show(tester, screen);
        await expectLater(tester, meetsGuideline(textContrastGuideline));
        await expectLater(tester, meetsGuideline(androidTapTargetGuideline));
        await expectLater(tester, meetsGuideline(iOSTapTargetGuideline));
        await expectLater(tester, meetsGuideline(labeledTapTargetGuideline));
        semantics.dispose();
      });
    }

    testWidgets('${screen.name} fits a small phone with double text size', (
      tester,
    ) async {
      tester.platformDispatcher.textScaleFactorTestValue = 2;
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
      // Flutter reports text that runs out of its space as an error, which fails the test.
      await show(tester, screen, size: const Size(360, 640));
    });
  }

  const load = {
    'agreeing to a profile': '/you/profile',
    'permissions': '/you/privacy/allow/profile',
    'activity': '/you/privacy/activity',
    'deletion': '/you/privacy/delete',
  };
  for (final MapEntry(key: name, value: path) in load.entries) {
    testWidgets('$name offers to try again when core is unreachable', (
      tester,
    ) async {
      final services = FakeServices()..signedInBefore();
      final container = await services.open(tester);
      services.coreDown = true;
      container.read(routerProvider).go(path);
      await settle(tester);
      expect(find.textContaining("Can't reach LifePilot"), findsWidgets);

      services.coreDown = false;
      for (
        var i = 0;
        i < 2 && find.text('Try again').evaluate().isNotEmpty;
        i++
      ) {
        await _tap(tester, 'Try again');
      }
      expect(find.textContaining("Can't reach LifePilot"), findsNothing);
    });
  }

  testWidgets('the notice offers to try again when core is unreachable', (
    tester,
  ) async {
    final services = FakeServices()..coreDown = true;
    final container = await services.open(tester);
    container.read(routerProvider).go('/notice');
    await settle(tester);
    services.coreDown = false;
    await _tap(tester, 'Try again');
    expect(find.text('How we use your account data.'), findsOneWidget);
  });

  testWidgets('a failed save keeps what was typed', (tester) async {
    final services = FakeServices()..signedInBefore(withProfile: true);
    final container = await services.open(tester);
    container.read(routerProvider).go('/you/profile');
    await settle(tester);
    await tester.enterText(find.byType(TextField).first, 'New name');
    services.coreDown = true;
    await _tap(tester, 'Save');
    expect(find.textContaining("Can't reach LifePilot"), findsOneWidget);
    expect(find.text('New name'), findsOneWidget);
  });
}
