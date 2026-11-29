import 'package:flutter_secure_storage/flutter_secure_storage.dart';

class Tokens {
  const Tokens(this.access, this.refresh);
  final String access;
  final String refresh;
}

/// Tokens live only in the platform's secure storage (Keychain / Keystore) - never in plain preferences.
class TokenStore {
  TokenStore([FlutterSecureStorage? storage]) : _storage = storage ?? const FlutterSecureStorage();

  final FlutterSecureStorage _storage;
  static const _kAccess = 'access_token';
  static const _kRefresh = 'refresh_token';

  Future<Tokens?> read() async {
    try {
      final a = await _storage.read(key: _kAccess);
      final r = await _storage.read(key: _kRefresh);
      return (a == null || r == null) ? null : Tokens(a, r);
    } catch (_) {
      return null; // corrupted keystore: treat as signed out
    }
  }

  Future<void> save(String access, String refresh) async {
    await _storage.write(key: _kAccess, value: access);
    await _storage.write(key: _kRefresh, value: refresh);
  }

  Future<void> clear() async {
    try {
      await _storage.delete(key: _kAccess);
      await _storage.delete(key: _kRefresh);
    } catch (_) {}
  }
}
