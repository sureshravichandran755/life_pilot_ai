import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

final tokenStoreProvider = Provider<TokenStore>(
  (ref) => const SecureTokenStore(),
);

/// Keeps the refresh token on the device, encrypted and out of backups.
abstract interface class TokenStore {
  Future<({String refresh, String user})?> read();

  Future<void> write({required String refresh, required String user});

  Future<void> clear();
}

class SecureTokenStore implements TokenStore {
  const SecureTokenStore();

  static const _key = 'session';
  static const _storage = FlutterSecureStorage(
    iOptions: IOSOptions(
      accessibility: KeychainAccessibility.first_unlock_this_device,
    ),
  );

  @override
  Future<({String refresh, String user})?> read() async {
    try {
      final value = await _storage.read(key: _key);
      if (value == null) return null;
      final json = jsonDecode(value) as Map<String, dynamic>;
      return (refresh: json['refresh'] as String, user: json['user'] as String);
    } on Object {
      // Unreadable, for example after the device's keys changed. The user signs in again.
      return null;
    }
  }

  @override
  Future<void> write({required String refresh, required String user}) =>
      _storage.write(
        key: _key,
        value: jsonEncode({'refresh': refresh, 'user': user}),
      );

  @override
  Future<void> clear() => _storage.delete(key: _key);
}
