import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lifepilot/core/api/errors.dart';
import 'package:lifepilot/core/api/lifepilot_api.dart';
import 'package:lifepilot/core/config.dart';
import 'package:lifepilot/core/session/keycloak.dart';
import 'package:lifepilot/core/session/session.dart';

import 'support/fake_services.dart';

/// Criteria 3 to 7 and 17 of the M2 spec.
void main() {
  late FakeServices services;

  setUp(() => services = FakeServices());

  Future<ProviderContainer> signedIn() async {
    services.signedInBefore();
    final container = services.container();
    container.read(sessionProvider);
    await pumpEventQueue();
    return container;
  }

  test('a stored session continues after the app was closed', () async {
    final container = await signedIn();
    expect(container.read(sessionProvider), isA<SignedIn>());

    await container.read(apiProvider).checkAccount();

    // The next start uses the token from the renewal, not the old one.
    expect(services.store.value!.refresh, services.validRefresh);
  });

  test('many calls with an expired token share one renewal', () async {
    final container = await signedIn();
    services.holdRenewal = Completer();
    final api = container.read(apiProvider);

    final calls = [for (var i = 0; i < 8; i++) api.checkAccount()];
    await pumpEventQueue();
    services.holdRenewal!.complete();
    await Future.wait(calls);

    expect(services.renewals, 1);
  });

  test('tokens close to expiry are renewed before use', () async {
    final container = await signedIn();
    services.accessLifetime = const Duration(seconds: 10);
    await container.read(apiProvider).checkAccount();
    await container.read(apiProvider).checkAccount();
    expect(services.renewals, 2);
  });

  test('a token that core refuses is renewed once', () async {
    final container = await signedIn();
    final session = container.read(sessionProvider.notifier);
    services.refusedAccess.add(await session.accessToken());

    await container.read(apiProvider).checkAccount();

    expect(services.renewals, 2);
    expect(container.read(sessionProvider), isA<SignedIn>());
  });

  test('a session that cannot be renewed ends', () async {
    final container = await signedIn();
    services.sessionRevoked = true;

    await expectLater(
      container.read(apiProvider).checkAccount(),
      throwsA(isA<SessionEndedException>()),
    );

    expect(container.read(sessionProvider), isA<SessionEnded>());
    expect(services.store.value, isNull);
  });

  test('a user that core no longer accepts is signed out', () async {
    final container = await signedIn();
    services.deleted = true;
    await expectLater(
      container.read(apiProvider).checkAccount(),
      throwsA(isA<SessionEndedException>()),
    );
    expect(container.read(sessionProvider), isA<SessionEnded>());
  });

  for (final service in ['core', 'keycloak']) {
    test('a network failure of $service keeps the user signed in', () async {
      final container = await signedIn();
      if (service == 'core') {
        services.coreDown = true;
      } else {
        services.keycloakDown = true;
      }
      await expectLater(
        container.read(apiProvider).checkAccount(),
        throwsA(isA<Unreachable>()),
      );
      expect(container.read(sessionProvider), isA<SignedIn>());
      expect(services.store.value, isNotNull);

      services
        ..coreDown = false
        ..keycloakDown = false;
      await container.read(apiProvider).checkAccount();
    });
  }

  test('signing out clears the device and cancels the token', () async {
    final container = await signedIn();
    final session = container.read(sessionProvider.notifier);
    await session.accessToken();
    final refresh = services.validRefresh;

    await session.signOut();

    expect(services.store.value, isNull);
    expect(services.revoked, [refresh]);
    expect(services.validRefresh, isNull);
    await expectLater(
      session.accessToken(),
      throwsA(isA<SessionEndedException>()),
    );
  });

  test('signing out during a renewal leaves no token behind', () async {
    final container = await signedIn();
    final session = container.read(sessionProvider.notifier);
    services.holdRenewal = Completer();
    final renewal = session.accessToken();
    await pumpEventQueue();

    final signOut = session.signOut();
    services.holdRenewal!.complete();
    await renewal;
    await signOut;

    expect(services.store.value, isNull);
    expect(services.validRefresh, isNull);
  });

  test(
    'signing out works offline and says that the session ends later',
    () async {
      final container = await signedIn();
      services.keycloakDown = true;
      await container.read(sessionProvider.notifier).signOut();

      expect(services.store.value, isNull);
      expect(
        container.read(sessionProvider),
        isA<SignedOut>().having(
          (state) => state.reason,
          'reason',
          SignedOutReason.endsLater,
        ),
      );
    },
  );

  test('somebody else signing in ends the session', () async {
    final container = await signedIn();
    services.person = 'ravi';

    final result = await container
        .read(sessionProvider.notifier)
        .open(SignInPage.signIn);

    expect(result, PageResult.differentAccount);
    expect(container.read(sessionProvider), isA<SignedOut>());
    expect(services.store.value, isNull);
    expect(services.validRefresh, isNull);
  });

  test('every call has its own trace ID', () async {
    final container = await signedIn();
    await container.read(apiProvider).checkAccount();
    await container.read(apiProvider).consents();
    expect(
      services.traces,
      everyElement(matches(r'^00-[0-9a-f]{32}-[0-9a-f]{16}-01$')),
    );
    expect(services.traces.toSet(), hasLength(services.traces.length));
  });

  test('nothing is printed, so no token or name can reach the logs', () async {
    final printed = <String>[];
    final original = debugPrint;
    debugPrint = (text, {wrapWidth}) => printed.add(text ?? '');
    addTearDown(() => debugPrint = original);
    await runZoned(
      () async {
        final container = await signedIn();
        await container.read(apiProvider).checkAccount();
        services.sessionRevoked = true;
        services.refusedAccess.add(
          await container.read(sessionProvider.notifier).accessToken(),
        );
        await expectLater(
          container.read(apiProvider).checkAccount(),
          throwsA(isA<SessionEndedException>()),
        );
      },
      zoneSpecification: ZoneSpecification(
        print: (_, _, _, line) => printed.add(line),
      ),
    );
    expect(printed, isEmpty);
  });

  test('a release build refuses addresses without HTTPS', () {
    const safe = 'https://api.example.test';
    for (final address in [
      'http://api.example.test',
      'http://localhost:8080',
      'api.example.test',
    ]) {
      expect(
        () => requireHttps([safe, address], release: true),
        throwsStateError,
      );
      requireHttps([address], release: false);
    }
    requireHttps([safe], release: true);
  });
}
