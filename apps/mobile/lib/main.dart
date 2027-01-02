import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'app.dart';
import 'core/config.dart';

void main() {
  requireHttps([apiBaseUrl, issuerUrl], release: kReleaseMode);
  WidgetsFlutterBinding.ensureInitialized();
  runApp(
    // Screens offer "Try again" instead of retrying by themselves.
    ProviderScope(retry: (_, _) => null, child: const LifePilotApp()),
  );
}
