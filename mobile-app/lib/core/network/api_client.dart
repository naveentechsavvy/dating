import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:image_picker/image_picker.dart' show XFile;

import '../auth/auth_interceptor.dart';
import '../auth/session_controller.dart';
import '../auth/token_storage.dart';
import '../config/app_config.dart';
import 'api_exception.dart';

BaseOptions _baseOptions() => BaseOptions(
  baseUrl: '${AppConfig.apiBaseUrl}/api/v1',
  connectTimeout: AppConfig.connectTimeout,
  receiveTimeout: AppConfig.receiveTimeout,
  contentType: Headers.jsonContentType,
  responseType: ResponseType.json,
);

/// Shared Dio instance for the versioned API. Adds the access token and refreshes it on 401.
final dioProvider = Provider<Dio>((ref) {
  final dio = Dio(_baseOptions());
  // Refresh calls use a separate client without the auth interceptor, so they can never recurse.
  final refreshDio = Dio(_baseOptions());
  dio.interceptors.add(
    AuthInterceptor(
      refreshDio: refreshDio,
      storage: ref.watch(tokenStorageProvider),
      onSessionExpired: () => ref.read(sessionControllerProvider.notifier).sessionExpired(),
    ),
  );
  ref.onDispose(() {
    dio.close();
    refreshDio.close();
  });
  return dio;
});

final apiClientProvider = Provider<ApiClient>((ref) => ApiClient(ref.watch(dioProvider)));

/// Thin wrapper that unwraps the backend's `{ success, data, error }` envelope
/// and converts all failures into [ApiException].
class ApiClient {
  ApiClient(this._dio);

  final Dio _dio;

  Future<T> get<T>(String path, {Map<String, dynamic>? query, required T Function(Object? data) decode}) =>
      _send(() => _dio.get<Object?>(path, queryParameters: query), decode);

  Future<T> post<T>(String path, {Object? body, required T Function(Object? data) decode}) =>
      _send(() => _dio.post<Object?>(path, data: body), decode);

  Future<T> put<T>(String path, {Object? body, required T Function(Object? data) decode}) =>
      _send(() => _dio.put<Object?>(path, data: body), decode);

  Future<T> delete<T>(String path, {required T Function(Object? data) decode}) =>
      _send(() => _dio.delete<Object?>(path), decode);

  /// Sends a request whose successful response carries no data.
  Future<void> postNoContent(String path, {Object? body}) => post(path, body: body, decode: (_) {});

  /// Uploads one file as multipart/form-data under [field].
  ///
  /// [filePath] is a file path on Android/iOS and a blob URL on the web; [XFile] reads both.
  /// The server detects the type from the content, so the file name is informational only.
  Future<T> upload<T>(
    String path, {
    required String filePath,
    String field = 'file',
    required T Function(Object? data) decode,
  }) async {
    final file = XFile(filePath);
    final bytes = await file.readAsBytes();
    final name = file.name.isEmpty ? 'upload' : file.name;
    final form = FormData.fromMap({field: MultipartFile.fromBytes(bytes, filename: name)});
    return _send(() => _dio.post<Object?>(path, data: form), decode);
  }

  /// Raw bytes (for authenticated images). Errors still become [ApiException].
  Future<List<int>> getBytes(String path) async {
    try {
      final response = await _dio.get<List<int>>(path, options: Options(responseType: ResponseType.bytes));
      return response.data ?? const [];
    } on DioException catch (e) {
      throw ApiException.fromDio(e);
    }
  }

  Future<T> _send<T>(Future<Response<Object?>> Function() request, T Function(Object? data) decode) async {
    try {
      final response = await request();
      final body = response.data;
      if (body is Map<String, dynamic> && body['success'] == true) {
        return decode(body['data']);
      }
      throw const ApiException(code: 'UNEXPECTED', message: 'Received an unexpected response from the server.');
    } on DioException catch (e) {
      throw ApiException.fromDio(e);
    }
  }
}

/// Casts helper for decoders.
Map<String, dynamic> asJson(Object? data) => data as Map<String, dynamic>;
