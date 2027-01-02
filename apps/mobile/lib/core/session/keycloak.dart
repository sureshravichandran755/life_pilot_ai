import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_appauth/flutter_appauth.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:http/http.dart' as http;

import '../api/errors.dart';
import '../api/lifepilot_api.dart';
import '../config.dart';
import 'tokens.dart';

const _clientId = 'lifepilot-app';
const _redirectUrl = 'com.lifepilot.app:/oauth2redirect';
const _endpoints = '$issuerUrl/protocol/openid-connect';

final keycloakProvider = Provider<Keycloak>(
  (ref) => Keycloak(client: ref.watch(httpClientProvider)),
);

final signInBrowserProvider = Provider<SignInBrowser>(
  (ref) => const AppAuthBrowser(),
);

enum SignInPage { signIn, signUp, changePassword, changeEmail }

/// Opens Keycloak's own pages in the phone's browser. The app never sees the password.
abstract interface class SignInBrowser {
  /// Null if the user closed the page. Throws [Unreachable] if it could not be opened or finished.
  Future<Tokens?> open(SignInPage page);

  /// The result of a sign-in during which the system closed the app. Usually null.
  Future<Tokens?> resume();
}

class AppAuthBrowser implements SignInBrowser {
  const AppAuthBrowser();

  static const _appAuth = FlutterAppAuth();

  @override
  Future<Tokens?> open(SignInPage page) => _result(
    () => _appAuth.authorizeAndExchangeCode(
      AuthorizationTokenRequest(
        _clientId,
        _redirectUrl,
        serviceConfiguration: const AuthorizationServiceConfiguration(
          authorizationEndpoint: '$_endpoints/auth',
          tokenEndpoint: '$_endpoints/token',
        ),
        scopes: const ['openid'],
        // Always ask for the password, so a session left in the browser signs nobody in.
        promptValues: [page == SignInPage.signUp ? 'create' : 'login'],
        additionalParameters: switch (page) {
          SignInPage.signIn || SignInPage.signUp => null,
          SignInPage.changePassword => {'kc_action': 'UPDATE_PASSWORD'},
          SignInPage.changeEmail => {'kc_action': 'UPDATE_EMAIL'},
        },
        allowInsecureConnections: !kReleaseMode,
      ),
    ),
  );

  @override
  Future<Tokens?> resume() => _result(
    () async => switch (await _appAuth.resumePendingAuthorization(
      allowInsecureConnections: !kReleaseMode,
    )) {
      AuthorizationResumeResponseToken(:final response) => response,
      _ => null,
    },
  );

  static Future<Tokens?> _result(
    Future<AuthorizationTokenResponse?> Function() call,
  ) async {
    try {
      final response = await call();
      if (response == null) return null;
      return Tokens.from(
        access: response.accessToken!,
        accessExpires: response.accessTokenExpirationDateTime!,
        refresh: response.refreshToken!,
        idToken: response.idToken,
        actionDone:
            response.authorizationAdditionalParameters?['kc_action_status'] ==
            'success',
      );
    } on FlutterAppAuthUserCancelledException {
      return null;
    } on FlutterAppAuthPlatformException catch (error) {
      // Keycloak's page in the app noticed that the user finished in another browser tab.
      if (error.platformErrorDetails.error == 'temporarily_unavailable') {
        return null;
      }
      throw const Unreachable();
    } on PlatformException {
      throw const Unreachable();
    }
  }
}

/// Keycloak no longer accepts the refresh token.
class RenewalRefused implements Exception {
  const RenewalRefused();
}

class Keycloak {
  Keycloak({required this.client, this.timeout = const Duration(seconds: 15)});

  final http.Client client;
  final Duration timeout;

  /// Throws [RenewalRefused], or [Unreachable] if Keycloak gave no clear answer.
  Future<Tokens> renew(String refreshToken) async {
    final http.Response response;
    try {
      response = await client
          .post(
            Uri.parse('$_endpoints/token'),
            body: {
              'grant_type': 'refresh_token',
              'client_id': _clientId,
              'refresh_token': refreshToken,
            },
          )
          .timeout(timeout);
      if (response.statusCode == 200) {
        final json = jsonDecode(response.body) as Map<String, dynamic>;
        return Tokens.from(
          access: json['access_token'] as String,
          accessExpires: DateTime.now().add(
            Duration(seconds: json['expires_in'] as int),
          ),
          refresh: json['refresh_token'] as String,
          idToken: json['id_token'] as String?,
        );
      }
    } on Object {
      throw const Unreachable();
    }
    if (response.statusCode == 400 && response.body.contains('invalid_grant')) {
      throw const RenewalRefused();
    }
    throw const Unreachable();
  }

  /// Ends the session at Keycloak (RFC 7009). False if Keycloak could not be reached.
  Future<bool> revoke(String refreshToken) async {
    try {
      final response = await client
          .post(
            Uri.parse('$_endpoints/revoke'),
            body: {
              'client_id': _clientId,
              'token': refreshToken,
              'token_type_hint': 'refresh_token',
            },
          )
          .timeout(timeout);
      return response.statusCode == 200;
    } on Object {
      return false;
    }
  }
}
