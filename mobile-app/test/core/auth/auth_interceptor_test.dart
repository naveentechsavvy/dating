import 'dart:convert';
import 'dart:typed_data';

import 'package:dating_app/core/auth/auth_interceptor.dart';
import 'package:dating_app/core/auth/token_storage.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

/// Fake backend: `/me` accepts only the current access token; `/auth/refresh` rotates tokens.
class _FakeBackend implements HttpClientAdapter {
  _FakeBackend({this.refreshStatus = 200});

  final int refreshStatus;
  String validAccess = 'access-2';
  int refreshCalls = 0;
  final List<String> seenRefreshTokens = [];

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    if (options.path == '/auth/refresh') {
      refreshCalls++;
      seenRefreshTokens.add((options.data as Map)['refreshToken'] as String);
      await Future<void>.delayed(const Duration(milliseconds: 10));
      if (refreshStatus != 200) return _json(refreshStatus, {'success': false});
      return _json(200, {
        'success': true,
        'data': {
          'status': 'AUTHENTICATED',
          'tokens': {'accessToken': validAccess, 'refreshToken': 'refresh-2'},
        },
      });
    }
    final ok = options.headers['Authorization'] == 'Bearer $validAccess';
    return ok
        ? _json(200, {
            'success': true,
            'data': {'id': 'u1'},
          })
        : _json(401, {'success': false});
  }

  static ResponseBody _json(int status, Object body) => ResponseBody.fromString(
    jsonEncode(body),
    status,
    headers: {
      Headers.contentTypeHeader: [Headers.jsonContentType],
    },
  );

  @override
  void close({bool force = false}) {}
}

void main() {
  late _FakeBackend backend;
  late MemoryTokenStorage storage;
  late Dio dio;
  late int expiredCalls;

  void setUpClient(_FakeBackend fake) {
    backend = fake;
    storage = MemoryTokenStorage(const StoredTokens(accessToken: 'access-1', refreshToken: 'refresh-1'));
    expiredCalls = 0;
    final options = BaseOptions(baseUrl: 'http://test/api/v1');
    final refreshDio = Dio(options)..httpClientAdapter = backend;
    dio = Dio(options)..httpClientAdapter = backend;
    dio.interceptors.add(
      AuthInterceptor(refreshDio: refreshDio, storage: storage, onSessionExpired: () => expiredCalls++),
    );
  }

  test('refreshes an expired access token and retries the request', () async {
    setUpClient(_FakeBackend());

    final response = await dio.get<Object?>('/me');

    expect(response.statusCode, 200);
    expect(backend.refreshCalls, 1);
    final stored = await storage.read();
    expect(stored?.accessToken, 'access-2');
    expect(stored?.refreshToken, 'refresh-2');
  });

  test('concurrent 401s trigger a single refresh, so the rotated token is never reused', () async {
    setUpClient(_FakeBackend());

    final responses = await Future.wait([dio.get<Object?>('/me'), dio.get<Object?>('/me'), dio.get<Object?>('/me')]);

    expect(responses.map((r) => r.statusCode), everyElement(200));
    expect(backend.refreshCalls, 1);
    expect(backend.seenRefreshTokens, ['refresh-1']);
  });

  test('a rejected refresh clears the tokens and ends the session', () async {
    setUpClient(_FakeBackend(refreshStatus: 401));

    await expectLater(dio.get<Object?>('/me'), throwsA(isA<DioException>()));

    expect(await storage.read(), isNull);
    expect(expiredCalls, 1);
  });

  test('a network failure during refresh keeps the session', () async {
    setUpClient(_FakeBackend(refreshStatus: 503));

    await expectLater(dio.get<Object?>('/me'), throwsA(isA<DioException>()));

    expect(await storage.read(), isNotNull);
    expect(expiredCalls, 0);
  });

  test('auth endpoints are sent without the access token', () async {
    setUpClient(_FakeBackend());
    String? header = 'unset';
    dio.interceptors.add(
      InterceptorsWrapper(
        onRequest: (o, h) {
          header = o.headers['Authorization'] as String?;
          h.next(o);
        },
      ),
    );

    await dio.post<Object?>('/auth/refresh', data: {'refreshToken': 'refresh-1'});

    expect(header, isNull);
  });
}
