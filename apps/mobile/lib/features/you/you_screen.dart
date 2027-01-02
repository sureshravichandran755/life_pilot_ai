import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/models.dart';
import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';
import '../account/account.dart';
import '../profile/profile_form.dart';
import '../profile/profile_state.dart';

class YouScreen extends ConsumerWidget {
  const YouScreen({super.key});

  Future<void> _switchMode(
    BuildContext context,
    WidgetRef ref,
    Profile? profile,
    Mode mode,
  ) async {
    if (mode == Mode.player && (profile == null || profile.sports.isEmpty)) {
      // Player needs a sport, and a profile needs consent. The profile screen asks for both.
      await context.push('/you/profile?mode=player');
      return;
    }
    try {
      await ref.read(profileProvider.notifier).save(profile!.withMode(mode));
    } on Object catch (error) {
      if (context.mounted) {
        showMessage(context, messageFor(context.texts, error));
      }
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    return ScreenPage(
      title: texts.tabYou,
      children: [
        AsyncContent(
          value: ref.watch(profileProvider),
          onRetry: () => ref
            ..invalidate(consentsProvider)
            ..invalidate(profileProvider),
          builder: (profile) {
            final selected = profile?.mode ?? Mode.normal;
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                _Link(
                  icon: Icons.person_outline,
                  title: texts.profileTitle,
                  text: profile?.name ?? texts.notSet,
                  path: '/you/profile',
                ),
                SectionTitle(texts.profileMode),
                RadioGroup<Mode>(
                  groupValue: selected,
                  onChanged: (mode) =>
                      _switchMode(context, ref, profile, mode!),
                  child: Column(
                    children: [
                      for (final mode in Mode.values)
                        RadioListTile(
                          contentPadding: EdgeInsets.zero,
                          value: mode,
                          title: Text(modeName(texts, mode)),
                        ),
                    ],
                  ),
                ),
              ],
            );
          },
        ),
        const Divider(height: 32),
        _Link(
          icon: Icons.shield_outlined,
          title: texts.youPrivacy,
          text: texts.youPrivacyText,
          path: '/you/privacy',
        ),
        _Link(
          icon: Icons.key_outlined,
          title: texts.youSignIn,
          text: texts.youSignInText,
          path: '/you/sign-in',
        ),
        if (!kReleaseMode)
          _Link(
            icon: Icons.monitor_heart_outlined,
            title: texts.youStatus,
            path: '/status',
          ),
        const SizedBox(height: 16),
        OutlinedButton(
          onPressed: () async {
            final agreed = await confirm(
              context,
              title: texts.youSignOutTitle,
              text: texts.youSignOutText,
              action: texts.signOut,
            );
            if (agreed) await ref.read(sessionProvider.notifier).signOut();
          },
          child: Text(texts.signOut),
        ),
      ],
    );
  }
}

class _Link extends StatelessWidget {
  const _Link({
    required this.icon,
    required this.title,
    required this.path,
    this.text,
  });

  final IconData icon;
  final String title;
  final String? text;
  final String path;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      contentPadding: EdgeInsets.zero,
      leading: Icon(icon),
      title: Text(title),
      subtitle: text == null ? null : Text(text!),
      trailing: const Icon(Icons.chevron_right),
      onTap: () => context.push(path),
    );
  }
}
