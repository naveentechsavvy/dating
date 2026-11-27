import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../app/router.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/state_views.dart';

class SplashScreen extends StatelessWidget {
  const SplashScreen({super.key});

  @override
  Widget build(BuildContext context) => const Scaffold(body: LoadingView());
}

class WelcomeScreen extends StatelessWidget {
  const WelcomeScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Scaffold(
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(AppSpacing.xl),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const Spacer(),
              Container(
                width: 64,
                height: 64,
                decoration: BoxDecoration(color: context.colors.primarySoft, shape: BoxShape.circle),
                child: Icon(Icons.favorite_rounded, color: context.colors.primary, size: 32),
              ),
              const SizedBox(height: AppSpacing.xl),
              Text('Dating App', style: text.headlineMedium),
              const SizedBox(height: AppSpacing.sm),
              Text(
                'Meet people who share your interests and want the same things you do.',
                style: text.bodyLarge?.copyWith(color: context.colors.inkMuted),
              ),
              const Spacer(flex: 2),
              FilledButton(onPressed: () => context.push(AppRoutes.register), child: const Text('Create account')),
              const SizedBox(height: AppSpacing.md),
              OutlinedButton(
                onPressed: () => context.push(AppRoutes.login),
                child: const Text('I already have an account'),
              ),
              const SizedBox(height: AppSpacing.lg),
              Text(
                'You must be 18 or older to use Dating App.',
                textAlign: TextAlign.center,
                style: text.bodySmall?.copyWith(color: context.colors.inkMuted),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
