import 'dart:math';

final _random = Random.secure();

/// A new W3C `traceparent` value, so one request can be followed through every service.
String newTraceparent() => '00-${_hex(16)}-${_hex(8)}-01';

String _hex(int bytes) => List.generate(
  bytes,
  (_) => _random.nextInt(256).toRadixString(16).padLeft(2, '0'),
).join();
