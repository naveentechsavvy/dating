import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';

class ChatMessage {
  const ChatMessage({
    required this.id,
    required this.matchId,
    required this.senderId,
    required this.type,
    required this.clientMessageId,
    required this.createdAt,
    this.body,
    this.audioUrl,
    this.audioDurationMs,
    this.imageUrl,
    this.imageWidth,
    this.imageHeight,
    this.context,
    this.readAt,
    this.reactions = const [],
  });

  factory ChatMessage.fromJson(Map<String, dynamic> json) {
    final audio = json['audio'] as Map<String, dynamic>?;
    final image = json['image'] as Map<String, dynamic>?;
    return ChatMessage(
      id: json['id'] as String,
      matchId: json['matchId'] as String,
      senderId: json['senderId'] as String,
      type: json['type'] as String,
      body: json['body'] as String?,
      clientMessageId: json['clientMessageId'] as String?,
      audioUrl: audio?['url'] as String?,
      audioDurationMs: audio?['durationMs'] as int?,
      imageUrl: image?['url'] as String?,
      imageWidth: image?['width'] as int?,
      imageHeight: image?['height'] as int?,
      context: json['context'] as String?,
      createdAt: DateTime.parse(json['createdAt'] as String),
      readAt: json['readAt'] == null ? null : DateTime.parse(json['readAt'] as String),
      reactions: [
        for (final r in (json['reactions'] as List?) ?? const [])
          MessageReaction(userId: (r as Map)['userId'] as String, emoji: r['emoji'] as String),
      ],
    );
  }

  final String id;
  final String matchId;
  final String senderId;

  /// TEXT, ICEBREAKER, VOICE, IMAGE, or LIKE_COMMENT (a comment sent with a like before the match).
  final String type;
  final String? body;
  final String? clientMessageId;
  final String? audioUrl;
  final int? audioDurationMs;
  final String? imageUrl;
  final int? imageWidth;
  final int? imageHeight;

  /// For LIKE_COMMENT: the prompt the comment replied to, or null.
  final String? context;
  final DateTime createdAt;
  final DateTime? readAt;

  /// At most one per person.
  final List<MessageReaction> reactions;

  bool get isVoice => type == 'VOICE';
  bool get isImage => type == 'IMAGE';

  /// The emoji [userId] left on this message, if any.
  String? reactionOf(String? userId) => reactions.where((r) => r.userId == userId).firstOrNull?.emoji;

  /// Sets ([emoji]) or removes (null) [userId]'s reaction.
  ChatMessage withReaction(String userId, String? emoji) => _copy(
    reactions: [
      ...reactions.where((r) => r.userId != userId),
      if (emoji != null) MessageReaction(userId: userId, emoji: emoji),
    ],
  );

  ChatMessage withReadAt(DateTime value) => _copy(readAt: value);

  ChatMessage _copy({DateTime? readAt, List<MessageReaction>? reactions}) => ChatMessage(
    id: id,
    matchId: matchId,
    senderId: senderId,
    type: type,
    body: body,
    clientMessageId: clientMessageId,
    audioUrl: audioUrl,
    audioDurationMs: audioDurationMs,
    imageUrl: imageUrl,
    imageWidth: imageWidth,
    imageHeight: imageHeight,
    context: context,
    createdAt: createdAt,
    readAt: readAt ?? this.readAt,
    reactions: reactions ?? this.reactions,
  );
}

class MessageReaction {
  const MessageReaction({required this.userId, required this.emoji});

  final String userId;
  final String emoji;
}

/// The reactions the server accepts.
const messageReactions = ['❤️', '😂', '😮', '😢', '👍', '🔥'];

class Icebreaker {
  const Icebreaker({required this.id, required this.text});

  factory Icebreaker.fromJson(Map<String, dynamic> json) =>
      Icebreaker(id: json['id'] as String, text: json['text'] as String);

  final String id;
  final String text;
}

abstract interface class ChatRepository {
  Future<List<ChatMessage>> history(String matchId, {DateTime? before});

