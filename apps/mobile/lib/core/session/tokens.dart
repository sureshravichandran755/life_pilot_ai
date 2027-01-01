import 'dart:convert';

/// What Keycloak returns after a sign-in or a renewal.
class Tokens {
  const Tokens({
    required this.access,
    required this.accessExpires,
    required this.refresh,
    required this.user,
    this.email,
    this.actionDone = false,
  });

  factory Tokens.from({
    required String access,
    required DateTime accessExpires,
    required String refresh,
    String? idToken,
    bool actionDone = false,
  }) {
    final claims = {
      ..._claims(access),
      if (idToken != null) ..._claims(idToken),
    };
    return Tokens(
      access: access,
      accessExpires: accessExpires,
      refresh: refresh,
      user: claims['sub'] as String,
      email: claims['email'] as String?,
      actionDone: actionDone,
    );
  }

  final String access;
  final DateTime accessExpires;
  final String refresh;

  /// Keycloak's ID of the user. Only used to notice that somebody else signed in.
  final String user;
  final String? email;

  /// The user finished the password or email change that the page was opened for.
  final bool actionDone;
}

/// Reads a token that came directly from Keycloak. Core checks the signature, the app does not.
Map<String, dynamic> _claims(String jwt) {
  final payload = base64Url.normalize(jwt.split('.')[1]);
  return jsonDecode(utf8.decode(base64Url.decode(payload)))
      as Map<String, dynamic>;
}
