import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/api_error.dart';
import '../../../../core/widgets/form_section.dart';
import '../../../auth/presentation/auth_widgets.dart';
import '../../application/profile_providers.dart';
import '../../data/profile_models.dart';

/// Who the user wants to see: genders, age range, distance and (optionally) relationship goals.
class PreferencesStep extends ConsumerStatefulWidget {
  const PreferencesStep({super.key, required this.initial, required this.submitLabel, required this.onDone});

  final DiscoveryPreferences? initial;
  final String submitLabel;
  final VoidCallback onDone;

  @override
  ConsumerState<PreferencesStep> createState() => _PreferencesStepState();
}

class _PreferencesStepState extends ConsumerState<PreferencesStep> {
  static const _maxAgeShown = 99;
  static const _maxDistanceShown = 200;

  late RangeValues _ages = RangeValues(
    (widget.initial?.minAge ?? 18).toDouble(),
    (widget.initial?.maxAge ?? 45).clamp(18, _maxAgeShown).toDouble(),
  );
  late double _distance = (widget.initial?.maxDistanceKm ?? 50).clamp(1, _maxDistanceShown).toDouble();
  late final Set<Gender> _interestedIn = {...?widget.initial?.interestedIn};
  late final Set<RelationshipGoal> _goals = {...?widget.initial?.relationshipGoals};
  bool _showMissing = false;
  bool _busy = false;
  Object? _error;

  Future<void> _submit() async {
    if (_interestedIn.isEmpty) {
      setState(() => _showMissing = true);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref
          .read(myProfileProvider.notifier)
          .updatePreferences(
            DiscoveryPreferences(
              minAge: _ages.start.round(),
              maxAge: _ages.end.round(),
              maxDistanceKm: _distance.round(),
              interestedIn: _interestedIn,
              relationshipGoals: _goals,
            ),
          );
      widget.onDone();
    } catch (e) {
      if (mounted) setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (_error != null) ...[FormErrorBanner(message: errorMessage(_error!)), const SizedBox(height: AppSpacing.lg)],
        FormSection(
          title: 'Show me',
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Wrap(
                spacing: AppSpacing.sm,
                runSpacing: AppSpacing.sm,
                children: [
                  for (final g in Gender.values)
                    FilterChip(
                      label: Text(g.label),
                      selected: _interestedIn.contains(g),
                      onSelected: (on) => setState(() {
                        on ? _interestedIn.add(g) : _interestedIn.remove(g);
                        if (on) _showMissing = false;
                      }),
                    ),
                ],
              ),
              if (_showMissing)
                Padding(
                  padding: const EdgeInsets.only(top: AppSpacing.sm),
                  child: Text('Choose at least one.', style: text.bodySmall?.copyWith(color: context.colors.error)),
                ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        FormSection(
          title: 'Age',
          trailing: _Value('${_ages.start.round()} – ${_ages.end.round()}'),
          child: RangeSlider(
            values: _ages,
            min: 18,
            max: _maxAgeShown.toDouble(),
            divisions: _maxAgeShown - 18,
            labels: RangeLabels('${_ages.start.round()}', '${_ages.end.round()}'),
            onChanged: (v) => setState(() => _ages = v),
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        FormSection(
          title: 'Maximum distance',
          trailing: _Value('${_distance.round()} km'),
          child: Slider(
            value: _distance,
            min: 1,
            max: _maxDistanceShown.toDouble(),
            divisions: _maxDistanceShown - 1,
            label: '${_distance.round()} km',
            onChanged: (v) => setState(() => _distance = v),
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        FormSection(
          title: 'Looking for',
          subtitle: 'Optional. Leave empty to see everyone.',
          child: Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              for (final g in RelationshipGoal.values)
                FilterChip(
                  label: Text(g.label),
                  selected: _goals.contains(g),
                  onSelected: (on) => setState(() => on ? _goals.add(g) : _goals.remove(g)),
                ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.xl),
        BusyButton(label: widget.submitLabel, busy: _busy, onPressed: _submit),
      ],
    );
  }
}

/// The current value of a slider, shown as a pill beside the section title.
class _Value extends StatelessWidget {
  const _Value(this.value);

  final String value;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.md, vertical: AppSpacing.xs),
      decoration: BoxDecoration(color: context.colors.primarySoft, borderRadius: BorderRadius.circular(AppRadius.pill)),
      child: Text(
        value,
        style: Theme.of(
          context,
        ).textTheme.labelLarge?.copyWith(color: context.colors.primary, fontWeight: FontWeight.w700),
      ),
    );
  }
}
