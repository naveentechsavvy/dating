import 'dart:io';

import 'package:audioplayers/audioplayers.dart';
import 'package:flutter/foundation.dart' show kIsWeb, Uint8List;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';
import 'package:record/record.dart';

import '../../../core/util/ids.dart';
import 'chat_repository.dart';

class Recording {
  const Recording({required this.path, required this.durationMs});

  final String path;
  final int durationMs;
}

/// Records voice messages as AAC in an M4A file (the format the server accepts).
abstract interface class VoiceRecorder {
  /// Returns false if microphone permission was refused.
  Future<bool> start();
  Future<Recording?> stop();
  Future<void> cancel();
}

class DeviceVoiceRecorder implements VoiceRecorder {
  final _recorder = AudioRecorder();
  DateTime? _startedAt;
  String? _path;

  @override
  Future<bool> start() async {
    if (!await _recorder.hasPermission()) return false;
    final dir = await getTemporaryDirectory();
    _path = '${dir.path}/voice-${newUuid()}.m4a';
    await _recorder.start(
      const RecordConfig(encoder: AudioEncoder.aacLc, bitRate: 64000, numChannels: 1),
      path: _path!,
    );
    _startedAt = DateTime.now();
    return true;
  }

  @override
  Future<Recording?> stop() async {
    final path = await _recorder.stop();
    final started = _startedAt;
    _startedAt = null;
    if (path == null || started == null) return null;
    return Recording(path: path, durationMs: DateTime.now().difference(started).inMilliseconds);
  }

  @override
  Future<void> cancel() async {
    await _recorder.cancel();
    _startedAt = null;
  }
}

final voiceRecorderProvider = Provider.autoDispose<VoiceRecorder>((ref) => DeviceVoiceRecorder());

/// Plays a voice message: downloads it once (with the access token) into the cache, then plays the file.
abstract interface class VoicePlayer {
  Stream<bool> get playing;
  Future<void> play(String messageId, String audioUrl);
  Future<void> stop();
  Future<void> dispose();
}

class DeviceVoicePlayer implements VoicePlayer {
  DeviceVoicePlayer(this._repo);

  final ChatRepository _repo;
  final _player = AudioPlayer();

  @override
  Stream<bool> get playing => _player.onPlayerStateChanged.map((s) => s == PlayerState.playing);

  @override
  Future<void> play(String messageId, String audioUrl) async {
    if (kIsWeb) {
      // No file system in the browser: play straight from the downloaded bytes.
      final bytes = Uint8List.fromList(await _repo.audioBytes(audioUrl));
      await _player.play(BytesSource(bytes, mimeType: 'audio/mp4'));
      return;
    }
    final dir = await getTemporaryDirectory();
    final file = File('${dir.path}/voice-cache-$messageId.m4a');
    if (!await file.exists()) {
      await file.writeAsBytes(await _repo.audioBytes(audioUrl), flush: true);
    }
    await _player.play(DeviceFileSource(file.path));
  }

  @override
  Future<void> stop() => _player.stop();

  @override
  Future<void> dispose() => _player.dispose();
}

final voicePlayerFactoryProvider = Provider<VoicePlayer Function()>(
  (ref) =>
      () => DeviceVoicePlayer(ref.read(chatRepositoryProvider)),
);
