import 'package:dio/dio.dart';

/// A failure shown to the user. Never contains stack traces or server internals.
class ApiException implements Exception {
  ApiException(this.message, {this.status, this.code = 'ERROR', this.fieldErrors = const {}});

  final String message;
  final int? status;
  final String code;
  final Map<String, String> fieldErrors;

  bool get isUnauthorized => status == 401;
  bool get isNetwork => status == null;

  factory ApiException.from(Object error) {
    if (error is ApiException) return error;
    if (error is DioException) {
      final data = error.response?.data;
      if (data is Map) {
        final fields = <String, String>{};
        final raw = data['fieldErrors'];
        if (raw is Map) raw.forEach((k, v) => fields['$k'] = '$v');
        return ApiException(
          (data['message'] as String?) ?? 'Something went wrong. Please try again.',
          status: error.response?.statusCode,
          code: (data['code'] as String?) ?? 'ERROR',
          fieldErrors: fields,
        );
      }
      switch (error.type) {
        case DioExceptionType.connectionTimeout:
        case DioExceptionType.sendTimeout:
        case DioExceptionType.receiveTimeout:
          return ApiException('The server took too long to respond. Check your connection and try again.');
        case DioExceptionType.connectionError:
          return ApiException('Cannot reach the server. Check your internet connection.');
        case DioExceptionType.badCertificate:
          return ApiException('The server\'s security certificate could not be verified.');
        default:
          return ApiException('Something went wrong. Please try again.', status: error.response?.statusCode);
      }
    }
    return ApiException('Something went wrong. Please try again.');
  }

  @override
  String toString() => message;
}
