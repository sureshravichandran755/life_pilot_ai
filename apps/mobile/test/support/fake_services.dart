import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/widgets.dart' show Size, ValueKey;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:lifepilot/app.dart';
import 'package:lifepilot/core/api/lifepilot_api.dart';
import 'package:lifepilot/core/session/keycloak.dart';
import 'package:lifepilot/core/session/token_store.dart';
import 'package:lifepilot/core/session/tokens.dart';
import 'package:lifepilot/features/privacy/download.dart';

/// Core, Keycloak, the phone's browser, its storage and its screen for saving files, all in memory.
/// Core and Keycloak follow contracts/openapi/core.yaml and the real realm's settings.
class FakeServices {
  // Keycloak
  String person = 'asha';
  String email = 'asha@example.test';
  bool keycloakDown = false;
  bool sessionRevoked = false;
  int renewals = 0;
  Completer<void>? holdRenewal;
  final pages = <SignInPage>[];
  bool userClosesPage = false;
  bool changeDone = true;
  int _tokens = 0;
  String? validRefresh;
  final revoked = <String>[];
  Duration accessLifetime = const Duration(minutes: 5);

  // Core
  bool coreDown = false;
  bool registered = false;
  bool accountNoticeChanged = false;
  bool profileConsent = false;
  bool erasing = false;
  bool recentSignIn = true;
  bool deleted = false;
  Map<String, dynamic>? profile;
  Map<String, dynamic>? registration;
  final refusedAccess = <String>{};
  final currentAccess = <String>{};
  final requests = <String>[];
  final traces = <String>[];

  // Phone
  final store = MemoryTokenStore();
  final saved = <Uint8List>[];

  late final client = MockClient(_answer);

  Tokens signInTokens() {
    recentSignIn = true;
    sessionRevoked = false;
    return _newTokens();
  }

  Tokens _newTokens() {
    _tokens++;
    final claims = base64Url.encode(
      utf8.encode(jsonEncode({'sub': person, 'email': email, 'n': _tokens})),
    );
    validRefresh = 'canary-refresh-$_tokens';
    final access = 'x.$claims.canary-access-$_tokens';
    currentAccess.add(access);
    return Tokens.from(
      access: access,
      accessExpires: DateTime.now().add(accessLifetime),
      refresh: validRefresh!,
      actionDone: changeDone,
    );
  }

  /// A phone on which the user has signed in before.
  void signedInBefore({bool withProfile = false}) {
    registered = true;
    validRefresh = 'canary-refresh-0';
    store.value = (refresh: validRefresh!, user: person);
    if (withProfile) {
      profileConsent = true;
      profile = {
        'name': 'Asha',
        'mode': 'player',
        'sports': [
          {'code': 'badminton', 'otherName': null, 'level': 'amateur'},
        ],
      };
    }
  }

  Future<http.Response> _answer(http.Request request) async {
    if (request.url.port == 8081) return _keycloak(request);
    if (coreDown) throw http.ClientException('offline');
    final call = '${request.method} ${request.url.path}';
    requests.add(call);
    traces.add(request.headers['traceparent']!);

    if (call == 'GET /api/v1/privacy/notices') return _json(_notices);
    if (call == 'GET /api/v1/system/info') {
      return _json({
        'service': 'core',
        'version': '0.1.0',
        'components': {'database': 'up', 'ai': 'up'},
      });
    }

    final token = request.headers['Authorization']?.replaceFirst('Bearer ', '');
    if (token == null || refusedAccess.contains(token) || deleted) {
      return _problem(401, 'unauthenticated');
    }
    final body = request.body.isEmpty
        ? null
        : jsonDecode(request.body) as Map<String, dynamic>;
    if (call == 'POST /api/v1/registration') {
      registration = body;
      registered = true;
      return _json(_account, 201);
    }
    if (call == 'GET /api/v1/sports') {
      return _json({
        'sports': [
          {'code': 'badminton', 'name': 'Badminton'},
          {'code': 'cricket', 'name': 'Cricket'},
          {'code': 'other', 'name': 'Other'},
        ],
      });
    }
    if (!registered) return _problem(403, 'registration-required');

    switch (call) {
      case 'GET /api/v1/me':
        return _json(_account);
      case 'GET /api/v1/me/consents':
        return _json(_consents);
      case 'PUT /api/v1/me/consents/account':
        accountNoticeChanged = false;
        return _json({});
      case 'PUT /api/v1/me/consents/profile':
        final granted = body!['granted'] as bool;
        if (granted && erasing) return _problem(503, 'temporarily-unavailable');
        if (!granted) profile = null;
        profileConsent = granted;
        return _json({});
      case 'GET /api/v1/me/profile':
        if (!profileConsent) return _problem(403, 'consent-required');
        return _json(
          profile ?? {'name': null, 'mode': 'normal', 'sports': <Object>[]},
        );
      case 'PUT /api/v1/me/profile':
        if (!profileConsent) return _problem(403, 'consent-required');
        if (body!['mode'] == 'player' && (body['sports'] as List).isEmpty) {
          return _problem(400, 'sport-required');
        }
        profile = body;
        return _json(body);
      case 'GET /api/v1/me/activity':
        final older = request.url.queryParameters['before'] != null;
        return _json({
          'entries': [
            {
              'action': older ? 'account.registered' : 'data.exported',
              'detail': null,
              'result': older ? 'done' : 'refused',
              'traceId': null,
              'at': '2027-01-01T10:00:00Z',
            },
          ],
          'next': older ? null : 7,
        });
      case 'GET /api/v1/me/deletion':
        return _json({
          'erased': ['account', 'profile'],
          'kept': ['account', 'sign-in-history'],
          'keptUntil': '2028-01-01T10:00:00Z',
        });
      case 'POST /api/v1/me/export':
        if (!recentSignIn) return _problem(401, 'recent-sign-in-required');
        return _json({
          'exportedAt': '2027-01-01T10:00:00Z',
          'data': {'profile': profile},
          'sharedWith': <Object>[],
        });
      case 'POST /api/v1/me/deletion':
        if (!recentSignIn) return _problem(401, 'recent-sign-in-required');
        deleted = true;
        return _json({'status': 'deleting'}, 202);
    }
    throw StateError('The app called $call, which is not in the contract');
  }

