import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_colors.dart';
import '../../application/profile_providers.dart';

/// Shows a profile photo. Photos are private, so the bytes are fetched through the authenticated API
/// client (which also refreshes an expired token) instead of a plain network image.
class ProfilePhotoImage extends ConsumerWidget {
  const ProfilePhotoImage({super.key, required this.url, this.fit = BoxFit.cover});

  final String url;
  final BoxFit fit;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final bytes = ref.watch(photoBytesProvider(url));
    return bytes.when(
      data: (b) => Image.memory(b, fit: fit, gaplessPlayback: true),
      loading: () => ColoredBox(color: context.colors.surfaceMuted),
      error: (_, _) => ColoredBox(
        color: context.colors.surfaceMuted,
        child: Center(child: Icon(Icons.broken_image_outlined, color: context.colors.inkSubtle)),
      ),
    );
  }
}
