import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../api/errors.dart';
import 'keycloak.dart';
import 'token_store.dart';
import 'tokens.dart';

final sessionProvider = NotifierProvider<Session, SessionState>(Session.new);

/// Identifies the signed-in user for data that is loaded from core. Null when signed out.
///
/// It also changes when an ended session is continued, so that failed data loads again.
final signedInUserProvider = Provider<(String, int)?>(
  (ref) => switch (ref.watch(sessionProvider)) {
    SignedIn(:final user, :final round) ||
    SessionEnded(:final user, :final round) => (user, round),
    _ => null,
  },
);

sealed class SessionState {
  const SessionState();
}

class SessionStarting extends SessionState {
  const SessionStarting();
}

enum SignedOutReason { none, endsLater, accountDeleted, differentAccount }

class SignedOut extends SessionState {
  const SignedOut([this.reason = SignedOutReason.none]);

  final SignedOutReason reason;
}

class SignedIn extends SessionState {
  const SignedIn({required this.user, this.email, this.round = 0});

  final String user;

  /// Not stored on the device, so it is unknown until the first renewal.
  final String? email;
  final int round;
}

/// The user has to sign in again. The open screen stays as it is.
class SessionEnded extends SessionState {
  const SessionEnded({required this.user, required this.round});

  final String user;
  final int round;
}

enum PageResult { done, closed, differentAccount }

/// The only place that holds tokens. See ADR 0014.
class Session extends Notifier<SessionState> {
  Tokens? _tokens;
  String? _refresh;
  Future<String>? _renewal;

  @override
  SessionState build() {
    unawaited(Future.microtask(_start));
    return const SessionStarting();
  }

  Future<void> _start() async {
    final stored = await ref.read(tokenStoreProvider).read();
    if (stored != null) {
      _refresh = stored.refresh;
      state = SignedIn(user: stored.user);
      return;
    }
    Tokens? tokens;
    try {
      tokens = await ref.read(signInBrowserProvider).resume();
    } on Object {
      tokens = null;
    }
    if (tokens == null) {
      state = const SignedOut();
    } else {
      await _keep(tokens);
      state = SignedIn(user: tokens.user, email: tokens.email);
    }
  }

  /// A usable access token other than [rejected]. Renews the session if needed.
  Future<String> accessToken({String? rejected}) async {
    final tokens = _tokens;
    if (tokens != null &&
        tokens.access != rejected &&
        DateTime.now().isBefore(
          tokens.accessExpires.subtract(const Duration(seconds: 20)),
        )) {
      return tokens.access;
    }
    // Keycloak accepts a refresh token once, so all callers share one renewal.
    return _renewal ??= _renew().whenComplete(() => _renewal = null);
  }

  Future<String> _renew() async {
    final refresh = _refresh;
    if (refresh == null) throw const SessionEndedException();
    final Tokens tokens;
    try {
      tokens = await ref.read(keycloakProvider).renew(refresh);
    } on RenewalRefused {
      if (_refresh == refresh) await end();
      throw const SessionEndedException();
    }
    // Somebody signed in or out meanwhile.
    if (_refresh != refresh) throw const SessionEndedException();
    await _keep(tokens);
    if (state case SignedIn(:final user, :final email, :final round)
        when email != tokens.email) {
      state = SignedIn(user: user, email: tokens.email, round: round);
    }
    return tokens.access;
  }

  /// Opens one of Keycloak's pages. Throws [Unreachable].
  Future<PageResult> open(SignInPage page) async {
    final before = state;
    final tokens = await ref.read(signInBrowserProvider).open(page);
    if (tokens == null) {
      final changed = page == SignInPage.changeEmail && await _emailChanged();
      return changed ? PageResult.done : PageResult.closed;
    }

    final (user, round) = switch (before) {
      SignedIn(:final user, :final round) => (user, round),
      SessionEnded(:final user, :final round) => (user, round + 1),
      _ => (tokens.user, 0),
    };
    if (user != tokens.user) {
      // Never mix two people's data. Start again from the welcome screen.
      await ref.read(keycloakProvider).revoke(tokens.refresh);
      await signOut(reason: SignedOutReason.differentAccount);
      return PageResult.differentAccount;
    }
    await _keep(tokens);
    state = SignedIn(user: user, email: tokens.email, round: round);
    final isChange =
        page == SignInPage.changePassword || page == SignInPage.changeEmail;
    return isChange && !tokens.actionDone ? PageResult.closed : PageResult.done;
  }

  /// The link in the email confirms the new address on a page of its own, and the page that the app
  /// opened never learns of it. So ask for new tokens, which hold the current address.
  Future<bool> _emailChanged() async {
    final before = state;
    if (before is! SignedIn) return false;
    try {
      await accessToken(rejected: _tokens?.access);
    } on Object {
      return false;
    }
    final after = state;
    return before.email != null &&
        after is SignedIn &&
        after.email != before.email;
  }

  /// The services no longer accept this session.
  Future<void> end() async {
    final ended = switch (state) {
      SignedIn(:final user, :final round) => SessionEnded(
        user: user,
        round: round,
      ),
      final other => other,
    };
    await _clear();
    state = ended;
  }

  Future<void> signOut({SignedOutReason reason = SignedOutReason.none}) async {
    try {
      // A renewal in progress would bring a new token after we sign out.
      await _renewal;
    } on Object {
      // Nothing to wait for.
    }
    final refresh = _refresh;
    await _clear();
    state = SignedOut(reason);
    if (refresh == null || reason == SignedOutReason.accountDeleted) return;
    final revoked = await ref.read(keycloakProvider).revoke(refresh);
    if (!revoked && reason == SignedOutReason.none && state is SignedOut) {
      state = const SignedOut(SignedOutReason.endsLater);
    }
  }

  Future<void> _keep(Tokens tokens) async {
    // Stored first: Keycloak has already cancelled the previous refresh token.
    await ref
        .read(tokenStoreProvider)
        .write(refresh: tokens.refresh, user: tokens.user);
    _refresh = tokens.refresh;
    _tokens = tokens;
  }

  Future<void> _clear() async {
    _tokens = null;
    _refresh = null;
    await ref.read(tokenStoreProvider).clear();
  }
}
