import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/auth/session_controller.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../data/auth_repository.dart';
import 'auth_widgets.dart';

/// 6-digit code field shared by sign-up verification and password reset.
class CodeField extends StatelessWidget {
  const CodeField({super.key, required this.controller, this.onCompleted});

  final TextEditingController controller;
  final VoidCallback? onCompleted;

  @override
  Widget build(BuildContext context) {
    return TextFormField(
      controller: controller,
      keyboardType: TextInputType.number,
      autofillHints: const [AutofillHints.oneTimeCode],
      inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(6)],
      textAlign: TextAlign.center,
      style: Theme.of(context).textTheme.headlineSmall?.copyWith(letterSpacing: 8),
      decoration: const InputDecoration(labelText: '6-digit code', counterText: ''),
      validator: AuthValidators.code,
      onChanged: (v) {
        if (v.length == 6) onCompleted?.call();
      },
    );
  }
}

/// Confirms a new account with the code sent at sign-up, then signs the user in.
class VerifyCodeScreen extends ConsumerStatefulWidget {
  const VerifyCodeScreen({super.key, required this.challenge});

  final OtpChallenge challenge;

  @override
  ConsumerState<VerifyCodeScreen> createState() => _VerifyCodeScreenState();
}

class _VerifyCodeScreenState extends ConsumerState<VerifyCodeScreen> {
  final _formKey = GlobalKey<FormState>();
  final _code = TextEditingController();
  late OtpChallenge _challenge = widget.challenge;
  bool _busy = false;
  Object? _error;

  @override
  void dispose() {
    _code.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (_busy || !_formKey.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final result = await ref
          .read(authRepositoryProvider)
          .verifyRegistration(challengeId: _challenge.challengeId, code: _code.text);
      if (result is Authenticated) {
        // The router leaves the auth screens as soon as the session is signed in.
        await ref.read(sessionControllerProvider.notifier).signIn(result.tokens);
      }
    } catch (e) {
      if (mounted) setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<OtpChallenge> _resend() async {
    final next = await ref.read(authRepositoryProvider).resendCode(_challenge.challengeId);
    setState(() {
      _challenge = next;
      _code.clear();
      _error = null;
    });
    return next;
  }

  @override
  Widget build(BuildContext context) {
    final where = _challenge.channel == 'SMS' ? 'by text message to' : 'to';
    return AuthScaffold(
      title: 'Enter your code',
      subtitle: 'We sent a 6-digit code $where ${_challenge.maskedDestination}.',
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
              CodeField(controller: _code, onCompleted: _submit),
              const SizedBox(height: AppSpacing.xl),
              BusyButton(label: 'Verify', busy: _busy, onPressed: _submit),
              const SizedBox(height: AppSpacing.sm),
              ResendCodeButton(challenge: _challenge, onResend: _resend),
            ],
          ),
        ),
      ],
    );
  }
}
