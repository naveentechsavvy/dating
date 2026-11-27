import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/api_error.dart';
import '../../../../core/widgets/form_section.dart';
import '../../../auth/presentation/auth_widgets.dart';
import '../../application/profile_providers.dart';
import '../../data/profile_models.dart';
import '../../data/profile_repository.dart';

/// Name, birthday, gender, goal and optional details.
class BasicsStep extends ConsumerStatefulWidget {
  const BasicsStep({super.key, required this.initial, required this.submitLabel, required this.onDone});

  final ProfileBasics? initial;
  final String submitLabel;
  final VoidCallback onDone;

  @override
  ConsumerState<BasicsStep> createState() => _BasicsStepState();
}

class _BasicsStepState extends ConsumerState<BasicsStep> {
  final _formKey = GlobalKey<FormState>();
  late final _name = TextEditingController(text: widget.initial?.displayName);
  late final _bio = TextEditingController(text: widget.initial?.bio);
  late final _education = TextEditingController(text: widget.initial?.education);
  late final _profession = TextEditingController(text: widget.initial?.profession);
  late DateTime? _birthDate = widget.initial?.birthDate;
  late Gender? _gender = widget.initial?.gender;
  late RelationshipGoal? _goal = widget.initial?.relationshipGoal;
  bool _showMissing = false;
  bool _busy = false;
  Object? _error;

  @override
  void dispose() {
    for (final c in [_name, _bio, _education, _profession]) {
      c.dispose();
    }
    super.dispose();
  }

  static DateTime get _latestAllowedBirthDate {
    final now = DateTime.now();
    return DateTime(now.year - 18, now.month, now.day);
  }

  static int _ageOn(DateTime birthDate) {
    final now = DateTime.now();
    final hadBirthday = now.month > birthDate.month || (now.month == birthDate.month && now.day >= birthDate.day);
    return now.year - birthDate.year - (hadBirthday ? 0 : 1);
  }

  Future<void> _pickBirthDate() async {
    final latest = _latestAllowedBirthDate;
    final picked = await showDatePicker(
      context: context,
      initialDate: _birthDate ?? DateTime(latest.year - 7, latest.month, latest.day),
      firstDate: DateTime(1900),
      lastDate: latest,
      helpText: 'Your date of birth',
    );
    if (picked != null) setState(() => _birthDate = picked);
  }

  Future<void> _submit() async {
    final valid = _formKey.currentState!.validate();
    setState(() => _showMissing = _birthDate == null || _gender == null);
    if (!valid || _birthDate == null || _gender == null) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref
          .read(myProfileProvider.notifier)
          .updateBasics(
            BasicsInput(
              displayName: _name.text.trim(),
              birthDate: _birthDate!,
              gender: _gender!,
              bio: _bio.text,
              education: _education.text,
              profession: _profession.text,
              relationshipGoal: _goal,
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
    final scheme = Theme.of(context).colorScheme;
    final localizations = MaterialLocalizations.of(context);
    return Form(
      key: _formKey,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (_error != null) ...[
            FormErrorBanner(message: errorMessage(_error!)),
            const SizedBox(height: AppSpacing.lg),
          ],
          FormSection(
            title: 'The basics',
            subtitle: 'Your name and age are shown on your profile.',
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                TextFormField(
                  controller: _name,
                  textCapitalization: TextCapitalization.words,
                  maxLength: 50,
                  decoration: InputDecoration(
                    labelText: 'First name',
                    prefixIcon: const Icon(Icons.badge_outlined),
                    errorText: fieldError(_error, 'displayName'),
                  ),
                  validator: (v) => (v == null || v.trim().isEmpty) ? 'Enter your name.' : null,
                ),
                const SizedBox(height: AppSpacing.xs),
                InkWell(
                  onTap: _pickBirthDate,
                  borderRadius: BorderRadius.circular(AppRadius.md),
                  child: InputDecorator(
                    isEmpty: _birthDate == null,
                    decoration: InputDecoration(
                      labelText: 'Date of birth',
                      prefixIcon: const Icon(Icons.cake_outlined),
                      suffixIcon: const Icon(Icons.calendar_month_outlined),
                      errorText: _showMissing && _birthDate == null ? 'Choose your date of birth.' : null,
                    ),
                    child: Text(
                      _birthDate == null
                          ? ''
                          : '${localizations.formatMediumDate(_birthDate!)}  ·  ${_ageOn(_birthDate!)} years',
                    ),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.lg),
          FormSection(
            title: 'I am a',
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Wrap(
                  spacing: AppSpacing.sm,
                  runSpacing: AppSpacing.sm,
                  children: [
                    for (final g in Gender.values)
                      ChoiceChip(
                        label: Text(g.label),
                        selected: _gender == g,
                        onSelected: (_) => setState(() => _gender = g),
                      ),
                  ],
                ),
                if (_showMissing && _gender == null)
                  Padding(
                    padding: const EdgeInsets.only(top: AppSpacing.sm),
                    child: Text('Choose one.', style: text.bodySmall?.copyWith(color: scheme.error)),
                  ),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.lg),
          FormSection(
            title: 'More about you',
            subtitle: 'Optional, but it gives people something to talk about.',
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                DropdownButtonFormField<RelationshipGoal?>(
                  initialValue: _goal,
                  isExpanded: true,
                  decoration: const InputDecoration(
                    labelText: 'Looking for',
                    prefixIcon: Icon(Icons.favorite_border_rounded),
                  ),
                  items: [
                    const DropdownMenuItem(value: null, child: Text('Prefer not to say')),
                    for (final g in RelationshipGoal.values) DropdownMenuItem(value: g, child: Text(g.label)),
                  ],
                  onChanged: (g) => setState(() => _goal = g),
                ),
                const SizedBox(height: AppSpacing.lg),
                TextFormField(
                  controller: _bio,
                  maxLength: 500,
                  minLines: 3,
                  maxLines: 6,
                  decoration: const InputDecoration(
                    labelText: 'About me',
                    hintText: 'A few words about you, what you enjoy, what makes you laugh…',
                    alignLabelWithHint: true,
                  ),
                ),
                const SizedBox(height: AppSpacing.xs),
                TextFormField(
                  controller: _profession,
                  maxLength: 120,
                  decoration: const InputDecoration(labelText: 'Work', prefixIcon: Icon(Icons.work_outline_rounded)),
                ),
                const SizedBox(height: AppSpacing.xs),
                TextFormField(
                  controller: _education,
                  maxLength: 120,
                  decoration: const InputDecoration(labelText: 'Education', prefixIcon: Icon(Icons.school_outlined)),
                ),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.xl),
          BusyButton(label: widget.submitLabel, busy: _busy, onPressed: _submit),
        ],
      ),
    );
  }
}
