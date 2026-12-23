import 'package:flutter/foundation.dart';

import '../models/auth_models.dart';
import 'api_client.dart';
import 'token_storage.dart';
import 'ws_client.dart';

/// Manages login, signup, session persistence, logout, and WS lifecycle.
class AuthService {
  AuthService({
    required ApiClient apiClient,
    required TokenStorage tokenStorage,
    required WsClient wsClient,
  })  : _apiClient = apiClient,
        _tokenStorage = tokenStorage,
        _wsClient = wsClient;

  final ApiClient _apiClient;
  final TokenStorage _tokenStorage;
  final WsClient _wsClient;

  final ValueNotifier<AuthSession?> sessionNotifier =
  ValueNotifier<AuthSession?>(null);

  AuthSession? get currentSession => sessionNotifier.value;

  Future<AuthSession?> restoreSession() async {
    AuthSession? stored;
    try {
      stored = await _tokenStorage.readSession();
    } catch (_) {
      stored = null; // Unreadable storage: show Login instead of hanging.
    }
    sessionNotifier.value = stored;
    if (stored != null && stored.user.role != UserRole.admin) {
      // Non-blocking WS connect; Citizen Tracker gracefully falls back to REST polling.
      _wsClient.connect(stored.token);
    }
    return stored;
  }

  Future<AuthSession> login(LoginPayload payload) async {
    final response = await _apiClient.post(
      '/api/auth/login',
      data: payload.toJson(),
    );
    final session = AuthSession.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
    await _persistAndActivate(session);
    return session;
  }

  Future<AuthSession> signup(SignupPayload payload) async {
    if (payload.role == UserRole.admin) {
      throw const ApiException(
        message: 'Admin accounts are pre-provisioned and cannot be registered.',
        statusCode: 403,
        code: 'ADMIN_SIGNUP_FORBIDDEN',
      );
    }
    final response = await _apiClient.post(
      '/api/auth/signup',
      data: payload.toJson(),
    );
    final session = AuthSession.fromJson(
      Map<String, dynamic>.from(response.data as Map),
    );
    await _persistAndActivate(session);
    return session;
  }

  Future<void> _persistAndActivate(AuthSession session) async {
    await _tokenStorage.saveSession(session);
    sessionNotifier.value = session;
    if (session.user.role != UserRole.admin) {
      _wsClient.connect(session.token);
    }
  }

  Future<void> logout() async {
    final closing = _wsClient.disconnect();
    await _tokenStorage.clear();
    sessionNotifier.value = null;
    await closing;
  }

  void dispose() {
    sessionNotifier.dispose();
  }
}
