import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../../app/router.dart';
import '../../../core/auth/session_controller.dart';
import '../../../core/auth/token_storage.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/theme/theme_mode.dart';
import '../../../core/widgets/api_error.dart';
import '../../../core/widgets/form_section.dart';
import '../../../core/widgets/state_views.dart';
import '../../profile/presentation/steps/photos_step.dart';
import '../data/phone_contacts.dart';
import '../data/settings_repository.dart';

final privacyProvider = FutureProvider.autoDispose<PrivacySettings>(
  (ref) => ref.watch(settingsRepositoryProvider).privacy(),
  retry: (_, _) => null,
);
final verificationProvider = FutureProvider.autoDispose<VerificationState>(
  (ref) => ref.watch(settingsRepositoryProvider).verification(),
  retry: (_, _) => null,
);
final premiumStatusProvider = FutureProvider.autoDispose<PremiumStatus>(
  (ref) => ref.watch(settingsRepositoryProvider).premium(),
  retry: (_, _) => null,
);
final premiumPlansProvider = FutureProvider.autoDispose<List<PremiumPlan>>(
  (ref) => ref.watch(settingsRepositoryProvider).plans(),
  retry: (_, _) => null,
);
final blockedUsersProvider = FutureProvider.autoDispose<List<BlockedUser>>(
  (ref) => ref.watch(settingsRepositoryProvider).blocked(),
  retry: (_, _) => null,
);

