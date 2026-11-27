import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../app/router.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../../../core/widgets/state_views.dart';
import '../../../core/realtime/realtime_client.dart';
import '../../notifications/notifications.dart';
import '../../profile/presentation/widgets/profile_photo.dart';
import '../application/explore_providers.dart';
import '../../settings/presentation/safety_actions.dart';
import '../data/explore_models.dart';
import '../data/explore_repository.dart';
import 'discover_screen.dart';
import 'profile_card_view.dart';

class LikesScreen extends ConsumerWidget {
  const LikesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final likes = ref.watch(likesReceivedProvider);
    final summary = likes.value;
    if (summary != null && summary.locked && summary.count > 0) {
      return Scaffold(
        appBar: AppBar(title: const Text('Likes you'), actions: const [NotificationBell()]),
        body: _LockedLikes(count: summary.count),
      );
    }
    return Scaffold(
      appBar: AppBar(title: const Text('Likes you'), actions: const [NotificationBell()]),
      body: _PeopleList<ProfileCard>(
        value: likes.whenData((s) => s.profiles),
        onRetry: () => ref.invalidate(likesReceivedProvider),
        emptyIcon: Icons.favorite_border_rounded,
        emptyMessage: 'When someone likes you, they appear here so you can like them back.',
        itemBuilder: (card) => _PersonTile(
          card: card,
          subtitle: _likeSummary(card),
          superLike: card.like?.superLike ?? false,
          onTap: () => context.push(AppRoutes.person(card.userId)),
        ),
      ),
    );
  }
}

/// One line about how they liked me: their comment, a Super Like, or the compatibility score.
String _likeSummary(ProfileCard card) {
  final like = card.like;
  if (like?.comment != null) return '“${like!.comment}”';
  if (like?.superLike ?? false) return 'Super Liked you';
  if (like?.context != null) return like!.context!;
  return '${card.compatibility.score}% compatible';
}

/// Free accounts see how many people like them; the server doesn't send who.
class _LockedLikes extends StatelessWidget {
  const _LockedLikes({required this.count});

  final int count;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Center(
      child: Padding(
        padding: AppSpacing.screen,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.favorite_rounded, size: 48, color: context.colors.primary),
            const SizedBox(height: AppSpacing.lg),
            Text(
              count == 1 ? '1 person likes you' : '$count people like you',
              style: text.titleLarge,
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: AppSpacing.sm),
            Text(
              'Keep browsing Discover to find them, or get Premium to see who they are.',
              textAlign: TextAlign.center,
              style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
            ),
            const SizedBox(height: AppSpacing.xl),
            OutlinedButton(onPressed: () => context.push(AppRoutes.premium), child: const Text('About Premium')),
          ],
        ),
      ),
    );
  }
}

class MatchesScreen extends ConsumerWidget {
  const MatchesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final matches = ref.watch(matchesProvider);
    // New messages arriving live reorder the list and update unread badges.
    ref.listen(realtimeEventsProvider, (_, next) {
      if (next.value?.type == 'MESSAGE') ref.invalidate(matchesProvider);
    });
    return Scaffold(
      appBar: AppBar(title: const Text('Matches'), actions: const [NotificationBell()]),
      body: _PeopleList<MatchItem>(
        value: matches,
        onRetry: () => ref.invalidate(matchesProvider),
        emptyIcon: Icons.people_outline_rounded,
        emptyMessage: 'No matches yet. When you and someone like each other, they appear here.',
        itemBuilder: (m) => _PersonTile(
          card: m.profile,
          subtitle: m.preview,
          unreadCount: m.unreadCount,
          onTap: () => context.push(AppRoutes.chat(m.matchId)),
        ),
      ),
    );
  }
}

class _PeopleList<T> extends StatelessWidget {
  const _PeopleList({
    required this.value,
    required this.onRetry,
    required this.emptyIcon,
    required this.emptyMessage,
    required this.itemBuilder,
  });

  final AsyncValue<List<T>> value;
  final VoidCallback onRetry;
  final IconData emptyIcon;
  final String emptyMessage;
  final Widget Function(T item) itemBuilder;

  @override
  Widget build(BuildContext context) {
    return switch (value) {
      AsyncData(:final value) when value.isEmpty => Center(
        child: Padding(
          padding: AppSpacing.screen,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(emptyIcon, size: 48, color: context.colors.inkSubtle),
              const SizedBox(height: AppSpacing.lg),
              Text(
                emptyMessage,
                textAlign: TextAlign.center,
                style: Theme.of(context).textTheme.bodyLarge?.copyWith(color: context.colors.inkMuted),
              ),
            ],
          ),
        ),
      ),
      AsyncData(:final value) => RefreshIndicator(
        onRefresh: () async => onRetry(),
        child: ListView.separated(
          padding: const EdgeInsets.symmetric(vertical: AppSpacing.sm),
          itemCount: value.length,
          separatorBuilder: (_, _) => const Divider(height: 1, indent: 88),
          itemBuilder: (_, i) => itemBuilder(value[i]),
        ),
      ),
      AsyncError(:final error) => ErrorView(
        title: "Couldn't load this list",
        message: errorMessage(error),
        onRetry: onRetry,
      ),
      _ => const LoadingView(),
    };
  }
}

