import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api/models.dart';
import '../../core/ui/widgets.dart';
import '../account/account.dart';
import '../profile/profile_form.dart';
import '../profile/profile_state.dart';

/// Shows what is set up. Later modules add their summaries here. Never shows sample data.
class HomeScreen extends ConsumerWidget {
  const HomeScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return ScreenPage(
      title: context.texts.appName,
      children: [
        AsyncContent(
          value: ref.watch(profileProvider),
          onRetry: () => ref
            ..invalidate(consentsProvider)
            ..invalidate(profileProvider),
          builder: (profile) => _Home(profile: profile ?? const Profile()),
        ),
      ],
    );
  }
}

class _Home extends ConsumerWidget {
  const _Home({required this.profile});

  final Profile profile;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    final theme = Theme.of(context).textTheme;
    final player = profile.mode == Mode.player;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Semantics(
          header: true,
          child: Text(
            profile.name == null
                ? texts.homeGreeting
                : texts.homeGreetingName(profile.name!),
            style: theme.headlineMedium,
          ),
        ),
        const SizedBox(height: 16),
        Text(modeName(texts, profile.mode), style: theme.titleMedium),
        Text(player ? texts.homePlayerText : texts.homeNormalText),
        const SizedBox(height: 24),
        if (profile.isEmpty) ...[
          _HomeCard(
            title: texts.homeSetUpTitle,
            children: [
              Text(texts.homeSetUpText),
              const SizedBox(height: 16),
              FilledButton(
                onPressed: () => context.push('/you/profile'),
                child: Text(texts.homeSetUpButton),
              ),
            ],
          ),
          const SizedBox(height: 16),
        ],
        if (player) ...[
          _HomeCard(
            title: texts.homeYourSports,
            children: [
              for (final (index, sport) in profile.sports.indexed)
                _SportLine(sport: sport, isMain: index == 0),
            ],
          ),
          const SizedBox(height: 16),
        ],
        _HomeCard(
          title: texts.homeLaterTitle,
          children: [Text(texts.homeLaterText)],
        ),
      ],
    );
  }
}

class _SportLine extends ConsumerWidget {
  const _SportLine({required this.sport, required this.isMain});

  final ProfileSport sport;
  final bool isMain;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final texts = context.texts;
    final name = sportName(sport, ref.watch(sportsProvider).value);
    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: MergeSemantics(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              name ?? sport.code,
              style: Theme.of(context).textTheme.bodyLarge,
            ),
            Text(
              [
                if (isMain) texts.homeMainSport,
                levelName(texts, sport.level),
              ].join(' · '),
            ),
          ],
        ),
      ),
    );
  }
}

class _HomeCard extends StatelessWidget {
  const _HomeCard({required this.title, required this.children});

  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Card.outlined(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Semantics(
              header: true,
              child: Text(
                title,
                style: Theme.of(context).textTheme.titleMedium,
              ),
            ),
            const SizedBox(height: 4),
            ...children,
          ],
        ),
      ),
    );
  }
}
