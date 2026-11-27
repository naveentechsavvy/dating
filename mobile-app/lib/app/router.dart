import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../core/auth/session_controller.dart';
import '../features/auth/data/auth_repository.dart';
import '../features/auth/presentation/login_screen.dart';
import '../features/auth/presentation/password_reset_screens.dart';
import '../features/auth/presentation/register_screen.dart';
import '../features/auth/presentation/verify_code_screen.dart';
import '../features/auth/presentation/welcome_screen.dart';
import '../features/chat/presentation/chat_screen.dart';
import '../features/explore/presentation/people_screens.dart';
import '../features/notifications/notifications.dart';
import '../features/profile/data/profile_models.dart';
import '../features/profile/presentation/profile_screens.dart';
import '../features/profile/presentation/prompts_screen.dart';
import '../features/settings/presentation/settings_screens.dart';

abstract final class AppRoutes {
  static const splash = '/splash';
  static const welcome = '/welcome';
  static const login = '/login';
  static const register = '/register';
  static const verify = '/verify';
  static const forgotPassword = '/forgot-password';
  static const resetPassword = '/reset-password';
  static const home = '/';

  static String editStep(OnboardingStep step) => '/edit/${step.name}';

  static String person(String userId) => '/people/$userId';

  static String chat(String matchId) => '/chat/$matchId';

  static const notifications = '/notifications';
  static const settings = '/settings';
  static const settingsPrivacy = '/settings/privacy';
  static const settingsVerification = '/settings/verification';
  static const settingsBlocked = '/settings/blocked';
  static const settingsExport = '/settings/export';
  static const premium = '/premium';
  static const editPrompts = '/profile/prompts';

  static const _signedOutRoutes = {welcome, login, register, verify, forgotPassword, resetPassword};
}

/// Pure redirect rule, exposed for tests: where to send [location] for a given session state.
String? redirectFor(SessionStatus session, String location) {
  final onSignedOutRoute = AppRoutes._signedOutRoutes.contains(location);
  switch (session) {
    case SessionStatus.unknown:
      return location == AppRoutes.splash ? null : AppRoutes.splash;
    case SessionStatus.signedOut:
      return onSignedOutRoute ? null : AppRoutes.welcome;
    case SessionStatus.signedIn:
      return onSignedOutRoute || location == AppRoutes.splash ? AppRoutes.home : null;
  }
}

final routerProvider = Provider<GoRouter>((ref) {
  final session = ValueNotifier(ref.read(sessionControllerProvider));
  ref.listen(sessionControllerProvider, (_, next) => session.value = next);

  final router = GoRouter(
    initialLocation: AppRoutes.splash,
    refreshListenable: session,
    redirect: (context, state) => redirectFor(session.value, state.matchedLocation),
    routes: [
      GoRoute(path: AppRoutes.splash, builder: (_, _) => const SplashScreen()),
      GoRoute(path: AppRoutes.welcome, builder: (_, _) => const WelcomeScreen()),
      GoRoute(path: AppRoutes.login, builder: (_, _) => const LoginScreen()),
      GoRoute(path: AppRoutes.register, builder: (_, _) => const RegisterScreen()),
      GoRoute(
        path: AppRoutes.verify,
        builder: (_, state) => VerifyCodeScreen(challenge: state.extra! as OtpChallenge),
      ),
      GoRoute(path: AppRoutes.forgotPassword, builder: (_, _) => const ForgotPasswordScreen()),
      GoRoute(
        path: AppRoutes.resetPassword,
        builder: (_, state) => ResetPasswordScreen(challenge: state.extra! as OtpChallenge),
      ),
      GoRoute(path: AppRoutes.home, builder: (_, _) => const HomeScreen()),
      GoRoute(
        path: '/edit/:step',
        builder: (_, state) => EditStepScreen(step: OnboardingStep.values.byName(state.pathParameters['step']!)),
      ),
      GoRoute(
        path: '/people/:userId',
        builder: (_, state) => PersonScreen(userId: state.pathParameters['userId']!),
      ),
      GoRoute(
        path: '/chat/:matchId',
        builder: (_, state) => ChatScreen(matchId: state.pathParameters['matchId']!),
      ),
      GoRoute(path: AppRoutes.notifications, builder: (_, _) => const NotificationsScreen()),
      GoRoute(path: AppRoutes.settings, builder: (_, _) => const SettingsScreen()),
      GoRoute(path: AppRoutes.settingsPrivacy, builder: (_, _) => const PrivacyScreen()),
      GoRoute(path: AppRoutes.settingsVerification, builder: (_, _) => const VerificationScreen()),
      GoRoute(path: AppRoutes.settingsBlocked, builder: (_, _) => const BlockedScreen()),
      GoRoute(path: AppRoutes.settingsExport, builder: (_, _) => const ExportScreen()),
      GoRoute(path: AppRoutes.premium, builder: (_, _) => const PremiumScreen()),
      GoRoute(path: AppRoutes.editPrompts, builder: (_, _) => const PromptsScreen()),
    ],
  );
  ref.onDispose(() {
    router.dispose();
    session.dispose();
  });
  return router;
});
