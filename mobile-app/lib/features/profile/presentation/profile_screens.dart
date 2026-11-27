import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../app/router.dart';
import '../../../core/auth/session_controller.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../../../core/widgets/form_section.dart';
import '../../../core/widgets/state_views.dart';
import '../../explore/presentation/main_shell.dart';
import '../application/profile_providers.dart';
import '../data/profile_models.dart';
import 'steps/basics_step.dart';
import 'steps/interests_step.dart';
import 'steps/location_step.dart';
import 'steps/photos_step.dart';
import 'steps/preferences_step.dart';
import 'prompts_screen.dart';
import 'widgets/profile_photo.dart';
import 'widgets/profile_tips.dart';

const _stepTitles = {
  OnboardingStep.basics: ('About you', 'This is how you appear to others.'),
  OnboardingStep.photos: ('Add photos', 'Profiles with clear photos of your face get more matches.'),
  OnboardingStep.interests: ('Your interests', 'Pick what you love so we can find people like you.'),
  OnboardingStep.preferences: ('Who you want to meet', 'You can change this any time.'),
  OnboardingStep.location: ('Where you are', 'Used to show people near you.'),
};

const _stepIcons = {
  OnboardingStep.basics: Icons.person_outline_rounded,
  OnboardingStep.photos: Icons.photo_camera_outlined,
  OnboardingStep.interests: Icons.interests_outlined,
  OnboardingStep.preferences: Icons.favorite_border_rounded,
  OnboardingStep.location: Icons.location_on_outlined,
};

/// One segment per onboarding step; finished and current steps are filled.
class _StepProgress extends StatelessWidget {
  const _StepProgress({required this.current, required this.total});

