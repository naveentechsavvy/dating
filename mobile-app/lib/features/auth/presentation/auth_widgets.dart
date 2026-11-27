import 'dart:async';

import 'package:flutter/material.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../data/auth_repository.dart';

/// Scrollable, padded page with a title and subtitle, used by every auth screen.
class AuthScaffold extends StatelessWidget {
  const AuthScaffold({super.key, required this.title, this.subtitle, required this.children});

  final String title;
  final String? subtitle;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Scaffold(
      appBar: AppBar(),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(AppSpacing.xl, AppSpacing.sm, AppSpacing.xl, AppSpacing.xl),
          children: [
            Text(title, style: text.headlineMedium),
            if (subtitle != null) ...[
              const SizedBox(height: AppSpacing.sm),
              Text(subtitle!, style: text.bodyLarge?.copyWith(color: context.colors.inkMuted)),
            ],
            const SizedBox(height: AppSpacing.xl),
            ...children,
          ],
        ),
      ),
    );
  }
}

/// A primary button that shows a spinner and ignores taps while [busy].
class BusyButton extends StatelessWidget {
  const BusyButton({super.key, required this.label, required this.busy, required this.onPressed});

  final String label;
  final bool busy;
  final VoidCallback? onPressed; // null disables the button

  @override
  Widget build(BuildContext context) {
    return FilledButton(
      onPressed: busy ? null : onPressed,
      child: busy
          ? const SizedBox.square(dimension: 22, child: CircularProgressIndicator(strokeWidth: 2.5))
          : Text(label),
    );
  }
}

class PasswordField extends StatefulWidget {
  const PasswordField({
    super.key,
    required this.controller,
    this.label = 'Password',
    this.helperText,
    this.errorText,
    this.validator,
    this.autofillHints = const [AutofillHints.password],
    this.onSubmitted,
  });

  final TextEditingController controller;
  final String label;
  final String? helperText;
  final String? errorText;
  final FormFieldValidator<String>? validator;
  final Iterable<String> autofillHints;
  final ValueChanged<String>? onSubmitted;

  @override
  State<PasswordField> createState() => _PasswordFieldState();
}

class _PasswordFieldState extends State<PasswordField> {
  bool _obscured = true;

  @override
  Widget build(BuildContext context) {
    return TextFormField(
      controller: widget.controller,
      obscureText: _obscured,
      autofillHints: widget.autofillHints,
      validator: widget.validator,
      onFieldSubmitted: widget.onSubmitted,
      decoration: InputDecoration(
        labelText: widget.label,
        helperText: widget.helperText,
        helperMaxLines: 2,
        errorText: widget.errorText,
        suffixIcon: IconButton(
          tooltip: _obscured ? 'Show password' : 'Hide password',
          icon: Icon(_obscured ? Icons.visibility_outlined : Icons.visibility_off_outlined),
          onPressed: () => setState(() => _obscured = !_obscured),
        ),
      ),
    );
  }
}

/// Client-side checks that mirror the backend rules, so most mistakes are caught before a request.
abstract final class AuthValidators {
  static String? identifier(String? value) {
    final v = value?.trim() ?? '';
    if (v.isEmpty) return 'Enter your email or phone number.';
    if (v.contains('@')) {
      return RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]{2,}$').hasMatch(v) ? null : 'Enter a valid email address.';
    }
    final digits = v.replaceAll(RegExp(r'[\s().-]'), '');
    return RegExp(r'^\+[1-9][0-9]{6,14}$').hasMatch(digits)
        ? null
        : 'Use an email, or a phone number with country code (e.g. +91 98765 43210).';
  }

  static const passwordRule = 'At least 8 characters, including a letter and a number.';

  static String? newPassword(String? value) {
    final v = value ?? '';
    final ok = v.length >= 8 && RegExp(r'\p{L}', unicode: true).hasMatch(v) && RegExp(r'\d').hasMatch(v);
    return ok ? null : passwordRule;
  }

  static String? requiredPassword(String? value) => (value == null || value.isEmpty) ? 'Enter your password.' : null;

  static String? code(String? value) => RegExp(r'^\d{6}$').hasMatch(value ?? '') ? null : 'Enter the 6-digit code.';
}

/// "Resend code" with a countdown until the server allows another send.
class ResendCodeButton extends StatefulWidget {
  const ResendCodeButton({super.key, required this.challenge, required this.onResend});

  final OtpChallenge challenge;

  /// Requests a new code and returns the new challenge.
  final Future<OtpChallenge> Function() onResend;

  @override
  State<ResendCodeButton> createState() => _ResendCodeButtonState();
}

class _ResendCodeButtonState extends State<ResendCodeButton> {
  Timer? _timer;
  late DateTime _availableAt = widget.challenge.resendAvailableAt;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _startCountdown();
  }

  /// Ticks once a second until resending is allowed, then stops.
  void _startCountdown() {
    _timer?.cancel();
    _timer = Timer.periodic(const Duration(seconds: 1), (timer) {
      if (!mounted) return;
      setState(() {});
      if (!_availableAt.isAfter(DateTime.now())) timer.cancel();
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _resend() async {
    setState(() => _busy = true);
    try {
      final next = await widget.onResend();
      if (!mounted) return;
      setState(() => _availableAt = next.resendAvailableAt);
      _startCountdown();
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(SnackBar(content: Text('A new code was sent to ${next.maskedDestination}.')));
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final remaining = _availableAt.difference(DateTime.now()).inSeconds;
    final waiting = remaining > 0;
    return TextButton(
      onPressed: waiting || _busy ? null : _resend,
      child: Text(waiting ? 'Resend code in ${remaining}s' : 'Resend code'),
    );
  }
}
