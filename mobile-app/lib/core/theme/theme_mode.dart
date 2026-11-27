import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Remembers the chosen appearance (System, Light or Dark) on this device.
abstract interface class ThemeModeStore {
  Future<ThemeMode?> read();
  Future<void> write(ThemeMode mode);
}

/// Uses the secure storage the app already has, so no extra preferences package is needed.
class SecureThemeModeStore implements ThemeModeStore {
  SecureThemeModeStore([FlutterSecureStorage? storage]) : _storage = storage ?? const FlutterSecureStorage();

  static const _key = 'app.themeMode';
  final FlutterSecureStorage _storage;

  @override
  Future<ThemeMode?> read() async {
    final value = await _storage.read(key: _key);
    return ThemeMode.values.where((m) => m.name == value).firstOrNull;
  }

  @override
  Future<void> write(ThemeMode mode) => _storage.write(key: _key, value: mode.name);
}

/// Keeps the choice in memory only (tests).
class MemoryThemeModeStore implements ThemeModeStore {
  MemoryThemeModeStore([this.mode]);

  ThemeMode? mode;

  @override
  Future<ThemeMode?> read() async => mode;

  @override
  Future<void> write(ThemeMode mode) async => this.mode = mode;
}

final themeModeStoreProvider = Provider<ThemeModeStore>((ref) => SecureThemeModeStore());

/// The app's appearance. Follows the phone's setting until the person picks Light or Dark.
class ThemeModeController extends Notifier<ThemeMode> {
  @override
  ThemeMode build() {
    _load();
    return ThemeMode.system;
  }

  Future<void> _load() async {
    try {
      final saved = await ref.read(themeModeStoreProvider).read();
      if (saved != null) state = saved;
    } catch (_) {
      // Unreadable storage: keep following the system setting.
    }
  }

  Future<void> set(ThemeMode mode) async {
    state = mode;
    try {
      await ref.read(themeModeStoreProvider).write(mode);
    } catch (_) {
      // The choice still applies for this session.
    }
  }
}

final themeModeProvider = NotifierProvider<ThemeModeController, ThemeMode>(ThemeModeController.new);
