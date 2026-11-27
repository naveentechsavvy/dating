import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../features/auth/data/auth_repository.dart';
import '../../features/notifications/notifications.dart';
import '../push/push_messaging.dart';
import 'token_storage.dart';

enum SessionStatus { unknown, signedOut, signedIn }

/// Whether the user is signed in. Starts as [SessionStatus.unknown] while stored tokens are read.
class SessionController extends Notifier<SessionStatus> {
  @override
  SessionStatus build() {
    _restore();
    return SessionStatus.unknown;
  }

  Future<void> _restore() async {
    final tokens = await ref.read(tokenStorageProvider).read();
    state = tokens == null ? SessionStatus.signedOut : SessionStatus.signedIn;
  }

  Future<void> signIn(StoredTokens tokens) async {
    await ref.read(tokenStorageProvider).write(tokens);
    state = SessionStatus.signedIn;
  }

  /// Ends the session on the server (best effort) and forgets the tokens on this device.
  Future<void> signOut() async {
    final storage = ref.read(tokenStorageProvider);
    final tokens = await storage.read();
    if (tokens != null) {
      await _stopPushToThisDevice();
      try {
        await ref.read(authRepositoryProvider).logout(tokens.refreshToken);
      } catch (_) {
        // Offline or already invalid: the local sign-out below still happens.
      }
    }
    await storage.clear();
    state = SessionStatus.signedOut;
  }

  /// Removes this device's push token while the session can still call the API, so the next person to
  /// use the phone doesn't receive this account's notifications. Best effort.
  Future<void> _stopPushToThisDevice() async {
    try {
      final token = await ref.read(pushMessagingProvider).currentToken();
      if (token != null) await ref.read(notificationRepositoryProvider).removeDevice(token);
    } catch (_) {
      // Offline: the server drops the token when it next rejects it, or reassigns it on the next sign-in.
    }
  }

  /// Called when the server rejected the refresh token. Tokens are already cleared.
  void sessionExpired() => state = SessionStatus.signedOut;
}

final sessionControllerProvider = NotifierProvider<SessionController, SessionStatus>(SessionController.new);