class SettingsScreen extends ConsumerWidget {
  const SettingsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final verification = ref.watch(verificationProvider).value;
    final premium = ref.watch(premiumStatusProvider).value;
    return Scaffold(
      appBar: AppBar(title: const Text('Settings')),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.sm, AppSpacing.lg, AppSpacing.xxl),
        children: [
          const _AppearanceGroup(),
          SettingsGroup(
            title: 'Profile',
            children: [
              SettingsItem(
                icon: Icons.lock_outline_rounded,
                tint: const Color(0xFF5B5FC7),
                title: 'Privacy',
                subtitle: 'Who can find you and what they see',
                onTap: () => context.push(AppRoutes.settingsPrivacy),
              ),
              SettingsItem(
                icon: Icons.verified_outlined,
                tint: context.colors.verified,
                title: 'Get verified',
                subtitle: 'Show others your photos are really you',
                status: switch (verification) {
                  VerificationState(verified: true) => StatusPill('Verified', color: context.colors.verified),
                  VerificationState(status: 'PENDING') => StatusPill('In review', color: context.colors.warning),
                  _ => null,
                },
                onTap: () => context.push(AppRoutes.settingsVerification),
              ),
              SettingsItem(
                icon: Icons.workspace_premium_outlined,
                tint: context.colors.warning,
                title: 'Premium',
                subtitle: 'Unlimited likes and see who likes you',
                status: premium == null
                    ? null
                    : premium.active
                    ? StatusPill('Active', color: context.colors.success)
                    : StatusPill('Free plan', color: context.colors.inkMuted),
                onTap: () => context.push(AppRoutes.premium),
              ),
            ],
          ),
          SettingsGroup(
            title: 'Safety',
            children: [
              SettingsItem(
                icon: Icons.block_rounded,
                tint: const Color(0xFF6B6570),
                title: 'Blocked people',
                subtitle: "People who can't see or message you",
                onTap: () => context.push(AppRoutes.settingsBlocked),
              ),
            ],
          ),
          SettingsGroup(
            title: 'Your data',
            children: [
              SettingsItem(
                icon: Icons.download_outlined,
                tint: context.colors.success,
                title: 'Download my data',
                subtitle: 'A copy of everything we store about you',
                onTap: () => context.push(AppRoutes.settingsExport),
              ),
            ],
          ),
          SettingsGroup(
            title: 'Account',
            children: [
              SettingsItem(
                icon: Icons.pause_circle_outline_rounded,
                tint: context.colors.warning,
                title: 'Deactivate account',
                subtitle: 'Hide your profile until you sign in again',
                onTap: () => _deactivate(context, ref),
              ),
              SettingsItem(
                icon: Icons.delete_forever_outlined,
                tint: context.colors.error,
                title: 'Delete account',
                subtitle: 'Permanently remove your account',
                destructive: true,
                onTap: () => _delete(context, ref),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Future<void> _deactivate(BuildContext context, WidgetRef ref) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => _ActionDialog(
        icon: Icons.pause_circle_outline_rounded,
        color: context.colors.warning,
        softColor: context.colors.warningSoft,
        title: 'Deactivate your account?',
        message:
            'Your profile is hidden from everyone and you are signed out on all devices. '
            'Sign in again whenever you want to come back.',
        confirmLabel: 'Deactivate',
        onConfirm: () => Navigator.pop(context, true),
      ),
    );
    if (confirmed != true || !context.mounted) return;
    try {
      await ref.read(settingsRepositoryProvider).deactivate();
      await _signOutLocally(ref);
    } catch (e) {
      if (context.mounted) showErrorSnackBar(context, e);
    }
  }

  Future<void> _delete(BuildContext context, WidgetRef ref) async {
    final password = await showDialog<String>(context: context, builder: (_) => const _DeleteDialog());
    if (password == null || !context.mounted) return;
    try {
      await ref.read(settingsRepositoryProvider).deleteAccount(password);
      await _signOutLocally(ref);
    } catch (e) {
      if (context.mounted) showErrorSnackBar(context, e);
    }
  }

  /// The server already ended every session; forget the tokens on this device.
  static Future<void> _signOutLocally(WidgetRef ref) async {
    await ref.read(tokenStorageProvider).clear();
    ref.read(sessionControllerProvider.notifier).sessionExpired();
  }
}

/// Appearance: follow the phone, or always light or dark. Remembered on this device.
class _AppearanceGroup extends ConsumerWidget {
  const _AppearanceGroup();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final mode = ref.watch(themeModeProvider);
    return SettingsGroup(
      title: 'Appearance',
      children: [
        Padding(
          padding: const EdgeInsets.all(AppSpacing.md),
          child: SizedBox(
            width: double.infinity,
            child: SegmentedButton<ThemeMode>(
              showSelectedIcon: false,
              segments: const [
                ButtonSegment(
                  value: ThemeMode.system,
                  icon: Icon(Icons.brightness_auto_outlined),
                  label: Text('System'),
                ),
                ButtonSegment(value: ThemeMode.light, icon: Icon(Icons.light_mode_outlined), label: Text('Light')),
                ButtonSegment(value: ThemeMode.dark, icon: Icon(Icons.dark_mode_outlined), label: Text('Dark')),
              ],
              selected: {mode},
              onSelectionChanged: (s) => ref.read(themeModeProvider.notifier).set(s.first),
            ),
          ),
        ),
      ],
    );
  }
}

/// A titled card of settings rows, separated by thin dividers.
class SettingsGroup extends StatelessWidget {
  const SettingsGroup({super.key, required this.title, required this.children});

  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(AppSpacing.xs, AppSpacing.xl, AppSpacing.xs, AppSpacing.sm),
          child: Text(
            title.toUpperCase(),
            style: Theme.of(context).textTheme.labelMedium?.copyWith(
              color: context.colors.inkMuted,
              letterSpacing: 0.8,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
        Material(
          color: context.colors.surface,
          clipBehavior: Clip.antiAlias,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppRadius.lg),
            side: BorderSide(color: context.colors.border),
          ),
          child: Column(
            children: [
              for (var i = 0; i < children.length; i++) ...[
                if (i > 0) const Divider(height: 1, indent: 68),
                children[i],
              ],
            ],
          ),
        ),
      ],
    );
  }
}

