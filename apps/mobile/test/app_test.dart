import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:lifepilot/core/session/keycloak.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fake_services.dart';

/// What a user can do, screen by screen. Numbers refer to the criteria in the M2 spec.
void main() {
  late FakeServices services;

  setUp(() => services = FakeServices());

  Future<void> tap(WidgetTester tester, String text) async {
    final target = find.text(text).hitTestable();
    await tester.tap(target.last);
    await settle(tester);
  }

  Future<void> tapRow(WidgetTester tester, String title) async {
    await tester.tap(find.widgetWithText(ListTile, title).hitTestable());
    await settle(tester);
  }

  Future<void> signUp(WidgetTester tester) async {
    await services.open(tester);
    await tap(tester, 'Create account');
    await tap(tester, 'I am 18 or over');
    await tap(tester, 'Agree and continue');
  }

  testWidgets('2: the notice comes before the sign-up page', (tester) async {
    await services.open(tester);
    await tap(tester, 'Create account');
    expect(find.text('How we use your account data.'), findsOneWidget);

    await tap(tester, 'Agree and continue');
    expect(find.textContaining('You need to be 18'), findsOneWidget);
    expect(services.pages, isEmpty);

    await tap(tester, 'I am 18 or over');
    await tap(tester, 'Agree and continue');
    expect(services.pages, [SignInPage.signUp]);
    expect(services.registration, {
      'adultConfirmed': true,
      'noticeVersion': 'account-1',
      'language': 'en',
    });
  });

  testWidgets('2: signing in without an account shows the notice', (
    tester,
  ) async {
    await services.open(tester);
    await tap(tester, 'Sign in');
    expect(find.text('How we use your account data.'), findsOneWidget);
    expect(services.registration, isNull);

    await tap(tester, 'I am 18 or over');
    await tap(tester, 'Agree and continue');
    expect(services.registration, isNotNull);
    expect(find.text('Your profile'), findsOneWidget);
  });

  testWidgets('2: a changed account notice needs a new decision', (
    tester,
  ) async {
    services
      ..signedInBefore()
      ..accountNoticeChanged = true;
    await services.open(tester);
    expect(find.textContaining("We've changed how we use"), findsOneWidget);
    expect(find.text('I am 18 or over'), findsNothing);

    await tap(tester, 'Agree and continue');
    expect(find.text('Hello'), findsOneWidget);
  });

  testWidgets('a closed sign-up page explains how to continue', (tester) async {
    services.userClosesPage = true;
    await signUp(tester);
    expect(find.textContaining('Not finished yet?'), findsOneWidget);

    services
      ..userClosesPage = false
      ..registered = true;
    await tap(tester, 'Sign in');
    expect(find.text('Hello'), findsOneWidget);
  });

  testWidgets('8: skipping the profile stores nothing and works', (
    tester,
  ) async {
    await signUp(tester);
    await tap(tester, 'Skip for now');

    expect(find.text('Hello'), findsOneWidget);
    expect(find.text('Normal User'), findsOneWidget);
    expect(services.profileConsent, isFalse);
    expect(services.profile, isNull);
    expect(services.requests.where((call) => call.startsWith('PUT')), isEmpty);

    await tap(tester, 'You');
    expect(find.text('Not set'), findsOneWidget);
  });

  testWidgets('9, 10: one account switches to Player and back', (tester) async {
    await signUp(tester);
    await tap(tester, 'Agree and continue');
    await tester.enterText(find.byType(TextField).first, ' Asha ');
    await tap(tester, 'Save');
    expect(services.profile, {
      'name': 'Asha',
      'mode': 'normal',
      'sports': <Object>[],
    });
    expect(find.text('Hello, Asha'), findsOneWidget);

    await tap(tester, 'You');
    await tap(tester, 'Player');
    await tap(tester, 'Save');
    expect(find.text('Add at least one sport to use Player.'), findsOneWidget);
    expect(services.profile!['mode'], 'normal');

    await tester.showKeyboard(find.byType(TextField).first);
    await tap(tester, 'Add a sport');
    await tap(tester, 'Badminton');
    expect(tester.testTextInput.isVisible, isFalse);
    await tap(tester, 'Add a sport');
    expect(find.widgetWithText(ListTile, 'Badminton'), findsNothing);
    await tap(tester, 'Other');
    await tester.enterText(
      find.widgetWithText(TextField, 'Name of the sport'),
      'Mallakhamb',
    );
    await tester.pump();
    await tap(tester, 'Add');
    await tester.tap(find.byTooltip('Make Mallakhamb your main sport'));
    await settle(tester);
    await tap(tester, 'Save');
    final sports = [
      {'code': 'other', 'otherName': 'Mallakhamb', 'level': 'recreational'},
      {'code': 'badminton', 'otherName': null, 'level': 'recreational'},
    ];
    expect(services.profile, {
      'name': 'Asha',
      'mode': 'player',
      'sports': sports,
    });

    await tap(tester, 'Normal User');
    expect(services.profile!['mode'], 'normal');
    expect(services.profile!['sports'], sports);

    // The sports are still there, so switching again asks for nothing.
    await tap(tester, 'Player');
    expect(services.profile!['mode'], 'player');
    await tap(tester, 'Home');
    expect(find.text('Mallakhamb'), findsOneWidget);
  });

  testWidgets('Player without consent asks for consent first', (tester) async {
    services.signedInBefore();
    await services.open(tester);
    await tap(tester, 'You');
    await tap(tester, 'Player');
    expect(find.text('How we use your profile data.'), findsOneWidget);
    expect(services.profileConsent, isFalse);
  });

  testWidgets('12: withdrawing consent erases the profile', (tester) async {
    services.signedInBefore(withProfile: true);
    await services.open(tester);
    expect(find.text('Player'), findsOneWidget);
    await tap(tester, 'You');
    await tapRow(tester, 'Privacy and data');
    await tapRow(tester, 'Profile');
    await tap(tester, 'Withdraw');
    expect(services.profileConsent, isTrue, reason: 'not confirmed yet');
    await tap(tester, 'Withdraw');

    expect(services.profileConsent, isFalse);
    expect(find.text('Not allowed'), findsOneWidget);

    // Until the old data is gone, core refuses a new permission.
    services.erasing = true;
    await tap(tester, 'Allow');
    expect(find.textContaining("can't do this right now"), findsOneWidget);

    await tester.pageBack();
    await settle(tester);
    await tester.pageBack();
    await settle(tester);
    await tap(tester, 'Home');
    expect(find.text('Normal User'), findsOneWidget);
    expect(find.text('Hello'), findsOneWidget);
  });

  testWidgets('13: the download asks for a recent sign-in', (tester) async {
    services
      ..signedInBefore(withProfile: true)
      ..recentSignIn = false;
    await services.open(tester);
    await tap(tester, 'You');
    await tapRow(tester, 'Privacy and data');
    await tap(tester, 'Download');
    expect(find.text("Confirm it's you"), findsOneWidget);
    expect(services.saved, isEmpty);

    await tap(tester, 'Sign in');
    expect(services.pages, [SignInPage.signIn]);
    final file = jsonDecode(utf8.decode(services.saved.single)) as Map;
    expect((file['data'] as Map)['profile'], services.profile);
    expect(find.text('File saved'), findsOneWidget);
  });

  testWidgets('a download never runs for a different person', (tester) async {
    services
      ..signedInBefore(withProfile: true)
      ..recentSignIn = false;
    await services.open(tester);
    await tap(tester, 'You');
    await tapRow(tester, 'Privacy and data');
    await tap(tester, 'Download');
    services.person = 'ravi';
    await tap(tester, 'Sign in');

    expect(services.saved, isEmpty);
    expect(find.textContaining('That was a different account'), findsOneWidget);
  });

  testWidgets('14: deletion explains, asks and clears the device', (
    tester,
  ) async {
    services
      ..signedInBefore(withProfile: true)
      ..recentSignIn = false;
    await services.open(tester);
    await tap(tester, 'You');
    await tapRow(tester, 'Privacy and data');
    await tap(tester, 'Delete account');
    expect(find.text('Erased from the app'), findsOneWidget);
    expect(find.textContaining('until January 1, 2028'), findsOneWidget);
    expect(find.text('• Sign-in history'), findsOneWidget);

    await tap(tester, 'Delete my account');
    expect(find.text("Confirm it's you"), findsNothing);
    await tap(tester, "I understand that this can't be undone");
    await tap(tester, 'Delete my account');
    await tap(tester, 'Cancel');
    expect(services.deleted, isFalse);

    await tap(tester, 'Delete my account');
    await tap(tester, 'Sign in');
    expect(services.deleted, isTrue);
    expect(services.store.value, isNull);
    expect(find.textContaining('Your account is deleted'), findsOneWidget);
  });

  testWidgets('5: an ended session keeps the screen and what was typed', (
    tester,
  ) async {
    services.signedInBefore(withProfile: true);
    await services.open(tester);
    await tap(tester, 'You');
    await tapRow(tester, 'Profile');
    await tester.enterText(find.byType(TextField).first, 'New name');
    services
      ..sessionRevoked = true
      ..refusedAccess.addAll(services.currentAccess);
    await tap(tester, 'Save');
    expect(find.text('Please sign in again'), findsOneWidget);

    await tap(tester, 'Sign in');
    expect(find.text('Please sign in again'), findsNothing);
    expect(find.text('New name'), findsOneWidget);
    await tap(tester, 'Save');
    expect(services.profile!['name'], 'New name');
  });

  testWidgets('3: reopening the app keeps the user signed in', (tester) async {
    services.registered = true;
    await services.open(tester);
    await tap(tester, 'Sign in');
    expect(find.text('Hello'), findsOneWidget);

    await services.open(tester);
    expect(find.text('Hello'), findsOneWidget);
    expect(services.pages, hasLength(1));
  });

  testWidgets('6: signing out goes back to the start', (tester) async {
    services.signedInBefore();
    await services.open(tester);
    await tap(tester, 'You');
    await tap(tester, 'Sign out');
    await tap(tester, 'Sign out');
    expect(find.text('Create account'), findsOneWidget);
    expect(services.store.value, isNull);
  });

  testWidgets('18: a changed password or email is confirmed', (tester) async {
    services.signedInBefore();
    await services.open(tester);
    await tap(tester, 'You');
    await tapRow(tester, 'Sign-in details');
    expect(find.text('asha@example.test'), findsOneWidget);

    await tap(tester, 'Change password');
    expect(find.text('Password changed'), findsOneWidget);
    services.email = 'new@example.test';
    await tap(tester, 'Change email');
    expect(services.pages, [SignInPage.changePassword, SignInPage.changeEmail]);
    expect(find.text('new@example.test'), findsOneWidget);

    services.changeDone = false;
    await tap(tester, 'Change email');
    expect(find.textContaining('The page was closed'), findsOneWidget);
  });

  testWidgets('18: an email confirmed in another browser tab shows at once', (
    tester,
  ) async {
    services.signedInBefore();
    await services.open(tester);
    await tap(tester, 'You');
    await tapRow(tester, 'Sign-in details');

    services
      ..userClosesPage = true
      ..email = 'new@example.test';
    await tap(tester, 'Change email');

    expect(find.text('new@example.test'), findsOneWidget);
    expect(find.text('Email changed'), findsOneWidget);
  });

  testWidgets('activity is shown in plain words and in pages', (tester) async {
    services.signedInBefore();
    await services.open(tester);
    await tap(tester, 'You');
    await tapRow(tester, 'Privacy and data');
    await tapRow(tester, 'Account activity');
    expect(find.text('Data download'), findsOneWidget);
    expect(find.textContaining('Refused'), findsOneWidget);

    await tap(tester, 'Show more');
    expect(find.text('Account created'), findsOneWidget);
    expect(find.text('Show more'), findsNothing);
  });

  testWidgets('15: starting offline offers a way forward', (tester) async {
    services
      ..signedInBefore()
      ..coreDown = true;
    await services.open(tester);
    expect(find.textContaining("Can't reach LifePilot"), findsOneWidget);
    expect(find.text('Sign out'), findsOneWidget);

    services.coreDown = false;
    await tap(tester, 'Try again');
    expect(find.text('Hello'), findsOneWidget);
  });
}
