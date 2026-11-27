import 'package:flutter/material.dart';

/// Colour tokens for one brightness. Widgets read them from the theme with `context.colors`, so every
/// screen follows light or dark mode automatically. Never hard-code colours in widgets.
@immutable
class AppPalette extends ThemeExtension<AppPalette> {
  const AppPalette({
    required this.primary,
    required this.onPrimary,
    required this.primarySoft,
    required this.ink,
    required this.inkMuted,
    required this.inkSubtle,
    required this.background,
    required this.surface,
    required this.surfaceMuted,
    required this.border,
    required this.success,
    required this.successSoft,
    required this.error,
    required this.errorSoft,
    required this.warning,
    required this.warningSoft,
    required this.verified,
    required this.shadow,
  });

  static const light = AppPalette(
    primary: Color(0xFFC8385E), // rose, used sparingly for key actions
    onPrimary: Color(0xFFFFFFFF),
    primarySoft: Color(0xFFFBE9EE),
    ink: Color(0xFF1D1B20), // primary text
    inkMuted: Color(0xFF65606B), // secondary text
    inkSubtle: Color(0xFF9A95A0), // hints, disabled
    background: Color(0xFFFAF8F7),
    surface: Color(0xFFFFFFFF),
    surfaceMuted: Color(0xFFF3F0EE),
    border: Color(0xFFE7E2DF),
    success: Color(0xFF2E7D5B),
    successSoft: Color(0xFFE6F3EC),
    error: Color(0xFFB3261E),
    errorSoft: Color(0xFFFBEAE9),
    warning: Color(0xFFB26A00),
    warningSoft: Color(0xFFFFF3E0),
    verified: Color(0xFF2F6FDB),
    shadow: Color(0x14000000),
  );

  /// Lighter accents on a near-black, slightly warm background, so text and accents keep their contrast.
  static const dark = AppPalette(
    primary: Color(0xFFF07C99),
    onPrimary: Color(0xFF2B0711),
    primarySoft: Color(0xFF3B2029),
    ink: Color(0xFFEDE7EB),
    inkMuted: Color(0xFFB6AEB5),
    inkSubtle: Color(0xFF7F7882),
    background: Color(0xFF131114),
    surface: Color(0xFF1D1A1E),
    surfaceMuted: Color(0xFF29252B),
    border: Color(0xFF3A353C),
    success: Color(0xFF63C99C),
    successSoft: Color(0xFF16302A),
    error: Color(0xFFF2867E),
    errorSoft: Color(0xFF3A1D1B),
    warning: Color(0xFFF0B45A),
    warningSoft: Color(0xFF3A2C12),
    verified: Color(0xFF82B1F7),
    shadow: Color(0x66000000),
  );

  final Color primary;
  final Color onPrimary;
  final Color primarySoft;
  final Color ink;
  final Color inkMuted;
  final Color inkSubtle;
  final Color background;
  final Color surface;
  final Color surfaceMuted;
  final Color border;
  final Color success;
  final Color successSoft;
  final Color error;
  final Color errorSoft;
  final Color warning;
  final Color warningSoft;
  final Color verified;
  final Color shadow;

  @override
  AppPalette copyWith() => this;

  @override
  AppPalette lerp(AppPalette? other, double t) {
    if (other == null) return this;
    Color l(Color a, Color b) => Color.lerp(a, b, t)!;
    return AppPalette(
      primary: l(primary, other.primary),
      onPrimary: l(onPrimary, other.onPrimary),
      primarySoft: l(primarySoft, other.primarySoft),
      ink: l(ink, other.ink),
      inkMuted: l(inkMuted, other.inkMuted),
      inkSubtle: l(inkSubtle, other.inkSubtle),
      background: l(background, other.background),
      surface: l(surface, other.surface),
      surfaceMuted: l(surfaceMuted, other.surfaceMuted),
      border: l(border, other.border),
      success: l(success, other.success),
      successSoft: l(successSoft, other.successSoft),
      error: l(error, other.error),
      errorSoft: l(errorSoft, other.errorSoft),
      warning: l(warning, other.warning),
      warningSoft: l(warningSoft, other.warningSoft),
      verified: l(verified, other.verified),
      shadow: l(shadow, other.shadow),
    );
  }
}

extension AppColorsContext on BuildContext {
  /// The colours for the current light or dark theme.
  AppPalette get colors => Theme.of(this).extension<AppPalette>() ?? AppPalette.light;
}
