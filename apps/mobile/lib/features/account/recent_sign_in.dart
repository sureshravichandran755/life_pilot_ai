import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/errors.dart';
import '../../core/session/keycloak.dart';
import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';

/// Runs an action that core allows only shortly after a sign-in. Core decides when that is.
///
/// Returns null if the user did not sign in again.
Future<T?> withRecentSignIn<T>(
  BuildContext context,
  WidgetRef ref,
  Future<T> Function() action,
) async {
  try {
    return await action();
  } on ApiProblem catch (problem) {
    if (problem.name != ApiProblem.recentSignInRequired) rethrow;
  }
  if (!context.mounted) return null;
  final session = ref.read(sessionProvider.notifier);
  final agreed = await confirm(
    context,
    title: context.texts.recentTitle,
    text: context.texts.recentText,
    action: context.texts.signIn,
  );
  if (!agreed) return null;
  // Another person's sign-in ends the session, so the action never runs for them.
  if (await session.open(SignInPage.signIn) != PageResult.done) return null;
  return action();
}