/// One settings row: a tinted icon tile, title, subtitle and an optional status pill.
class SettingsItem extends StatelessWidget {
  const SettingsItem({
    super.key,
    required this.icon,
    required this.tint,
    required this.title,
    this.subtitle,
    this.status,
    this.destructive = false,
    required this.onTap,
  });

  final IconData icon;
  final Color tint;
  final String title;
  final String? subtitle;
  final Widget? status;
  final bool destructive;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.md),
        child: Row(
          children: [
            Container(
              width: 36,
              height: 36,
              decoration: BoxDecoration(
                color: tint.withValues(alpha: 0.12),
                borderRadius: BorderRadius.circular(AppRadius.md),
              ),
              child: Icon(icon, size: 20, color: tint),
            ),
            const SizedBox(width: AppSpacing.lg),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: text.titleSmall?.copyWith(
                      fontWeight: FontWeight.w600,
                      color: destructive ? context.colors.error : context.colors.ink,
                    ),
                  ),
                  if (subtitle != null) ...[
                    const SizedBox(height: 2),
                    Text(subtitle!, style: text.bodySmall?.copyWith(color: context.colors.inkMuted)),
                  ],
                ],
              ),
            ),
            if (status != null) ...[const SizedBox(width: AppSpacing.sm), status!],
            const SizedBox(width: AppSpacing.xs),
            Icon(Icons.chevron_right_rounded, color: destructive ? context.colors.error : context.colors.inkSubtle),
          ],
        ),
      ),
    );
  }
}

/// A small rounded label such as "Verified" or "Free plan".
class StatusPill extends StatelessWidget {
  const StatusPill(this.label, {super.key, required this.color});

  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.sm, vertical: 3),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.1),
        borderRadius: BorderRadius.circular(AppRadius.pill),
      ),
      child: Text(
        label,
        style: Theme.of(context).textTheme.labelSmall?.copyWith(color: color, fontWeight: FontWeight.w600),
      ),
    );
  }
}

/// A confirmation dialog with an icon badge, a message, optional extra content,
/// and full-width Cancel / confirm buttons side by side.
class _ActionDialog extends StatelessWidget {
  const _ActionDialog({
    required this.icon,
    required this.color,
    required this.softColor,
    required this.title,
    required this.message,
    required this.confirmLabel,
    required this.onConfirm,
    this.child,
  });

  final IconData icon;
  final Color color;
  final Color softColor;
  final String title;
  final String message;
  final String confirmLabel;

