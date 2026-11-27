import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_spacing.dart';

/// A titled card that groups related fields in a form.
class FormSection extends StatelessWidget {
  const FormSection({super.key, required this.title, this.subtitle, this.trailing, required this.child});

  final String title;
  final String? subtitle;

  /// Shown at the right of the title, e.g. the current value of a slider.
  final Widget? trailing;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Container(
      padding: const EdgeInsets.all(AppSpacing.lg),
      decoration: BoxDecoration(
        color: context.colors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        border: Border.all(color: context.colors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(child: Text(title, style: text.titleMedium)),
              ?trailing,
            ],
          ),
          if (subtitle != null) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(subtitle!, style: text.bodySmall?.copyWith(color: context.colors.inkMuted)),
          ],
          const SizedBox(height: AppSpacing.md),
          child,
        ],
      ),
    );
  }
}

/// A soft circular badge with an icon, used at the top of onboarding steps and empty states.
class IconBadge extends StatelessWidget {
  const IconBadge({super.key, required this.icon, this.size = 56});

  final IconData icon;
  final double size;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(color: context.colors.primarySoft, shape: BoxShape.circle),
      child: Icon(icon, color: context.colors.primary, size: size * 0.48),
    );
  }
}
