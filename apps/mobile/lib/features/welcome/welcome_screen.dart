import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/session/keycloak.dart';
import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';

class WelcomeScreen extends ConsumerWidget {
  const WelcomeScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    final theme = Theme.of(context);
    final session = ref.watch(sessionProvider);
    final message = switch (session) {
      SignedOut(reason: SignedOutReason.endsLater) => texts.signedOutEndsLater,
      SignedOut(reason: SignedOutReason.accountDeleted) =>
        texts.signedOutDeleted,
      SignedOut(reason: SignedOutReason.differentAccount) =>
        texts.signedOutDifferent,
      _ => null,
    };
    return ScreenPage(
      children: [
        const SizedBox(height: 48),
        Text(
          texts.appName,
          style: theme.textTheme.titleLarge?.copyWith(
            color: theme.colorScheme.primary,
          ),
        ),
        const SizedBox(height: 16),
        Semantics(
          header: true,
          child: Text(
            texts.welcomeTitle,
            style: theme.textTheme.headlineMedium,
          ),
        ),
        const SizedBox(height: 16),
        Text(texts.welcomeText, style: theme.textTheme.bodyLarge),
        const SizedBox(height: 32),
        if (message != null)
          Card.filled(
            margin: const EdgeInsets.only(bottom: 24),
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Semantics(liveRegion: true, child: Text(message)),
            ),
          ),
        FilledButton(
          onPressed: () => context.push('/notice'),
          child: Text(texts.createAccount),
        ),
        const SizedBox(height: 8),
        ActionButton(
          label: texts.signIn,
          outlined: true,
          onPressed: () async {
            final result = await ref
                .read(sessionProvider.notifier)
                .open(SignInPage.signIn);
            if (result == PageResult.closed && context.mounted) {
              showMessage(context, texts.signInNotFinished);
            }
          },
        ),
        if (!kReleaseMode)
          TextButton(
            onPressed: () => context.push('/status'),
            child: Text(texts.youStatus),
          ),
      ],
    );
  }
}
