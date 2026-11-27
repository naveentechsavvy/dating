import 'package:flutter/material.dart';

import '../theme/app_colors.dart';

/// On wide screens (a browser on a laptop, a tablet) the app is shown as a centred, phone-width column
/// instead of stretching every form and card across the window. Phones are unaffected.
class ResponsiveFrame extends StatelessWidget {
  const ResponsiveFrame({super.key, required this.child});

  static const maxWidth = 480.0;

  /// Below this window width the app simply fills the screen.
  static const _frameFrom = 640.0;

  final Widget child;

  @override
  Widget build(BuildContext context) {
    final media = MediaQuery.of(context);
    if (media.size.width < _frameFrom) return child;
    return ColoredBox(
      color: context.colors.surfaceMuted,
      child: Center(
        child: DecoratedBox(
          decoration: BoxDecoration(
            color: context.colors.background,
            boxShadow: [BoxShadow(color: context.colors.shadow, blurRadius: 24, offset: Offset(0, 4))],
          ),
          child: ClipRect(
            child: SizedBox(
              width: maxWidth,
              child: MediaQuery(
                // Widgets inside lay out for the column's width, not the window's.
                data: media.copyWith(size: Size(maxWidth, media.size.height)),
                child: child,
              ),
            ),
          ),
        ),
      ),
    );
  }
}