  /// Null disables the confirm button.
  final VoidCallback? onConfirm;
  final Widget? child;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Dialog(
      backgroundColor: context.colors.surface,
      surfaceTintColor: Colors.transparent,
      insetPadding: const EdgeInsets.symmetric(horizontal: AppSpacing.xl, vertical: AppSpacing.xl),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(AppRadius.xl)),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 400),
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(AppSpacing.xl),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Center(
                child: Container(
                  width: 56,
                  height: 56,
                  decoration: BoxDecoration(color: softColor, shape: BoxShape.circle),
                  child: Icon(icon, color: color, size: 28),
                ),
              ),
              const SizedBox(height: AppSpacing.lg),
              Text(title, textAlign: TextAlign.center, style: text.titleLarge),
              const SizedBox(height: AppSpacing.sm),
              Text(
                message,
                textAlign: TextAlign.center,
                style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
              ),
              if (child != null) ...[const SizedBox(height: AppSpacing.lg), child!],
              const SizedBox(height: AppSpacing.xl),
              Row(
                children: [
                  Expanded(
                    child: OutlinedButton(
                      onPressed: () => Navigator.pop(context),
                      style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(48)),
                      child: const Text('Cancel'),
                    ),
                  ),
                  const SizedBox(width: AppSpacing.md),
                  Expanded(
                    child: FilledButton(
                      onPressed: onConfirm,
                      style: FilledButton.styleFrom(backgroundColor: color, minimumSize: const Size.fromHeight(48)),
                      child: Text(confirmLabel),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _DeleteDialog extends StatefulWidget {
  const _DeleteDialog();

  @override
  State<_DeleteDialog> createState() => _DeleteDialogState();
}

class _DeleteDialogState extends State<_DeleteDialog> {
  final _password = TextEditingController();
  bool _hidden = true;

  @override
  void dispose() {
    _password.dispose();
    super.dispose();
  }

  void _submit() {
    if (_password.text.isNotEmpty) Navigator.pop(context, _password.text);
  }

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return _ActionDialog(
      icon: Icons.delete_forever_outlined,
      color: context.colors.error,
      softColor: context.colors.errorSoft,
      title: 'Delete your account?',
      message: 'This cannot be undone.',
      confirmLabel: 'Delete forever',
      onConfirm: _password.text.isEmpty ? null : _submit,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Container(
            padding: const EdgeInsets.all(AppSpacing.md),
            decoration: BoxDecoration(
              color: context.colors.errorSoft,
              borderRadius: BorderRadius.circular(AppRadius.md),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text("What's deleted", style: text.labelLarge?.copyWith(color: context.colors.error)),
                const SizedBox(height: AppSpacing.xs),
                for (final item in const ['Your profile and photos', 'Your matches and messages', 'Your likes'])
                  Padding(
                    padding: const EdgeInsets.only(top: AppSpacing.xs),
                    child: Row(
                      children: [
                        Icon(Icons.close_rounded, size: 16, color: context.colors.error),
                        const SizedBox(width: AppSpacing.sm),
                        Expanded(
                          child: Text(item, style: text.bodySmall?.copyWith(color: context.colors.ink)),
                        ),
                      ],
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.lg),
          TextField(
            controller: _password,
            obscureText: _hidden,
            autofocus: true,
            textInputAction: TextInputAction.done,
            onSubmitted: (_) => _submit(),
            decoration: InputDecoration(
              labelText: 'Your password',
              helperText: 'Enter your password to confirm',
              prefixIcon: const Icon(Icons.lock_outline_rounded),
              suffixIcon: IconButton(
                tooltip: _hidden ? 'Show password' : 'Hide password',
                icon: Icon(_hidden ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                onPressed: () => setState(() => _hidden = !_hidden),
              ),
            ),
            onChanged: (_) => setState(() {}),
          ),
        ],
      ),
    );
  }
}

final hiddenContactsProvider = FutureProvider.autoDispose<HiddenContactsStatus>(
  (ref) => ref.watch(settingsRepositoryProvider).hiddenContacts(),
  retry: (_, _) => null,
);

/// "Hide me from my contacts". Needs the phone's address book, so it isn't offered in a browser.
class _HideFromContacts extends ConsumerStatefulWidget {
  const _HideFromContacts();

  @override
  ConsumerState<_HideFromContacts> createState() => _HideFromContactsState();
}

class _HideFromContactsState extends ConsumerState<_HideFromContacts> {
  bool _busy = false;

  Future<void> _toggle(bool on) async {
    setState(() => _busy = true);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final repo = ref.read(settingsRepositoryProvider);
      if (on) {
        final numbers = await ref.read(phoneContactsProvider).readNumbers();
        if (numbers == null) {
          messenger.showSnackBar(const SnackBar(content: Text('Allow access to contacts to use this.')));
          return;
        }
        final status = await repo.hideFromContacts(numbers);
        messenger.showSnackBar(
          SnackBar(
            content: Text(
              status.count == 1 ? "You're hidden from 1 contact." : "You're hidden from ${status.count} contacts.",
            ),
          ),
        );
      } else {
        await repo.stopHidingFromContacts();
      }
      ref.invalidate(hiddenContactsProvider);
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final status = ref.watch(hiddenContactsProvider).value;
    if (!ref.watch(phoneContactsProvider).supported || status == null || !status.available) {
      return const SizedBox.shrink();
    }
    return SettingsGroup(
      title: 'Contacts',
      children: [
        SwitchListTile(
          contentPadding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.xs),
          title: const Text('Hide me from my contacts'),
          subtitle: Text(
            status.enabled
                ? 'People whose numbers are in your contacts (${status.count}) don\'t see you, and you don\'t see them.'
                : "People in your phone's contacts won't see you in Discover, and you won't see them. "
                      'Numbers are never stored, only scrambled codes.',
          ),
          value: status.enabled,
          onChanged: _busy ? null : _toggle,
        ),
        if (status.enabled)
          ListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg),
            leading: const Icon(Icons.sync_rounded),
            title: const Text('Update from my contacts'),
            subtitle: const Text('Use this after adding new contacts.'),
            onTap: _busy ? null : () => _toggle(true),
          ),
      ],
    );
  }
}

class PrivacyScreen extends ConsumerWidget {
  const PrivacyScreen({super.key});

  Future<void> _save(BuildContext context, WidgetRef ref, PrivacySettings settings) async {
    try {
      await ref.read(settingsRepositoryProvider).updatePrivacy(settings);
      ref.invalidate(privacyProvider);
    } catch (e) {
      if (context.mounted) showErrorSnackBar(context, e);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final privacy = ref.watch(privacyProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Privacy')),
      body: switch (privacy) {
        AsyncData(:final value) => ListView(
          padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.sm, AppSpacing.lg, AppSpacing.xxl),
          children: [
            SettingsGroup(
              title: 'Visibility',
              children: [
                SwitchListTile(
                  contentPadding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.xs),
                  title: const Text('Show me in Discover'),
                  subtitle: const Text('When off, only your matches and people you like can see your profile.'),
                  value: value.visibility == ProfileVisibility.public,
                  onChanged: (on) => _save(
                    context,
                    ref,
                    value.copyWith(visibility: on ? ProfileVisibility.public : ProfileVisibility.matchesOnly),
                  ),
                ),
              ],
            ),
            SettingsGroup(
              title: 'On your profile',
              children: [
                SwitchListTile(
                  contentPadding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.xs),
                  title: const Text('Show my age'),
                  value: value.showAge,
                  onChanged: (on) => _save(context, ref, value.copyWith(showAge: on)),
                ),
                SwitchListTile(
                  contentPadding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.xs),
                  title: const Text('Show my distance'),
                  subtitle: const Text('Others only ever see a rough distance, never your location.'),
                  value: value.showDistance,
                  onChanged: (on) => _save(context, ref, value.copyWith(showDistance: on)),
                ),
                SwitchListTile(
                  contentPadding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.xs),
                  title: const Text('Show when I\'m active'),
                  subtitle: const Text('Others see "Active today" or "Active this week" on your profile.'),
                  value: value.showActivity,
                  onChanged: (on) => _save(context, ref, value.copyWith(showActivity: on)),
                ),
              ],
            ),
            const _HideFromContacts(),
            const SizedBox(height: AppSpacing.lg),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(Icons.info_outline_rounded, size: 18, color: context.colors.inkMuted),
                const SizedBox(width: AppSpacing.sm),
                Expanded(
                  child: Text(
                    'You can also make single photos visible to matches only: tap a photo in your profile.',
                    style: Theme.of(context).textTheme.bodySmall?.copyWith(color: context.colors.inkMuted),
                  ),
                ),
              ],
            ),
          ],
        ),
        AsyncError(:final error) => ErrorView(
          title: "Couldn't load your settings",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(privacyProvider),
        ),
        _ => const LoadingView(),
      },
    );
  }
}

