import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/router.dart';
import '../../core/auth/session_controller.dart';
import '../../core/push/push_messaging.dart';
import 'notifications.dart';

/// Where tapping a push notification leads. Messages and matches open the conversation;
/// everything else (likes, verification, account and Premium updates) opens the notification list.
String pushRoute(Map<String, String> data) {
  final matchId = data['matchId'];
  final type = data['type'];
  if ((type == 'NEW_MESSAGE' || type == 'NEW_MATCH') && matchId != null && matchId.isNotEmpty) {
    return AppRoutes.chat(matchId);
  }
  return AppRoutes.notifications;
}

/// Keeps this device registered for push while someone is signed in, and opens the right screen when a
/// notification is tapped. Watched by the app root; does nothing where push is unavailable.
/// (Sign-out removes the token in [SessionController.signOut], while the session can still call the API.)
final pushRegistrationProvider = Provider<void>((ref) {
  final push = ref.watch(pushMessagingProvider);
  if (push is NoPushMessaging) return;

  bool signedIn() => ref.read(sessionControllerProvider) == SessionStatus.signedIn;
  var checkedLaunchNotification = false;

  Future<void> register(String? token) async {
    if (token == null) return;
    try {
      await ref.read(notificationRepositoryProvider).registerDevice(token, push.platform);
    } catch (e) {
      // Offline or the server is down: the next sign-in or token refresh registers it again.
      debugPrint('Push token registration failed: $e');
    }
  }

  void open(Map<String, String> data) => ref.read(routerProvider).push(pushRoute(data));

  Future<void> onSignedIn() async {
    await register(await push.requestPermissionAndToken());
    if (!checkedLaunchNotification) {
      checkedLaunchNotification = true;
      final launchedWith = await push.initialOpenedData();
      if (launchedWith != null && signedIn()) open(launchedWith);
    }
  }

  ref.listen(sessionControllerProvider, (previous, next) {
    if (next == SessionStatus.signedIn && previous != SessionStatus.signedIn) unawaited(onSignedIn());
  }, fireImmediately: true);

  final subscriptions = [
    push.onTokenRefresh.listen((token) {
      if (signedIn()) unawaited(register(token));
    }),
    push.onOpened.listen((data) {
      if (signedIn()) open(data);
    }),
  ];
  ref.onDispose(() {
    for (final s in subscriptions) {
      s.cancel();
    }
  });
});
