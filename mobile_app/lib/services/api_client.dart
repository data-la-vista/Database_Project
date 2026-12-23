import 'package:dio/dio.dart';

import '../config/app_config.dart';
import 'token_storage.dart';

/// Clean exception matching the Spring Boot `ApiErrorResponse` JSON contract.
class ApiException implements Exception {
  const ApiException({
    required this.message,
    this.statusCode,
    this.code,
    this.fieldErrors,
  });

  final String message;
  final int? statusCode;
  final String? code;
  final Map<String, String>? fieldErrors;

  bool get isUnauthorized => statusCode == 401;
  bool get isConflict => statusCode == 409;
  bool get isForbidden => statusCode == 403;

  @override
  String toString() => message;

  static ApiException fromDioError(DioException error) {
    final response = error.response;
    final status = response?.statusCode;
    final data = response?.data;

    if (data is Map) {
      final map = Map<String, dynamic>.from(data);
      final rawMsg = map['message'];
      final rawCode = map['code'];
      final rawFields = map['fieldErrors'];

      Map<String, String>? parsedFields;
      if (rawFields is Map) {
        parsedFields = rawFields.map(
          (k, v) => MapEntry(k.toString(), v.toString()),
        );
      }

      String message = (rawMsg is String && rawMsg.trim().isNotEmpty)
          ? rawMsg.trim()
          : 'Request failed (HTTP ${status ?? 'error'}).';

      if (parsedFields != null && parsedFields.isNotEmpty) {
        final detail = parsedFields.entries
            .map((e) => '${e.key}: ${e.value}')
            .join(' • ');
        message = '$message ($detail)';
      }

      return ApiException(
        message: message,
        statusCode: status,
        code: rawCode is String ? rawCode : null,
        fieldErrors: parsedFields,
      );
    }

    switch (error.type) {
      case DioExceptionType.connectionTimeout:
      case DioExceptionType.sendTimeout:
      case DioExceptionType.receiveTimeout:
        return ApiException(
          message:
              'Server timed out at ${AppConfig.apiBaseUrl}. Check Wi-Fi / LAN IP.',
          statusCode: status,
          code: 'TIMEOUT',
        );
      case DioExceptionType.connectionError:
        return ApiException(
          message:
              'Cannot reach dispatch server (${AppConfig.apiBaseUrl}). Verify it is running on the same LAN.',
          statusCode: status,
          code: 'CONNECTION_ERROR',
        );
      default:
        return ApiException(
          message: error.message ?? 'Unexpected network error.',
          statusCode: status,
          code: 'NETWORK_ERROR',
        );
    }
  }
}

/// Single shared HTTP client used by both Citizen (Student 3) and Operator (Student 4).
///
/// Automatically attaches `Authorization: Bearer <JWT>` from [TokenStorage],
/// maps Spring Boot errors to [ApiException], and invokes [onUnauthorized]
/// on HTTP 401 so the app redirects back to Login.
class ApiClient {
  ApiClient({
    required TokenStorage tokenStorage,
    String? baseUrl,
    this.onUnauthorized,
  })  : _tokenStorage = tokenStorage,
        dio = Dio(
          BaseOptions(
            baseUrl: baseUrl ?? AppConfig.apiBaseUrl,
            connectTimeout: AppConfig.connectTimeout,
            receiveTimeout: AppConfig.receiveTimeout,
            headers: const {
              'Content-Type': 'application/json',
              'Accept': 'application/json',
            },
          ),
        ) {
    dio.interceptors.add(
      InterceptorsWrapper(
        onRequest: (options, handler) async {
          final isPublicAuth = options.path.startsWith('/api/auth/');
          if (!isPublicAuth) {
            final token = await _tokenStorage.readToken();
            if (token != null && token.isNotEmpty) {
              options.headers['Authorization'] = 'Bearer $token';
            }
          }
          handler.next(options);
        },
        onError: (error, handler) {
          final status = error.response?.statusCode;
          final isPublicAuth = error.requestOptions.path.startsWith('/api/auth/');
          if (status == 401 && !isPublicAuth) {
            onUnauthorized?.call();
          }
          handler.next(error);
        },
      ),
    );
  }

  final TokenStorage _tokenStorage;
  final Dio dio;
  void Function()? onUnauthorized;

  Future<Response<dynamic>> get(
    String path, {
    Map<String, dynamic>? queryParameters,
  }) async {
    try {
      return await dio.get<dynamic>(path, queryParameters: queryParameters);
    } on DioException catch (e) {
      throw ApiException.fromDioError(e);
    }
  }

  Future<Response<dynamic>> post(
    String path, {
    Object? data,
    Map<String, dynamic>? queryParameters,
  }) async {
    try {
      return await dio.post<dynamic>(
        path,
        data: data,
        queryParameters: queryParameters,
      );
    } on DioException catch (e) {
      throw ApiException.fromDioError(e);
    }
  }
}