class VerificationScreen extends ConsumerStatefulWidget {
  const VerificationScreen({super.key});

  @override
  ConsumerState<VerificationScreen> createState() => _VerificationScreenState();
}

class _VerificationScreenState extends ConsumerState<VerificationScreen> {
  bool _busy = false;

  Future<void> _takeSelfie() async {
    final path = await ref.read(photoPickerProvider)(ImageSource.camera);
    if (path == null) return;
    setState(() => _busy = true);
    try {
      await ref.read(settingsRepositoryProvider).submitSelfie(path);
      ref.invalidate(verificationProvider);
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(verificationProvider);
    final text = Theme.of(context).textTheme;
    return Scaffold(
      appBar: AppBar(title: const Text('Get verified')),
      body: switch (state) {
        AsyncData(:final value) => ListView(
          padding: const EdgeInsets.all(AppSpacing.xl),
          children: [
            Icon(
              value.verified ? Icons.verified_rounded : Icons.verified_outlined,
              size: 56,
              color: value.verified ? context.colors.verified : context.colors.inkSubtle,
            ),
            const SizedBox(height: AppSpacing.lg),
            Text(
              switch ((value.verified, value.status)) {
                (true, _) => "You're verified",
                (_, 'PENDING') => 'Waiting for review',
                (_, 'REJECTED') => 'Not approved yet',
                _ => 'Show people your photos are really you',
              },
              textAlign: TextAlign.center,
              style: text.titleLarge,
            ),
            const SizedBox(height: AppSpacing.md),
            Text(
              switch ((value.verified, value.status)) {
                (true, _) => 'Your profile shows the verified badge.',
                (_, 'PENDING') =>
                  'A moderator will compare your selfie with your profile photos. '
                      "We'll notify you when it's done.",
                (_, 'REJECTED') => '${value.rejectionReason ?? ''} You can try again with a new selfie.',
                _ =>
                  'Take a clear selfie of your face. A moderator compares it with your profile photos '
                      'and, if they match, your profile gets the verified badge.',
              },
              textAlign: TextAlign.center,
              style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
            ),
            const SizedBox(height: AppSpacing.md),
            Text(
              'This is a manual check by a person, not automated liveness detection. '
              'Your selfie is only used for this review and is never shown on your profile.',
              textAlign: TextAlign.center,
              style: text.bodySmall?.copyWith(color: context.colors.inkMuted),
            ),
            const SizedBox(height: AppSpacing.xl),
            if (!value.verified && value.status != 'PENDING')
              FilledButton.icon(
                onPressed: _busy ? null : _takeSelfie,
                icon: const Icon(Icons.photo_camera_front_outlined),
                label: Text(_busy ? 'Sending…' : 'Take a selfie'),
              ),
          ],
        ),
        AsyncError(:final error) => ErrorView(
          title: "Couldn't load your status",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(verificationProvider),
        ),
        _ => const LoadingView(),
      },
    );
  }
}

class PremiumScreen extends ConsumerWidget {
  const PremiumScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final status = ref.watch(premiumStatusProvider);
    final plans = ref.watch(premiumPlansProvider);
    final text = Theme.of(context).textTheme;
    final localizations = MaterialLocalizations.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Premium')),
      body: switch ((status, plans)) {
        (AsyncData(value: final s), AsyncData(value: final p)) => ListView(
          padding: const EdgeInsets.all(AppSpacing.xl),
          children: [
            Icon(Icons.workspace_premium_rounded, size: 56, color: context.colors.primary),
            const SizedBox(height: AppSpacing.lg),
            Text(
              s.active ? 'You have Premium' : 'Get more out of Dating App',
              textAlign: TextAlign.center,
              style: text.titleLarge,
            ),
            const SizedBox(height: AppSpacing.sm),
            Text(
              s.active
                  ? '${s.planName}${s.endsAt == null ? '' : ' · until ${localizations.formatMediumDate(s.endsAt!.toLocal())}'}'
                  : 'Free accounts get ${s.freeDailyLikes} likes a day and see how many people like them. '
                        'Premium gives unlimited likes and shows who likes you.',
              textAlign: TextAlign.center,
              style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
            ),
            const SizedBox(height: AppSpacing.xl),
            for (final plan in p)
              Card(
                child: ListTile(
                  title: Text(plan.name),
                  subtitle: Text(plan.description ?? '${plan.durationDays} days'),
                  trailing: Text(plan.price, style: text.titleMedium),
                ),
              ),
            if (!s.active) ...[
              const SizedBox(height: AppSpacing.lg),
              // Never pretend a purchase happened: buying needs the payment provider, which this version of
              // the app doesn't include yet.
              Text(
                'Buying Premium in the app is not available in this version.',
                textAlign: TextAlign.center,
                style: TextStyle(color: context.colors.inkMuted),
              ),
            ],
          ],
        ),
        (AsyncError(:final error), _) || (_, AsyncError(:final error)) => ErrorView(
          title: "Couldn't load Premium",
          message: errorMessage(error),
          onRetry: () {
            ref.invalidate(premiumStatusProvider);
            ref.invalidate(premiumPlansProvider);
          },
        ),
        _ => const LoadingView(),
      },
    );
  }
}

