import 'package:dating_app/app/app.dart';
import 'package:dating_app/app/router.dart';
import 'package:dating_app/features/notifications/push_registration.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fakes.dart';

void main() {
  late FakeNotificationRepository notifications;

  setUp(() => notifications = FakeNotificationRepository());

  Future<void> open(WidgetTester tester, FakePushMessaging push) async {
    usePhoneScreen(tester);
    await tester.pumpWidget(
      testApp(
        auth: FakeAuthRepository(),
        profile: FakeProfileRepository(profileWith(completion: completeFlags, withData: true)),
        notifications: notifications,
        push: push,
        storedTokens: testTokens,
      ),
    );
    await tester.pumpAndSettle();
  }

  /// The location of the top screen, including ones opened with push().
  String location(WidgetTester tester) => ProviderScope.containerOf(
    tester.element(find.byType(DatingApp)),
  ).read(routerProvider).routerDelegate.currentConfiguration.last.matchedLocation;

  group('pushRoute', () {
    test('messages and matches open the conversation', () {
      expect(pushRoute({'type': 'NEW_MESSAGE', 'matchId': 'm1'}), AppRoutes.chat('m1'));
      expect(pushRoute({'type': 'NEW_MATCH', 'matchId': 'm2'}), AppRoutes.chat('m2'));
    });

    test('everything else opens the notification list', () {
      expect(pushRoute({'type': 'NEW_LIKE'}), AppRoutes.notifications);
      expect(pushRoute({'type': 'NEW_MESSAGE'}), AppRoutes.notifications);
      expect(pushRoute(const {}), AppRoutes.notifications);
    });
  });

  testWidgets('a signed-in device registers its push token, and again when Firebase replaces it', (tester) async {
    final push = FakePushMessaging();
    await open(tester, push);
    expect(push.permissionRequests, 1);
    expect(notifications.registeredDevices, ['device-token-1']);

    push.refreshToken('device-token-2');
    await tester.pumpAndSettle();
    expect(notifications.registeredDevices, ['device-token-1', 'device-token-2']);
  });

  testWidgets('nothing is registered when notification permission is refused', (tester) async {
    await open(tester, FakePushMessaging(permissionGranted: false));
    expect(notifications.registeredDevices, isEmpty);
  });

  testWidgets('signing out removes the token so the next person gets no notifications for this account', (
    tester,
  ) async {
    await open(tester, FakePushMessaging());
    await tester.tap(find.text('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Sign out'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Sign out'));
    await tester.pumpAndSettle();

    expect(notifications.removedDevices, ['device-token-1']);
    expect(find.text('Create account'), findsOneWidget);
  });

  testWidgets('tapping a notification opens the matching screen', (tester) async {
    final push = FakePushMessaging();
    await open(tester, push);

    push.tap({'type': 'NEW_LIKE'});
    await tester.pumpAndSettle();
    expect(find.text('Notifications'), findsWidgets);
    expect(location(tester), AppRoutes.notifications);
  });

  testWidgets('a notification that launched the app is opened after sign-in', (tester) async {
    await open(tester, FakePushMessaging(launchedWith: {'type': 'NEW_MESSAGE', 'matchId': 'm9'}));
    expect(location(tester), AppRoutes.chat('m9'));
  });
}
