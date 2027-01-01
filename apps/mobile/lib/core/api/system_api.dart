import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

import 'trace.dart';

enum ComponentState { up, down }

/// Response of `GET /api/v1/system/info`. See contracts/openapi/core.yaml.
class SystemInfo {
  const SystemInfo({
    required this.version,
    required this.database,
    required this.ai,
  });

  factory SystemInfo.fromJson(Map<String, dynamic> json) {
    final components = json['components'] as Map<String, dynamic>;
    return SystemInfo(
      version: json['version'] as String,
      database: ComponentState.values.byName(components['database'] as String),
      ai: ComponentState.values.byName(components['ai'] as String),
    );
  }

  final String version;
  final ComponentState database;
  final ComponentState ai;
}

/// The core service could not be reached, or its answer could not be used.
class CoreUnavailable implements Exception {
  const CoreUnavailable();
}

class SystemApi {
  SystemApi({
    required this.baseUrl,
    required this.client,
    this.timeout = const Duration(seconds: 8),
  });

  final Uri baseUrl;
  final http.Client client;
  final Duration timeout;

  Future<SystemInfo> fetchInfo() async {
    try {
      final response = await client
          .get(
            baseUrl.resolve('/api/v1/system/info'),
            headers: {
              'Accept': 'application/json',
              'traceparent': newTraceparent(),
            },
          )
          .timeout(timeout);
      if (response.statusCode != 200) throw const CoreUnavailable();
      final body = jsonDecode(utf8.decode(response.bodyBytes));
      return SystemInfo.fromJson(body as Map<String, dynamic>);
    } on CoreUnavailable {
      rethrow;
    } on Object {
      // Network errors, timeouts and answers that break the contract.
      throw const CoreUnavailable();
    }
  }
}