class BlockedScreen extends ConsumerWidget {
  const BlockedScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final blocked = ref.watch(blockedUsersProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Blocked people')),
      body: switch (blocked) {
        AsyncData(:final value) when value.isEmpty => Center(
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.xl),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                const IconBadge(icon: Icons.shield_outlined),
                const SizedBox(height: AppSpacing.lg),
                Text("You haven't blocked anyone", style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: AppSpacing.sm),
                Text(
                  "People you block can't see your profile or message you. "
                  "You can block someone from their profile or a chat.",
                  textAlign: TextAlign.center,
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(color: context.colors.inkMuted),
                ),
              ],
            ),
          ),
        ),
        AsyncData(:final value) => ListView(
          padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.sm, AppSpacing.lg, AppSpacing.xxl),
          children: [
            SettingsGroup(
              title: '${value.length} blocked',
              children: [
                for (final b in value)
                  ListTile(
                    leading: CircleAvatar(
                      backgroundColor: context.colors.surfaceMuted,
                      child: Text(
                        b.displayName.isEmpty ? '?' : b.displayName[0].toUpperCase(),
                        style: TextStyle(color: context.colors.inkMuted, fontWeight: FontWeight.w600),
                      ),
                    ),
                    title: Text(b.displayName),
                    trailing: OutlinedButton(
                      onPressed: () async {
                        try {
                          await ref.read(settingsRepositoryProvider).unblock(b.userId);
                          ref.invalidate(blockedUsersProvider);
                        } catch (e) {
                          if (context.mounted) showErrorSnackBar(context, e);
                        }
                      },
                      child: const Text('Unblock'),
                    ),
                  ),
              ],
            ),
          ],
        ),
        AsyncError(:final error) => ErrorView(
          title: "Couldn't load this list",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(blockedUsersProvider),
        ),
        _ => const LoadingView(),
      },
    );
  }
}

class ExportScreen extends ConsumerWidget {
  const ExportScreen({super.key});

  static final _export = FutureProvider.autoDispose<String>(
    (ref) => ref.watch(settingsRepositoryProvider).exportData(),
    retry: (_, _) => null,
  );

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final export = ref.watch(_export);
    return Scaffold(
      appBar: AppBar(
        title: const Text('Your data'),
        actions: [
          if (export.hasValue)
            IconButton(
              tooltip: 'Copy',
              icon: const Icon(Icons.copy_rounded),
              onPressed: () async {
                await Clipboard.setData(ClipboardData(text: export.value!));
                if (context.mounted) {
                  ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Copied to clipboard.')));
                }
              },
            ),
        ],
      ),
      body: switch (export) {
        AsyncData(:final value) => SingleChildScrollView(
          padding: const EdgeInsets.all(AppSpacing.lg),
          child: SelectableText(value, style: const TextStyle(fontFamily: 'monospace', fontSize: 12)),
        ),
        AsyncError(:final error) => ErrorView(
          title: "Couldn't prepare your data",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(_export),
        ),
        _ => const LoadingView(label: 'Preparing your data…'),
      },
    );
  }
}
