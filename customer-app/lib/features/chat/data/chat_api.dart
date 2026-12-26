import '../../../core/network/api_client.dart';
import '../domain/chat_models.dart';

/// Customer AI assistant API.
class ChatApi {
  ChatApi(this._api);

  final ApiClient _api;

  /// Public availability probe: `{enabled, provider}` only.
  Future<AiStatus> status() async {
    final body = await _api.get('/ai/status');
    return AiStatus.fromJson(body);
  }

  /// Sends one chat message with the last few conversation turns.
  Future<ChatReply> send(String message, List<ChatTurn> history) async {
    final body = await _api.post(
      '/customer/chat',
      data: <String, dynamic>{
        'message': message,
        'history': history.map((turn) => turn.toJson()).toList(),
      },
    );
    return ChatReply.fromJson(body);
  }
}
