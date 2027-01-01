/// Address of the core service.
///
/// The defaults work on a device after `adb reverse tcp:8080 tcp:8080` and
/// `adb reverse tcp:8081 tcp:8081`. Override them with
/// `--dart-define=LIFEPILOT_API_URL=https://...`.
const apiBaseUrl = String.fromEnvironment(
  'LIFEPILOT_API_URL',
  defaultValue: 'http://localhost:8080',
);

/// Address of the Keycloak realm. Used for signing in, and for nothing else.
const issuerUrl = String.fromEnvironment(
  'LIFEPILOT_ISSUER_URL',
  defaultValue: 'http://localhost:8081/realms/lifepilot',
);

/// Release builds must not send tokens over an unprotected connection.
void requireHttps(List<String> addresses, {required bool release}) {
  if (!release) return;
  for (final address in addresses) {
    if (!Uri.parse(address).isScheme('https')) {
      throw StateError('A release build needs an HTTPS address: $address');
    }
  }
}