  Future<http.Response> _keycloak(http.Request request) async {
    if (keycloakDown) throw http.ClientException('offline');
    final form = request.bodyFields;
    if (request.url.path.endsWith('/revoke')) {
      revoked.add(form['token']!);
      if (form['token'] == validRefresh) validRefresh = null;
      return http.Response('', 200);
    }
    renewals++;
    await holdRenewal?.future;
    // Each refresh token works once.
    if (sessionRevoked || form['refresh_token'] != validRefresh) {
      return http.Response('{"error":"invalid_grant"}', 400);
    }
    final tokens = _newTokens();
    return http.Response(
      jsonEncode({
        'access_token': tokens.access,
        'refresh_token': tokens.refresh,
        'expires_in': accessLifetime.inSeconds,
      }),
      200,
    );
  }

  Map<String, Object?> get _notices => {
    'contact': null,
    'notices': [
      for (final purpose in ['account', 'profile'])
        {
          'purpose': purpose,
          'version': '$purpose-1',
          'language': 'en',
          'title': 'The $purpose notice',
          'text': 'How we use your $purpose data.',
        },
    ],
  };

  Map<String, Object?> get _account => {
    'id': '00000000-0000-0000-0000-000000000001',
    'status': 'active',
    'createdAt': '2027-01-01T10:00:00Z',
  };

  Map<String, Object?> get _consents => {
    'current': [
      _consent('account', true, accountNoticeChanged),
      _consent('profile', profileConsent, false),
    ],
    'history': [
      {
        'purpose': 'account',
        'granted': true,
        'noticeVersion': 'account-1',
        'language': 'en',
        'decidedAt': '2027-01-01T10:00:00Z',
      },
    ],
  };

  static Map<String, Object?> _consent(
    String purpose,
    bool granted,
    bool changed,
  ) => {
    'purpose': purpose,
    'granted': granted,
    'noticeVersion': granted ? '$purpose-1' : null,
    'decidedAt': granted ? '2027-01-01T10:00:00Z' : null,
    'newConsentNeeded': changed,
  };

  static http.Response _json(Object body, [int status = 200]) => http.Response(
    jsonEncode(body),
    status,
    headers: {'content-type': 'application/json; charset=utf-8'},
  );

  static http.Response _problem(int status, String name) => http.Response(
    jsonEncode({
      'type': 'urn:lifepilot:problem:$name',
      'title': name,
      'status': status,
    }),
    status,
    headers: {'content-type': 'application/problem+json'},
  );

  ProviderContainer container() => ProviderContainer.test(
    retry: (_, _) => null,
    overrides: [
      httpClientProvider.overrideWithValue(client),
      tokenStoreProvider.overrideWithValue(store),
      signInBrowserProvider.overrideWithValue(_FakeBrowser(this)),
      fileSaverProvider.overrideWithValue(_FakeSaver(this)),
    ],
  );

  /// Starts the app. Returns what a closed and reopened app would start with: a new container.
  Future<ProviderContainer> open(WidgetTester tester, {Size? size}) async {
    tester.view
      ..devicePixelRatio = 1
      ..physicalSize = size ?? const Size(400, 2400);
    addTearDown(tester.view.reset);
    final services = container();
    await tester.pumpWidget(
      UncontrolledProviderScope(
        key: ValueKey(services),
        container: services,
        child: const LifePilotApp(),
      ),
    );
    await settle(tester);
    return services;
  }
}

/// Waits for answers and animations. A button may keep spinning behind a dialog, so this does not
/// wait until nothing moves.
Future<void> settle(WidgetTester tester) async {
  for (var i = 0; i < 20; i++) {
    await tester.pump(const Duration(milliseconds: 50));
  }
}

class _FakeBrowser implements SignInBrowser {
  _FakeBrowser(this.services);

  final FakeServices services;

  @override
  Future<Tokens?> open(SignInPage page) async {
    services.pages.add(page);
    return services.userClosesPage ? null : services.signInTokens();
  }

  @override
  Future<Tokens?> resume() async => null;
}

class _FakeSaver implements FileSaver {
  _FakeSaver(this.services);

  final FakeServices services;

  @override
  Future<bool> save(Uint8List bytes, String name) async {
    services.saved.add(bytes);
    return true;
  }
}

class MemoryTokenStore implements TokenStore {
  ({String refresh, String user})? value;

  @override
  Future<({String refresh, String user})?> read() async => value;

  @override
  Future<void> write({required String refresh, required String user}) async =>
      value = (refresh: refresh, user: user);

  @override
  Future<void> clear() async => value = null;
}
