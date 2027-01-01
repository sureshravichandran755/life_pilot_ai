/// A service could not be reached, or its answer could not be used.
class Unreachable implements Exception {
  const Unreachable();
}

/// The user has to sign in again. The app shows the sign-in page by itself.
class SessionEndedException implements Exception {
  const SessionEndedException();
}

/// Core refused a request. See Problem in contracts/openapi/core.yaml.
class ApiProblem implements Exception {
  const ApiProblem({required this.status, this.name});

  final int status;

  /// The end of the problem type, for example `consent-required`. Null for general errors.
  final String? name;

  static const typePrefix = 'urn:lifepilot:problem:';
  static const unauthenticated = 'unauthenticated';
  static const recentSignInRequired = 'recent-sign-in-required';
  static const registrationRequired = 'registration-required';
  static const noticeOutdated = 'notice-outdated';
  static const tooManyRequests = 'too-many-requests';
  static const temporarilyUnavailable = 'temporarily-unavailable';

  @override
  String toString() => 'ApiProblem($status, $name)';
}
