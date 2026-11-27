import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_spacing.dart';

/// Centered loading indicator with an optional label.
class LoadingView extends StatelessWidget {
  const LoadingView({super.key, this.label});

  final String? label;

  @override
  Widget build(BuildContext context) {
    return Center(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          const SizedBox.square(dimension: 28, child: CircularProgressIndicator(strokeWidth: 2.5)),
          if (label != null) ...[
            const SizedBox(height: AppSpacing.lg),
            Text(label!, style: Theme.of(context).textTheme.bodyMedium?.copyWith(color: context.colors.inkMuted)),
          ],
        ],
      ),
    );
  }
}

/// Error message with a retry action. [onRetry] is required so the button always does something.
class ErrorView extends StatelessWidget {
  const ErrorView({super.key, required this.title, required this.message, required this.onRetry, this.details});

  final String title;
  final String message;
  final VoidCallback onRetry;

  /// Optional technical detail (e.g. a request id) shown in small text for support.
  final String? details;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Center(
      child: Padding(
        padding: AppSpacing.screen,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 56,
              height: 56,
              decoration: BoxDecoration(color: context.colors.errorSoft, shape: BoxShape.circle),
              child: Icon(Icons.cloud_off_rounded, color: context.colors.error),
            ),
            const SizedBox(height: AppSpacing.lg),
            Text(title, style: textTheme.titleMedium, textAlign: TextAlign.center),
            const SizedBox(height: AppSpacing.sm),
            Text(
              message,
              style: textTheme.bodyMedium?.copyWith(color: context.colors.inkMuted),
              textAlign: TextAlign.center,
            ),
            if (details != null) ...[
              const SizedBox(height: AppSpacing.sm),
              Text(details!, style: textTheme.bodySmall?.copyWith(color: context.colors.inkSubtle)),
            ],
            const SizedBox(height: AppSpacing.xl),
            OutlinedButton.icon(
              onPressed: onRetry,
              icon: const Icon(Icons.refresh_rounded),
              label: const Text('Try again'),
            ),
          ],
        ),
      ),
    );
  }
}
