import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/lifepilot_api.dart';
import '../../core/api/models.dart';
import '../../core/ui/widgets.dart';
import '../account/account.dart';
import '../account/notice_screen.dart';
import 'labels.dart';

/// One purpose: its notice, the current decision, and a way to change it.
class ConsentScreen extends ConsumerWidget {
  const ConsentScreen({required this.purpose, super.key});

  final String purpose;

  Future<void> _withdraw(BuildContext context, WidgetRef ref) async {
    final texts = context.texts;
    final agreed = await confirm(
      context,
      title: texts.privacyWithdrawTitle,
      text: texts.privacyWithdrawText,
      action: texts.privacyWithdraw,
    );
    if (!agreed) return;
    await ref.read(apiProvider).withdraw(purpose);
    ref.invalidate(consentsProvider);
    if (context.mounted) showMessage(context, texts.privacyWithdrawn);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    return ScreenPage(
      title: dataName(texts, purpose),
      children: [
        AsyncContent(
          value: ref.watch(noticesProvider),
          onRetry: () => ref.invalidate(noticesProvider),
          builder: (notices) => AsyncContent(
            value: ref.watch(consentsProvider),
            onRetry: () => ref.invalidate(consentsProvider),
            builder: (consents) {
              final notice = notices.of(purpose);
              final state = consents?.of(purpose);
              if (notice == null || state == null) {
                return Text(texts.errorGeneral);
              }
              return _content(context, ref, notice, state, consents!.history);
            },
          ),
        ),
      ],
    );
  }

  Widget _content(
    BuildContext context,
    WidgetRef ref,
    Notice notice,
    ConsentState state,
    List<ConsentEvent> history,
  ) {
    final texts = context.texts;
    final decisions = history.where((event) => event.purpose == purpose);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Semantics(
          liveRegion: true,
          child: Text(
            state.active
                ? texts.privacyAllowedSince(showDate(context, state.decidedAt!))
                : state.granted
                ? texts.privacyNewConsent
                : texts.privacyNotAllowed,
          ),
        ),
        const SizedBox(height: 16),
        NoticeText(notice),
        const SizedBox(height: 16),
        if (purpose == accountPurpose) ...[
          Text(texts.privacyAccountNeeded),
          const SizedBox(height: 8),
          OutlinedButton(
            onPressed: () => context.push('/you/privacy/delete'),
            child: Text(texts.privacyDelete),
          ),
        ] else if (state.active)
          ActionButton(
            label: texts.privacyWithdraw,
            outlined: true,
            onPressed: () => _withdraw(context, ref),
          )
        else
          ActionButton(
            label: texts.privacyAllow,
            outlined: true,
            onPressed: () async {
              await ref.read(apiProvider).grant(notice);
              ref.invalidate(consentsProvider);
            },
          ),
        if (decisions.isNotEmpty) SectionTitle(texts.privacyHistory),
        for (final event in decisions)
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: Text(
              event.granted ? texts.privacyAllowed : texts.privacyNotAllowed,
            ),
            subtitle: Text(showTime(context, event.decidedAt)),
          ),
      ],
    );
  }
}
