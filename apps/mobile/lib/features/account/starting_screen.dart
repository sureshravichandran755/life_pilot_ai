import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';
import 'account.dart';

/// Shown while the app finds out who is signed in. Being offline does not sign anybody out.
class StartingScreen extends ConsumerWidget {
  const StartingScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final account = ref.watch(accountProvider);
    if (!account.hasError || account.isLoading) {
      return const Scaffold(body: Center(child: Loading()));
    }
    return ScreenPage(
      title: context.texts.appName,
      children: [
        ErrorMessage(
          error: account.error!,
          onRetry: () => ref.invalidate(accountProvider),
        ),
        const SizedBox(height: 8),
        TextButton(
          onPressed: ref.read(sessionProvider.notifier).signOut,
          child: Text(context.texts.signOut),
        ),
      ],
    );
  }
}
