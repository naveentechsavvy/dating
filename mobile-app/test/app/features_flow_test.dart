import 'package:dating_app/features/explore/data/explore_models.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:dating_app/features/explore/presentation/profile_card_view.dart';

import '../support/fakes.dart';

/// Phase 9: swiping, Super Likes, likes with a comment, undo, prompts, profile tips, activity, the
/// "may be hurtful" check, sharing a date plan, and hiding from contacts.
void main() {
  late FakeExploreRepository explore;
  late FakeProfileRepository profile;
  late FakeSettingsRepository settings;
  late FakeChatRepository chat;

  setUp(() {
    explore = FakeExploreRepository();
    profile = FakeProfileRepository(profileWith(completion: completeFlags, withData: true));
    settings = FakeSettingsRepository();
    chat = FakeChatRepository();
    sharedTexts.clear();
  });

  Future<void> open(WidgetTester tester) async {
    usePhoneScreen(tester);
    await tester.pumpWidget(
      testApp(
        auth: FakeAuthRepository(),
        profile: profile,
        explore: explore,
        settings: settings,
        chat: chat,
        storedTokens: testTokens,
      ),
    );
    await tester.pumpAndSettle();
  }

  /// A card with a prompt answer, an activity label and (optionally) how they liked me.
  ProfileCard richCard(String id, String name, {Map<String, Object?>? like}) => ProfileCard.fromJson({
    'userId': id,
    'displayName': name,
    'age': 29,
    'photos': [
      {'id': 'ph-$id', 'position': 0, 'primary': true, 'url': '/api/v1/photos/ph-$id'},
    ],
    'interests': <Object>[],
    'compatibility': {'score': 70, 'reasons': <String>[]},
    'prompts': [
      {'promptId': 1, 'prompt': 'My perfect Sunday is…', 'answer': 'Filter coffee and a long walk'},
    ],
    'activity': 'Active today',
    'like': like,
  });

  group('Discover', () {
    testWidgets('dragging the card right likes, and left passes', (tester) async {
      explore.picks = [personCard('u1', 'Ravi'), personCard('u2', 'Sam')];
      await open(tester);

      await tester.drag(find.text('Ravi, 29'), const Offset(400, 0));
      await tester.pumpAndSettle();
      expect(explore.swipes, ['like:u1']);

      await tester.drag(find.text('Sam, 29'), const Offset(-400, 0));
      await tester.pumpAndSettle();
      expect(explore.swipes, ['like:u1', 'pass:u2']);
    });

    testWidgets('a short drag springs back without answering', (tester) async {
      explore.picks = [personCard('u1', 'Ravi')];
      await open(tester);

      await tester.drag(find.text('Ravi, 29'), const Offset(40, 0));
      await tester.pumpAndSettle();
      expect(explore.swipes, isEmpty);
      expect(find.text('Ravi, 29'), findsOneWidget);
    });

    testWidgets('Super Like sends a Super Like and shows how many are left', (tester) async {
      explore.picks = [personCard('u1', 'Ravi')];
      await open(tester);

      expect(find.text('Super Like · 1'), findsOneWidget);
      await tester.tap(find.text('Super Like · 1'));
      await tester.pumpAndSettle();
      expect(explore.swipes, ['like:u1']);
      expect(explore.swipeOptions['u1']!.superLike, isTrue);
    });

    testWidgets('a prompt can be liked with a comment', (tester) async {
      explore.picks = [richCard('u1', 'Ravi')];
      await open(tester);

      expect(find.text('Active today'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.byTooltip('Like this answer'),
        200,
        scrollable: find.descendant(of: find.byType(ProfileCardView), matching: find.byType(Scrollable)).first,
      );
      await tester.tap(find.byTooltip('Like this answer'));
      await tester.pumpAndSettle();
      expect(find.text('Replying to “My perfect Sunday is…”'), findsOneWidget);

      await tester.enterText(find.widgetWithText(TextField, 'Add a comment (optional)'), 'Same! Which café?');
      await tester.tap(find.text('Send like'));
      await tester.pumpAndSettle();

      final sent = explore.swipeOptions['u1']!;
      expect(explore.swipes, ['like:u1']);
      expect(sent.promptId, 1);
      expect(sent.comment, 'Same! Which café?');
    });

    testWidgets('a Super Like received shows on their card with its comment', (tester) async {
      explore.picks = [
        richCard('u1', 'Ravi', like: {'superLike': true, 'comment': 'Love your photos!'}),
      ];
      await open(tester);

      expect(find.text('Ravi Super Liked you'), findsOneWidget);
      expect(find.text('“Love your photos!”'), findsOneWidget);
    });

    testWidgets('Undo explains Premium on a free account', (tester) async {
      explore.picks = [personCard('u1', 'Ravi')];
      await open(tester);

      await tester.tap(find.text('Undo'));
      await tester.pumpAndSettle();
      expect(find.text('Undo is a Premium feature'), findsOneWidget);
      await tester.tap(find.text('Not now'));
      await tester.pumpAndSettle();
      expect(explore.swipes, isEmpty);
    });

    testWidgets('Undo brings back the last pass on Premium', (tester) async {
      explore
        ..picks = [personCard('u1', 'Ravi'), personCard('u2', 'Sam')]
        ..perksValue = const Perks(superLikesLeft: 5, superLikesPerDay: 5, canUndo: true, canBoost: true);
      await open(tester);

      await tester.tap(find.text('Pass'));
      await tester.pumpAndSettle();
      expect(find.text('Sam, 29'), findsOneWidget);

      await tester.tap(find.text('Undo'));
      await tester.pumpAndSettle();
      expect(find.text('Ravi, 29'), findsOneWidget);
      expect(explore.swipes, isEmpty);
    });
  });

  group('Profile', () {
    testWidgets('tips point to what is missing, and prompts can be answered', (tester) async {
      await open(tester);
      await tester.tap(find.text('Profile'));
      await tester.pumpAndSettle();

      expect(find.text('Make your profile stand out'), findsOneWidget);
      expect(find.textContaining('Add 2 more photos'), findsOneWidget);
      await tester.tap(find.text('Answer a prompt so people have something to reply to.'));
      await tester.pumpAndSettle();

      await tester.tap(find.text('Add a prompt'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('I geek out on…'));
      await tester.pumpAndSettle();
      await tester.enterText(find.widgetWithText(TextField, 'Your answer'), 'Old maps');
      await tester.pump();
      await tester.tap(find.text('Save'));
      await tester.pumpAndSettle();

      expect(profile.savedPrompts, [(promptId: 2, answer: 'Old maps')]);
      await tester.scrollUntilVisible(find.text('Old maps'), 200, scrollable: find.byType(Scrollable).first);
      expect(find.text('Old maps'), findsOneWidget);
      expect(find.text('Answer a prompt so people have something to reply to.'), findsNothing);
    });
  });

  group('Chat', () {
    setUp(() {
      explore.matchList = [
        MatchItem(matchId: 'm1', matchedAt: DateTime(2026, 11, 20), profile: personCard('u1', 'Ravi')),
      ];
      chat.messages = [chatMessage('a', 'u1', 'Hi there', minutesAgo: 5)];
    });

    Future<void> openChat(WidgetTester tester) async {
      await open(tester);
      await tester.tap(find.text('Matches'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Ravi, 29'));
      await tester.pumpAndSettle();
    }

    testWidgets('a hurtful message asks first, and can be edited or sent anyway', (tester) async {
      await openChat(tester);

      await tester.enterText(find.byType(TextField), 'you idiot');
      await tester.pump();
      await tester.tap(find.byTooltip('Send'));
      await tester.pumpAndSettle();
      expect(find.text('Are you sure?'), findsOneWidget);
      expect(chat.sent, isEmpty);

      await tester.tap(find.text('Edit message'));
      await tester.pumpAndSettle();
      expect(find.widgetWithText(TextField, 'you idiot'), findsOneWidget);

      await tester.tap(find.byTooltip('Send'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Send anyway'));
      await tester.pumpAndSettle();
      expect(chat.sent, ['TEXT!:you idiot']);
    });

    testWidgets('a date plan is shared through the phone, not with the match', (tester) async {
      await openChat(tester);

      await tester.tap(find.byTooltip('More options'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Share my date plan'));
      await tester.pumpAndSettle();

      final share = find.widgetWithText(FilledButton, 'Share');
      expect(tester.widget<FilledButton>(share).onPressed, isNull); // needs a time and a place
      await tester.tap(find.text('Choose date and time'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('OK'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('OK'));
      await tester.pumpAndSettle();
      await tester.enterText(find.widgetWithText(TextField, 'Where'), 'Corner Café, Adyar');
      await tester.pump();
      await tester.tap(share);
      await tester.pumpAndSettle();

      expect(sharedTexts, hasLength(1));
      expect(sharedTexts.single, contains('Who: Ravi, 29 (Chennai)'));
      expect(sharedTexts.single, contains('Where: Corner Café, Adyar'));
      expect(chat.sent, isEmpty);
    });
  });

  group('Privacy', () {
    testWidgets('hiding from contacts sends the numbers and can be turned off', (tester) async {
      await open(tester);
      await tester.tap(find.text('Profile'));
      await tester.pumpAndSettle();
      await tester.tap(find.byTooltip('Settings'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Privacy'));
      await tester.pumpAndSettle();

      expect(find.text("Show when I'm active"), findsOneWidget);
      await tester.scrollUntilVisible(find.text('Hide me from my contacts'), 200);
      await tester.tap(find.text('Hide me from my contacts'));
      await tester.pumpAndSettle();
      expect(settings.calls, ['hideFrom:+91 98765 43210,044 2345 6789']);
      expect(find.text("You're hidden from 2 contacts."), findsOneWidget);

      await tester.tap(find.text('Hide me from my contacts'));
      await tester.pumpAndSettle();
      expect(settings.calls.last, 'stopHiding');
    });
  });
}
