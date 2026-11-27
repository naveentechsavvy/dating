import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../app/router.dart';
import '../../core/network/api_client.dart';
import '../../core/realtime/realtime_client.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_spacing.dart';
import '../../core/widgets/api_error.dart';
import '../../core/widgets/state_views.dart';
import '../explore/application/explore_providers.dart';

class AppNotification {
  const AppNotification({
    required this.id,
    required this.type,
    required this.title,
    required this.createdAt,
    required this.read,
    this.body,
    this.payload = const {},
  });

  factory AppNotification.fromJson(Map<String, dynamic> json) => AppNotification(
    id: json['id'] as String,
    type: json['type'] as String,
    title: json['title'] as String,
    body: json['body'] as String?,
    payload: ((json['payload'] as Map?) ?? const {}).cast<String, String>(),
    read: json['read'] as bool,
    createdAt: DateTime.parse(json['createdAt'] as String),
  );

  final String id;
  final String type;
  final String title;
  final String? body;
  final Map<String, String> payload;
  final bool read;
  final DateTime createdAt;
}

abstract interface class NotificationRepository {
  Future<List<AppNotification>> list();
  Future<int> unreadCount();
  Future<void> markRead(String id);
  Future<void> markAllRead();

  /// Registers this device's push token for the signed-in user (re-registering moves it to them).
  Future<void> registerDevice(String token, String platform);

  /// Stops pushes to this device, e.g. on sign-out.
  Future<void> removeDevice(String token);
}

class ApiNotificationRepository implements NotificationRepository {
  ApiNotificationRepository(this._api);

  final ApiClient _api;

  @override
  Future<List<AppNotification>> list() => _api.get(
    '/notifications',
    decode: (d) => (d as List).map((e) => AppNotification.fromJson(e as Map<String, dynamic>)).toList(),
  );

  @override
  Future<int> unreadCount() => _api.get('/notifications/unread-count', decode: (d) => asJson(d)['count'] as int);

  @override
  Future<void> markRead(String id) => _api.postNoContent('/notifications/$id/read');

  @override
  Future<void> markAllRead() => _api.postNoContent('/notifications/read-all');

  @override
  Future<void> registerDevice(String token, String platform) =>
      _api.postNoContent('/me/devices', body: {'token': token, 'platform': platform});

  @override
  Future<void> removeDevice(String token) => _api.postNoContent('/me/devices/remove', body: {'token': token});
}

final notificationRepositoryProvider = Provider<NotificationRepository>(
  (ref) => ApiNotificationRepository(ref.watch(apiClientProvider)),
);

final notificationsProvider = FutureProvider.autoDispose<List<AppNotification>>(
  (ref) => ref.watch(notificationRepositoryProvider).list(),
  retry: (_, _) => null,
);

/// Unread count for the bell badge. Live events refresh it (and the lists they affect).
final unreadNotificationsProvider = FutureProvider.autoDispose<int>((ref) {
  ref.listen(realtimeEventsProvider, (_, next) {
    final type = next.value?.type;
    if (type == 'NOTIFICATION') {
      ref.invalidateSelf();
      ref.invalidate(notificationsProvider);
      ref.invalidate(likesReceivedProvider);
      ref.invalidate(matchesProvider);
    }
  });
  return ref.watch(notificationRepositoryProvider).unreadCount();
}, retry: (_, _) => null);

/// Bell with an unread badge, for app bars.
class NotificationBell extends ConsumerWidget {
  const NotificationBell({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final count = ref.watch(unreadNotificationsProvider).value ?? 0;
    return IconButton(
      tooltip: 'Notifications',
      onPressed: () => context.push(AppRoutes.notifications),
      icon: Badge(
        isLabelVisible: count > 0,
        label: Text(count > 99 ? '99+' : '$count'),
        child: const Icon(Icons.notifications_none_rounded),
      ),
    );
  }
}

class NotificationsScreen extends ConsumerWidget {
  const NotificationsScreen({super.key});

  Future<void> _open(BuildContext context, WidgetRef ref, AppNotification n) async {
    if (!n.read) {
      try {
        await ref.read(notificationRepositoryProvider).markRead(n.id);
      } catch (_) {
        // Opening still works if marking read fails.
      }
      ref.invalidate(notificationsProvider);
      ref.invalidate(unreadNotificationsProvider);
    }
    final matchId = n.payload['matchId'];
    if (matchId != null && context.mounted) await context.push(AppRoutes.chat(matchId));
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final notifications = ref.watch(notificationsProvider);
    final localizations = MaterialLocalizations.of(context);
    return Scaffold(
      appBar: AppBar(
        title: const Text('Notifications'),
        actions: [
          TextButton(
            onPressed: () async {
              try {
                await ref.read(notificationRepositoryProvider).markAllRead();
                ref.invalidate(notificationsProvider);
                ref.invalidate(unreadNotificationsProvider);
              } catch (e) {
                if (context.mounted) showErrorSnackBar(context, e);
              }
            },
            child: const Text('Mark all read'),
          ),
        ],
      ),
      body: switch (notifications) {
        AsyncData(:final value) when value.isEmpty => Center(
          child: Padding(
            padding: AppSpacing.screen,
            child: Text('No notifications yet.', style: TextStyle(color: context.colors.inkMuted)),
          ),
        ),
        AsyncData(:final value) => ListView.separated(
          itemCount: value.length,
          separatorBuilder: (_, _) => const Divider(height: 1),
          itemBuilder: (_, i) {
            final n = value[i];
            return ListTile(
              onTap: () => _open(context, ref, n),
              leading: Icon(_icon(n.type), color: n.read ? context.colors.inkSubtle : context.colors.primary),
              title: Text(n.title, style: TextStyle(fontWeight: n.read ? FontWeight.normal : FontWeight.w600)),
              subtitle: Text(
                [n.body, localizations.formatMediumDate(n.createdAt.toLocal())].whereType<String>().join('\n'),
              ),
              isThreeLine: n.body != null,
            );
          },
        ),
        AsyncError(:final error) => ErrorView(
          title: "Couldn't load notifications",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(notificationsProvider),
        ),
        _ => const LoadingView(),
      },
    );
  }

  static IconData _icon(String type) => switch (type) {
    'NEW_MATCH' => Icons.favorite_rounded,
    'NEW_LIKE' => Icons.favorite_border_rounded,
    'NEW_MESSAGE' => Icons.chat_bubble_outline_rounded,
    'VERIFICATION_UPDATE' => Icons.verified_outlined,
    'SUBSCRIPTION_UPDATE' => Icons.workspace_premium_outlined,
    _ => Icons.notifications_none_rounded,
  };
}
