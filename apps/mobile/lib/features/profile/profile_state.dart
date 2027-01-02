import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api/lifepilot_api.dart';
import '../../core/api/models.dart';
import '../account/account.dart';

final sportsProvider = FutureProvider<List<Sport>>(
  (ref) => ref.watch(apiProvider).sports(),
);

final profileProvider = AsyncNotifierProvider<ProfileState, Profile?>(
  ProfileState.new,
);

/// The profile. Null without consent: the app then works as Normal User (ADR 0015).
class ProfileState extends AsyncNotifier<Profile?> {
  @override
  Future<Profile?> build() async {
    final api = ref.watch(apiProvider);
    final consents = await ref.watch(consentsProvider.future);
    if (!(consents?.of(profilePurpose)?.active ?? false)) return null;
    return api.profile();
  }

  Future<void> save(Profile profile) async {
    state = AsyncData(await ref.read(apiProvider).saveProfile(profile));
  }
}

/// How to show a sport from a profile. Null while the list is loading.
String? sportName(ProfileSport sport, List<Sport>? sports) =>
    sport.otherName ??
    sports?.where((entry) => entry.code == sport.code).firstOrNull?.name;
