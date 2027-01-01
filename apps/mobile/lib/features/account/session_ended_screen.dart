import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/session/keycloak.dart';
import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';

/// Covers the open screen when the session ends. What the user typed there is kept.
class SessionEndedCover extends ConsumerWidget {
  const SessionEndedCover({required this.child, super.key});

  final Widget child;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ended = ref.watch(sessionProvider) is SessionEnded;
    return Stack(
      children: [
        ExcludeSemantics(
          excluding: ended,
          child: ExcludeFocus(excluding: ended, child: child),
        ),
        if (ended) const Positioned.fill(child: _SessionEndedScreen()),
      ],
    );
  }
}

class _SessionEndedScreen extends ConsumerWidget {
  const _SessionEndedScreen();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    final session = ref.read(sessionProvider.notifier);
    return ScreenPage(
      children: [
        Semantics(
          header: true,
          child: Text(
            texts.sessionEndedTitle,
            style: Theme.of(context).textTheme.headlineSmall,
          ),
        ),
        const SizedBox(height: 8),
        Text(texts.sessionEndedText),
        const SizedBox(height: 24),
        ActionButton(
          label: texts.signIn,
          onPressed: () => session.open(SignInPage.signIn),
        ),
        const SizedBox(height: 8),
        TextButton(onPressed: session.signOut, child: Text(texts.signOut)),
      ],
    );
  }
}
