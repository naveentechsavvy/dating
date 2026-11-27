import 'package:dating_app/features/explore/data/explore_models.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';

import '../support/fakes.dart';

void main() {
  late FakeSettingsRepository settings;
  late FakeExploreRepository explore;

  setUp(() {
    settings = FakeSettingsRepository();
    explore = FakeExploreRepository();
  });

  Future<void> open(WidgetTester tester) async {
    usePhoneScreen(tester);
    await tester.pumpWidget(
      testApp(
        auth: FakeAuthRepository(),
        profile: FakeProfileRepository(profileWith(completion: completeFlags, withData: true)),
        explore: explore,
        settings: settings,
        storedTokens: testTokens,
      ),
    );
    await tester.pumpAndSettle();
  }

  Future<void> openSettings(WidgetTester tester) async {
    await tester.tap(find.text('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Settings'));
    await tester.pumpAndSettle();
  }

  testWidgets('free accounts see how many like them, but not who', (tester) async {
    explore
      ..likes = [personCard('u1', 'Ravi'), personCard('u2', 'Sam')]
      ..likesLocked = true;
    await open(tester);

    await tester.tap(find.text('Likes'));
    await tester.pumpAndSettle();

    expect(find.text('2 people like you'), findsOneWidget);
    expect(find.text('Ravi, 29'), findsNothing);
    await tester.tap(find.text('About Premium'));
    await tester.pumpAndSettle();
    expect(find.text('Premium · 1 month'), findsOneWidget);
    // No fake purchase button.
    expect(find.text('Buying Premium in the app is not available in this version.'), findsOneWidget);
  });

  testWidgets('privacy switches are saved', (tester) async {
    await open(tester);
    await openSettings(tester);
    await tester.tap(find.text('Privacy'));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Show me in Discover'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Show my age'));
    await tester.pumpAndSettle();

    expect(settings.calls, ['privacy:MATCHES_ONLY:true:true', 'privacy:MATCHES_ONLY:false:true']);
  });

  testWidgets('a person can be reported and blocked from their profile', (tester) async {
    final ravi = personCard('u1', 'Ravi');
    explore
      ..picks = [ravi]
      ..people['u1'] = PersonView(profile: ravi, likedYou: false);
    await open(tester);
    // Open Ravi's profile through the router, as a link from Likes or Matches would.
    final element = tester.element(find.text('Discover').first);
    GoRouterHelper(element).push('/people/u1');
    await tester.pumpAndSettle();

    await tester.tap(find.byTooltip('More options'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Report Ravi'));
    await tester.pumpAndSettle();
    expect(find.text('Send report'), findsOneWidget);
    final send = tester.widget<FilledButton>(find.widgetWithText(FilledButton, 'Send report'));
    expect(send.onPressed, isNull); // a reason is required

    await tester.tap(find.text('Harassment or threats'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Send report'));
    await tester.pumpAndSettle();

    expect(settings.calls, ['report:u1:HARASSMENT:true']);
    expect(find.text('Thanks. Our moderators will review your report.'), findsOneWidget);
  });

  testWidgets('deleting the account needs the password and signs out', (tester) async {
    await open(tester);
    await openSettings(tester);
    await tester.scrollUntilVisible(find.text('Delete account'), 200);
    await tester.ensureVisible(find.text('Delete account'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Delete account'));
    await tester.pumpAndSettle();

    final delete = tester.widget<FilledButton>(find.widgetWithText(FilledButton, 'Delete forever'));
    expect(delete.onPressed, isNull);

    await tester.enterText(find.byType(TextField), 'wrong-password');
    await tester.pumpAndSettle();
    await tester.tap(find.text('Delete forever'));
    await tester.pumpAndSettle();
    expect(find.text('The password is incorrect.'), findsOneWidget);
    expect(settings.calls, isEmpty);

    await tester.tap(find.text('Delete account'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), 'correct-horse-42');
    await tester.pumpAndSettle();
    await tester.tap(find.text('Delete forever'));
    await tester.pumpAndSettle();

    expect(settings.calls, ['delete']);
    expect(find.text('Create account'), findsOneWidget);
  });

  testWidgets('verification explains it is a manual check', (tester) async {
    await open(tester);
    await openSettings(tester);
    await tester.tap(find.text('Get verified'));
    await tester.pumpAndSettle();

    expect(find.textContaining('not automated liveness detection'), findsOneWidget);
    expect(find.text('Take a selfie'), findsOneWidget);
  });
}