  final int current;
  final int total;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'Step ${current + 1} of $total',
      child: Row(
        children: [
          for (var i = 0; i < total; i++) ...[
            if (i > 0) const SizedBox(width: AppSpacing.xs),
            Expanded(
              child: AnimatedContainer(
                duration: const Duration(milliseconds: 250),
                height: 4,
                decoration: BoxDecoration(
                  color: i <= current ? context.colors.primary : context.colors.primarySoft,
                  borderRadius: BorderRadius.circular(AppRadius.pill),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// The form for one step, shared by onboarding and editing.
Widget buildStepForm(
  OnboardingStep step,
  MyProfile profile, {
  required String submitLabel,
  required VoidCallback onDone,
}) {
  return switch (step) {
    OnboardingStep.basics => BasicsStep(initial: profile.basics, submitLabel: submitLabel, onDone: onDone),
    OnboardingStep.photos => PhotosStep(photos: profile.photos, submitLabel: submitLabel, onDone: onDone),
    OnboardingStep.interests => InterestsStep(initial: profile.interests, submitLabel: submitLabel, onDone: onDone),
    OnboardingStep.preferences => PreferencesStep(
      initial: profile.preferences,
      submitLabel: submitLabel,
      onDone: onDone,
    ),
    OnboardingStep.location => LocationStep(initial: profile.location, submitLabel: submitLabel, onDone: onDone),
  };
}

/// Signed-in landing screen: onboarding until the profile is complete, then the user's profile.
class HomeScreen extends ConsumerWidget {
  const HomeScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final profile = ref.watch(myProfileProvider);
    return switch (profile) {
      AsyncData(:final value) =>
        value.completion.complete ? MainShell(profile: value) : OnboardingScreen(profile: value),
      AsyncError(:final error) => Scaffold(
        appBar: AppBar(actions: const [_SignOutButton()]),
        body: ErrorView(
          title: "Couldn't load your profile",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(myProfileProvider),
        ),
      ),
      _ => const Scaffold(body: LoadingView()),
    };
  }
}

class OnboardingScreen extends ConsumerStatefulWidget {
  const OnboardingScreen({super.key, required this.profile});

  final MyProfile profile;

  @override
  ConsumerState<OnboardingScreen> createState() => _OnboardingScreenState();
}

class _OnboardingScreenState extends ConsumerState<OnboardingScreen> {
  // Kept locally (not derived on every rebuild) so the photos step doesn't jump ahead after the first upload.
  late OnboardingStep _step = widget.profile.completion.nextStep ?? OnboardingStep.basics;

  void _next() {
    // Read the provider: the saved profile is there before this widget is rebuilt with it.
    final next = ref.read(myProfileProvider).value?.completion.nextStep;
    if (next != null) setState(() => _step = next);
  }

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    final index = OnboardingStep.values.indexOf(_step);
    final total = OnboardingStep.values.length;
    final (title, subtitle) = _stepTitles[_step]!;
    return Scaffold(
      appBar: AppBar(
        automaticallyImplyLeading: false,
        leading: index == 0
            ? null
            : IconButton(
                tooltip: 'Previous step',
                icon: const Icon(Icons.arrow_back_rounded),
                onPressed: () => setState(() => _step = OnboardingStep.values[index - 1]),
              ),
        title: Text(
          'Step ${index + 1} of $total',
          style: text.titleSmall?.copyWith(color: context.colors.primary, fontWeight: FontWeight.w700),
        ),
        actions: const [_SignOutButton()],
        bottom: PreferredSize(
          preferredSize: const Size.fromHeight(12),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(AppSpacing.xl, 0, AppSpacing.xl, AppSpacing.sm),
            child: _StepProgress(current: index, total: total),
          ),
        ),
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(AppSpacing.xl, AppSpacing.lg, AppSpacing.xl, AppSpacing.xxl),
          children: [
            Row(
              children: [
                IconBadge(icon: _stepIcons[_step]!, size: 48),
                const SizedBox(width: AppSpacing.lg),
                Expanded(child: Text(title, style: text.headlineMedium)),
              ],
            ),
            const SizedBox(height: AppSpacing.md),
            Text(subtitle, style: text.bodyLarge?.copyWith(color: context.colors.inkMuted)),
            const SizedBox(height: AppSpacing.xl),
            KeyedSubtree(
              key: ValueKey(_step),
              child: buildStepForm(_step, widget.profile, submitLabel: 'Continue', onDone: _next),
            ),
          ],
        ),
      ),
    );
  }
}

/// Edits one section of a completed profile.
class EditStepScreen extends ConsumerWidget {
  const EditStepScreen({super.key, required this.step});

  final OnboardingStep step;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final profile = ref.watch(myProfileProvider).value;
    final (title, _) = _stepTitles[step]!;
    return Scaffold(
      appBar: AppBar(title: Text(title)),
      body: profile == null
          ? const LoadingView()
          : SafeArea(
              child: ListView(
                padding: const EdgeInsets.all(AppSpacing.xl),
                children: [
                  buildStepForm(
                    step,
                    profile,
                    submitLabel: step == OnboardingStep.photos ? 'Done' : 'Save',
                    onDone: () => context.pop(),
                  ),
                ],
              ),
            ),
    );
  }
}

class MyProfileScreen extends StatelessWidget {
  const MyProfileScreen({super.key, required this.profile});

  final MyProfile profile;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    final basics = profile.basics!;
    final prefs = profile.preferences!;
    final mainPhoto = profile.photos.where((p) => p.primary).firstOrNull ?? profile.photos.firstOrNull;
    void edit(OnboardingStep step) => context.push(AppRoutes.editStep(step));

    return Scaffold(
      appBar: AppBar(
        title: const Text('My profile'),
        actions: [
          IconButton(
            tooltip: 'Settings',
            icon: const Icon(Icons.settings_outlined),
            onPressed: () => context.push(AppRoutes.settings),
          ),
          const _SignOutButton(),
        ],
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(AppSpacing.xl, AppSpacing.sm, AppSpacing.xl, AppSpacing.xxl),
          children: [
            // Header: main photo, name, age and city.
            Row(
              children: [
                Container(
                  width: 88,
                  height: 88,
                  padding: const EdgeInsets.all(3),
                  decoration: BoxDecoration(color: context.colors.primarySoft, shape: BoxShape.circle),
                  child: ClipOval(
                    child: mainPhoto == null
                        ? ColoredBox(
                            color: context.colors.surfaceMuted,
                            child: Icon(Icons.person_rounded, size: 40, color: context.colors.inkSubtle),
                          )
                        : ProfilePhotoImage(url: mainPhoto.url),
                  ),
                ),
                const SizedBox(width: AppSpacing.lg),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        '${basics.displayName}, ${basics.age}',
                        style: text.headlineSmall?.copyWith(fontWeight: FontWeight.w700),
                      ),
                      if (profile.location != null) ...[
                        const SizedBox(height: AppSpacing.xs),
                        Row(
                          children: [
                            Icon(Icons.location_on_outlined, size: 16, color: context.colors.inkMuted),
                            const SizedBox(width: AppSpacing.xs),
                            Flexible(
                              child: Text(
                                profile.location!.city,
                                overflow: TextOverflow.ellipsis,
                                style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
                              ),
                            ),
                          ],
                        ),
                      ],
                      const SizedBox(height: AppSpacing.sm),
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: AppSpacing.sm, vertical: 2),
                        decoration: BoxDecoration(
                          color: context.colors.successSoft,
                          borderRadius: BorderRadius.circular(AppRadius.pill),
                        ),
                        child: Text(
                          'Profile complete',
                          style: text.labelSmall?.copyWith(color: context.colors.success, fontWeight: FontWeight.w600),
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: AppSpacing.xl),
            ProfileTips(profile: profile),
            _Section(
              icon: Icons.photo_library_outlined,
              title: 'Photos',
              trailing: '${profile.photos.length} of ${PhotosStep.maxPhotos}',
              onEdit: () => edit(OnboardingStep.photos),
              child: Wrap(
                spacing: AppSpacing.sm,
                runSpacing: AppSpacing.sm,
                children: [
                  for (final photo in profile.photos)
                    ClipRRect(
                      borderRadius: BorderRadius.circular(AppRadius.sm),
                      child: SizedBox(width: 64, height: 84, child: ProfilePhotoImage(url: photo.url)),
                    ),
                ],
              ),
            ),
            _Section(
              icon: Icons.person_outline_rounded,
              title: 'About you',
              onEdit: () => edit(OnboardingStep.basics),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  _Detail(icon: Icons.wc_rounded, text: basics.gender.label),
                  if (basics.relationshipGoal != null)
                    _Detail(
                      icon: Icons.favorite_border_rounded,
                      text: 'Looking for ${basics.relationshipGoal!.label.toLowerCase()}',
                    ),
                  if (basics.profession != null) _Detail(icon: Icons.work_outline_rounded, text: basics.profession!),
                  if (basics.education != null) _Detail(icon: Icons.school_outlined, text: basics.education!),
                  if (basics.bio != null) ...[
                    const SizedBox(height: AppSpacing.sm),
                    Text(basics.bio!, style: text.bodyMedium),
                  ],
                ],
              ),
            ),
            _Section(
              icon: Icons.format_quote_rounded,
              title: 'Prompts',
              trailing: '${profile.prompts.length} of ${PromptsScreen.maxPrompts}',
              onEdit: () => context.push(AppRoutes.editPrompts),
              child: profile.prompts.isEmpty
                  ? Text(
                      'Answer a few prompts to give people an easy way to start a chat.',
                      style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
                    )
                  : Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        for (final p in profile.prompts)
                          Padding(
                            padding: const EdgeInsets.only(bottom: AppSpacing.sm),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(p.prompt, style: text.labelMedium?.copyWith(color: context.colors.inkMuted)),
                                Text(p.answer, style: text.bodyLarge),
                              ],
                            ),
                          ),
                      ],
                    ),
            ),
            _Section(
              icon: Icons.interests_outlined,
              title: 'Interests',
              onEdit: () => edit(OnboardingStep.interests),
              child: Wrap(
                spacing: AppSpacing.sm,
                runSpacing: AppSpacing.sm,
                children: [for (final i in profile.interests) Chip(label: Text(i.name))],
              ),
            ),
            _Section(
              icon: Icons.tune_rounded,
              title: 'Who you want to meet',
              onEdit: () => edit(OnboardingStep.preferences),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  _Detail(icon: Icons.people_outline_rounded, text: prefs.interestedIn.map((g) => g.label).join(', ')),
                  _Detail(icon: Icons.cake_outlined, text: 'Ages ${prefs.minAge}–${prefs.maxAge}'),
                  _Detail(icon: Icons.near_me_outlined, text: 'Within ${prefs.maxDistanceKm} km'),
                ],
              ),
            ),
            _Section(
              icon: Icons.location_on_outlined,
              title: 'Location',
              onEdit: () => edit(OnboardingStep.location),
              child: Text(profile.location?.city ?? 'Not set'),
            ),
          ],
        ),
      ),
    );
  }
}

