import 'dart:async';
import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:stomp_dart_client/stomp_dart_client.dart';

import '../auth/session_controller.dart';
import '../auth/token_storage.dart';
import '../config/app_config.dart';
import '../network/api_client.dart';

/// A live event from the server: MESSAGE, READ or NOTIFICATION, with its JSON data.
class RealtimeEvent {
  const RealtimeEvent(this.type, this.data);

  final String type;
  final Map<String, dynamic> data;
}

/// Live events while signed in. The server only pushes; everything is still loaded through the REST API,
/// so a missed event just means data appears on the next refresh.
abstract interface class RealtimeConnection {
  Stream<RealtimeEvent> get events;
  void dispose();
}

class StompRealtimeConnection implements RealtimeConnection {
  StompRealtimeConnection({required this.readToken, required this.refreshSession});

  /// Current access token (read again for every connection attempt, as it may have been refreshed).
  final Future<String?> Function() readToken;

  /// Makes an authenticated API call, which refreshes an expired access token.
  final Future<void> Function() refreshSession;

  final _events = StreamController<RealtimeEvent>.broadcast();
  StompClient? _client;
  Timer? _retry;
  bool _disposed = false;
  int _failures = 0;

  @override
  Stream<RealtimeEvent> get events => _events.stream;

  Future<void> start() => _connect();

  Future<void> _connect() async {
    if (_disposed) return;
    final token = await readToken();
    if (token == null || _disposed) return;
    final wsUrl = '${AppConfig.apiBaseUrl.replaceFirst(RegExp('^http'), 'ws')}/ws';
    _client = StompClient(
      config: StompConfig(
        url: wsUrl,
        stompConnectHeaders: {'Authorization': 'Bearer $token'},
        heartbeatIncoming: const Duration(seconds: 10),
        heartbeatOutgoing: const Duration(seconds: 10),
        reconnectDelay: Duration.zero, // reconnects are handled below, with a fresh token
        onConnect: (_) {
          _failures = 0;
          _client?.subscribe(destination: '/user/queue/events', callback: _onFrame);
        },
        onStompError: (_) => _scheduleReconnect(refreshFirst: true),
        onWebSocketError: (_) => _scheduleReconnect(),
        onWebSocketDone: _scheduleReconnect,
      ),
    )..activate();
  }

  void _onFrame(StompFrame frame) {
    final body = frame.body;
    if (body == null) return;
    try {
      final json = jsonDecode(body) as Map<String, dynamic>;
      _events.add(RealtimeEvent(json['type'] as String, (json['data'] as Map).cast<String, dynamic>()));
    } catch (_) {
      // Ignore malformed frames.
    }
  }

  void _scheduleReconnect({bool refreshFirst = false}) {
    if (_disposed || (_retry?.isActive ?? false)) return;
    _client?.deactivate();
    _client = null;
    _failures++;
    // 2s, 4s, 8s ... up to 60s between attempts.
    final delay = Duration(seconds: (1 << _failures.clamp(1, 5)).clamp(2, 60));
    _retry = Timer(delay, () async {
      if (refreshFirst) {
        try {
          await refreshSession();
        } catch (_) {
          // Offline or signed out; the next attempt tries again.
        }
      }
      await _connect();
    });
  }

  @override
  void dispose() {
    _disposed = true;
    _retry?.cancel();
    _client?.deactivate();
    _events.close();
  }
}

/// Connected while signed in; replaced when the session changes.
final realtimeConnectionProvider = Provider<RealtimeConnection?>((ref) {
  if (ref.watch(sessionControllerProvider) != SessionStatus.signedIn) return null;
  final connection = StompRealtimeConnection(
    readToken: () async => (await ref.read(tokenStorageProvider).read())?.accessToken,
    refreshSession: () => ref.read(apiClientProvider).get('/notifications/unread-count', decode: (_) {}),
  );
  connection.start();
  ref.onDispose(connection.dispose);
  return connection;
});

/// All live events for the signed-in user.
final realtimeEventsProvider = StreamProvider<RealtimeEvent>((ref) {
  final connection = ref.watch(realtimeConnectionProvider);
  return connection?.events ?? const Stream.empty();
});
