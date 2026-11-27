import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../app/router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../settings/presentation/settings_screens.dart' show verificationProvider;
import '../../data/profile_models.dart';

/// A tip that would make the profile stronger, with the screen that fixes it.
class ProfileTip {
  const ProfileTip(this.icon, this.text, this.route);

  final IconData icon;
  final String text;
  final String route;
}

/// The most useful improvements first. Each is based on what the profile is actually missing.
List<ProfileTip> profileTips(MyProfile profile, {required bool verified}) => [
  if (profile.photos.length < 3)
    ProfileTip(
      Icons.add_a_photo_outlined,
      'Add ${3 - profile.photos.length} more photo${profile.photos.length == 2 ? '' : 's'}. '
      'Profiles with 3 or more photos get more likes.',
      AppRoutes.editStep(OnboardingStep.photos),
    ),
  if (profile.prompts.isEmpty)
    const ProfileTip(
      Icons.format_quote_rounded,
      'Answer a prompt so people have something to reply to.',
      AppRoutes.editPrompts,
    ),
  if (profile.basics?.bio == null)
    ProfileTip(Icons.edit_note_rounded, 'Write a short bio about yourself.', AppRoutes.editStep(OnboardingStep.basics)),
  if (!verified)
    const ProfileTip(
      Icons.verified_outlined,
      'Get verified so people know your photos are really you.',
      AppRoutes.settingsVerification,
    ),
  if (profile.prompts.isNotEmpty && profile.prompts.length < 3)
    const ProfileTip(
      Icons.format_quote_rounded,
      'Answer another prompt to show more of your personality.',
      AppRoutes.editPrompts,
    ),
];

/// "Make your profile stand out": up to three tips. Hidden when there's nothing left to improve.
class ProfileTips extends ConsumerWidget {
  const ProfileTips({super.key, required this.profile});

  final MyProfile profile;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final verification = ref.watch(verificationProvider).value;
    // Until the status is known, don't suggest verifying (it may already be done).
    final tips = profileTips(profile, verified: verification?.verified ?? true).take(3).toList();
    if (tips.isEmpty) return const SizedBox.shrink();
    final text = Theme.of(context).textTheme;
    return Container(
      margin: const EdgeInsets.only(bottom: AppSpacing.md),
      padding: const EdgeInsets.all(AppSpacing.lg),
      decoration: BoxDecoration(color: context.colors.primarySoft, borderRadius: BorderRadius.circular(AppRadius.lg)),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.tips_and_updates_outlined, color: context.colors.primary, size: 20),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: Text(
                  'Make your profile stand out',
                  style: text.titleSmall?.copyWith(color: context.colors.primary),
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.sm),
          for (final tip in tips)
            InkWell(
              onTap: () => context.push(tip.route),
              borderRadius: BorderRadius.circular(AppRadius.sm),
              child: Padding(
                padding: const EdgeInsets.symmetric(vertical: AppSpacing.sm),
                child: Row(
                  children: [
                    Icon(tip.icon, size: 20, color: context.colors.ink),
                    const SizedBox(width: AppSpacing.md),
                    Expanded(child: Text(tip.text, style: text.bodyMedium)),
                    Icon(Icons.chevron_right_rounded, color: context.colors.inkMuted),
                  ],
                ),
              ),
            ),
        ],
      ),
    );
  }
}
