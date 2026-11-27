import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'app/app.dart';
import 'core/push/push_messaging.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  // Firebase is set up only where it is configured (Android); elsewhere push is simply off.
  final push = await FirebasePushMessaging.initialize();
  runApp(ProviderScope(overrides: [pushMessagingProvider.overrideWithValue(push)], child: const DatingApp()));
}
