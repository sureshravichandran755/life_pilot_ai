import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:http/http.dart' as http;

import '../config.dart';
import '../session/session.dart';
import 'errors.dart';
import 'models.dart';
import 'system_api.dart';
import 'trace.dart';

final httpClientProvider = Provider<http.Client>((ref) {
  final client = http.Client();
  ref.onDispose(client.close);
  return client;
});

final apiProvider = Provider<LifePilotApi>(
  (ref) => LifePilotApi(
    baseUrl: Uri.parse(apiBaseUrl),
    client: ref.watch(httpClientProvider),
    accessToken: ref.watch(sessionProvider.notifier).accessToken,
    endSession: ref.watch(sessionProvider.notifier).end,
  ),
);

final systemApiProvider = Provider<SystemApi>(
  (ref) => SystemApi(
    baseUrl: Uri.parse(apiBaseUrl),
    client: ref.watch(httpClientProvider),
  ),
);

/// Every call to core that the app makes for a user. It adds the access token and a trace ID.
///
/// Throws [ApiProblem], [Unreachable] or [SessionEndedException].
class LifePilotApi {
  LifePilotApi({
    required this.baseUrl,
    required this.client,
    required this.accessToken,
    required this.endSession,
    this.timeout = const Duration(seconds: 8),
  });

  final Uri baseUrl;
  final http.Client client;

  /// Returns a token other than [rejected].
  final Future<String> Function({String? rejected}) accessToken;
  final Future<void> Function() endSession;
  final Duration timeout;

  Future<PrivacyNotices> notices(String language) => _json(
    'GET',
    '/api/v1/privacy/notices',
    PrivacyNotices.fromJson,
    query: {'language': language},
    signedIn: false,
  );

  Future<void> register(Notice notice) => _send(
    'POST',
    '/api/v1/registration',
    body: {
      'adultConfirmed': true,
      'noticeVersion': notice.version,
      'language': notice.language,
    },
  );

  /// Completes if the user is registered.
  Future<void> checkAccount() => _send('GET', '/api/v1/me');

  Future<Consents> consents() =>
      _json('GET', '/api/v1/me/consents', Consents.fromJson);

  Future<void> grant(Notice notice) => _send(
    'PUT',
    '/api/v1/me/consents/${notice.purpose}',
    body: {
      'granted': true,
      'noticeVersion': notice.version,
      'language': notice.language,
    },
  );

  Future<void> withdraw(String purpose) =>
      _send('PUT', '/api/v1/me/consents/$purpose', body: {'granted': false});

  Future<ActivityPage> activity({int? before}) => _json(
    'GET',
    '/api/v1/me/activity',
    ActivityPage.fromJson,
    query: {'limit': '30', if (before != null) 'before': '$before'},
  );

  Future<List<Sport>> sports() => _json(
    'GET',
    '/api/v1/sports',
    (json) => [
      for (final sport in json['sports'] as List<dynamic>)
        Sport.fromJson(sport as Json),
    ],
  );

  Future<Profile> profile() =>
      _json('GET', '/api/v1/me/profile', Profile.fromJson);

  Future<Profile> saveProfile(Profile profile) => _json(
    'PUT',
    '/api/v1/me/profile',
    Profile.fromJson,
    body: profile.toJson(),
  );

  /// Needs a recent sign-in.
  Future<Uint8List> export() =>
      _send('POST', '/api/v1/me/export', wait: const Duration(seconds: 30));

  Future<DeletionPreview> previewDeletion() =>
      _json('GET', '/api/v1/me/deletion', DeletionPreview.fromJson);

  /// Needs a recent sign-in.
  Future<void> deleteAccount() =>
      _send('POST', '/api/v1/me/deletion', body: {'confirmed': true});

  Future<T> _json<T>(
    String method,
    String path,
    T Function(Json) parse, {
    Map<String, String>? query,
    Json? body,
    bool signedIn = true,
  }) async {
    final bytes = await _send(
      method,
      path,
      query: query,
      body: body,
      signedIn: signedIn,
    );
    try {
      return parse(jsonDecode(utf8.decode(bytes)) as Json);
    } on Object {
      // The answer breaks the contract.
      throw const Unreachable();
    }
  }

  Future<Uint8List> _send(
    String method,
    String path, {
    Map<String, String>? query,
    Json? body,
    bool signedIn = true,
    Duration? wait,
  }) async {
    Future<http.Response> attempt(String? token) =>
        _request(method, path, query, body, token, wait ?? timeout);

    if (!signedIn) return _bytes(await attempt(null));

    final token = await accessToken();
    final response = await attempt(token);
    if (!_refusesToken(response)) return _bytes(response);

    // The token may have been refused early, for example after a clock change.
    final second = await attempt(await accessToken(rejected: token));
    if (_refusesToken(second)) {
      await endSession();
      throw const SessionEndedException();
    }
    return _bytes(second);
  }

  Future<http.Response> _request(
    String method,
    String path,
    Map<String, String>? query,
    Json? body,
    String? token,
    Duration wait,
  ) async {
    final request =
        http.Request(
            method,
            baseUrl.resolve(path).replace(queryParameters: query),
          )
          ..headers['Accept'] = 'application/json'
          ..headers['traceparent'] = newTraceparent();
    if (token != null) request.headers['Authorization'] = 'Bearer $token';
    if (body != null) {
      request.headers['Content-Type'] = 'application/json';
      request.bodyBytes = utf8.encode(jsonEncode(body));
    }
    try {
      return await client
          .send(request)
          .then(http.Response.fromStream)
          .timeout(wait);
    } on Object {
      throw const Unreachable();
    }
  }

  static bool _refusesToken(http.Response response) =>
      response.statusCode == 401 &&
      _problemName(response) != ApiProblem.recentSignInRequired;

  static Uint8List _bytes(http.Response response) {
    if (response.statusCode < 300) return response.bodyBytes;
    throw ApiProblem(status: response.statusCode, name: _problemName(response));
  }

  static String? _problemName(http.Response response) {
    try {
      final json = jsonDecode(utf8.decode(response.bodyBytes)) as Json;
      final type = json['type'] as String?;
      if (type == null || !type.startsWith(ApiProblem.typePrefix)) return null;
      return type.substring(ApiProblem.typePrefix.length);
    } on Object {
      return null;
    }
  }
}
