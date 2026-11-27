import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_exception.dart';
import '../../../core/realtime/realtime_client.dart';
import '../../../core/util/ids.dart';
import '../../explore/application/explore_providers.dart';
import '../../profile/application/profile_providers.dart';
import '../data/chat_repository.dart';

/// A message as shown in the chat: sent, still sending, or failed (with a retry that cannot duplicate it,
/// because the same client id is reused).
class ChatEntry {
  const ChatEntry.sent(this.message) : pendingText = null, clientId = null, failed = false;

  const ChatEntry.pending({required this.clientId, required this.pendingText, this.failed = false}) : message = null;

  final ChatMessage? message;
  final String? clientId;
  final String? pendingText;
  final bool failed;

  bool get isPending => message == null;
}

class ConversationState {
  const ConversationState({
    required this.entries,
    required this.hasMore,
    this.loadingMore = false,
    this.otherTyping = false,
  });

  /// Newest first (the list is shown reversed, bottom-up).
  final List<ChatEntry> entries;
  final bool hasMore;
  final bool loadingMore;

  /// The other person is typing right now.
  final bool otherTyping;

  ConversationState copyWith({List<ChatEntry>? entries, bool? hasMore, bool? loadingMore, bool? otherTyping}) =>
      ConversationState(
        entries: entries ?? this.entries,
        hasMore: hasMore ?? this.hasMore,
        loadingMore: loadingMore ?? this.loadingMore,
        otherTyping: otherTyping ?? this.otherTyping,
      );
}

class ConversationController extends AsyncNotifier<ConversationState> {
  ConversationController(this.matchId);

  final String matchId;

  ChatRepository get _repo => ref.read(chatRepositoryProvider);

  /// How long "typing…" stays after the last signal, and how often we send ours while typing.
  static const typingShownFor = Duration(seconds: 6);
  static const typingSignalEvery = Duration(seconds: 3);

  Timer? _typingTimeout;
  DateTime? _lastTypingSent;

  String? get _myId => ref.read(myProfileProvider).value?.userId;

  @override
  Future<ConversationState> build() async {
    final repo = ref.watch(chatRepositoryProvider);
    ref.onDispose(() => _typingTimeout?.cancel());
    ref.listen(realtimeEventsProvider, (_, next) {
      final event = next.value;
      if (event == null) return;
      if (event.type == 'MESSAGE' && event.data['matchId'] == matchId) {
        _received(ChatMessage.fromJson(event.data));
      } else if (event.type == 'READ' && event.data['matchId'] == matchId) {
        _othersRead(DateTime.parse(event.data['readAt'] as String));
      } else if (event.type == 'TYPING' && event.data['matchId'] == matchId && event.data['userId'] != _myId) {
        _showTyping();
      } else if (event.type == 'REACTION' && event.data['matchId'] == matchId) {
        _applyReaction(
          event.data['messageId'] as String,
          event.data['userId'] as String,
          event.data['emoji'] as String?,
        );
      }
    });
    final page = await repo.history(matchId);
    unawaited(_markRead());
    return ConversationState(entries: page.map(ChatEntry.sent).toList(), hasMore: page.length == 30);
  }

  Future<void> loadOlder() async {
    final current = state.value;
    if (current == null || !current.hasMore || current.loadingMore) return;
    final oldest = current.entries.lastWhere((e) => !e.isPending).message!;
    state = AsyncData(current.copyWith(loadingMore: true));
    try {
      final page = await _repo.history(matchId, before: oldest.createdAt);
      state = AsyncData(
        current.copyWith(
          entries: [...current.entries, ...page.map(ChatEntry.sent)],
          hasMore: page.length == 30,
          loadingMore: false,
        ),
      );
    } catch (_) {
      state = AsyncData(current.copyWith(loadingMore: false));
      rethrow;
    }
  }

  /// Sends a text. If the server says it may be hurtful (MESSAGE_NEEDS_CONFIRMATION), the pending bubble is
  /// removed and the error is rethrown, so the screen can ask "Are you sure?" and resend with [confirmed].
  Future<void> sendText(String text, {bool confirmed = false}) async {
    final clientId = newUuid();
    try {
      await _send(clientId, text, (id) => _repo.sendText(matchId, id, text, confirmed: confirmed));
    } on ApiException catch (e) {
      if (e.code == needsConfirmation) _removePending(clientId);
      rethrow;
    }
  }

  static const needsConfirmation = 'MESSAGE_NEEDS_CONFIRMATION';

  Future<void> sendImage(String filePath) =>
      _send(newUuid(), 'Photo', (clientId) => _repo.sendImage(matchId, clientId, filePath));

  Future<void> sendIcebreaker(Icebreaker icebreaker) =>
      _send(newUuid(), icebreaker.text, (clientId) => _repo.sendIcebreaker(matchId, clientId, icebreaker.id));

