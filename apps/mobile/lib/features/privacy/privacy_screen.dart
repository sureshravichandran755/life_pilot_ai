import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/ui/widgets.dart';
import '../account/account.dart';
import 'download.dart';
import 'labels.dart';

class PrivacyScreen extends ConsumerWidget {
  const PrivacyScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    final contact = ref.watch(noticesProvider).value?.contact;
    return ScreenPage(
      title: texts.youPrivacy,
      children: [
        SectionTitle(texts.privacyPermissions),
        AsyncContent(
          value: ref.watch(consentsProvider),
          onRetry: () => ref.invalidate(consentsProvider),
          builder: (consents) => Column(
            children: [
              for (final state in consents?.current ?? const [])
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(dataName(texts, state.purpose)),
                  subtitle: Text(
                    state.active
                        ? texts.privacyAllowed
                        : texts.privacyNotAllowed,
                  ),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () =>
                      context.push('/you/privacy/allow/${state.purpose}'),
                ),
            ],
          ),
        ),
        SectionTitle(texts.privacyYourData),
        ListTile(
          contentPadding: EdgeInsets.zero,
          title: Text(texts.privacyActivity),
          subtitle: Text(texts.privacyActivityText),
          trailing: const Icon(Icons.chevron_right),
          onTap: () => context.push('/you/privacy/activity'),
        ),
        SectionTitle(texts.privacyDownload),
        Text(texts.privacyDownloadText),
        const SizedBox(height: 8),
        Text(texts.privacyDownloadCare),
        const SizedBox(height: 16),
        ActionButton(
          label: texts.privacyDownloadButton,
          outlined: true,
          onPressed: () => downloadData(context, ref),
        ),
        SectionTitle(texts.privacyContact),
        Text(
          contact == null
              ? texts.privacyContactMissing
              : '${contact.name}\n${contact.email}',
        ),
        SectionTitle(texts.privacyPolicy),
        Text(texts.privacyPolicyMissing),
        const Divider(height: 48),
        OutlinedButton(
          onPressed: () => context.push('/you/privacy/delete'),
          child: Text(texts.privacyDelete),
        ),
      ],
    );
  }
}
