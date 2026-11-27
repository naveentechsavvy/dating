import 'package:dating_app/features/explore/data/explore_models.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fakes.dart';

void main() {
  Future<FakeExploreRepository> openApp(WidgetTester tester, FakeExploreRepository explore) async {
    usePhoneScreen(tester);
    await tester.pumpWidget(
      testApp(
        auth: FakeAuthRepository(),
        profile: FakeProfileRepository(profileWith(completion: completeFlags, withData: true)),
        explore: explore,
        storedTokens: testTokens,
      ),
    );
    await tester.pumpAndSettle();
    return explore;
  }

  testWidgets("today's picks show compatibility, and a mutual like shows the match", (tester) async {
    final explore = FakeExploreRepository()
      ..picks = [personCard('u1', 'Ravi', score: 84), personCard('u2', 'Sam')]
      ..likedViewer.add('u1');
    await openApp(tester, explore);

    expect(find.text('Ravi, 29'), findsOneWidget);
    expect(find.text('84% compatible'), findsOneWidget);
    expect(find.text('• You both like Hiking'), findsOneWidget);
    expect(find.text('Chennai · Less than 5 km away'), findsOneWidget);

    await tester.tap(find.text('Like'));
    await tester.pumpAndSettle();

    expect(explore.swipes, ['like:u1']);
    expect(find.text("It's a match!"), findsOneWidget);
    await tester.tap(find.text('Keep browsing'));
    await tester.pumpAndSettle();
    expect(find.text('Sam, 29'), findsOneWidget);

    await tester.tap(find.text('Pass'));
    await tester.pumpAndSettle();
    expect(explore.swipes, ['like:u1', 'pass:u2']);
    expect(find.text("It's a match!"), findsNothing);
    expect(find.textContaining("You've seen all of today's picks"), findsOneWidget);
  });

  testWidgets('explore tab has its own feed and an honest empty state', (tester) async {
    await openApp(tester, FakeExploreRepository()..explore = [personCard('u3', 'Dev')]);

    await tester.tap(find.text('Explore'));
    await tester.pumpAndSettle();
    expect(find.text('Dev, 29'), findsOneWidget);

    await tester.tap(find.text('Pass'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Widening your age range or distance'), findsOneWidget);
  });

  testWidgets('likes tab opens the profile, and liking back makes a match', (tester) async {
    final ravi = personCard('u1', 'Ravi');
    final explore = FakeExploreRepository()
      ..likes = [ravi]
      ..likedViewer.add('u1');
    explore.people['u1'] = PersonView(profile: ravi, likedYou: true);
    await openApp(tester, explore);

    await tester.tap(find.text('Likes'));
    await tester.pumpAndSettle();
    expect(find.text('80% compatible'), findsOneWidget);

    await tester.tap(find.text('Ravi, 29'));
    await tester.pumpAndSettle();
    expect(find.text('Ravi likes you'), findsOneWidget);

    await tester.tap(find.text('Like'));
    await tester.pumpAndSettle();
    expect(explore.swipes, ['like:u1']);
    expect(find.text("It's a match!"), findsOneWidget);
  });

  testWidgets('matches can be opened and unmatched after confirming', (tester) async {
    final ravi = personCard('u1', 'Ravi');
    final explore = FakeExploreRepository()
      ..matchList = [MatchItem(matchId: 'm1', matchedAt: DateTime(2026, 11, 20), profile: ravi)];
    explore.people['u1'] = PersonView(profile: ravi, likedYou: true, matchId: 'm1');
    await openApp(tester, explore);

    await tester.tap(find.text('Matches'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Ravi, 29'));
    await tester.pumpAndSettle();
    // Tapping a match opens the chat; the name in its header opens the profile.
    await tester.tap(find.widgetWithText(InkWell, 'Ravi'));
    await tester.pumpAndSettle();

    expect(find.text("You've matched"), findsOneWidget);
    expect(find.text('Send a message'), findsOneWidget);
    // Matched people can't be liked or passed again.
    expect(find.widgetWithText(FilledButton, 'Like'), findsNothing);

    await tester.tap(find.byType(PopupMenuButton<String>));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Unmatch'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(explore.unmatched, isEmpty);

    await tester.tap(find.byType(PopupMenuButton<String>));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Unmatch'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Unmatch'));
    await tester.pumpAndSettle();

    expect(explore.unmatched, ['m1']);
    expect(find.textContaining('No matches yet'), findsOneWidget);
  });
}
