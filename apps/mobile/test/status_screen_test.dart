import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:lifepilot/core/api/system_api.dart';
import 'package:lifepilot/core/ui/theme.dart';
import 'package:lifepilot/features/status/status_screen.dart';
import 'package:material_ui/material_ui.dart';

http.Response _info({String database = 'up', String ai = 'up'}) =>
    http.Response(
      jsonEncode({
        'service': 'core',
        'version': '0.1.0',
        'components': {'database': database, 'ai': ai},
      }),
      200,
    );

Future<void> _open(WidgetTester tester, MockClientHandler handler) async {
  final api = SystemApi(
    baseUrl: Uri.parse('http://core.test'),
    client: MockClient(handler),
  );
  await tester.pumpWidget(
    MaterialApp(
      theme: lifePilotTheme(Brightness.light),
      home: StatusScreen(api: api),
    ),
  );
  await tester.pumpAndSettle();
}

void _expectStates({
  required String core,
  required String database,
  required String ai,
}) {
  final expected = {
    'Core service': core,
    'Database': database,
    'AI service': ai,
  };
  for (final MapEntry(key: name, value: state) in expected.entries) {
    final tile = find.widgetWithText(ListTile, name);
    expect(
      find.descendant(of: tile, matching: find.text(state)),
      findsOneWidget,
      reason: '$name should be $state',
    );
  }
}

void main() {
  testWidgets('shows every component as up', (tester) async {
    await _open(tester, (_) async => _info());

    _expectStates(core: 'Up', database: 'Up', ai: 'Up');
    expect(find.text('Version 0.1.0'), findsOneWidget);
  });

  testWidgets('shows an AI outage and keeps working', (tester) async {
    await _open(tester, (_) async => _info(ai: 'down'));

    _expectStates(core: 'Up', database: 'Up', ai: 'Down');
  });

  testWidgets('shows unknown, not down, when core is unreachable', (
    tester,
  ) async {
    await _open(tester, (_) async => throw http.ClientException('offline'));

    _expectStates(core: 'Down', database: 'Unknown', ai: 'Unknown');
    expect(find.textContaining("Can't reach LifePilot"), findsOneWidget);
  });

  testWidgets('treats an unexpected answer as unreachable', (tester) async {
    await _open(tester, (_) async => _info(ai: 'sideways'));

    _expectStates(core: 'Down', database: 'Unknown', ai: 'Unknown');
  });

  testWidgets('recovers when checked again', (tester) async {
    var online = false;
    await _open(tester, (_) async {
      if (!online) throw http.ClientException('offline');
      return _info();
    });

    online = true;
    await tester.tap(find.text('Check again'));
    await tester.pumpAndSettle();

    _expectStates(core: 'Up', database: 'Up', ai: 'Up');
  });

  test('sends a new valid traceparent with every request', () async {
    final sent = <String>[];
    final api = SystemApi(
      baseUrl: Uri.parse('http://core.test'),
      client: MockClient((request) async {
        sent.add(request.headers['traceparent']!);
        return _info();
      }),
    );
    await api.fetchInfo();
    await api.fetchInfo();

    expect(sent, everyElement(matches(r'^00-[0-9a-f]{32}-[0-9a-f]{16}-01$')));
    expect(sent.toSet(), hasLength(2));
  });

  testWidgets('meets the text contrast and tap target guidelines', (
    tester,
  ) async {
    await _open(tester, (_) async => _info(ai: 'down'));

    await expectLater(tester, meetsGuideline(textContrastGuideline));
    await expectLater(tester, meetsGuideline(androidTapTargetGuideline));
  });
}
