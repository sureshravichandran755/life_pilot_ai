import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api/errors.dart';
import '../../core/api/lifepilot_api.dart';
import '../../core/api/models.dart';
import '../../core/session/session.dart';

const accountPurpose = 'account';
const profilePurpose = 'profile';

final languageProvider = Provider<String>(
  (ref) => WidgetsBinding.instance.platformDispatcher.locale.languageCode,
);

final noticesProvider = FutureProvider<PrivacyNotices>(
  (ref) => ref.watch(apiProvider).notices(ref.watch(languageProvider)),
);

/// What a registered user has agreed to. Null when signed out.
final consentsProvider = FutureProvider<Consents?>((ref) async {
  if (ref.watch(signedInUserProvider) == null) return null;
  return ref.watch(apiProvider).consents();
});

final accountProvider = AsyncNotifierProvider<Account, AccountState?>(
  Account.new,
);

enum AccountState {
  /// Signed in, but core does not know the user yet.
  unregistered,

  /// The account notice changed and needs a new decision.
  noticeChanged,

  /// Registered a moment ago. The app offers the profile once.
  justRegistered,
  registered,
}

/// Whether the signed-in user can use the app. Null when signed out.
class Account extends AsyncNotifier<AccountState?> {
  /// The notice that the user agreed to before Keycloak's sign-up page opened.
  Notice? agreedNotice;

  @override
  Future<AccountState?> build() async {
    if (ref.watch(signedInUserProvider) == null) return null;
    return _load();
  }

  Future<AccountState> _load() async {
    final api = ref.read(apiProvider);
    try {
      await api.checkAccount();
    } on ApiProblem catch (problem) {
      if (problem.name != ApiProblem.registrationRequired) rethrow;
      final notice = agreedNotice;
      if (notice == null) return AccountState.unregistered;
      try {
        await api.register(notice);
      } on ApiProblem catch (problem) {
        if (problem.name != ApiProblem.noticeOutdated) rethrow;
        _forgetNotice();
        return AccountState.unregistered;
      }
      agreedNotice = null;
      return AccountState.justRegistered;
    }
    agreedNotice = null;
    final consents = await api.consents();
    return consents.of(accountPurpose)?.active ?? false
        ? AccountState.registered
        : AccountState.noticeChanged;
  }

  /// For a signed-in user who sees the notice again.
  Future<void> agree(Notice notice) async {
    final api = ref.read(apiProvider);
    final isNew = state.value == AccountState.unregistered;
    try {
      await (isNew ? api.register(notice) : api.grant(notice));
    } on ApiProblem catch (problem) {
      if (problem.name == ApiProblem.noticeOutdated) _forgetNotice();
      rethrow;
    }
    ref.invalidate(consentsProvider);
    state = AsyncData(
      isNew ? AccountState.justRegistered : AccountState.registered,
    );
  }

  void finishSetUp() => state = const AsyncData(AccountState.registered);

  void _forgetNotice() {
    agreedNotice = null;
    ref.invalidate(noticesProvider);
  }
}

enum AppStage { starting, signedOut, notice, profileSetUp, ready }

/// Decides which part of the app is open.
final stageProvider = Provider<AppStage>((ref) {
  final session = ref.watch(sessionProvider);
  if (session is SessionStarting) return AppStage.starting;
  if (session is SignedOut) return AppStage.signedOut;
  return switch (ref.watch(accountProvider).value) {
    null => AppStage.starting,
    AccountState.unregistered || AccountState.noticeChanged => AppStage.notice,
    AccountState.justRegistered => AppStage.profileSetUp,
    AccountState.registered => AppStage.ready,
  };
});
