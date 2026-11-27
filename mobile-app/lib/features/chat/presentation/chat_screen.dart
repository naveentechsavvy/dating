import 'dart:async';

import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart' show ImageSource;

import '../../../app/router.dart';
import '../../../core/network/api_exception.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../../../core/widgets/state_views.dart';
import '../../explore/application/explore_providers.dart';
import '../../profile/application/profile_providers.dart';
import '../../profile/presentation/steps/photos_step.dart' show photoPickerProvider;
import '../../profile/presentation/widgets/profile_photo.dart';
import '../application/conversation_controller.dart';
import '../data/chat_repository.dart';
import '../data/voice_audio.dart';
import '../../settings/data/settings_repository.dart';
import '../../settings/presentation/safety_actions.dart';
import 'share_date_sheet.dart';

class ChatScreen extends ConsumerWidget {
  const ChatScreen({super.key, required this.matchId});

  final String matchId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final match = ref.watch(matchesProvider).value?.where((m) => m.matchId == matchId).firstOrNull;
    final conversation = ref.watch(conversationProvider(matchId));
    final myId = ref.watch(myProfileProvider).value?.userId;

    return Scaffold(
      appBar: AppBar(
        titleSpacing: 0,
        actions: [
          if (match != null)
            SafetyMenu(
              userId: match.profile.userId,
              name: match.profile.displayName,
              extraItems: [
                ('ideas', 'Date ideas', () => _showDateIdeas(context)),
                ('share-date', 'Share my date plan', () => showShareDateSheet(context, match.profile)),
              ],
            ),
        ],
        title: match == null
            ? const Text('Chat')
            : InkWell(
                onTap: () => context.push(AppRoutes.person(match.profile.userId)),
                child: Row(
                  children: [
                    SizedBox.square(
                      dimension: 36,
                      child: ClipOval(
                        child: match.profile.photos.isEmpty
                            ? ColoredBox(color: context.colors.surfaceMuted)
                            : ProfilePhotoImage(url: match.profile.photos.first.url),
                      ),
                    ),
                    const SizedBox(width: AppSpacing.md),
                    Flexible(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(match.profile.displayName, overflow: TextOverflow.ellipsis),
                          if (conversation.value?.otherTyping ?? false)
                            Text(
                              'typing…',
                              style: Theme.of(context).textTheme.labelMedium?.copyWith(color: context.colors.primary),
                            ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
      ),
      body: SafeArea(
        child: Column(
          children: [
            Expanded(
              child: switch (conversation) {
                AsyncData(:final value) =>
                  value.entries.isEmpty
                      ? _Openers(matchId: matchId, name: match?.profile.displayName)
                      : _MessageList(matchId: matchId, state: value, myId: myId),
                AsyncError(:final error) => ErrorView(
                  title: "Couldn't open this chat",
                  message: errorMessage(error),
                  onRetry: () => ref.invalidate(conversationProvider(matchId)),
                ),
                _ => const LoadingView(),
              },
            ),
            if (conversation.hasValue) _Composer(matchId: matchId),
          ],
        ),
      ),
    );
  }

  Future<void> _showDateIdeas(BuildContext context) => showModalBottomSheet<void>(
    context: context,
    showDragHandle: true,
    isScrollControlled: true,
    builder: (_) => _DateIdeasSheet(matchId: matchId),
  );
}

final _dateIdeasProvider = FutureProvider.autoDispose.family<List<DateIdea>, String>(
  (ref, matchId) => ref.watch(settingsRepositoryProvider).dateIdeas(matchId),
  retry: (_, _) => null,
);

/// Public places near the viewer, curated by the team (never based on the other person's location).
class _DateIdeasSheet extends ConsumerWidget {
  const _DateIdeasSheet({required this.matchId});

  final String matchId;

  void _suggest(BuildContext context, WidgetRef ref, DateIdea idea) {
    final where = idea.venueName == null ? '' : ' at ${idea.venueName}';
    ref.read(conversationProvider(matchId).notifier).sendText('How about ${idea.title}$where?').catchError((Object e) {
      if (context.mounted) showErrorSnackBar(context, e);
    });
    Navigator.pop(context);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ideas = ref.watch(_dateIdeasProvider(matchId));
    return SafeArea(
      child: ConstrainedBox(
        constraints: BoxConstraints(maxHeight: MediaQuery.sizeOf(context).height * 0.7),
        child: switch (ideas) {
          AsyncData(:final value) when value.isEmpty => const Padding(
            padding: EdgeInsets.all(AppSpacing.xl),
            child: Text('No date ideas near you yet.', textAlign: TextAlign.center),
          ),
          AsyncData(:final value) => ListView(
            shrinkWrap: true,
            children: [
              const Padding(
                padding: EdgeInsets.fromLTRB(AppSpacing.lg, 0, AppSpacing.lg, AppSpacing.sm),
                child: Text('Public places near you, good for a first date.'),
              ),
              for (final idea in value)
                ListTile(
                  title: Text(idea.title),
                  subtitle: Text([idea.venueName, idea.city, idea.description].whereType<String>().join(' · ')),
                  trailing: TextButton(onPressed: () => _suggest(context, ref, idea), child: const Text('Suggest')),
                ),
            ],
          ),
          AsyncError(:final error) => Padding(
            padding: const EdgeInsets.all(AppSpacing.xl),
            child: Text(errorMessage(error), textAlign: TextAlign.center),
          ),
          _ => const Padding(padding: EdgeInsets.all(AppSpacing.xl), child: LoadingView()),
        },
      ),
    );
  }
}

class _MessageList extends ConsumerWidget {
  const _MessageList({required this.matchId, required this.state, required this.myId});

  final String matchId;
  final ConversationState state;
  final String? myId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final entries = state.entries;
    // The newest of my messages that the other person has read gets a "Read" label.
    final lastReadMine = entries
        .where((e) => e.message != null && e.message!.senderId == myId && e.message!.readAt != null)
        .firstOrNull
        ?.message
        ?.id;
    return NotificationListener<ScrollNotification>(
      onNotification: (n) {
        if (n.metrics.extentAfter < 300 && state.hasMore && !state.loadingMore) {
          ref.read(conversationProvider(matchId).notifier).loadOlder().catchError((_) {});
        }
        return false;
      },
      child: ListView.builder(
        reverse: true,
        padding: const EdgeInsets.all(AppSpacing.md),
        itemCount: entries.length + (state.loadingMore ? 1 : 0),
        itemBuilder: (context, i) {
          if (i == entries.length) {
            return const Padding(padding: EdgeInsets.all(AppSpacing.md), child: LoadingView());
          }
          final entry = entries[i];
          final mine = entry.isPending || entry.message!.senderId == myId;
          final message = entry.message;
          // People react to the other person's messages: long-press to choose, double-tap for ❤️.
          final canReact = !mine && message != null;
          return _Bubble(
            entry: entry,
            mine: mine,
            showRead: entry.message?.id == lastReadMine,
            onReact: canReact ? () => _chooseReaction(context, ref, message) : null,
            onDoubleTap: canReact ? () => _react(context, ref, message, '❤️') : null,
            onRetry: entry.failed
                ? () => ref.read(conversationProvider(matchId).notifier).retry(entry).catchError((Object e) {
                    if (context.mounted) showErrorSnackBar(context, e);
                  })
                : null,
          );
        },
      ),
    );
  }

  void _react(BuildContext context, WidgetRef ref, ChatMessage message, String emoji) {
    ref.read(conversationProvider(matchId).notifier).toggleReaction(message, emoji).catchError((Object e) {
      if (context.mounted) showErrorSnackBar(context, e);
    });
  }

  Future<void> _chooseReaction(BuildContext context, WidgetRef ref, ChatMessage message) async {
    final current = message.reactionOf(myId);
    final emoji = await showModalBottomSheet<String>(
      context: context,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(AppSpacing.lg, 0, AppSpacing.lg, AppSpacing.lg),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                current == null ? 'React to this message' : 'Tap your reaction again to remove it',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              const SizedBox(height: AppSpacing.md),
              Wrap(
                alignment: WrapAlignment.center,
                spacing: AppSpacing.sm,
                children: [
                  for (final e in messageReactions)
                    Semantics(
                      button: true,
                      selected: e == current,
                      label: 'React with $e',
                      child: InkWell(
                        borderRadius: BorderRadius.circular(AppRadius.lg),
                        onTap: () => Navigator.pop(context, e),
                        child: Container(
                          padding: const EdgeInsets.all(AppSpacing.sm),
                          decoration: BoxDecoration(
                            color: e == current ? context.colors.primarySoft : null,
                            borderRadius: BorderRadius.circular(AppRadius.lg),
                          ),
                          child: ExcludeSemantics(child: Text(e, style: const TextStyle(fontSize: 30))),
                        ),
                      ),
                    ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
    if (emoji != null && context.mounted) _react(context, ref, message, emoji);
  }
}

/// The emoji left on a message, shown just under its bubble.
class _Reactions extends StatelessWidget {
  const _Reactions({required this.message, required this.onTap});

  final ChatMessage message;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final emojis = message.reactions.map((r) => r.emoji).join(' ');
    return Transform.translate(
      key: const ValueKey('reactions'),
      offset: const Offset(0, -6),
      child: Semantics(
        label: 'Reactions: $emojis',
        button: onTap != null,
        child: GestureDetector(
          onTap: onTap,
          child: Container(
            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
            decoration: BoxDecoration(
              color: context.colors.surface,
              borderRadius: BorderRadius.circular(AppRadius.lg),
              border: Border.all(color: context.colors.border),
            ),
            child: ExcludeSemantics(child: Text(emojis, style: const TextStyle(fontSize: 14))),
          ),
        ),
      ),
    );
  }
}

class _Bubble extends StatelessWidget {
  const _Bubble({
    required this.entry,
    required this.mine,
    required this.showRead,
    this.onRetry,
    this.onReact,
    this.onDoubleTap,
  });

  final ChatEntry entry;
  final bool mine;
  final bool showRead;
  final VoidCallback? onRetry;
  final VoidCallback? onReact;
  final VoidCallback? onDoubleTap;

  @override
  Widget build(BuildContext context) {
    final message = entry.message;
    final text = Theme.of(context).textTheme;
    final color = mine ? context.colors.primary : context.colors.surface;
    final onColor = mine ? context.colors.onPrimary : context.colors.ink;
    final isIcebreaker = message?.type == 'ICEBREAKER';
    final isLikeComment = message?.type == 'LIKE_COMMENT';
    final label = isIcebreaker
        ? 'Icebreaker'
        : isLikeComment
        ? (message!.context != null
              ? 'Replied to “${message.context}”'
              : mine
              ? 'Sent with your like'
              : 'Sent with their like')
        : null;

    if (message != null && message.isImage) {
      return _ImageBubble(message: message, mine: mine, showRead: showRead, onReact: onReact, onDoubleTap: onDoubleTap);
    }

    Widget content;
    if (message != null && message.isVoice) {
      content = VoiceMessageBubble(message: message, color: onColor);
    } else {
      content = Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (label != null)
            Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                if (isLikeComment) ...[
                  Icon(Icons.favorite_rounded, size: 12, color: onColor.withValues(alpha: 0.8)),
                  const SizedBox(width: 4),
                ],
                Flexible(
                  child: Text(label, style: text.labelSmall?.copyWith(color: onColor.withValues(alpha: 0.8))),
                ),
              ],
            ),
          Text(message?.body ?? entry.pendingText ?? '', style: text.bodyLarge?.copyWith(color: onColor)),
        ],
      );
    }

    String? status;
    if (entry.failed) {
      status = 'Not sent · tap to retry';
    } else if (entry.isPending) {
      status = 'Sending…';
    } else if (showRead) {
      status = 'Read';
    }

    return Align(
      alignment: mine ? Alignment.centerRight : Alignment.centerLeft,
      child: GestureDetector(
        onTap: onRetry,
        onLongPress: onReact,
        onDoubleTap: onDoubleTap,
        child: Column(
          crossAxisAlignment: mine ? CrossAxisAlignment.end : CrossAxisAlignment.start,
          children: [
            Container(
              constraints: BoxConstraints(maxWidth: MediaQuery.sizeOf(context).width * 0.75),
              margin: const EdgeInsets.only(top: AppSpacing.sm),
              padding: const EdgeInsets.symmetric(horizontal: AppSpacing.md, vertical: AppSpacing.sm),
              decoration: BoxDecoration(
                color: entry.failed ? context.colors.errorSoft : color,
                borderRadius: BorderRadius.circular(AppRadius.lg),
                border: mine ? null : Border.all(color: context.colors.border),
              ),
              child: entry.failed
                  ? Text(entry.pendingText ?? '', style: text.bodyLarge?.copyWith(color: context.colors.error))
                  : content,
            ),
            if (message != null && message.reactions.isNotEmpty) _Reactions(message: message, onTap: onReact),
            if (status != null)
              Padding(
                padding: const EdgeInsets.only(top: 2),
                child: Text(
                  status,
                  style: text.labelSmall?.copyWith(
                    color: entry.failed ? context.colors.error : context.colors.inkMuted,
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}

/// A photo in the chat. Tap to see it full screen.
class _ImageBubble extends StatelessWidget {
  const _ImageBubble({
    required this.message,
    required this.mine,
    required this.showRead,
    this.onReact,
    this.onDoubleTap,
  });

  final ChatMessage message;
  final bool mine;
  final bool showRead;
  final VoidCallback? onReact;
  final VoidCallback? onDoubleTap;

  @override
  Widget build(BuildContext context) {
    final maxWidth = MediaQuery.sizeOf(context).width * 0.65;
    final w = message.imageWidth ?? 4;
    final h = message.imageHeight ?? 3;
    return Align(
      alignment: mine ? Alignment.centerRight : Alignment.centerLeft,
      child: Column(
        crossAxisAlignment: mine ? CrossAxisAlignment.end : CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.only(top: AppSpacing.sm),
            child: GestureDetector(
              onLongPress: onReact,
              onDoubleTap: onDoubleTap,
              onTap: () => Navigator.of(context).push(
                MaterialPageRoute<void>(
                  fullscreenDialog: true,
                  builder: (_) => _FullScreenPhoto(url: message.imageUrl!),
                ),
              ),
              child: ClipRRect(
                borderRadius: BorderRadius.circular(AppRadius.lg),
                child: ConstrainedBox(
                  constraints: BoxConstraints(maxWidth: maxWidth, maxHeight: 320),
                  child: AspectRatio(
                    aspectRatio: (w / h).clamp(0.5, 2.0),
                    child: Semantics(
                      label: mine ? 'Photo you sent' : 'Photo',
                      image: true,
                      child: ProfilePhotoImage(url: message.imageUrl!),
                    ),
                  ),
                ),
              ),
            ),
          ),
          if (message.reactions.isNotEmpty) _Reactions(message: message, onTap: onReact),
          if (showRead)
            Padding(
              padding: const EdgeInsets.only(top: 2),
              child: Text(
                'Read',
                style: Theme.of(context).textTheme.labelSmall?.copyWith(color: context.colors.inkMuted),
              ),
            ),
        ],
      ),
    );
  }
}

class _FullScreenPhoto extends StatelessWidget {
  const _FullScreenPhoto({required this.url});

  final String url;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(backgroundColor: Colors.black, foregroundColor: Colors.white),
      body: InteractiveViewer(
        maxScale: 4,
        child: Center(
          child: ProfilePhotoImage(url: url, fit: BoxFit.contain),
        ),
      ),
    );
  }
}

class VoiceMessageBubble extends ConsumerStatefulWidget {
  const VoiceMessageBubble({super.key, required this.message, required this.color});

  final ChatMessage message;
  final Color color;

  @override
  ConsumerState<VoiceMessageBubble> createState() => _VoiceMessageBubbleState();
}

class _VoiceMessageBubbleState extends ConsumerState<VoiceMessageBubble> {
  VoicePlayer? _player;
  StreamSubscription<bool>? _sub;
  bool _playing = false;
  bool _loading = false;

  @override
  void dispose() {
    _sub?.cancel();
    _player?.dispose();
    super.dispose();
  }

  Future<void> _toggle() async {
    if (_playing) {
      await _player?.stop();
      return;
    }
    _player ??= ref.read(voicePlayerFactoryProvider)();
    _sub ??= _player!.playing.listen((p) {
      if (mounted) setState(() => _playing = p);
    });
    setState(() => _loading = true);
    try {
      await _player!.play(widget.message.id, widget.message.audioUrl!);
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final seconds = ((widget.message.audioDurationMs ?? 0) / 1000).round();
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        IconButton(
          tooltip: _playing ? 'Stop' : 'Play voice message',
          onPressed: _loading ? null : _toggle,
          icon: _loading
              ? SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2, color: widget.color))
              : Icon(_playing ? Icons.stop_rounded : Icons.play_arrow_rounded, color: widget.color),
        ),
        Text(
          'Voice · ${seconds ~/ 60}:${(seconds % 60).toString().padLeft(2, '0')}',
          style: TextStyle(color: widget.color),
        ),
      ],
    );
  }
}

/// Shown in an empty conversation: suggested first messages.
class _Openers extends ConsumerWidget {
  const _Openers({required this.matchId, required this.name});

  final String matchId;
  final String? name;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final icebreakers = ref.watch(icebreakersProvider);
    final text = Theme.of(context).textTheme;
    return ListView(
      padding: const EdgeInsets.all(AppSpacing.xl),
      children: [
        Icon(Icons.waving_hand_outlined, size: 40, color: context.colors.primary),
        const SizedBox(height: AppSpacing.md),
        Text(name == null ? 'Say hello' : 'Say hello to $name', textAlign: TextAlign.center, style: text.titleLarge),
        const SizedBox(height: AppSpacing.sm),
        Text(
          'Not sure how to start? Tap a question to send it.',
          textAlign: TextAlign.center,
          style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
        ),
        const SizedBox(height: AppSpacing.lg),
        ...switch (icebreakers) {
          AsyncData(:final value) => [
            for (final q in value)
              Padding(
                padding: const EdgeInsets.only(bottom: AppSpacing.sm),
                child: OutlinedButton(
                  onPressed: () =>
                      ref.read(conversationProvider(matchId).notifier).sendIcebreaker(q).catchError((Object e) {
                        if (context.mounted) showErrorSnackBar(context, e);
                      }),
                  child: Text(q.text, textAlign: TextAlign.center),
                ),
              ),
          ],
          _ => const <Widget>[],
        },
      ],
    );
  }
}

class _Composer extends ConsumerStatefulWidget {
  const _Composer({required this.matchId});

  final String matchId;

  @override
  ConsumerState<_Composer> createState() => _ComposerState();
}

class _ComposerState extends ConsumerState<_Composer> {
  final _text = TextEditingController();
  bool _recording = false;
  DateTime? _recordStart;
  Timer? _ticker;

  @override
  void dispose() {
    _text.dispose();
    _ticker?.cancel();
    super.dispose();
  }

  ConversationController get _conversation => ref.read(conversationProvider(widget.matchId).notifier);

  void _sendText() {
    final text = _text.text.trim();
    if (text.isEmpty) return;
    _text.clear();
    setState(() {});
    _conversation.sendText(text).catchError((Object e) async {
      if (!mounted) return;
      if (e is ApiException && e.code == ConversationController.needsConfirmation) {
        await _confirmHurtful(text);
      } else {
        showErrorSnackBar(context, e);
      }
    });
  }

  /// The server thinks the message may be hurtful. The sender decides: edit it, or send it anyway.
  Future<void> _confirmHurtful(String text) async {
    final send = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        icon: Icon(Icons.sentiment_dissatisfied_outlined, color: context.colors.warning, size: 36),
        title: const Text('Are you sure?'),
        content: Text(
          '“$text”\n\nThis message may come across as hurtful. '
          'Kind conversations get more replies.',
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, true), child: const Text('Send anyway')),
          FilledButton(onPressed: () => Navigator.pop(context, false), child: const Text('Edit message')),
        ],
      ),
    );
    if (!mounted) return;
    if (send == true) {
      _conversation.sendText(text, confirmed: true).catchError((Object e) {
        if (mounted) showErrorSnackBar(context, e);
      });
    } else {
      _text.text = text;
      setState(() {});
    }
  }

  Future<void> _sendPhoto() async {
    ImageSource? source = ImageSource.gallery;
    if (!kIsWeb) {
      source = await showModalBottomSheet<ImageSource>(
        context: context,
        showDragHandle: true,
        builder: (context) => SafeArea(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              ListTile(
                leading: const Icon(Icons.photo_library_outlined),
                title: const Text('Choose from gallery'),
                onTap: () => Navigator.pop(context, ImageSource.gallery),
              ),
              ListTile(
                leading: const Icon(Icons.photo_camera_outlined),
                title: const Text('Take a photo'),
                onTap: () => Navigator.pop(context, ImageSource.camera),
              ),
            ],
          ),
        ),
      );
    }
    if (source == null || !mounted) return;
    final path = await ref.read(photoPickerProvider)(source);
    if (path == null || !mounted) return;
    _conversation.sendImage(path).catchError((Object e) {
      if (mounted) showErrorSnackBar(context, e);
    });
  }

  Future<void> _startRecording() async {
    final ok = await ref.read(voiceRecorderProvider).start();
    if (!mounted) return;
    if (!ok) {
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(const SnackBar(content: Text('Allow microphone access to record voice messages.')));
      return;
    }
    setState(() {
      _recording = true;
      _recordStart = DateTime.now();
    });
    _ticker = Timer.periodic(const Duration(seconds: 1), (_) {
      if (!mounted) return;
      setState(() {});
      // Server limit is 2 minutes; stop and send automatically just before it.
      if (DateTime.now().difference(_recordStart!).inSeconds >= 119) _stopAndSend();
    });
  }

  Future<void> _stopAndSend() async {
    _ticker?.cancel();
    final recording = await ref.read(voiceRecorderProvider).stop();
    if (!mounted) return;
    setState(() => _recording = false);
    if (recording == null || recording.durationMs < 500) return; // too short to be intentional
    _conversation.sendVoice(recording.path, recording.durationMs).catchError((Object e) {
      if (mounted) showErrorSnackBar(context, e);
    });
  }

  Future<void> _cancelRecording() async {
    _ticker?.cancel();
    await ref.read(voiceRecorderProvider).cancel();
    if (mounted) setState(() => _recording = false);
  }

  @override
  Widget build(BuildContext context) {
    if (_recording) {
      final seconds = DateTime.now().difference(_recordStart!).inSeconds;
      return _bar(
        Row(
          children: [
            IconButton(
              tooltip: 'Cancel recording',
              onPressed: _cancelRecording,
              icon: const Icon(Icons.delete_outline_rounded),
            ),
            Icon(Icons.fiber_manual_record_rounded, color: context.colors.error, size: 14),
            const SizedBox(width: AppSpacing.sm),
            Expanded(child: Text('Recording ${seconds ~/ 60}:${(seconds % 60).toString().padLeft(2, '0')}')),
            IconButton.filled(tooltip: 'Send voice message', onPressed: _stopAndSend, icon: const Icon(Icons.send)),
          ],
        ),
      );
    }
    return _bar(
      Row(
        children: [
          IconButton(
            tooltip: 'Send a photo',
            onPressed: _sendPhoto,
            icon: const Icon(Icons.add_photo_alternate_outlined),
          ),
          Expanded(
            child: TextField(
              controller: _text,
              minLines: 1,
              maxLines: 5,
              maxLength: 2000,
              textCapitalization: TextCapitalization.sentences,
              decoration: const InputDecoration(hintText: 'Message', counterText: ''),
              onChanged: (value) {
                setState(() {});
                if (value.trim().isNotEmpty) _conversation.userTyping();
              },
            ),
          ),
          const SizedBox(width: AppSpacing.sm),
          // Browsers record WebM/Opus, which the server doesn't accept, so recording is offered on Android/iOS only.
          _text.text.trim().isEmpty && !kIsWeb
              ? IconButton(
                  tooltip: 'Record voice message',
                  onPressed: _startRecording,
                  icon: const Icon(Icons.mic_none),
                )
              : IconButton.filled(
                  tooltip: 'Send',
                  onPressed: _text.text.trim().isEmpty ? null : _sendText,
                  icon: const Icon(Icons.send),
                ),
        ],
      ),
    );
  }

  Widget _bar(Widget child) => Container(
    padding: const EdgeInsets.fromLTRB(AppSpacing.md, AppSpacing.sm, AppSpacing.sm, AppSpacing.sm),
    decoration: BoxDecoration(
      color: context.colors.background,
      border: Border(top: BorderSide(color: context.colors.border)),
    ),
    child: child,
  );
}
