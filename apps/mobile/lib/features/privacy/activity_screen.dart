import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/lifepilot_api.dart';
import '../../core/api/models.dart';
import '../../core/session/session.dart';
import '../../core/ui/widgets.dart';
import 'labels.dart';

final _firstPageProvider = FutureProvider.autoDispose<ActivityPage?>((
  ref,
) async {
  if (ref.watch(signedInUserProvider) == null) return null;
  return ref.watch(apiProvider).activity();
});

class ActivityScreen extends ConsumerStatefulWidget {
  const ActivityScreen({super.key});

  @override
  ConsumerState<ActivityScreen> createState() => _ActivityScreenState();
}

class _ActivityScreenState extends ConsumerState<ActivityScreen> {
  final List<ActivityPage> _more = [];

  Future<void> _showMore(int before) async {
    final page = await ref.read(apiProvider).activity(before: before);
    if (mounted) setState(() => _more.add(page));
  }

  @override
  Widget build(BuildContext context) {
    final texts = context.texts;
    return ScreenPage(
      title: texts.privacyActivity,
      children: [
        AsyncContent(
          value: ref.watch(_firstPageProvider),
          onRetry: () => ref.invalidate(_firstPageProvider),
          builder: (first) {
            final pages = [?first, ..._more];
            final next = pages.lastOrNull?.next;
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (pages.every((page) => page.entries.isEmpty))
                  Text(texts.activityEmpty),
                for (final page in pages)
                  for (final entry in page.entries)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      title: Text(activityName(texts, entry)),
                      subtitle: Text(
                        [
                          showTime(context, entry.at),
                          if (entry.refused) texts.activityRefused,
                        ].join(' · '),
                      ),
                    ),
                if (next != null)
                  ActionButton(
                    label: texts.activityMore,
                    outlined: true,
                    onPressed: () => _showMore(next),
                  ),
              ],
            );
          },
        ),
      ],
    );
  }
}
