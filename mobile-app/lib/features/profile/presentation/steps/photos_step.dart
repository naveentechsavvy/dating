import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:image_picker/image_picker.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/api_error.dart';
import '../../../auth/presentation/auth_widgets.dart';
import '../../application/profile_providers.dart';
import '../../data/profile_models.dart';
import '../widgets/profile_photo.dart';
import '../../../settings/data/settings_repository.dart';

/// Picks an image file and returns its path, or null if the user cancelled. Replaceable in tests.
typedef PhotoPicker = Future<String?> Function(ImageSource source);

final photoPickerProvider = Provider<PhotoPicker>(
  (ref) => (source) async {
    // Downscaled on the device to save upload time; the server re-encodes and strips metadata anyway.
    final file = await ImagePicker().pickImage(source: source, maxWidth: 2048, maxHeight: 2048, imageQuality: 90);
    return file?.path;
  },
);

/// Up to 6 photos. The first is the main photo; tap a photo to make it main or remove it.
class PhotosStep extends ConsumerStatefulWidget {
  const PhotosStep({super.key, required this.photos, required this.submitLabel, required this.onDone});

  static const maxPhotos = 6;

  final List<ProfilePhoto> photos;
  final String submitLabel;
  final VoidCallback onDone;

  @override
  ConsumerState<PhotosStep> createState() => _PhotosStepState();
}

class _PhotosStepState extends ConsumerState<PhotosStep> {
  bool _busy = false;

  Future<void> _run(Future<void> Function() action) async {
    setState(() => _busy = true);
    try {
      await action();
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _add() async {
    final source = await showModalBottomSheet<ImageSource>(
      context: context,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(Icons.photo_library_outlined),
              title: const Text('Choose from gallery'),
              onTap: () => Navigator.pop(context, ImageSource.gallery),
            ),
            ListTile(
              leading: const Icon(Icons.photo_camera_outlined),
              title: const Text('Take a photo'),
              onTap: () => Navigator.pop(context, ImageSource.camera),
            ),
          ],
        ),
      ),
    );
    if (source == null) return;
    final path = await ref.read(photoPickerProvider)(source);
    if (path == null) return;
    await _run(() => ref.read(myProfileProvider.notifier).uploadPhoto(path));
  }

  Future<void> _manage(ProfilePhoto photo) async {
    final action = await showModalBottomSheet<String>(
      context: context,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            if (!photo.primary)
              ListTile(
                leading: const Icon(Icons.star_outline_rounded),
                title: const Text('Make main photo'),
                onTap: () => Navigator.pop(context, 'main'),
              ),
            ListTile(
              leading: Icon(photo.matchesOnly ? Icons.public_rounded : Icons.lock_outline_rounded),
              title: Text(photo.matchesOnly ? 'Show to everyone' : 'Show only to my matches'),
              onTap: () => Navigator.pop(context, 'privacy'),
            ),
            ListTile(
              leading: Icon(Icons.delete_outline_rounded, color: context.colors.error),
              title: Text('Remove photo', style: TextStyle(color: context.colors.error)),
              onTap: () => Navigator.pop(context, 'delete'),
            ),
          ],
        ),
      ),
    );
    final notifier = ref.read(myProfileProvider.notifier);
    switch (action) {
      case 'main':
        await _run(() => notifier.makeMainPhoto(photo.id));
      case 'delete':
        await _run(() => notifier.deletePhoto(photo.id));
      case 'privacy':
        await _run(() async {
          await ref.read(settingsRepositoryProvider).setPhotoPrivacy(photo.id, matchesOnly: !photo.matchesOnly);
          ref.invalidate(myProfileProvider);
        });
    }
  }

  @override
  Widget build(BuildContext context) {
    final photos = widget.photos;
    final text = Theme.of(context).textTheme;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          'Add at least 1 photo, up to ${PhotosStep.maxPhotos}. Your first photo is your main photo. '
          'Location data inside photos is removed when you upload them.',
          style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
        ),
        const SizedBox(height: AppSpacing.lg),
        GridView.count(
          crossAxisCount: 3,
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          mainAxisSpacing: AppSpacing.sm,
          crossAxisSpacing: AppSpacing.sm,
          childAspectRatio: 3 / 4,
          children: [
            for (final photo in photos) _PhotoTile(photo: photo, onTap: _busy ? null : () => _manage(photo)),
            if (photos.length < PhotosStep.maxPhotos) _AddTile(busy: _busy, onTap: _busy ? null : _add),
          ],
        ),
        const SizedBox(height: AppSpacing.xl),
        BusyButton(
          label: widget.submitLabel,
          busy: false,
          onPressed: photos.isNotEmpty && !_busy ? widget.onDone : null,
        ),
      ],
    );
  }
}

class _PhotoTile extends StatelessWidget {
  const _PhotoTile({required this.photo, required this.onTap});

  final ProfilePhoto photo;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      label: photo.primary ? 'Main photo' : 'Photo ${photo.position + 1}',
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(AppRadius.md),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(AppRadius.md),
          child: Stack(
            fit: StackFit.expand,
            children: [
              ProfilePhotoImage(url: photo.url),
              if (photo.matchesOnly)
                const Positioned(right: 6, top: 6, child: Icon(Icons.lock_rounded, size: 18, color: Colors.white)),
              if (photo.primary)
                Positioned(
                  left: 6,
                  top: 6,
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                    decoration: BoxDecoration(
                      color: context.colors.primary,
                      borderRadius: BorderRadius.circular(AppRadius.pill),
                    ),
                    child: Text('Main', style: TextStyle(color: context.colors.onPrimary, fontSize: 12)),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}

class _AddTile extends StatelessWidget {
  const _AddTile({required this.busy, required this.onTap});

  final bool busy;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: context.colors.surfaceMuted,
      borderRadius: BorderRadius.circular(AppRadius.md),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(AppRadius.md),
        child: Center(
          child: busy
              ? const SizedBox.square(dimension: 24, child: CircularProgressIndicator(strokeWidth: 2.5))
              : Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.add_a_photo_outlined, color: context.colors.inkMuted),
                    SizedBox(height: AppSpacing.xs),
                    Text('Add photo', style: TextStyle(color: context.colors.inkMuted)),
                  ],
                ),
        ),
      ),
    );
  }
}
