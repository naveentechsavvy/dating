import 'package:dating_app/app/router.dart';
import 'package:dating_app/core/auth/session_controller.dart';
import 'package:dating_app/core/network/api_exception.dart';
import 'package:dating_app/features/auth/data/auth_repository.dart';
import 'package:dating_app/features/profile/data/profile_models.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fakes.dart';

void main() {
  group('redirect rules', () {
    test('signed-out users only reach the auth screens', () {
      expect(redirectFor(SessionStatus.signedOut, AppRoutes.home), AppRoutes.welcome);
      expect(redirectFor(SessionStatus.signedOut, '/edit/photos'), AppRoutes.welcome);
      expect(redirectFor(SessionStatus.signedOut, AppRoutes.login), isNull);
    });

    test('signed-in users skip the auth screens', () {
      expect(redirectFor(SessionStatus.signedIn, AppRoutes.login), AppRoutes.home);
      expect(redirectFor(SessionStatus.signedIn, AppRoutes.splash), AppRoutes.home);
      expect(redirectFor(SessionStatus.signedIn, '/edit/photos'), isNull);
    });

    test('nothing is shown until the stored session has been read', () {
      expect(redirectFor(SessionStatus.unknown, AppRoutes.home), AppRoutes.splash);
    });
  });

  testWidgets('signed-out start shows the welcome screen', (tester) async {
    await tester.pumpWidget(testApp(auth: FakeAuthRepository(), profile: FakeProfileRepository(profileWith())));
    await tester.pumpAndSettle();

    expect(find.text('Create account'), findsOneWidget);
    expect(find.text('I already have an account'), findsOneWidget);
  });

  testWidgets('login validates input and shows server errors', (tester) async {
    final auth = FakeAuthRepository()
      ..loginError = const ApiException(
        code: 'INVALID_CREDENTIALS',
        message: 'The email, phone number or password is incorrect.',
      );
    await tester.pumpWidget(testApp(auth: auth, profile: FakeProfileRepository(profileWith())));
    await tester.pumpAndSettle();
    await tester.tap(find.text('I already have an account'));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Sign in'));
    await tester.pumpAndSettle();
    expect(find.text('Enter your email or phone number.'), findsOneWidget);
    expect(auth.calls, isEmpty);

    await tester.enterText(find.byType(TextFormField).at(0), 'asha@example.com');
    await tester.enterText(find.byType(TextFormField).at(1), 'wrong-pass-1');
    await tester.tap(find.text('Sign in'));
    await tester.pumpAndSettle();

    expect(auth.calls, ['login:asha@example.com']);
    expect(find.text('The email, phone number or password is incorrect.'), findsOneWidget);
  });

  testWidgets('unverified login goes to code entry, then into onboarding', (tester) async {
    final auth = FakeAuthRepository()..loginResult = VerificationRequired(testChallenge);
    await tester.pumpWidget(testApp(auth: auth, profile: FakeProfileRepository(profileWith())));
    await tester.pumpAndSettle();
    await tester.tap(find.text('I already have an account'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextFormField).at(0), 'asha@example.com');
    await tester.enterText(find.byType(TextFormField).at(1), 'correct-pass-1');
    await tester.tap(find.text('Sign in'));
    await tester.pumpAndSettle();

    expect(find.textContaining('a***@example.com'), findsOneWidget);
    expect(find.textContaining('Resend code'), findsOneWidget);

    await tester.enterText(find.byType(TextFormField), '000000');
    await tester.pumpAndSettle();
    expect(find.text('The code is incorrect.'), findsOneWidget);

    await tester.enterText(find.byType(TextFormField), '123456');
    await tester.pumpAndSettle();

    // Signed in with an empty profile: onboarding starts at step 1.
    expect(find.text('Step 1 of 5'), findsOneWidget);
    expect(find.text('About you'), findsOneWidget);
  });

  testWidgets('onboarding resumes at the first unfinished step and advances after saving', (tester) async {
    usePhoneScreen(tester);
    final profile = FakeProfileRepository(profileWith());
    await tester.pumpWidget(testApp(auth: FakeAuthRepository(), profile: profile, storedTokens: testTokens));
    await tester.pumpAndSettle();
    expect(find.text('Step 1 of 5'), findsOneWidget);

    // Missing required answers are reported before anything is sent.
    await tester.ensureVisible(find.text('Continue'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();
    expect(find.text('Enter your name.'), findsOneWidget);
    expect(find.text('Choose your date of birth.'), findsOneWidget);
    expect(profile.savedBasics, isNull);

    // The form is longer than the screen: scroll each control into view before using it.
    Future<void> reveal(Finder finder) async {
      await tester.ensureVisible(finder);
      await tester.pumpAndSettle();
    }

    await reveal(find.widgetWithText(TextFormField, 'First name'));
    await tester.enterText(find.widgetWithText(TextFormField, 'First name'), 'Asha');
    final birthDateField = find.widgetWithText(InkWell, 'Date of birth');
    await reveal(birthDateField);
    await tester.tap(birthDateField);
    await tester.pumpAndSettle();
    await tester.tap(find.text('OK'));
    await tester.pumpAndSettle();
    await reveal(find.text('Woman'));
    await tester.tap(find.text('Woman'));
    await reveal(find.text('Continue'));
    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();

    expect(profile.savedBasics?.displayName, 'Asha');
    expect(profile.savedBasics?.gender, Gender.woman);
    expect(find.text('Step 2 of 5'), findsOneWidget);
    expect(find.text('Add photos'), findsOneWidget);
    // "Continue" stays disabled until a photo exists.
    final button = tester.widget<FilledButton>(find.widgetWithText(FilledButton, 'Continue'));
    expect(button.onPressed, isNull);
  });

  testWidgets('a complete profile opens the app tabs; Profile shows it, and sign-out returns to welcome', (
    tester,
  ) async {
    usePhoneScreen(tester);
    final auth = FakeAuthRepository();
    final complete = {
      'basics': true,
      'photos': true,
      'interests': true,
      'preferences': true,
      'location': true,
      'complete': true,
    };
    await tester.pumpWidget(
      testApp(
        auth: auth,
        profile: FakeProfileRepository(profileWith(completion: complete, withData: true)),
        storedTokens: testTokens,
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Discover'), findsWidgets);
    await tester.tap(find.text('Profile'));
    await tester.pumpAndSettle();
    expect(find.text('My profile'), findsOneWidget);
    expect(find.text('Asha, 28'), findsOneWidget);
    await tester.scrollUntilVisible(find.text('Hiking'), 200, scrollable: find.byType(Scrollable).first);
    expect(find.text('Hiking'), findsOneWidget);

    await tester.tap(find.byTooltip('Sign out'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Sign out'));
    await tester.pumpAndSettle();

    expect(auth.calls, contains('logout'));
    expect(find.text('Create account'), findsOneWidget);
  });

  test('completion picks the first unfinished step', () {
    final completion = profileWith(
      completion: {
        'basics': true,
        'photos': true,
        'interests': false,
        'preferences': false,
        'location': true,
        'complete': false,
      },
    ).completion;
    expect(completion.nextStep, OnboardingStep.interests);
  });
}
