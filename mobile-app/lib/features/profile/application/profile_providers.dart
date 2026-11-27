import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/auth/session_controller.dart';
import '../data/profile_models.dart';
import '../data/profile_repository.dart';

/// The signed-in user's profile. Mutations replace the state with the server's response, so the
/// screen always shows what was actually saved. Errors from mutations are thrown to the caller (the form
/// shows them) and leave the current state untouched.
class MyProfileController extends AsyncNotifier<MyProfile> {
  ProfileRepository get _repo => ref.read(profileRepositoryProvider);

  @override
  Future<MyProfile> build() {
    // Rebuild (and drop the previous user's data) whenever the session changes.
    ref.watch(sessionControllerProvider);
    return ref.watch(profileRepositoryProvider).getMyProfile();
  }

  Future<void> updateBasics(BasicsInput input) async => state = AsyncData(await _repo.updateBasics(input));

  Future<void> updatePreferences(DiscoveryPreferences preferences) async =>
      state = AsyncData(await _repo.updatePreferences(preferences));

  Future<void> updateInterests(Set<int> ids) async => state = AsyncData(await _repo.updateInterests(ids));

  Future<void> updateLocation({required double latitude, required double longitude, required String city}) async =>
      state = AsyncData(await _repo.updateLocation(latitude: latitude, longitude: longitude, city: city));

  Future<void> updatePrompts(List<({int promptId, String answer})> answers) async =>
      state = AsyncData(await _repo.updatePrompts(answers));

  Future<void> uploadPhoto(String filePath) => _photosChanged(_repo.uploadPhoto(filePath));

  Future<void> deletePhoto(String photoId) => _photosChanged(_repo.deletePhoto(photoId));

  /// Moves [photoId] to the front, making it the main photo.
  Future<void> makeMainPhoto(String photoId) {
    final ids = state.requireValue.photos.map((p) => p.id).toList()
      ..remove(photoId)
      ..insert(0, photoId);
    return _photosChanged(_repo.reorderPhotos(ids));
  }

  /// Photo calls return only photos; completion may have changed, so the full profile is reloaded.
  Future<void> _photosChanged(Future<List<ProfilePhoto>> call) async {
    final photos = await call;
    final current = state.value;
    if (current != null) state = AsyncData(current.withPhotos(photos));
    state = AsyncData(await _repo.getMyProfile());
  }
}

final myProfileProvider = AsyncNotifierProvider<MyProfileController, MyProfile>(
  MyProfileController.new,
  retry: (_, _) => null,
);

final promptCatalogProvider = FutureProvider.autoDispose<List<Prompt>>(
  (ref) => ref.watch(profileRepositoryProvider).listPrompts(),
  retry: (_, _) => null,
);

final interestCatalogProvider = FutureProvider.autoDispose<List<Interest>>(
  (ref) => ref.watch(profileRepositoryProvider).listInterests(),
  retry: (_, _) => null,
);

/// Photo bytes, fetched with the access token. A photo id's bytes never change, so they are kept in memory.
final photoBytesProvider = FutureProvider.family<Uint8List, String>(
  (ref, url) async => Uint8List.fromList(await ref.watch(profileRepositoryProvider).photoBytes(url)),
  retry: (_, _) => null,
);