class _PersonTile extends StatelessWidget {
  const _PersonTile({
    required this.card,
    required this.subtitle,
    required this.onTap,
    this.unreadCount = 0,
    this.superLike = false,
  });

  final ProfileCard card;
  final String subtitle;
  final VoidCallback onTap;
  final int unreadCount;
  final bool superLike;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      onTap: onTap,
      contentPadding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.xs),
      leading: SizedBox.square(
        dimension: 56,
        child: ClipOval(
          child: card.photos.isEmpty
              ? ColoredBox(color: context.colors.surfaceMuted, child: Icon(Icons.person_outline_rounded))
              : ProfilePhotoImage(url: card.photos.first.url),
        ),
      ),
      title: Text(card.title),
      subtitle: Text(
        subtitle,
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: unreadCount > 0 ? TextStyle(fontWeight: FontWeight.w600, color: context.colors.ink) : null,
      ),
      trailing: unreadCount > 0
          ? Badge(label: Text('$unreadCount'), backgroundColor: context.colors.primary)
          : superLike
          ? Tooltip(
              message: 'Super Like',
              child: Icon(Icons.star_rounded, color: context.colors.verified),
            )
          : const Icon(Icons.chevron_right_rounded),
    );
  }
}

/// Someone's full profile, with Like/Pass if not answered yet, or Unmatch if matched.
class PersonScreen extends ConsumerStatefulWidget {
  const PersonScreen({super.key, required this.userId});

  final String userId;

  @override
  ConsumerState<PersonScreen> createState() => _PersonScreenState();
}

class _PersonScreenState extends ConsumerState<PersonScreen> {
  bool _busy = false;

  Future<void> _likeWithComment(PersonView view, LikeTarget target) async {
    final comment = await showLikeSheet(context, card: view.profile, target: target);
    if (comment == null) return;
    await _answer(
      view,
      SwipeAction.like,
      options: LikeOptions(comment: comment, photoId: target.photoId, promptId: target.promptId),
    );
  }

  Future<void> _answer(PersonView view, SwipeAction action, {LikeOptions? options}) async {
    setState(() => _busy = true);
    try {
      final result = await ref.read(exploreRepositoryProvider).swipe(widget.userId, action, options: options);
      if (options?.superLike ?? false) ref.invalidate(perksProvider);
      refreshAfterSwipe(ref.invalidate, matched: result.matched);
      ref.invalidate(personProvider(widget.userId));
      if (!mounted) return;
      if (result.matched) {
        await showMatchDialog(context, view.profile);
      } else if (mounted) {
        context.pop();
      }
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _unmatch(PersonView view) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text('Unmatch ${view.profile.displayName}?'),
        content: const Text("You won't see each other again. This can't be undone."),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Unmatch')),
        ],
      ),
    );
    if (confirmed != true) return;
    try {
      await ref.read(exploreRepositoryProvider).unmatch(view.matchId!);
      ref.invalidate(matchesProvider);
      // Back to the tabs: the chat for this match no longer exists.
      if (mounted) context.go(AppRoutes.home);
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final person = ref.watch(personProvider(widget.userId));
    final view = person.value;
    return Scaffold(
      appBar: AppBar(
        actions: [
          if (view != null)
            SafetyMenu(
              userId: widget.userId,
              name: view.profile.displayName,
              extraItems: [if (view.matchId != null) ('unmatch', 'Unmatch', () => _unmatch(view))],
            ),
        ],
      ),
      body: switch (person) {
        AsyncData(:final value) => Column(
          children: [
            Expanded(
              child: ProfileCardView(
                card: value.profile,
                header: _RelationBanner(view: value),
                onLikeItem: value.matchId == null && !_busy ? (target) => _likeWithComment(value, target) : null,
              ),
            ),
            if (value.matchId == null)
              AnswerButtons(
                busy: _busy,
                onPass: () => _answer(value, SwipeAction.pass),
                onLike: () => _answer(value, SwipeAction.like),
                onSuperLike: value.likedYou
                    ? null
                    : () => _answer(value, SwipeAction.like, options: const LikeOptions(superLike: true)),
              ),
            if (value.matchId != null)
              SafeArea(
                top: false,
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(AppSpacing.xl, AppSpacing.sm, AppSpacing.xl, AppSpacing.lg),
                  child: FilledButton.icon(
                    onPressed: () => context.push(AppRoutes.chat(value.matchId!)),
                    icon: const Icon(Icons.chat_bubble_outline_rounded),
                    label: const Text('Send a message'),
                  ),
                ),
              ),
          ],
        ),
        AsyncError(:final error) => ErrorView(
          title: "Couldn't open this profile",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(personProvider(widget.userId)),
        ),
        _ => const LoadingView(),
      },
    );
  }
}

class _RelationBanner extends StatelessWidget {
  const _RelationBanner({required this.view});

  final PersonView view;

  @override
  Widget build(BuildContext context) {
    final String? message = view.matchId != null
        ? "You've matched"
        : view.likedYou
        ? '${view.profile.displayName} likes you'
        : null;
    if (message == null) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(bottom: AppSpacing.md),
      child: Row(
        children: [
          Icon(Icons.favorite_rounded, color: context.colors.primary, size: 18),
          const SizedBox(width: AppSpacing.sm),
          Text(message, style: Theme.of(context).textTheme.titleSmall?.copyWith(color: context.colors.primary)),
        ],
      ),
    );
  }
}
