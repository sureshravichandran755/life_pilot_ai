import 'package:flutter/widgets.dart';
import 'package:intl/intl.dart';

import '../../core/api/models.dart';
import '../../core/ui/widgets.dart';
import '../../l10n/app_texts.dart';

String dataName(AppTexts texts, String name) => switch (name) {
  'account' => texts.dataAccount,
  'activity' => texts.dataActivity,
  'consents' => texts.dataConsents,
  'profile' => texts.dataProfile,
  'sign-in-history' => texts.dataSignIns,
  _ => name,
};

String activityName(AppTexts texts, ActivityEntry entry) {
  final purpose = dataName(texts, entry.detail ?? '');
  return switch (entry.action) {
    'account.registered' => texts.actionRegistered,
    'consent.granted' => texts.actionConsentGranted(purpose),
    'consent.withdrawn' => texts.actionConsentWithdrawn(purpose),
    'consent.required' => texts.actionConsentRequired(purpose),
    'purpose.erased' => texts.actionPurposeErased(purpose),
    'profile.saved' => texts.actionProfileSaved,
    'data.exported' => texts.actionExported,
    'deletion.requested' => texts.actionDeletion,
    _ => texts.actionOther,
  };
}

String showDate(BuildContext context, DateTime time) =>
    DateFormat.yMMMMd(context.texts.localeName).format(time.toLocal());

String showTime(BuildContext context, DateTime time) =>
    DateFormat.yMMMd(context.texts.localeName).add_jm().format(time.toLocal());
