import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';

import 'core/api/system_api.dart';
import 'core/config.dart';
import 'features/status/status_screen.dart';

void main() {
  runApp(
    LifePilotApp(
      api: SystemApi(baseUrl: Uri.parse(apiBaseUrl), client: http.Client()),
    ),
  );
}

class LifePilotApp extends StatelessWidget {
  const LifePilotApp({required this.api, super.key});

  final SystemApi api;

  static const _seed = Color(0xFF1B2A6B);

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'LifePilot AI',
      theme: ThemeData(colorScheme: .fromSeed(seedColor: _seed)),
      darkTheme: ThemeData(
        colorScheme: .fromSeed(seedColor: _seed, brightness: .dark),
      ),
      home: StatusScreen(api: api),
    );
  }
}
