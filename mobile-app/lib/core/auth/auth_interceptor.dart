import 'package:dio/dio.dart';

import 'token_storage.dart';

/// Adds `Authorization: Bearer <access token>` to API calls and, when one fails with 401, refreshes the
/// tokens once and retries.
///
/// It is a [QueuedInterceptor], so errors are handled one at a time: when several requests fail together,
/// the first refreshes and the rest see the new token and simply retry. That matters because the backend
/// treats reuse of an already-rotated refresh token as theft and ends the session.
class AuthInterceptor extends QueuedInterceptor {
  AuthInterceptor({required this._refreshDio, required this._storage, required this._onSessionExpired});

  final Dio _refreshDio;
  final TokenStorage _storage;
  final void Function() _onSessionExpired;

  static bool _isAuthPath(RequestOptions options) => options.path.startsWith('/auth/');

  @override
  Future<void> onRequest(RequestOptions options, RequestInterceptorHandler handler) async {
    if (!_isAuthPath(options)) {
      final tokens = await _storage.read();
      if (tokens != null) options.headers['Authorization'] = 'Bearer ${tokens.accessToken}';
    }
    handler.next(options);
  }

  @override
  Future<void> onError(DioException err, ErrorInterceptorHandler handler) async {
    final request = err.requestOptions;
    if (err.response?.statusCode != 401 || _isAuthPath(request)) {
      return handler.next(err);
    }
    final tokens = await _storage.read();
    if (tokens == null) return handler.next(err);

    var accessToken = tokens.accessToken;
    final usedHeader = request.headers['Authorization'];
    // Only refresh if nobody refreshed while this request was in flight.
    if (usedHeader == 'Bearer ${tokens.accessToken}') {
      final refreshed = await _refresh(tokens.refreshToken);
      if (refreshed == null) return handler.next(err);
      accessToken = refreshed.accessToken;
    }

    try {
      // Retried through the plain client: a second 401 must not re-enter this (queued) interceptor.
      request.headers['Authorization'] = 'Bearer $accessToken';
      handler.resolve(await _refreshDio.fetch<Object?>(request));
    } on DioException catch (e) {
      handler.next(e);
    }
  }

  Future<StoredTokens?> _refresh(String refreshToken) async {
    try {
      final response = await _refreshDio.post<Map<String, dynamic>>(
        '/auth/refresh',
        data: {'refreshToken': refreshToken},
      );
      final data = response.data?['data'] as Map<String, dynamic>?;
      final tokens = StoredTokens.fromJson(data!['tokens'] as Map<String, dynamic>);
      await _storage.write(tokens);
      return tokens;
    } on DioException catch (e) {
      final status = e.response?.statusCode;
      // 401/403 means the session is over (expired, revoked, suspended). Network errors keep the session.
      if (status == 401 || status == 403) {
        await _storage.clear();
        _onSessionExpired();
      }
      return null;
    }
  }
}