  Future<void> sendVoice(String filePath, int durationMs) =>
      _send(newUuid(), 'Voice message', (clientId) => _repo.sendVoice(matchId, clientId, filePath, durationMs));

  /// Called as the person types. Sends a "typing" signal at most every [typingSignalEvery]; failures are ignored.
  void userTyping() {
    final now = DateTime.now();
    if (_lastTypingSent != null && now.difference(_lastTypingSent!) < typingSignalEvery) return;
    _lastTypingSent = now;
    _repo.typing(matchId).catchError((_) {});
  }

  /// Reacts to the other person's message. Choosing the reaction already there removes it.
  /// Shown at once; put back as it was if the server refuses.
  Future<void> toggleReaction(ChatMessage message, String emoji) async {
    final me = _myId;
    if (me == null) return;
    final previous = message.reactionOf(me);
    final remove = previous == emoji;
    _applyReaction(message.id, me, remove ? null : emoji);
    try {
      final saved = remove ? await _repo.removeReaction(message.id) : await _repo.react(message.id, emoji);
      _applyReaction(message.id, me, saved.reactionOf(me));
    } catch (_) {
      _applyReaction(message.id, me, previous);
      rethrow;
    }
  }

  void _applyReaction(String messageId, String userId, String? emoji) {
    final current = state.value;
    if (current == null) return;
    state = AsyncData(
      current.copyWith(
        entries: [
          for (final e in current.entries)
            e.message?.id == messageId ? ChatEntry.sent(e.message!.withReaction(userId, emoji)) : e,
        ],
      ),
    );
  }

  void _showTyping() {
    final current = state.value;
    if (current == null) return;
    _typingTimeout?.cancel();
    _typingTimeout = Timer(typingShownFor, () {
      final latest = state.value;
      if (latest != null && latest.otherTyping) state = AsyncData(latest.copyWith(otherTyping: false));
    });
    if (!current.otherTyping) state = AsyncData(current.copyWith(otherTyping: true));
  }

  /// Retries a failed text message with its original client id.
  Future<void> retry(ChatEntry entry) =>
      _send(entry.clientId!, entry.pendingText!, (clientId) => _repo.sendText(matchId, clientId, entry.pendingText!));

  Future<void> _send(String clientId, String preview, Future<ChatMessage> Function(String clientId) call) async {
    _replacePending(clientId, ChatEntry.pending(clientId: clientId, pendingText: preview));
    try {
      final sent = await call(clientId);
      _received(sent);
      ref.invalidate(matchesProvider);
    } catch (_) {
      _replacePending(clientId, ChatEntry.pending(clientId: clientId, pendingText: preview, failed: true));
      rethrow;
    }
  }

  void _removePending(String clientId) {
    final current = state.value;
    if (current == null) return;
    state = AsyncData(current.copyWith(entries: current.entries.where((e) => e.clientId != clientId).toList()));
  }

  void _replacePending(String clientId, ChatEntry entry) {
    final current = state.value;
    if (current == null) return;
    final rest = current.entries.where((e) => e.clientId != clientId).toList();
    state = AsyncData(current.copyWith(entries: [entry, ...rest]));
  }

  /// Adds a message once, whether it came from our own send, a live event, or both.
  void _received(ChatMessage message) {
    final current = state.value;
    if (current == null) return;
    final withoutDuplicates = current.entries.where(
      (e) => e.message?.id != message.id && (message.clientMessageId == null || e.clientId != message.clientMessageId),
    );
    final entries = [ChatEntry.sent(message), ...withoutDuplicates]..sort((a, b) => _time(b).compareTo(_time(a)));
    final fromOther = message.senderId != _myId;
    if (fromOther) _typingTimeout?.cancel(); // their message arrived, so they've stopped typing
    state = AsyncData(current.copyWith(entries: entries, otherTyping: fromOther ? false : null));
    if (fromOther) unawaited(_markRead());
  }

  void _othersRead(DateTime readAt) {
    final current = state.value;
    if (current == null) return;
    state = AsyncData(
      current.copyWith(
        entries: current.entries
            .map(
              (e) => e.message != null && e.message!.readAt == null ? ChatEntry.sent(e.message!.withReadAt(readAt)) : e,
            )
            .toList(),
      ),
    );
  }

  Future<void> _markRead() async {
    try {
      await _repo.markRead(matchId);
      ref.invalidate(matchesProvider);
    } catch (_) {
      // Read receipts are best effort.
    }
  }

  // Pending entries sort as newest.
  static DateTime _time(ChatEntry e) => e.message?.createdAt ?? DateTime.now().add(const Duration(days: 1));
}

final conversationProvider = AsyncNotifierProvider.autoDispose
    .family<ConversationController, ConversationState, String>(ConversationController.new, retry: (_, _) => null);

final icebreakersProvider = FutureProvider.autoDispose<List<Icebreaker>>(
  (ref) => ref.watch(chatRepositoryProvider).icebreakers(),
  retry: (_, _) => null,
);
