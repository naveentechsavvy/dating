import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';
import 'explore_models.dart';

abstract interface class ExploreRepository {
  Future<List<ProfileCard>> discover();
  Future<List<ProfileCard>> dailyPicks();
  Future<LikesSummary> likesReceived();
  Future<List<MatchItem>> matches();
  Future<PersonView> person(String userId);
  Future<SwipeResult> swipe(String userId, SwipeAction action, {LikeOptions? options});

  /// Takes back my last pass (Premium). Returns the person who can be shown again.
  Future<String> undoLastPass();
  Future<Perks> perks();

  /// Boosts my profile for 30 minutes (Premium, once a day).
  Future<void> boost();
  Future<void> unmatch(String matchId);
}

class ApiExploreRepository implements ExploreRepository {
  ApiExploreRepository(this._api);

  final ApiClient _api;

  static List<ProfileCard> _cards(Object? d) =>
      (d as List).map((e) => ProfileCard.fromJson(e as Map<String, dynamic>)).toList();

  @override
  Future<List<ProfileCard>> discover() => _api.get('/discover', decode: _cards);

  @override
  Future<List<ProfileCard>> dailyPicks() =>
      _api.get('/recommendations/daily', decode: (d) => _cards(asJson(d)['picks']));

  @override
  Future<LikesSummary> likesReceived() => _api.get('/likes/received', decode: (d) => LikesSummary.fromJson(asJson(d)));

  @override
  Future<List<MatchItem>> matches() => _api.get(
    '/matches',
    decode: (d) => (d as List).map((e) => MatchItem.fromJson(e as Map<String, dynamic>)).toList(),
  );

  @override
  Future<PersonView> person(String userId) => _api.get('/users/$userId', decode: (d) => PersonView.fromJson(asJson(d)));

  @override
  Future<SwipeResult> swipe(String userId, SwipeAction action, {LikeOptions? options}) => _api.post(
    '/swipes',
    body: {'targetUserId': userId, 'action': action == SwipeAction.like ? 'LIKE' : 'PASS', ...?options?.toJson()},
    decode: (d) => SwipeResult.fromJson(asJson(d)),
  );

  @override
  Future<String> undoLastPass() =>
      _api.post('/swipes/undo', body: const {}, decode: (d) => asJson(d)['targetUserId'] as String);

  @override
  Future<Perks> perks() => _api.get('/me/perks', decode: (d) => Perks.fromJson(asJson(d)));

  @override
  Future<void> boost() => _api.post('/me/boost', body: const {}, decode: (_) {});

  @override
  Future<void> unmatch(String matchId) => _api.delete('/matches/$matchId', decode: (_) {});
}

final exploreRepositoryProvider = Provider<ExploreRepository>(
  (ref) => ApiExploreRepository(ref.watch(apiClientProvider)),
);
