import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/api_error.dart';
import '../../../../core/widgets/form_section.dart';
import '../../../auth/presentation/auth_widgets.dart';
import '../../application/profile_providers.dart';
import '../../data/device_location.dart';
import '../../data/profile_models.dart';

/// Approximate location (for distance) and the city name other people will see.
class LocationStep extends ConsumerStatefulWidget {
  const LocationStep({super.key, required this.initial, required this.submitLabel, required this.onDone});

  final ProfileLocation? initial;
  final String submitLabel;
  final VoidCallback onDone;

  @override
  ConsumerState<LocationStep> createState() => _LocationStepState();
}

class _LocationStepState extends ConsumerState<LocationStep> {
  final _formKey = GlobalKey<FormState>();
  late final _city = TextEditingController(text: widget.initial?.city);
  late LocationFound? _found = widget.initial == null
      ? null
      : LocationFound(widget.initial!.latitude, widget.initial!.longitude);
  LocationProblem? _problem;
  bool _locating = false;
  bool _busy = false;
  Object? _error;

  @override
  void dispose() {
    _city.dispose();
    super.dispose();
  }

  Future<void> _locate() async {
    setState(() {
      _locating = true;
      _problem = null;
    });
    final result = await ref.read(deviceLocationProvider).current();
    if (!mounted) return;
    setState(() {
      _locating = false;
      switch (result) {
        case LocationFound():
          _found = result;
        case LocationUnavailable(:final problem):
          _problem = problem;
      }
    });
  }

  Future<void> _submit() async {
    if (!_formKey.currentState!.validate() || _found == null) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref
          .read(myProfileProvider.notifier)
          .updateLocation(latitude: _found!.latitude, longitude: _found!.longitude, city: _city.text.trim());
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
    final device = ref.read(deviceLocationProvider);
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
            title: 'Your location',
            subtitle:
                'Rounded to about 1 km. Others only ever see your city and a rough distance, '
                'never your position.',
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (_found != null)
                  Container(
                    padding: const EdgeInsets.fromLTRB(AppSpacing.md, AppSpacing.xs, AppSpacing.xs, AppSpacing.xs),
                    decoration: BoxDecoration(
                      color: context.colors.successSoft,
                      borderRadius: BorderRadius.circular(AppRadius.md),
                    ),
                    child: Row(
                      children: [
                        Icon(Icons.check_circle_rounded, color: context.colors.success, size: 20),
                        const SizedBox(width: AppSpacing.sm),
                        Expanded(
                          child: Text(
                            'Location set',
                            style: text.bodyMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                              color: context.colors.success,
                            ),
                          ),
                        ),
                        TextButton.icon(
                          onPressed: _locating ? null : _locate,
                          icon: _locating
                              ? const SizedBox.square(dimension: 16, child: CircularProgressIndicator(strokeWidth: 2))
                              : const Icon(Icons.my_location_rounded, size: 18),
                          label: const Text('Update'),
                        ),
                      ],
                    ),
                  )
                else
                  FilledButton.tonalIcon(
                    onPressed: _locating ? null : _locate,
                    icon: _locating
                        ? const SizedBox.square(dimension: 18, child: CircularProgressIndicator(strokeWidth: 2))
                        : const Icon(Icons.my_location_rounded),
                    label: const Text('Use my current location'),
                  ),
                if (_problem != null) ...[
                  const SizedBox(height: AppSpacing.md),
                  _ProblemMessage(problem: _problem!, device: device),
                ],
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.lg),
          FormSection(
            title: 'City',
            subtitle: 'Shown on your profile.',
            child: TextFormField(
              controller: _city,
              textCapitalization: TextCapitalization.words,
              maxLength: 100,
              decoration: InputDecoration(
                labelText: 'City',
                prefixIcon: const Icon(Icons.location_city_outlined),
                errorText: fieldError(_error, 'city'),
              ),
              validator: (v) => (v == null || v.trim().isEmpty) ? 'Enter your city.' : null,
            ),
          ),
          const SizedBox(height: AppSpacing.xl),
          BusyButton(label: widget.submitLabel, busy: _busy, onPressed: _found == null ? null : _submit),
        ],
      ),
    );
  }
}

class _ProblemMessage extends StatelessWidget {
  const _ProblemMessage({required this.problem, required this.device});

  final LocationProblem problem;
  final DeviceLocation device;

  @override
  Widget build(BuildContext context) {
    final (message, actionLabel, action) = switch (problem) {
      LocationProblem.serviceDisabled => (
        'Location services are off.',
        'Open location settings',
        device.openLocationSettings,
      ),
      LocationProblem.deniedForever => (
        'Location access is blocked for Dating App.',
        'Open app settings',
        device.openAppSettings,
      ),
      LocationProblem.denied => ('Location permission is needed to continue.', null, null),
      LocationProblem.failed => ("Couldn't get your location. Try again.", null, null),
    };
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        FormErrorBanner(message: message),
        if (actionLabel != null && action != null) TextButton(onPressed: () => action(), child: Text(actionLabel)),
      ],
    );
  }
}
