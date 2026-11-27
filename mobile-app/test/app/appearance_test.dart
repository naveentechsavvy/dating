import 'package:dating_app/core/theme/app_colors.dart';
import 'package:dating_app/core/theme/theme_mode.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import '../support/fakes.dart';

/// Light and dark mode: the choice in Settings is applied everywhere and remembered.
void main() {
  Future<void> open(WidgetTester tester, MemoryThemeModeStore store) async {
    usePhoneScreen(tester);
    await tester.pumpWidget(
      testApp(
        auth: FakeAuthRepository(),
        profile: FakeProfileRepository(profileWith(completion: completeFlags, withData: true)),
        themeStore: store,
        storedTokens: testTokens,
      ),
    );
    await tester.pumpAndSettle();
  }

  AppPalette paletteOf(WidgetTester tester) =>
      Theme.of(tester.element(find.byType(Scaffold).first)).extension<AppPalette>()!;

  testWidgets('choosing Dark switches every screen to the dark colours and is remembered', (tester) async {
    final store = MemoryThemeModeStore();
    await open(tester, store);
    expect(paletteOf(tester), AppPalette.light);

    await tester.tap(find.text('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Settings'));
    await tester.pumpAndSettle();
    expect(find.text('APPEARANCE'), findsOneWidget);

    await tester.tap(find.text('Dark'));
    await tester.pumpAndSettle();
    expect(store.mode, ThemeMode.dark);
    expect(paletteOf(tester), AppPalette.dark);
    final scaffold = tester.widget<Scaffold>(find.byType(Scaffold).last);
    expect(
      scaffold.backgroundColor ?? Theme.of(tester.element(find.byType(Scaffold).last)).scaffoldBackgroundColor,
      AppPalette.dark.background,
    );

    await tester.tap(find.text('Light'));
    await tester.pumpAndSettle();
    expect(store.mode, ThemeMode.light);
    expect(paletteOf(tester), AppPalette.light);
  });

  testWidgets('a saved choice is used when the app starts', (tester) async {
    await open(tester, MemoryThemeModeStore(ThemeMode.dark));
    expect(paletteOf(tester), AppPalette.dark);
  });
}
