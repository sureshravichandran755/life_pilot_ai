/// Address of the core service.
///
/// The default works on a device after `adb reverse tcp:8080 tcp:8080`.
/// Override it with `--dart-define=LIFEPILOT_API_URL=https://...`.
const apiBaseUrl = String.fromEnvironment(
  'LIFEPILOT_API_URL',
  defaultValue: 'http://localhost:8080',
);
