import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/models.dart';
import '../../core/ui/widgets.dart';
import '../../l10n/app_texts.dart';
import 'profile_state.dart';
import 'sport_picker.dart';

String modeName(AppTexts texts, Mode mode) => switch (mode) {
  Mode.normal => texts.modeNormal,
  Mode.player => texts.modePlayer,
};

String levelName(AppTexts texts, Level level) => switch (level) {
  Level.recreational => texts.levelRecreational,
  Level.amateur => texts.levelAmateur,
  Level.professional => texts.levelProfessional,
};

class ProfileForm extends ConsumerStatefulWidget {
  const ProfileForm({required this.profile, required this.onSaved, super.key});

  final Profile profile;
  final VoidCallback onSaved;

  @override
  ConsumerState<ProfileForm> createState() => _ProfileFormState();
}

class _ProfileFormState extends ConsumerState<ProfileForm> {
  late final _name = TextEditingController(text: widget.profile.name);
  late Mode _mode = widget.profile.mode;
  late final List<ProfileSport> _sports = [...widget.profile.sports];
  bool _checked = false;

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  // Counted like core counts, which differs from the field's own counter for some emoji.
  bool get _nameTooLong => _name.text.trim().runes.length > Profile.maxName;

  bool get _sportMissing => _mode == Mode.player && _sports.isEmpty;

  Future<void> _save() async {
    setState(() => _checked = true);
    if (_nameTooLong || _sportMissing) return;
    final name = _name.text.trim();
    await ref
        .read(profileProvider.notifier)
        .save(
          Profile(
            name: name.isEmpty ? null : name,
            mode: _mode,
            sports: _sports,
          ),
        );
    if (mounted) widget.onSaved();
  }

  Future<void> _add(List<Sport> sports) async {
    // Otherwise the keyboard opens again afterwards and covers the chosen sport.
    FocusManager.instance.primaryFocus?.unfocus();
    final taken = {for (final sport in _sports) sport.code};
    final added = await pickSport(context, [
      for (final sport in sports)
        if (sport.code == Sport.other || !taken.contains(sport.code)) sport,
    ]);
    if (added != null && mounted) setState(() => _sports.add(added));
  }

  @override
  Widget build(BuildContext context) {
    final texts = context.texts;
    final error = TextStyle(color: Theme.of(context).colorScheme.error);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        TextField(
          controller: _name,
          textCapitalization: TextCapitalization.words,
          autofillHints: const [AutofillHints.givenName],
          decoration: InputDecoration(
            labelText: texts.profileName,
            helperText: texts.profileNameHint,
            errorText: _checked && _nameTooLong
                ? texts.profileTooLong(Profile.maxName)
                : null,
          ),
          onChanged: (_) {
            if (_checked) setState(() {});
          },
        ),
        SectionTitle(texts.profileMode),
        RadioGroup<Mode>(
          groupValue: _mode,
          onChanged: (mode) => setState(() => _mode = mode!),
          child: Column(
            children: [
              for (final mode in Mode.values)
                RadioListTile(
                  contentPadding: EdgeInsets.zero,
                  value: mode,
                  title: Text(modeName(texts, mode)),
                  subtitle: Text(switch (mode) {
                    Mode.normal => texts.homeNormalText,
                    Mode.player => texts.homePlayerText,
                  }),
                ),
            ],
          ),
        ),
        SectionTitle(texts.profileSports),
        Text(texts.profileSportsHelp(Profile.maxSports)),
        const SizedBox(height: 8),
        AsyncContent(
          value: ref.watch(sportsProvider),
          onRetry: () => ref.invalidate(sportsProvider),
          builder: (sports) => Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              for (final (index, sport) in _sports.indexed)
                _SportCard(
                  key: ObjectKey(sport),
                  sport: sport,
                  name: sportName(sport, sports) ?? sport.code,
                  isMain: index == 0,
                  onLevel: (level) =>
                      setState(() => _sports[index] = sport.withLevel(level)),
                  onMakeMain: () => setState(
                    () => _sports
                      ..removeAt(index)
                      ..insert(0, sport),
                  ),
                  onRemove: () => setState(() => _sports.removeAt(index)),
                ),
              if (_checked && _sportMissing)
                Padding(
                  padding: const EdgeInsets.only(bottom: 8),
                  child: Semantics(
                    liveRegion: true,
                    child: Text(texts.profileSportNeeded, style: error),
                  ),
                ),
              if (_sports.length < Profile.maxSports)
                OutlinedButton.icon(
                  onPressed: () => _add(sports),
                  icon: const Icon(Icons.add),
                  label: Text(texts.profileAddSport),
                ),
            ],
          ),
        ),
        const SizedBox(height: 24),
        ActionButton(label: texts.save, onPressed: _save),
      ],
    );
  }
}

class _SportCard extends StatelessWidget {
  const _SportCard({
    required this.sport,
    required this.name,
    required this.isMain,
    required this.onLevel,
    required this.onMakeMain,
    required this.onRemove,
    super.key,
  });

  final ProfileSport sport;
  final String name;
  final bool isMain;
  final ValueChanged<Level> onLevel;
  final VoidCallback onMakeMain;
  final VoidCallback onRemove;

  @override
  Widget build(BuildContext context) {
    final texts = context.texts;
    final theme = Theme.of(context).textTheme;
    return Card.outlined(
      margin: const EdgeInsets.only(bottom: 8),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 8, 8, 16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(name, style: theme.titleMedium),
                      if (isMain)
                        Text(texts.homeMainSport, style: theme.bodySmall),
                    ],
                  ),
                ),
                if (!isMain)
                  IconButton(
                    tooltip: texts.profileMakeMain(name),
                    onPressed: onMakeMain,
                    icon: const Icon(Icons.vertical_align_top),
                  ),
                IconButton(
                  tooltip: texts.profileRemoveSport(name),
                  onPressed: onRemove,
                  icon: const Icon(Icons.close),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: DropdownButtonFormField<Level>(
                initialValue: sport.level,
                isExpanded: true,
                decoration: InputDecoration(
                  labelText: texts.profileLevelOf(name),
                ),
                items: [
                  for (final level in Level.values)
                    DropdownMenuItem(
                      value: level,
                      child: Text(levelName(texts, level)),
                    ),
                ],
                onChanged: (level) => onLevel(level!),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
