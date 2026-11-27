import 'dart:async';

import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Push notifications through Firebase Cloud Messaging, behind an interface so tests and platforms
/// without Firebase configured (web, iOS for now) use [NoPushMessaging].
abstract interface class PushMessaging {
  /// The platform name the backend expects (`ANDROID`, `IOS`, `WEB`).
  String get platform;

  /// Asks for notification permission (Android 13+ shows a prompt) and returns this device's push token,
  /// or null if permission was refused or no token is available.
  Future<String?> requestPermissionAndToken();

  /// The current token without prompting, or null.
  Future<String?> currentToken();

  /// Firebase occasionally replaces a device's token; the new one must be registered again.
  Stream<String> get onTokenRefresh;

  /// Data of the notification that launched the app from a terminated state, if any.
  Future<Map<String, String>?> initialOpenedData();

  /// Data of notifications tapped while the app was in the background.
  Stream<Map<String, String>> get onOpened;
}

/// Push is unavailable: nothing is registered and no notifications arrive.
class NoPushMessaging implements PushMessaging {
  const NoPushMessaging();

  @override
  String get platform => 'ANDROID';

  @override
  Future<String?> requestPermissionAndToken() async => null;

  @override
  Future<String?> currentToken() async => null;

  @override
  Stream<String> get onTokenRefresh => const Stream.empty();

  @override
  Future<Map<String, String>?> initialOpenedData() async => null;

  @override
  Stream<Map<String, String>> get onOpened => const Stream.empty();
}

// getToken/onTokenRefresh are deprecated in firebase_messaging 17 in favour of register()/onRegistered, which
// return a Firebase Installation ID instead. The backend sends through the FCM HTTP v1 API with
// `message.token`, which is proven to work with registration tokens, so this keeps them until the backend is
// verified with installation IDs.
// ignore_for_file: deprecated_member_use
class FirebasePushMessaging implements PushMessaging {
  FirebasePushMessaging._(this._messaging);

  final FirebaseMessaging _messaging;

  /// Initialises Firebase where it is configured. Android reads android/app/google-services.json at build
  /// time; other platforms have no Firebase configuration yet, so they get [NoPushMessaging].
  static Future<PushMessaging> initialize() async {
    if (kIsWeb || defaultTargetPlatform != TargetPlatform.android) return const NoPushMessaging();
    try {
      await Firebase.initializeApp();
      return FirebasePushMessaging._(FirebaseMessaging.instance);
    } catch (e) {
      // e.g. google-services.json missing from the build: the app still works, just without push.
      debugPrint('Push notifications unavailable: $e');
      return const NoPushMessaging();
    }
  }

  @override
  String get platform => 'ANDROID';

  @override
  Future<String?> requestPermissionAndToken() async {
    final settings = await _messaging.requestPermission();
    if (settings.authorizationStatus == AuthorizationStatus.denied) return null;
    return _messaging.getToken();
  }

  @override
  Future<String?> currentToken() => _messaging.getToken();

  @override
  Stream<String> get onTokenRefresh => _messaging.onTokenRefresh;

  @override
  Future<Map<String, String>?> initialOpenedData() async {
    final message = await _messaging.getInitialMessage();
    return message == null ? null : _stringData(message);
  }

  @override
  Stream<Map<String, String>> get onOpened => FirebaseMessaging.onMessageOpenedApp.map(_stringData);

  static Map<String, String> _stringData(RemoteMessage message) => {
    for (final e in message.data.entries) e.key: '${e.value}',
  };
}

/// Replaced in main() with the result of [FirebasePushMessaging.initialize].
final pushMessagingProvider = Provider<PushMessaging>((ref) => const NoPushMessaging());
