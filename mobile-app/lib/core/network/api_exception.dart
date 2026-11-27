import 'package:dio/dio.dart';

/// A failure from the backend or the network, with a message that is safe to show users.
class ApiException implements Exception {
  const ApiException({required this.message, this.code, this.statusCode, this.requestId, this.fieldErrors = const {}});

  /// Machine-readable error code from the API envelope (e.g. VALIDATION_FAILED), or a
  /// client-side code such as NETWORK_UNAVAILABLE.
  final String? code;
  final String message;
  final int? statusCode;

  /// Server request id (X-Request-Id) for correlating with backend logs.
  final String? requestId;
  final Map<String, String> fieldErrors;

  bool get isNetworkError => code == 'NETWORK_UNAVAILABLE' || code == 'TIMEOUT';

  /// Converts a Dio failure into an [ApiException], reading the standard
  /// `{ success, error: { code, message, fieldErrors, requestId } }` envelope when present.
  factory ApiException.fromDio(DioException e) {
    switch (e.type) {
      case DioExceptionType.connectionTimeout:
      case DioExceptionType.sendTimeout:
      case DioExceptionType.receiveTimeout:
        return const ApiException(code: 'TIMEOUT', message: 'The server took too long to respond. Please try again.');
      case DioExceptionType.connectionError:
        return const ApiException(
          code: 'NETWORK_UNAVAILABLE',
          message: "Can't reach the server. Check your connection and try again.",
        );
      default:
        break;
    }

    final response = e.response;
    final data = response?.data;
    if (data is Map<String, dynamic> && data['error'] is Map<String, dynamic>) {
      final error = data['error'] as Map<String, dynamic>;
      final fields = <String, String>{};
      final rawFields = error['fieldErrors'];
      if (rawFields is List) {
        for (final f in rawFields.whereType<Map<String, dynamic>>()) {
          final field = f['field'];
          final msg = f['message'];
          if (field is String && msg is String) fields[field] = msg;
        }
      }
      return ApiException(
        code: error['code'] as String?,
        message: (error['message'] as String?) ?? 'Something went wrong. Please try again.',
        statusCode: response?.statusCode,
        requestId: error['requestId'] as String?,
        fieldErrors: fields,
      );
    }

    return ApiException(
      code: 'UNEXPECTED',
      message: 'Something went wrong. Please try again.',
      statusCode: response?.statusCode,
    );
  }

  @override
  String toString() => 'ApiException($code, $statusCode): $message';
}
