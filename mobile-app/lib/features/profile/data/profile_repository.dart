import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';
import 'profile_models.dart';

class BasicsInput {
  const BasicsInput({
    required this.displayName,
    required this.birthDate,
    required this.gender,
    this.bio,
    this.education,
    this.profession,
    this.relationshipGoal,
  });

  final String displayName;
  final DateTime birthDate;
  final Gender gender;
  final String? bio;
  final String? education;
  final String? profession;
  final RelationshipGoal? relationshipGoal;

  Map<String, dynamic> toJson() => {
    'displayName': displayName,
    'birthDate':
        '${birthDate.year.toString().padLeft(4, '0')}-'
        '${birthDate.month.toString().padLeft(2, '0')}-${birthDate.day.toString().padLeft(2, '0')}',
    'gender': gender.api,
    'bio': bio,
    'education': education,
    'profession': profession,
    'relationshipGoal': relationshipGoal?.api,
  };
}

abstract interface class ProfileRepository {
  Future<MyProfile> getMyProfile();
  Future<MyProfile> updateBasics(BasicsInput input);
  Future<MyProfile> updatePreferences(DiscoveryPreferences preferences);
  Future<MyProfile> updateInterests(Set<int> interestIds);
  Future<MyProfile> updateLocation({required double latitude, required double longitude, required String city});
  Future<List<Interest>> listInterests();
  Future<List<Prompt>> listPrompts();

  /// Replaces my prompt answers (up to 3), in display order.
  Future<MyProfile> updatePrompts(List<({int promptId, String answer})> answers);
  Future<List<ProfilePhoto>> uploadPhoto(String filePath);
  Future<List<ProfilePhoto>> deletePhoto(String photoId);
  Future<List<ProfilePhoto>> reorderPhotos(List<String> photoIds);
  Future<List<int>> photoBytes(String url);
}

class ApiProfileRepository implements ProfileRepository {
  ApiProfileRepository(this._api);

  final ApiClient _api;

  static MyProfile _profile(Object? d) => MyProfile.fromJson(asJson(d));

  static List<ProfilePhoto> _photos(Object? d) =>
      (d as List).map((e) => ProfilePhoto.fromJson(e as Map<String, dynamic>)).toList();

  @override
  Future<MyProfile> getMyProfile() => _api.get('/me/profile', decode: _profile);

  @override
  Future<MyProfile> updateBasics(BasicsInput input) => _api.put('/me/profile', body: input.toJson(), decode: _profile);

  @override
  Future<MyProfile> updatePreferences(DiscoveryPreferences preferences) =>
      _api.put('/me/preferences', body: preferences.toJson(), decode: _profile);

  @override
  Future<MyProfile> updateInterests(Set<int> interestIds) =>
      _api.put('/me/interests', body: {'interestIds': interestIds.toList()}, decode: _profile);

  @override
  Future<MyProfile> updateLocation({required double latitude, required double longitude, required String city}) =>
      _api.put('/me/location', body: {'latitude': latitude, 'longitude': longitude, 'city': city}, decode: _profile);

  @override
  Future<List<Interest>> listInterests() => _api.get(
    '/interests',
    decode: (d) => (d as List).map((e) => Interest.fromJson(e as Map<String, dynamic>)).toList(),
  );

  @override
  Future<List<Prompt>> listPrompts() =>
      _api.get('/prompts', decode: (d) => (d as List).map((e) => Prompt.fromJson(e as Map<String, dynamic>)).toList());

  @override
  Future<MyProfile> updatePrompts(List<({int promptId, String answer})> answers) => _api.put(
    '/me/prompts',
    body: {
      'answers': [
        for (final a in answers) {'promptId': a.promptId, 'answer': a.answer},
      ],
    },
    decode: _profile,
  );

  @override
  Future<List<ProfilePhoto>> uploadPhoto(String filePath) =>
      _api.upload('/me/photos', filePath: filePath, decode: _photos);

  @override
  Future<List<ProfilePhoto>> deletePhoto(String photoId) => _api.delete('/me/photos/$photoId', decode: _photos);

  @override
  Future<List<ProfilePhoto>> reorderPhotos(List<String> photoIds) =>
      _api.put('/me/photos/order', body: {'photoIds': photoIds}, decode: _photos);

  /// [url] is the API path from [ProfilePhoto.url]; the client's base URL already ends in /api/v1.
  @override
  Future<List<int>> photoBytes(String url) => _api.getBytes(url.replaceFirst('/api/v1', ''));
}

final profileRepositoryProvider = Provider<ProfileRepository>(
  (ref) => ApiProfileRepository(ref.watch(apiClientProvider)),
);
