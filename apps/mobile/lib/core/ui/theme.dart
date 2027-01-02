import 'package:material_ui/material_ui.dart';

const _seed = Color(0xFF1B2A6B);

ThemeData lifePilotTheme(Brightness brightness) {
  final colors = ColorScheme.fromSeed(
    seedColor: _seed,
    brightness: brightness,
    // The brand colour itself, like on Keycloak's pages. Dark mode needs the lighter tone.
    primary: brightness == Brightness.light ? _seed : null,
  );
  const size = Size(64, 48);
  return ThemeData(
    colorScheme: colors,
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(minimumSize: size),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(minimumSize: size),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(minimumSize: size),
    ),
    inputDecorationTheme: const InputDecorationThemeData(
      border: OutlineInputBorder(),
    ),
  );
}
