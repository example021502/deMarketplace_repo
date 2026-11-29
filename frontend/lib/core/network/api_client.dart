import 'dart:async';

import 'package:dio/dio.dart';

import '../auth/token_store.dart';
import '../config.dart';
import 'adapter_stub.dart' if (dart.library.io) 'adapter_io.dart';

/// Builds the single [Dio] instance used by the app.
///
/// * Refuses any non-https URL (see [AppConfig.apiBaseUrl]).
/// * Adds the bearer token, and on a 401 transparently refreshes the session once and retries.
/// * [onSessionExpired] fires when the refresh token is no longer valid, so the UI can return to the login screen.
class ApiClient {
  ApiClient({required this.tokens, required this.onSessionExpired}) {
    dio = Dio(BaseOptions(
      baseUrl: AppConfig.apiBaseUrl,
      connectTimeout: const Duration(seconds: 15),
      receiveTimeout: const Duration(seconds: 30),
      sendTimeout: const Duration(seconds: 30),
      headers: {'Accept': 'application/json'},
    ));
    _refreshDio = Dio(BaseOptions(
      baseUrl: AppConfig.apiBaseUrl,
      connectTimeout: const Duration(seconds: 15),
      receiveTimeout: const Duration(seconds: 30),
    ));
    if (AppConfig.trustDevCertificate) {
      trustDevHost(dio, AppConfig.apiHost);
      trustDevHost(_refreshDio, AppConfig.apiHost);
    }
    dio.interceptors.add(InterceptorsWrapper(
      onRequest: (options, handler) async {
        if (options.uri.scheme != 'https') {
          return handler.reject(DioException(
              requestOptions: options, type: DioExceptionType.unknown, error: 'Refusing to send a request over plain http.'));
        }
        final t = await tokens.read();
        if (t != null && options.extra['skipAuth'] != true) {
          options.headers['Authorization'] = 'Bearer ${t.access}';
        }
        handler.next(options);
      },
      onError: (e, handler) async {
        final req = e.requestOptions;
        final isAuthCall = req.path.startsWith('/auth/') && !req.path.endsWith('/change-password');
        if (e.response?.statusCode == 401 && !isAuthCall && req.extra['retried'] != true && req.extra['skipAuth'] != true) {
          final ok = await _refresh();
          if (ok) {
            try {
              final t = await tokens.read();
              req.headers['Authorization'] = 'Bearer ${t!.access}';
              req.extra['retried'] = true;
              return handler.resolve(await dio.fetch(req));
            } on DioException catch (retryError) {
              return handler.next(retryError);
            }
          }
          await onSessionExpired();
        }
        handler.next(e);
      },
    ));
  }

  final TokenStore tokens;
  final Future<void> Function() onSessionExpired;
  late final Dio dio;
  late final Dio _refreshDio;
  Completer<bool>? _inFlight;

  /// One refresh at a time: concurrent 401s wait for the same attempt (refresh tokens are single-use).
  Future<bool> _refresh() {
    final running = _inFlight;
    if (running != null) return running.future;
    final c = _inFlight = Completer<bool>();
    () async {
      try {
        final t = await tokens.read();
        if (t == null) return c.complete(false);
        final res = await _refreshDio.post('/auth/refresh', data: {'refreshToken': t.refresh});
        final data = res.data as Map;
        await tokens.save(data['accessToken'] as String, data['refreshToken'] as String);
        c.complete(true);
      } catch (_) {
        await tokens.clear();
        c.complete(false);
      } finally {
        _inFlight = null;
      }
    }();
    return c.future;
  }
}
