import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../app/router.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../data/auth_repository.dart';
import 'auth_widgets.dart';
import 'verify_code_screen.dart';

class ForgotPasswordScreen extends ConsumerStatefulWidget {
  const ForgotPasswordScreen({super.key});

  @override
  ConsumerState<ForgotPasswordScreen> createState() => _ForgotPasswordScreenState();
}

class _ForgotPasswordScreenState extends ConsumerState<ForgotPasswordScreen> {
  final _formKey = GlobalKey<FormState>();
  final _identifier = TextEditingController();
  bool _busy = false;
  Object? _error;

  @override
  void dispose() {
    _identifier.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!_formKey.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final challenge = await ref.read(authRepositoryProvider).forgotPassword(_identifier.text.trim());
      if (mounted) await context.push(AppRoutes.resetPassword, extra: challenge);
    } catch (e) {
      if (mounted) setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AuthScaffold(
      title: 'Reset your password',
      subtitle: "Enter the email or phone number on your account. If it's registered, we'll send a code.",
      children: [
        Form(
          key: _formKey,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (_error != null) ...[
                FormErrorBanner(message: errorMessage(_error!)),
                const SizedBox(height: AppSpacing.lg),
              ],
              TextFormField(
                controller: _identifier,
                keyboardType: TextInputType.emailAddress,
                decoration: InputDecoration(
                  labelText: 'Email or phone number',
                  errorText: fieldError(_error, 'identifier'),
                ),
                validator: AuthValidators.identifier,
                onFieldSubmitted: (_) => _submit(),
              ),
              const SizedBox(height: AppSpacing.xl),
              BusyButton(label: 'Send code', busy: _busy, onPressed: _submit),
            ],
          ),
        ),
      ],
    );
  }
}

class ResetPasswordScreen extends ConsumerStatefulWidget {
  const ResetPasswordScreen({super.key, required this.challenge});

  final OtpChallenge challenge;

  @override
  ConsumerState<ResetPasswordScreen> createState() => _ResetPasswordScreenState();
}

class _ResetPasswordScreenState extends ConsumerState<ResetPasswordScreen> {
  final _formKey = GlobalKey<FormState>();
  final _code = TextEditingController();
  final _password = TextEditingController();
  late OtpChallenge _challenge = widget.challenge;
  bool _busy = false;
  Object? _error;

  @override
  void dispose() {
    _code.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!_formKey.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref
          .read(authRepositoryProvider)
          .resetPassword(challengeId: _challenge.challengeId, code: _code.text, newPassword: _password.text);
      if (!mounted) return;
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(const SnackBar(content: Text('Password updated. Sign in with your new password.')));
      context.go(AppRoutes.login);
    } catch (e) {
      if (mounted) setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<OtpChallenge> _resend() async {
    final next = await ref.read(authRepositoryProvider).resendCode(_challenge.challengeId);
    setState(() => _challenge = next);
    return next;
  }

  @override
  Widget build(BuildContext context) {
    return AuthScaffold(
      title: 'Choose a new password',
      subtitle:
          'Enter the code sent to ${_challenge.maskedDestination}. '
          'This signs you out on all your devices.',
      children: [
        Form(
          key: _formKey,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (_error != null) ...[
                FormErrorBanner(message: errorMessage(_error!)),
                const SizedBox(height: AppSpacing.lg),
              ],
              CodeField(controller: _code),
              const SizedBox(height: AppSpacing.lg),
              PasswordField(
                controller: _password,
                label: 'New password',
                helperText: AuthValidators.passwordRule,
                errorText: fieldError(_error, 'newPassword'),
                autofillHints: const [AutofillHints.newPassword],
                validator: AuthValidators.newPassword,
              ),
              const SizedBox(height: AppSpacing.xl),
              BusyButton(label: 'Update password', busy: _busy, onPressed: _submit),
              const SizedBox(height: AppSpacing.sm),
              ResendCodeButton(challenge: _challenge, onResend: _resend),
            ],
          ),
        ),
      ],
    );
  }
}
