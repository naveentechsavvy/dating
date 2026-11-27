import 'package:dating_app/features/explore/data/explore_models.dart';
import 'package:dating_app/features/notifications/notifications.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fakes.dart';

void main() {
  late FakeExploreRepository explore;
  late FakeChatRepository chat;
  late FakeRealtime realtime;
  late FakeVoiceRecorder recorder;
  late FakeNotificationRepository notifications;

  setUp(() {
    explore = FakeExploreRepository()
      ..matchList = [
        MatchItem(
          matchId: 'm1',
          matchedAt: DateTime(2026, 11, 20),
          profile: personCard('u1', 'Ravi'),
          lastMessageType: 'TEXT',
          lastMessagePreview: 'Coffee this weekend?',
          unreadCount: 2,
        ),
      ];
    chat = FakeChatRepository();
    realtime = FakeRealtime();
    recorder = FakeVoiceRecorder();
    notifications = FakeNotificationRepository();
  });

  Future<void> openChat(WidgetTester tester) async {
    usePhoneScreen(tester);
    await tester.pumpWidget(
      testApp(
        auth: FakeAuthRepository(),
        profile: FakeProfileRepository(profileWith(completion: completeFlags, withData: true)),
        explore: explore,
        chat: chat,
        realtime: realtime,
        recorder: recorder,
        notifications: notifications,
        storedTokens: testTokens,
      ),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Matches'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Ravi, 29'));
    await tester.pumpAndSettle();
  }

  testWidgets('match list shows the last message and unread count', (tester) async {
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
    await tester.tap(find.text('Matches'));
    await tester.pumpAndSettle();

    expect(find.text('Coffee this weekend?'), findsOneWidget);
    expect(find.text('2'), findsOneWidget);
  });

  testWidgets('conversation shows history, sends, and marks messages read', (tester) async {
    chat.messages = [chatMessage('a', 'u1', 'Coffee this weekend?', minutesAgo: 5)];
    await openChat(tester);

    expect(find.text('Coffee this weekend?'), findsOneWidget);
    expect(chat.markReadCalls, greaterThan(0));

    await tester.enterText(find.byType(TextField), 'Yes! Saturday?');
    await tester.pump();
    await tester.tap(find.byTooltip('Send'));
    await tester.pumpAndSettle();

    expect(chat.sent, ['TEXT:Yes! Saturday?']);
    expect(find.text('Yes! Saturday?'), findsOneWidget);
  });

  testWidgets('a failed send can be retried without creating a duplicate', (tester) async {
    chat.messages = [chatMessage('a', 'u1', 'Hi', minutesAgo: 5)];
    chat.failNextSends = 1;
    await openChat(tester);

    await tester.enterText(find.byType(TextField), 'Are you free?');
    await tester.pump();
    await tester.tap(find.byTooltip('Send'));
    await tester.pumpAndSettle();
    expect(find.text('Not sent · tap to retry'), findsOneWidget);

    await tester.tap(find.text('Are you free?'));
    await tester.pumpAndSettle();

    expect(chat.sent, ['TEXT:Are you free?']);
    expect(find.text('Not sent · tap to retry'), findsNothing);
    expect(find.text('Are you free?'), findsOneWidget);
  });

  testWidgets('an empty conversation suggests icebreakers', (tester) async {
    await openChat(tester);

    expect(find.text('Say hello to Ravi'), findsOneWidget);
    await tester.tap(find.text('What does your perfect Sunday look like?'));
    await tester.pumpAndSettle();

    expect(chat.sent, ['ICEBREAKER:What does your perfect Sunday look like?']);
    expect(find.text('Icebreaker'), findsOneWidget);
  });

  testWidgets('messages arriving live appear immediately', (tester) async {
    chat.messages = [chatMessage('a', 'me', 'Hello!', minutesAgo: 5)];
    await openChat(tester);

    realtime.push('MESSAGE', {
      'id': 'live-1',
      'matchId': 'm1',
      'senderId': 'u1',
      'type': 'TEXT',
      'body': 'Hey, how are you?',
      'createdAt': DateTime.now().toUtc().toIso8601String(),
    });
    await tester.pumpAndSettle();

    expect(find.text('Hey, how are you?'), findsOneWidget);
  });

  testWidgets('voice messages are recorded and sent', (tester) async {
    chat.messages = [chatMessage('a', 'u1', 'Hi', minutesAgo: 5)];
    await openChat(tester);

    await tester.tap(find.byTooltip('Record voice message'));
    await tester.pump();
    expect(recorder.recording, isTrue);
    expect(find.textContaining('Recording'), findsOneWidget);

    await tester.tap(find.byTooltip('Send voice message'));
    await tester.pumpAndSettle();

    expect(chat.sent, ['VOICE:/tmp/voice.m4a:4200']);
  });

  testWidgets('without microphone permission nothing is recorded', (tester) async {
    recorder.permission = false;
    chat.messages = [chatMessage('a', 'u1', 'Hi', minutesAgo: 5)];
    await openChat(tester);

    await tester.tap(find.byTooltip('Record voice message'));
    await tester.pump();

    expect(find.text('Allow microphone access to record voice messages.'), findsOneWidget);
    expect(find.textContaining('Recording'), findsNothing);
  });

  testWidgets('the bell shows unread notifications, which can be marked read', (tester) async {
    notifications.items = [
      AppNotification(
        id: 'n1',
        type: 'NEW_LIKE',
        title: 'Someone likes you',
        body: 'Open the app to see who.',
        read: false,
        createdAt: DateTime(2026, 11, 22),
      ),
    ];
    usePhoneScreen(tester);
    await tester.pumpWidget(
      testApp(
        auth: FakeAuthRepository(),
        profile: FakeProfileRepository(profileWith(completion: completeFlags, withData: true)),
        notifications: notifications,
        storedTokens: testTokens,
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('1'), findsOneWidget);
    await tester.tap(find.byTooltip('Notifications'));
    await tester.pumpAndSettle();
    expect(find.text('Someone likes you'), findsOneWidget);

    await tester.tap(find.text('Mark all read'));
    await tester.pumpAndSettle();
    expect(notifications.allReadCalls, 1);
  });

  testWidgets('shows "typing…" while the other person types, and hides it when their message arrives', (tester) async {
    chat.messages = [chatMessage('a', 'me', 'Hello!', minutesAgo: 5)];
    await openChat(tester);
    expect(find.text('typing…'), findsNothing);

    realtime.push('TYPING', {'matchId': 'm1', 'userId': 'u1'});
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.text('typing…'), findsOneWidget);

    realtime.push('MESSAGE', {
      'id': 'live-1',
      'matchId': 'm1',
      'senderId': 'u1',
      'type': 'TEXT',
      'body': 'Hi there',
      'createdAt': DateTime.now().toUtc().toIso8601String(),
    });
    await tester.pumpAndSettle();
    expect(find.text('typing…'), findsNothing);

    // Without a message it disappears after a few seconds.
    realtime.push('TYPING', {'matchId': 'm1', 'userId': 'u1'});
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.text('typing…'), findsOneWidget);
    await tester.pump(const Duration(seconds: 7));
    expect(find.text('typing…'), findsNothing);
  });

  testWidgets('typing sends a signal, but not on every key press', (tester) async {
    chat.messages = [chatMessage('a', 'u1', 'Hi', minutesAgo: 5)];
    await openChat(tester);

    await tester.enterText(find.byType(TextField), 'H');
    await tester.enterText(find.byType(TextField), 'He');
    await tester.enterText(find.byType(TextField), 'Hey');
    await tester.pump();
    expect(chat.typingCalls, 1);
  });

  testWidgets('long-press a message to react; choose it again to remove it; double-tap for a heart', (tester) async {
    chat.messages = [chatMessage('a', 'u1', 'Coffee this weekend?', minutesAgo: 5)];
    await openChat(tester);

    await tester.longPress(find.text('Coffee this weekend?'));
    await tester.pumpAndSettle();
    expect(find.text('React to this message'), findsOneWidget);
    await tester.tap(find.text('😂'));
    await tester.pumpAndSettle();
    expect(chat.reactionCalls, ['a:😂']);
    expect(find.text('😂'), findsOneWidget);

    await tester.longPress(find.text('Coffee this weekend?'));
    await tester.pumpAndSettle();
    expect(find.text('Tap your reaction again to remove it'), findsOneWidget);
    await tester.tap(find.text('😂').last);
    await tester.pumpAndSettle();
    expect(chat.reactionCalls.last, 'a:-');
    expect(find.byKey(const ValueKey('reactions')), findsNothing);

    await tester.tap(find.text('Coffee this weekend?'));
    await tester.pump(const Duration(milliseconds: 50));
    await tester.tap(find.text('Coffee this weekend?'));
    await tester.pumpAndSettle();
    expect(chat.reactionCalls.last, 'a:❤️');
    expect(find.text('❤️'), findsOneWidget);
  });

  testWidgets("the other person's reaction appears live, and my own messages can't be reacted to", (tester) async {
    chat.messages = [chatMessage('a', 'me', 'See you at 7', minutesAgo: 5)];
    await openChat(tester);

    realtime.push('REACTION', {'matchId': 'm1', 'messageId': 'a', 'userId': 'u1', 'emoji': '👍'});
    await tester.pumpAndSettle();
    expect(find.text('👍'), findsOneWidget);

    await tester.longPress(find.text('See you at 7'));
    await tester.pumpAndSettle();
    expect(find.text('React to this message'), findsNothing);

    realtime.push('REACTION', {'matchId': 'm1', 'messageId': 'a', 'userId': 'u1', 'emoji': null});
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('reactions')), findsNothing);
  });

  testWidgets('a reaction that fails to save is taken back', (tester) async {
    chat.messages = [chatMessage('a', 'u1', 'Hi', minutesAgo: 5)];
    chat.failReactions = true;
    await openChat(tester);

    await tester.longPress(find.text('Hi'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('❤️'));
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('reactions')), findsNothing);
    expect(find.text("Can't reach the server."), findsOneWidget);
  });
}
