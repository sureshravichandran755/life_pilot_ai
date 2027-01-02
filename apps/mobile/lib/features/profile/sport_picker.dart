import 'package:material_ui/material_ui.dart';

import '../../core/api/models.dart';
import '../../core/ui/widgets.dart';

/// Lets the user choose a sport, or type one that is not in the list.
Future<ProfileSport?> pickSport(
  BuildContext context,
  List<Sport> sports,
) async {
  final sport = await showModalBottomSheet<Sport>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    showDragHandle: true,
    builder: (_) => _SportList(sports: sports),
  );
  if (sport == null || !context.mounted) return null;
  if (sport.code != Sport.other) {
    return ProfileSport(code: sport.code, level: Level.recreational);
  }
  final name = await showDialog<String>(
    context: context,
    builder: (_) => const _OtherSportDialog(),
  );
  if (name == null) return null;
  return ProfileSport(
    code: Sport.other,
    otherName: name,
    level: Level.recreational,
  );
}

class _SportList extends StatefulWidget {
  const _SportList({required this.sports});

  final List<Sport> sports;

  @override
  State<_SportList> createState() => _SportListState();
}

class _SportListState extends State<_SportList> {
  String _search = '';

  @override
  Widget build(BuildContext context) {
    final texts = context.texts;
    final found = [
      for (final sport in widget.sports)
        if (sport.code == Sport.other ||
            sport.name.toLowerCase().contains(_search))
          sport,
    ];
    return Padding(
      padding: EdgeInsets.only(bottom: MediaQuery.viewInsetsOf(context).bottom),
      child: CustomScrollView(
        slivers: [
          SliverPadding(
            padding: const EdgeInsets.all(16),
            sliver: SliverToBoxAdapter(
              child: TextField(
                decoration: InputDecoration(
                  labelText: texts.profileSearchSport,
                  helperText: texts.profileNoSportFound,
                  helperMaxLines: 3,
                  prefixIcon: const Icon(Icons.search),
                ),
                onChanged: (text) =>
                    setState(() => _search = text.trim().toLowerCase()),
              ),
            ),
          ),
          SliverList.builder(
            itemCount: found.length,
            itemBuilder: (context, index) => ListTile(
              title: Text(found[index].name),
              onTap: () => Navigator.pop(context, found[index]),
            ),
          ),
        ],
      ),
    );
  }
}

class _OtherSportDialog extends StatefulWidget {
  const _OtherSportDialog();

  @override
  State<_OtherSportDialog> createState() => _OtherSportDialogState();
}

class _OtherSportDialogState extends State<_OtherSportDialog> {
  final _name = TextEditingController();

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final texts = context.texts;
    final name = _name.text.trim();
    final tooLong = name.runes.length > Profile.maxOtherName;
    return AlertDialog(
      scrollable: true,
      title: Text(texts.profileOtherName),
      content: TextField(
        controller: _name,
        autofocus: true,
        textCapitalization: TextCapitalization.sentences,
        decoration: InputDecoration(
          labelText: texts.profileOtherName,
          errorText: tooLong
              ? texts.profileTooLong(Profile.maxOtherName)
              : null,
        ),
        onChanged: (_) => setState(() {}),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(texts.cancel),
        ),
        FilledButton(
          onPressed: name.isEmpty || tooLong
              ? null
              : () => Navigator.pop(context, name),
          child: Text(texts.profileAdd),
        ),
      ],
    );
  }
}
