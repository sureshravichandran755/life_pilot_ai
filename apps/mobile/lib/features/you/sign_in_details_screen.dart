import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/session/keycloak.dart';
import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';

/// Email and password changes happen on Keycloak's pages, not in the app.
class SignInDetailsScreen extends ConsumerWidget {
  const SignInDetailsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    final email = switch (ref.watch(sessionProvider)) {
      SignedIn(:final email) => email,
      _ => null,
    };

    Future<void> change(SignInPage page, String done) async {
      final result = await ref.read(sessionProvider.notifier).open(page);
      if (!context.mounted) return;
      switch (result) {
        case PageResult.done:
          showMessage(context, done);
        case PageResult.closed:
          if (page == SignInPage.changeEmail) {
            showMessage(context, texts.signInChangeClosed);
          }
        case PageResult.differentAccount:
          break;
      }
    }

    return ScreenPage(
      title: texts.youSignIn,
      children: [
        ListTile(
          contentPadding: EdgeInsets.zero,
          title: Text(texts.signInEmail),
          subtitle: Text(email ?? texts.signInEmailUnknown),
        ),
        const SizedBox(height: 8),
        Text(texts.signInPageHint),
        const SizedBox(height: 16),
        ActionButton(
          label: texts.signInChangePassword,
          outlined: true,
          onPressed: () =>
              change(SignInPage.changePassword, texts.signInPasswordChanged),
        ),
        const SizedBox(height: 24),
        Text(texts.signInEmailHint),
        const SizedBox(height: 16),
        ActionButton(
          label: texts.signInChangeEmail,
          outlined: true,
          onPressed: () =>
              change(SignInPage.changeEmail, texts.signInEmailChanged),
        ),
      ],
    );
  }
}
