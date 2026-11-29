import 'package:flutter/foundation.dart';

/// Build-time configuration. Override with `--dart-define=API_BASE_URL=https://api.example.com/api/v1`.
class AppConfig {
  AppConfig._();

  static const String _fromEnv = String.fromEnvironment('API_BASE_URL');

  /// Debug builds may trust the self-signed development certificate of the API host (never in release builds).
  static const bool _allowDevCert = bool.fromEnvironment('ALLOW_DEV_CERT', defaultValue: true);

  /// All traffic is HTTPS. A non-https URL is a configuration error, so fail immediately instead of silently
  /// sending credentials in clear text.
  static String get apiBaseUrl {
    final url = _fromEnv.isNotEmpty ? _fromEnv : _defaultUrl();
    if (!url.startsWith('https://')) {
      throw StateError('API_BASE_URL must start with https:// (got "$url").');
    }
    return url.endsWith('/') ? url.substring(0, url.length - 1) : url;
  }

  static String _defaultUrl() {
    if (kIsWeb) return 'https://localhost:8443/api/v1';
    // The Android emulator reaches the host machine through 10.0.2.2.
    return defaultTargetPlatform == TargetPlatform.android
        ? 'https://10.0.2.2:8443/api/v1'
        : 'https://localhost:8443/api/v1';
  }

  static String get apiHost => Uri.parse(apiBaseUrl).host;

  /// Only ever true in debug builds.
  static bool get trustDevCertificate => kDebugMode && _allowDevCert;

  static const String appName = 'deMarket';
  static const String defaultCountryCode = 'ZW';
  static const int pageSize = 20;
  static const int maxListingImages = 8;
}
