import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show ProviderOrFamily;

import '../../../core/network/api_exception.dart';
import '../data/explore_models.dart';
import '../data/explore_repository.dart';

enum FeedKind { topPicks, explore }

/// A stack of people to answer. Answered cards are removed locally right away; the server is the source
/// of truth for who is shown (it never returns someone already answered).
class FeedController extends AsyncNotifier<List<ProfileCard>> {
  FeedController(this.kind);

  final FeedKind kind;

  @override
  Future<List<ProfileCard>> build() {
    final repo = ref.watch(exploreRepositoryProvider);
    return kind == FeedKind.topPicks ? repo.dailyPicks() : repo.discover();
  }

  /// The card I passed last in this stack, so an undo can put it straight back.
  ProfileCard? _lastPassed;

  /// Likes or passes on [card]. Returns the result, or null if the person can no longer be answered
  /// (already answered elsewhere, or no longer visible); either way the card leaves the stack.
  Future<SwipeResult?> answer(ProfileCard card, SwipeAction action, {LikeOptions? options}) async {
    try {
      final result = await ref.read(exploreRepositoryProvider).swipe(card.userId, action, options: options);
      _remove(card.userId);
      _lastPassed = action == SwipeAction.pass ? card : null;
      if (options?.superLike ?? false) ref.invalidate(perksProvider);
      refreshAfterSwipe(ref.invalidate, matched: result.matched, except: kind);
      return result;
    } on ApiException catch (e) {
      if (e.code == 'ALREADY_SWIPED' || e.statusCode == 404) {
        _remove(card.userId);
        return null;
      }
      rethrow;
    }
  }

  /// Takes back the last pass (Premium). The person returns to the top of this stack.
  Future<void> undo() async {
    final userId = await ref.read(exploreRepositoryProvider).undoLastPass();
    final card = _lastPassed;
    _lastPassed = null;
    final cards = state.value;
    if (card != null && card.userId == userId && cards != null) {
      state = AsyncData([card, ...cards.where((c) => c.userId != userId)]);
    } else {
      ref.invalidateSelf();
    }
    for (final other in FeedKind.values) {
      if (other != kind) ref.invalidate(feedProvider(other));
    }
  }

  void _remove(String userId) {
    final cards = state.value;
    if (cards != null) state = AsyncData(cards.where((c) => c.userId != userId).toList());
  }
}

final feedProvider = AsyncNotifierProvider.autoDispose.family<FeedController, List<ProfileCard>, FeedKind>(
  FeedController.new,
  retry: (_, _) => null,
);

final perksProvider = FutureProvider.autoDispose<Perks>(
  (ref) => ref.watch(exploreRepositoryProvider).perks(),
  retry: (_, _) => null,
);

final likesReceivedProvider = FutureProvider.autoDispose<LikesSummary>(
  (ref) => ref.watch(exploreRepositoryProvider).likesReceived(),
  retry: (_, _) => null,
);

final matchesProvider = FutureProvider.autoDispose<List<MatchItem>>(
  (ref) => ref.watch(exploreRepositoryProvider).matches(),
  retry: (_, _) => null,
);

final personProvider = FutureProvider.autoDispose.family<PersonView, String>(
  (ref, userId) => ref.watch(exploreRepositoryProvider).person(userId),
  retry: (_, _) => null,
);

/// After any like or pass, other lists that may contain that person are reloaded.
void refreshAfterSwipe(void Function(ProviderOrFamily) invalidate, {required bool matched, FeedKind? except}) {
  for (final kind in FeedKind.values) {
    if (kind != except) invalidate(feedProvider(kind));
  }
  invalidate(likesReceivedProvider);
  if (matched) invalidate(matchesProvider);
}