  /// [confirmed]: the sender saw the "may be hurtful" warning and wants to send it anyway.
  Future<ChatMessage> sendText(String matchId, String clientMessageId, String text, {bool confirmed = false});
  Future<ChatMessage> sendIcebreaker(String matchId, String clientMessageId, String icebreakerId);
  Future<ChatMessage> sendVoice(String matchId, String clientMessageId, String filePath, int durationMs);
  Future<ChatMessage> sendImage(String matchId, String clientMessageId, String filePath);
  Future<void> markRead(String matchId);

  /// Leaves [emoji] (one of [messageReactions]) on the other person's message, replacing an earlier one.
  Future<ChatMessage> react(String messageId, String emoji);
  Future<ChatMessage> removeReaction(String messageId);

  /// Tells the other person "typing…" for a few seconds.
  Future<void> typing(String matchId);
  Future<List<Icebreaker>> icebreakers();
  Future<List<int>> audioBytes(String url);
  Future<List<int>> imageBytes(String url);
}

class ApiChatRepository implements ChatRepository {
  ApiChatRepository(this._api);

  final ApiClient _api;

  static ChatMessage _message(Object? d) => ChatMessage.fromJson(asJson(d));

  @override
  Future<List<ChatMessage>> history(String matchId, {DateTime? before}) => _api.get(
    '/matches/$matchId/messages',
    query: {'limit': 30, if (before != null) 'before': before.toUtc().toIso8601String()},
    decode: (d) => (d as List).map((e) => ChatMessage.fromJson(e as Map<String, dynamic>)).toList(),
  );

  @override
  Future<ChatMessage> sendText(String matchId, String clientMessageId, String text, {bool confirmed = false}) =>
      _api.post(
        '/matches/$matchId/messages',
        body: {'clientMessageId': clientMessageId, 'type': 'TEXT', 'body': text, if (confirmed) 'confirmed': true},
        decode: _message,
      );

  @override
  Future<ChatMessage> sendIcebreaker(String matchId, String clientMessageId, String icebreakerId) => _api.post(
    '/matches/$matchId/messages',
    body: {'clientMessageId': clientMessageId, 'type': 'ICEBREAKER', 'icebreakerId': icebreakerId},
    decode: _message,
  );

  @override
  Future<ChatMessage> sendVoice(String matchId, String clientMessageId, String filePath, int durationMs) => _api.upload(
    '/matches/$matchId/messages/voice?clientMessageId=$clientMessageId&durationMs=$durationMs',
    filePath: filePath,
    decode: _message,
  );

  @override
  Future<ChatMessage> sendImage(String matchId, String clientMessageId, String filePath) => _api.upload(
    '/matches/$matchId/messages/image?clientMessageId=$clientMessageId',
    filePath: filePath,
    decode: _message,
  );

  @override
  Future<void> markRead(String matchId) => _api.postNoContent('/matches/$matchId/read');

  @override
  Future<ChatMessage> react(String messageId, String emoji) =>
      _api.put('/messages/$messageId/reaction', body: {'emoji': emoji}, decode: _message);

  @override
  Future<ChatMessage> removeReaction(String messageId) =>
      _api.delete('/messages/$messageId/reaction', decode: _message);

  @override
  Future<void> typing(String matchId) => _api.postNoContent('/matches/$matchId/typing');

  @override
  Future<List<Icebreaker>> icebreakers() => _api.get(
    '/icebreakers',
    decode: (d) => (d as List).map((e) => Icebreaker.fromJson(e as Map<String, dynamic>)).toList(),
  );

  @override
  Future<List<int>> audioBytes(String url) => _api.getBytes(url.replaceFirst('/api/v1', ''));

  @override
  Future<List<int>> imageBytes(String url) => _api.getBytes(url.replaceFirst('/api/v1', ''));
}

final chatRepositoryProvider = Provider<ChatRepository>((ref) => ApiChatRepository(ref.watch(apiClientProvider)));