/// One line of profile detail with a small leading icon.
class _Detail extends StatelessWidget {
  const _Detail({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: AppSpacing.xs),
      child: Row(
        children: [
          Icon(icon, size: 18, color: context.colors.inkMuted),
          const SizedBox(width: AppSpacing.sm),
          Expanded(child: Text(text)),
        ],
      ),
    );
  }
}

class _Section extends StatelessWidget {
  const _Section({required this.icon, required this.title, required this.onEdit, required this.child, this.trailing});

  final IconData icon;
  final String title;
  final String? trailing;
  final VoidCallback onEdit;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Padding(
      padding: const EdgeInsets.only(bottom: AppSpacing.md),
      child: Card(
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: onEdit,
          child: Padding(
            padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.md, AppSpacing.sm, AppSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Icon(icon, size: 20, color: context.colors.primary),
                    const SizedBox(width: AppSpacing.sm),
                    Expanded(child: Text(title, style: text.titleMedium)),
                    if (trailing != null)
                      Text(trailing!, style: text.bodySmall?.copyWith(color: context.colors.inkMuted)),
                    TextButton(onPressed: onEdit, child: const Text('Edit')),
                  ],
                ),
                const SizedBox(height: AppSpacing.xs),
                Padding(
                  padding: const EdgeInsets.only(right: AppSpacing.sm),
                  child: child,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _SignOutButton extends ConsumerWidget {
  const _SignOutButton();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return IconButton(
      tooltip: 'Sign out',
      icon: const Icon(Icons.logout_rounded),
      onPressed: () async {
        final confirmed = await showDialog<bool>(
          context: context,
          builder: (context) => AlertDialog(
            title: const Text('Sign out?'),
            actions: [
              TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancel')),
              FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Sign out')),
            ],
          ),
        );
        if (confirmed ?? false) await ref.read(sessionControllerProvider.notifier).signOut();
      },
    );
  }
}
