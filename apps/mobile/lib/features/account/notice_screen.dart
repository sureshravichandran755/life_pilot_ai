import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/models.dart';
import '../../core/session/keycloak.dart';
import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';
import 'account.dart';

/// The account notice. It comes before Keycloak's sign-up page, which asks for the email address.
class NoticeScreen extends ConsumerStatefulWidget {
  const NoticeScreen({super.key});

  @override
  ConsumerState<NoticeScreen> createState() => _NoticeScreenState();
}

class _NoticeScreenState extends ConsumerState<NoticeScreen> {
  bool _adult = false;
  bool _adultMissing = false;
  bool _notFinished = false;

  Future<void> _agree(Notice notice, {required bool needsAdult}) async {
    if (needsAdult && !_adult) {
      setState(() => _adultMissing = true);
      return;
    }
    final account = ref.read(accountProvider.notifier);
    if (ref.read(sessionProvider) is! SignedOut) {
      await account.agree(notice);
      return;
    }
    account.agreedNotice = notice;
    final result = await ref
        .read(sessionProvider.notifier)
        .open(SignInPage.signUp);
    if (result == PageResult.closed && mounted) {
      setState(() => _notFinished = true);
    }
  }

  @override
  Widget build(BuildContext context) {
    final texts = context.texts;
    final account = ref.watch(accountProvider).value;
    final signedOut = ref.watch(sessionProvider) is SignedOut;
    final changed = account == AccountState.noticeChanged;
    return ScreenPage(
      title: texts.appName,
      children: [
        Text(
          changed
              ? texts.noticeIntroChanged
              : signedOut
              ? texts.noticeIntro
              : texts.noticeIntroRegister,
        ),
        const SizedBox(height: 16),
        AsyncContent(
          value: ref.watch(noticesProvider),
          onRetry: () => ref.invalidate(noticesProvider),
          builder: (notices) {
            final notice = notices.of(accountPurpose)!;
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                NoticeText(notice),
                const SizedBox(height: 8),
                if (!changed)
                  CheckboxListTile(
                    contentPadding: EdgeInsets.zero,
                    controlAffinity: ListTileControlAffinity.leading,
                    title: Text(texts.noticeAdult),
                    isError: _adultMissing,
                    subtitle: _adultMissing
                        ? Text(
                            texts.noticeAdultNeeded,
                            style: TextStyle(
                              color: Theme.of(context).colorScheme.error,
                            ),
                          )
                        : null,
                    value: _adult,
                    onChanged: (value) => setState(() {
                      _adult = value!;
                      _adultMissing = false;
                    }),
                  ),
                if (signedOut) Text(texts.noticeNext),
                const SizedBox(height: 16),
                ActionButton(
                  label: texts.noticeAgree,
                  onPressed: () => _agree(notice, needsAdult: !changed),
                ),
              ],
            );
          },
        ),
        const SizedBox(height: 8),
        if (_notFinished && signedOut) ...[
          Semantics(liveRegion: true, child: Text(texts.signUpNotFinished)),
          const SizedBox(height: 8),
          ActionButton(
            label: texts.signIn,
            outlined: true,
            onPressed: () =>
                ref.read(sessionProvider.notifier).open(SignInPage.signIn),
          ),
        ],
        if (!signedOut)
          TextButton(
            onPressed: ref.read(sessionProvider.notifier).signOut,
            child: Text(texts.signOut),
          ),
      ],
    );
  }
}

class NoticeText extends StatelessWidget {
  const NoticeText(this.notice, {super.key});

  final Notice notice;

  @override
  Widget build(BuildContext context) {
    return Card.outlined(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Semantics(
              header: true,
              child: Text(
                notice.title,
                style: Theme.of(context).textTheme.titleMedium,
              ),
            ),
            const SizedBox(height: 8),
            Text(notice.text),
          ],
        ),
      ),
    );
  }
}
