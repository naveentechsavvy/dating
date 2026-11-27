import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/api_error.dart';
import '../../../../core/widgets/state_views.dart';
import '../../../auth/presentation/auth_widgets.dart';
import '../../application/profile_providers.dart';
import '../../data/profile_models.dart';

class InterestsStep extends ConsumerStatefulWidget {
  const InterestsStep({super.key, required this.initial, required this.submitLabel, required this.onDone});

  static const min = 3;
  static const max = 10;

  final List<Interest> initial;
  final String submitLabel;
  final VoidCallback onDone;

  @override
  ConsumerState<InterestsStep> createState() => _InterestsStepState();
}

class _InterestsStepState extends ConsumerState<InterestsStep> {
  late final Set<int> _selected = widget.initial.map((i) => i.id).toSet();
  bool _busy = false;
  Object? _error;

  void _toggle(int id) {
    setState(() {
      if (_selected.contains(id)) {
        _selected.remove(id);
      } else if (_selected.length < InterestsStep.max) {
        _selected.add(id);
      }
    });
  }

  Future<void> _submit() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(myProfileProvider.notifier).updateInterests(_selected);
      widget.onDone();
    } catch (e) {
      if (mounted) setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final catalog = ref.watch(interestCatalogProvider);
    final text = Theme.of(context).textTheme;
    return catalog.when(
      loading: () => const Padding(padding: EdgeInsets.all(AppSpacing.xxl), child: LoadingView()),
      error: (e, _) => ErrorView(
        title: "Couldn't load interests",
        message: errorMessage(e),
        onRetry: () => ref.invalidate(interestCatalogProvider),
      ),
      data: (interests) {
        final byCategory = <String, List<Interest>>{};
        for (final i in interests) {
          byCategory.putIfAbsent(i.category, () => []).add(i);
        }
        final count = _selected.length;
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (_error != null) ...[
              FormErrorBanner(message: errorMessage(_error!)),
              const SizedBox(height: AppSpacing.lg),
            ],
            Container(
              padding: const EdgeInsets.all(AppSpacing.md),
              decoration: BoxDecoration(
                color: count >= InterestsStep.min ? context.colors.successSoft : context.colors.primarySoft,
                borderRadius: BorderRadius.circular(AppRadius.md),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    children: [
                      Icon(
                        count >= InterestsStep.min ? Icons.check_circle_rounded : Icons.touch_app_outlined,
                        size: 20,
                        color: count >= InterestsStep.min ? context.colors.success : context.colors.primary,
                      ),
                      const SizedBox(width: AppSpacing.sm),
                      Expanded(
                        child: Text(
                          count >= InterestsStep.min
                              ? 'Nice! You can add up to ${InterestsStep.max - count} more.'
                              : 'Choose at least ${InterestsStep.min - count} more.',
                          style: text.bodyMedium?.copyWith(fontWeight: FontWeight.w500),
                        ),
                      ),
                      Text(
                        '$count of ${InterestsStep.max} selected',
                        style: text.bodySmall?.copyWith(color: context.colors.inkMuted),
                      ),
                    ],
                  ),
                  const SizedBox(height: AppSpacing.sm),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(AppRadius.pill),
                    child: LinearProgressIndicator(
                      value: count / InterestsStep.max,
                      minHeight: 4,
                      backgroundColor: context.colors.surface,
                      color: count >= InterestsStep.min ? context.colors.success : context.colors.primary,
                    ),
                  ),
                ],
              ),
            ),
            for (final entry in byCategory.entries) ...[
              const SizedBox(height: AppSpacing.xl),
              Text(
                entry.key.toUpperCase(),
                style: text.labelMedium?.copyWith(
                  color: context.colors.inkMuted,
                  letterSpacing: 1.1,
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: AppSpacing.sm),
              Wrap(
                spacing: AppSpacing.sm,
                runSpacing: AppSpacing.sm,
                children: [
                  for (final i in entry.value)
                    FilterChip(
                      label: Text(i.name),
                      selected: _selected.contains(i.id),
                      onSelected: _selected.contains(i.id) || count < InterestsStep.max ? (_) => _toggle(i.id) : null,
                    ),
                ],
              ),
            ],
            const SizedBox(height: AppSpacing.xl),
            BusyButton(label: widget.submitLabel, busy: _busy, onPressed: count >= InterestsStep.min ? _submit : null),
          ],
        );
      },
    );
  }
}
