import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:web_socket_channel/web_socket_channel.dart';

import '../config/app_config.dart';
import '../models/ws_event.dart';

enum WsConnectionState {
  disconnected,
  connecting,
  connected,
  reconnecting,
}

/// Shared WebSocket client built against Student 1's server contract:
///   `ws://<IP>:<PORT>/ws?token=<JWT>`
///
/// Features:
/// - Auto-reconnect timer ([AppConfig.wsReconnectDelay]) on close/error
/// - Broadcast [onEvent] stream of parsed [WsEvent] objects
/// - Convenience [eventsOfType] filter for screens (Citizen Tracker & Student 4 Operator)
/// - [connectionState] notifier so UI can show LIVE (sage) vs polling fallback (ochre)
class WsClient {
  WsClient({String? baseUrl}) : _baseUrl = baseUrl ?? AppConfig.wsUrl;

  final String _baseUrl;
  final StreamController<WsEvent> _eventController =
  StreamController<WsEvent>.broadcast();

  final ValueNotifier<WsConnectionState> connectionState =
  ValueNotifier<WsConnectionState>(WsConnectionState.disconnected);

  WebSocketChannel? _channel;
  StreamSubscription<dynamic>? _subscription;
  Timer? _reconnectTimer;
  String? _activeToken;
  bool _manualDisconnect = false;

  /// Broadcast stream of every parsed JSON event from the server.
  Stream<WsEvent> get onEvent => _eventController.stream;

  /// Filter events by type (e.g. `WsEvent.incidentAssigned`).
  Stream<WsEvent> eventsOfType(String type) {
    final normalized = type.trim().toLowerCase();
    return onEvent.where((e) => e.type == normalized);
  }

  /// Opens (or refreshes) the authenticated WebSocket connection.
  Future<void> connect(String token) async {
    if (AppConfig.useMockWs || token.isEmpty) {
      connectionState.value = WsConnectionState.disconnected;
      return;
    }

    if (_activeToken == token &&
        (connectionState.value == WsConnectionState.connected ||
            connectionState.value == WsConnectionState.connecting)) {
      return;
    }

    _manualDisconnect = false;
    _activeToken = token;
    _reconnectTimer?.cancel();
    await _closeSocket();
    await _openSocket(isReconnect: false);
  }

  Future<void> _openSocket({required bool isReconnect}) async {
    final token = _activeToken;
    if (_manualDisconnect || token == null) return;

    connectionState.value = isReconnect
        ? WsConnectionState.reconnecting
        : WsConnectionState.connecting;

    try {
      final separator = _baseUrl.contains('?') ? '&' : '?';
      final uri = Uri.parse(
        '$_baseUrl${separator}token=${Uri.encodeQueryComponent(token)}',
      );
      final channel = WebSocketChannel.connect(uri);
      await channel.ready.timeout(AppConfig.connectTimeout);

      // Signed out, or another account signed in, while we were connecting.
      if (_manualDisconnect || token != _activeToken) {
        channel.sink.close();
        return;
      }

      _channel = channel;
      connectionState.value = WsConnectionState.connected;

      _subscription = channel.stream.listen(
            (message) {
          final event = WsEvent.tryParse(message);
          if (event != null) {
            _eventController.add(event);
          }
        },
        onError: (_) => _scheduleReconnect(),
        onDone: () => _scheduleReconnect(),
        cancelOnError: true,
      );
    } catch (_) {
      if (token == _activeToken) _scheduleReconnect();
    }
  }

  void _scheduleReconnect() {
    if (_manualDisconnect || _activeToken == null) return;
    _subscription?.cancel();
    _subscription = null;
    _channel = null;

    connectionState.value = WsConnectionState.reconnecting;
    _reconnectTimer?.cancel();
    _reconnectTimer = Timer(AppConfig.wsReconnectDelay, () {
      _openSocket(isReconnect: true);
    });
  }

  Future<void> _closeSocket() async {
    await _subscription?.cancel();
    _subscription = null;
    try {
      await _channel?.sink.close();
    } catch (_) {
      // Ignore close errors from already-dropped connections.
    }
    _channel = null;
  }

  Future<void> disconnect() async {
    _manualDisconnect = true;
    _activeToken = null;
    _reconnectTimer?.cancel();
    _reconnectTimer = null;
    await _closeSocket();
    connectionState.value = WsConnectionState.disconnected;
  }

  Future<void> dispose() async {
    await disconnect();
    await _eventController.close();
    connectionState.dispose();
  }
}
