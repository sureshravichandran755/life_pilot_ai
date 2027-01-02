import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/lifepilot_api.dart';
import '../../core/api/models.dart';
import '../../core/ui/widgets.dart';
import '../account/account.dart';
import '../account/notice_screen.dart';
import 'profile_form.dart';
import 'profile_state.dart';

/// Asks for consent first, then shows the profile to fill in or change.
class ProfileScreen extends ConsumerWidget {
  const ProfileScreen({this.setUp = false, this.startWith, super.key});

  /// Directly after creating the account. The user can skip it.
  final bool setUp;

  /// The mode to select when the form opens.
  final Mode? startWith;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    void close() {
      if (setUp) {
        ref.read(accountProvider.notifier).finishSetUp();
      } else {
        context.pop();
      }
    }

    return ScreenPage(
      title: setUp ? texts.profileSetUpTitle : texts.profileTitle,
      children: [
        AsyncContent(
          value: ref.watch(profileProvider),
          onRetry: () => ref
            ..invalidate(consentsProvider)
            ..invalidate(profileProvider),
          builder: (profile) => profile == null
              ? const _ConsentStep()
              : ProfileForm(
                  profile: startWith == null
                      ? profile
                      : profile.withMode(startWith!),
                  onSaved: () {
                    showMessage(context, texts.profileSaved);
                    close();
                  },
                ),
        ),
        if (setUp) ...[
          const SizedBox(height: 8),
          TextButton(onPressed: close, child: Text(texts.profileSkip)),
        ],
      ],
    );
  }
}

class _ConsentStep extends ConsumerWidget {
  const _ConsentStep();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return AsyncContent(
      value: ref.watch(noticesProvider),
      onRetry: () => ref.invalidate(noticesProvider),
      builder: (notices) {
        final notice = notices.of(profilePurpose)!;
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(context.texts.profileOptional),
            const SizedBox(height: 16),
            NoticeText(notice),
            const SizedBox(height: 16),
            ActionButton(
              label: context.texts.profileAgree,
              onPressed: () async {
                await ref.read(apiProvider).grant(notice);
                ref.invalidate(consentsProvider);
                await ref.read(profileProvider.future);
              },
            ),
          ],
        );
      },
    );
  }
}
