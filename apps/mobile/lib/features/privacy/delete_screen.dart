import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/lifepilot_api.dart';
import '../../core/api/models.dart';
import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';
import '../account/recent_sign_in.dart';
import 'labels.dart';

final _previewProvider = FutureProvider.autoDispose<DeletionPreview?>((
  ref,
) async {
  if (ref.watch(signedInUserProvider) == null) return null;
  return ref.watch(apiProvider).previewDeletion();
});

/// Shows what deletion erases and keeps before the user can confirm it.
class DeleteScreen extends ConsumerStatefulWidget {
  const DeleteScreen({super.key});

  @override
  ConsumerState<DeleteScreen> createState() => _DeleteScreenState();
}

class _DeleteScreenState extends ConsumerState<DeleteScreen> {
  bool _understood = false;

  Future<void> _delete() async {
    final session = ref.read(sessionProvider.notifier);
    final deleted = await withRecentSignIn(context, ref, () async {
      await ref.read(apiProvider).deleteAccount();
      return true;
    });
    if (deleted ?? false) {
      await session.signOut(reason: SignedOutReason.accountDeleted);
    }
  }

  @override
  Widget build(BuildContext context) {
    final texts = context.texts;
    return ScreenPage(
      title: texts.privacyDelete,
      children: [
        Text(texts.deleteIntro),
        AsyncContent(
          value: ref.watch(_previewProvider),
          onRetry: () => ref.invalidate(_previewProvider),
          builder: (preview) {
            if (preview == null) return const SizedBox.shrink();
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                SectionTitle(texts.deleteErased),
                for (final name in preview.erased)
                  Text('• ${dataName(texts, name)}'),
                if (preview.keptUntil != null) ...[
                  SectionTitle(
                    texts.deleteKept(showDate(context, preview.keptUntil!)),
                  ),
                  for (final name in preview.kept)
                    Text('• ${dataName(texts, name)}'),
                  const SizedBox(height: 8),
                  Text(texts.deleteKeptText),
                ],
                const SizedBox(height: 16),
                CheckboxListTile(
                  contentPadding: EdgeInsets.zero,
                  controlAffinity: ListTileControlAffinity.leading,
                  title: Text(texts.deleteUnderstand),
                  value: _understood,
                  onChanged: (value) => setState(() => _understood = value!),
                ),
                const SizedBox(height: 16),
                ActionButton(
                  label: texts.deleteButton,
                  dangerous: true,
                  onPressed: _understood ? _delete : null,
                ),
              ],
            );
          },
        ),
      ],
    );
  }
}
