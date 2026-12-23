import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../models/auth_models.dart';

/// Persists JWT + minimal user summary securely across app restarts.
class TokenStorage {
  TokenStorage({FlutterSecureStorage? storage})
      : _storage = storage ??
            const FlutterSecureStorage(
              aOptions: AndroidOptions(encryptedSharedPreferences: true),
            );

  static const String _keyToken = 'dispatch_jwt_token';
  static const String _keyUser = 'dispatch_user_summary';
  static const String _keyExpiresIn = 'dispatch_token_expires_in';

  final FlutterSecureStorage _storage;

  Future<void> saveSession(AuthSession session) async {
    await _storage.write(key: _keyToken, value: session.token);
    await _storage.write(key: _keyUser, value: jsonEncode(session.user.toJson()));
    if (session.expiresInMs != null) {
      await _storage.write(
        key: _keyExpiresIn,
        value: session.expiresInMs.toString(),
      );
    }
  }

  Future<String?> readToken() => _storage.read(key: _keyToken);

  Future<AuthSession?> readSession() async {
    final token = await _storage.read(key: _keyToken);
    final rawUser = await _storage.read(key: _keyUser);
    if (token == null || token.isEmpty || rawUser == null || rawUser.isEmpty) {
      return null;
    }
    try {
      final decoded = jsonDecode(rawUser);
      if (decoded is! Map<String, dynamic>) return null;
      final expiresRaw = await _storage.read(key: _keyExpiresIn);
      return AuthSession(
        token: token,
        user: UserSummary.fromJson(decoded),
        expiresInMs: expiresRaw != null ? int.tryParse(expiresRaw) : null,
      );
    } catch (_) {
      await clear();
      return null;
    }
  }

  Future<void> clear() async {
    await _storage.delete(key: _keyToken);
    await _storage.delete(key: _keyUser);
    await _storage.delete(key: _keyExpiresIn);
  }
}
