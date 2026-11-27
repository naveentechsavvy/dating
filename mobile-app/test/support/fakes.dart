import 'dart:async';

import 'package:dating_app/app/app.dart';
import 'package:dating_app/core/push/push_messaging.dart';
import 'package:dating_app/core/theme/theme_mode.dart';
import 'package:dating_app/core/realtime/realtime_client.dart';
import 'package:dating_app/features/chat/data/chat_repository.dart';
import 'package:dating_app/features/chat/data/voice_audio.dart';
import 'package:dating_app/features/notifications/notifications.dart';
import 'package:dating_app/features/settings/data/settings_repository.dart';
import 'package:dating_app/features/settings/data/phone_contacts.dart';
import 'package:dating_app/features/chat/presentation/share_date_sheet.dart';
import 'package:dating_app/core/auth/token_storage.dart';
import 'package:dating_app/core/network/api_exception.dart';
import 'package:dating_app/features/auth/data/auth_repository.dart';
import 'package:dating_app/features/explore/data/explore_models.dart';
import 'package:dating_app/features/explore/data/explore_repository.dart';
import 'package:dating_app/features/profile/data/profile_models.dart';
import 'package:dating_app/features/profile/data/profile_repository.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

final testChallenge = OtpChallenge(
  challengeId: 'challenge-1',
  channel: 'EMAIL',
  maskedDestination: 'a***@example.com',
  expiresAt: DateTime.now().add(const Duration(minutes: 10)),
  resendAvailableAt: DateTime.now().add(const Duration(seconds: 60)),
);

const testTokens = StoredTokens(accessToken: 'access', refreshToken: 'refresh');

class FakeAuthRepository implements AuthRepository {
  AuthResult loginResult = const Authenticated(testTokens);
  Object? loginError;
  final calls = <String>[];

  @override
  Future<AuthResult> login({required String identifier, required String password}) async {
    calls.add('login:$identifier');
    if (loginError != null) throw loginError!;
    return loginResult;
  }

  @override
  Future<OtpChallenge> register({required String identifier, required String password}) async {
    calls.add('register:$identifier');
    return testChallenge;
  }

  @override
  Future<AuthResult> verifyRegistration({required String challengeId, required String code}) async {
    calls.add('verify:$code');
    if (code != '123456') {
      throw const ApiException(code: 'OTP_INVALID', message: 'The code is incorrect.', statusCode: 400);
    }
    return const Authenticated(testTokens);
  }

  @override
  Future<OtpChallenge> resendCode(String challengeId) async => testChallenge;

  @override
  Future<void> logout(String refreshToken) async => calls.add('logout');

  @override
  Future<OtpChallenge> forgotPassword(String identifier) async => testChallenge;

  @override
  Future<void> resetPassword({required String challengeId, required String code, required String newPassword}) async {}
}

const _noneDone = {
  'basics': false,
  'photos': false,
  'interests': false,
  'preferences': false,
  'location': false,
  'complete': false,
};

MyProfile profileWith({Map<String, bool> completion = _noneDone, bool withData = false}) {
  final json = <String, dynamic>{
    'userId': 'me',
    'photos': withData
        ? [
            {'id': 'p1', 'position': 0, 'primary': true, 'url': '/api/v1/photos/p1'},
          ]
        : <Object>[],
    'interests': withData
        ? [
            {'id': 1, 'name': 'Hiking', 'category': 'Active'},
          ]
        : <Object>[],
    'completion': completion,
  };
  if (withData) {
    json['basics'] = {
      'displayName': 'Asha',
      'birthDate': '1998-04-02',
      'age': 28,
      'gender': 'WOMAN',
      'bio': 'Coffee first.',
    };
    json['preferences'] = {
      'minAge': 24,
      'maxAge': 35,
      'maxDistanceKm': 25,
      'interestedIn': ['MAN'],
      'relationshipGoals': <String>[],
    };
    json['location'] = {'city': 'Chennai', 'latitude': 13.08, 'longitude': 80.27};
  }
  return MyProfile.fromJson(json);
}

class FakeProfileRepository implements ProfileRepository {
  FakeProfileRepository(this.profile);

  MyProfile profile;
  BasicsInput? savedBasics;

  @override
  Future<MyProfile> getMyProfile() async => profile;

  @override
  Future<MyProfile> updateBasics(BasicsInput input) async {
    savedBasics = input;
    // Basics saved; nothing else yet (in particular, no photos).
    return profile = profileWith(completion: {..._noneDone, 'basics': true}, withData: true).withPhotos(const []);
  }

  @override
  Future<MyProfile> updatePreferences(DiscoveryPreferences preferences) async => profile;

  @override
  Future<MyProfile> updateInterests(Set<int> interestIds) async => profile;

  @override
  Future<MyProfile> updateLocation({required double latitude, required double longitude, required String city}) async =>
      profile;

  @override
  Future<List<Interest>> listInterests() async => const [Interest(id: 1, name: 'Hiking', category: 'Active')];

  static const promptCatalog = [
    Prompt(id: 1, text: 'My perfect Sunday is…', category: 'Lifestyle'),
    Prompt(id: 2, text: 'I geek out on…', category: 'Fun'),
  ];

  List<({int promptId, String answer})>? savedPrompts;

  @override
  Future<List<Prompt>> listPrompts() async => promptCatalog;

  @override
  Future<MyProfile> updatePrompts(List<({int promptId, String answer})> answers) async {
    savedPrompts = answers;
    return profile = MyProfile(
      userId: profile.userId,
      basics: profile.basics,
      photos: profile.photos,
      interests: profile.interests,
      preferences: profile.preferences,
      location: profile.location,
      completion: profile.completion,
      prompts: [
        for (final a in answers)
          PromptAnswer(
            promptId: a.promptId,
            prompt: promptCatalog.firstWhere((p) => p.id == a.promptId).text,
            answer: a.answer,
          ),
      ],
    );
  }

  @override
  Future<List<ProfilePhoto>> uploadPhoto(String filePath) async => profile.photos;

  @override
  Future<List<ProfilePhoto>> deletePhoto(String photoId) async => profile.photos;

  @override
  Future<List<ProfilePhoto>> reorderPhotos(List<String> photoIds) async => profile.photos;

  // A 1x1 transparent PNG.
  @override
  Future<List<int>> photoBytes(String url) async => const [
    137,
    80,
    78,
    71,
    13,
    10,
    26,
    10,
    0,
    0,
    0,
    13,
    73,
    72,
    68,
    82,
    0,
    0,
    0,
    1,
    0,
    0,
    0,
    1,
    8,
    6,
    0,
    0,
    0,
    31,
    21,
    196,
    137,
    0,
    0,
    0,
    13,
    73,
    68,
    65,
    84,
    120,
    156,
    99,
    0,
    1,
    0,
    0,
    5,
    0,
    1,
    13,
    10,
    45,
    180,
    0,
    0,
    0,
    0,
    73,
    69,
    78,
    68,
    174,
    66,
    96,
    130,
  ];
}

const completeFlags = {
  'basics': true,
  'photos': true,
  'interests': true,
  'preferences': true,
  'location': true,
  'complete': true,
};

ProfileCard personCard(String id, String name, {int score = 80}) => ProfileCard.fromJson({
  'userId': id,
  'displayName': name,
  'age': 29,
  'city': 'Chennai',
  'distance': 'Less than 5 km away',
  'verified': false,
  'photos': [
    {'id': 'ph-$id', 'position': 0, 'primary': true, 'url': '/api/v1/photos/ph-$id'},
  ],
  'interests': [
    {'id': 1, 'name': 'Hiking', 'shared': true},
    {'id': 2, 'name': 'Chess', 'shared': false},
  ],
  'compatibility': {
    'score': score,
    'reasons': ['You both like Hiking'],
  },
});

class FakeExploreRepository implements ExploreRepository {
  List<ProfileCard> picks = [];
  List<ProfileCard> explore = [];
  List<ProfileCard> likes = [];
  List<MatchItem> matchList = [];
  final Map<String, PersonView> people = {};

  /// Users who already liked the viewer: liking them back makes a match.
  final Set<String> likedViewer = {};
  final swipes = <String>[];
  final unmatched = <String>[];

  @override
  Future<List<ProfileCard>> dailyPicks() async => _unanswered(picks);

  @override
  Future<List<ProfileCard>> discover() async => _unanswered(explore);

  bool likesLocked = false;

  @override
  Future<LikesSummary> likesReceived() async {
    final people = _unanswered(likes);
    return LikesSummary(count: people.length, locked: likesLocked, profiles: likesLocked ? const [] : people);
  }

  @override
  Future<List<MatchItem>> matches() async => matchList.where((m) => !unmatched.contains(m.matchId)).toList();

  @override
  Future<PersonView> person(String userId) async => people[userId]!;

  /// Options sent with each swipe, by user id.
  final swipeOptions = <String, LikeOptions?>{};
  Perks perksValue = const Perks(superLikesLeft: 1, superLikesPerDay: 1, canUndo: false, canBoost: false);
  int boosts = 0;

  @override
  Future<SwipeResult> swipe(String userId, SwipeAction action, {LikeOptions? options}) async {
    swipes.add('${action.name}:$userId');
    swipeOptions[userId] = options;
    final matched = action == SwipeAction.like && likedViewer.contains(userId);
    return SwipeResult(matched: matched, matchId: matched ? 'match-$userId' : null);
  }

  @override
  Future<String> undoLastPass() async {
    final last = swipes.lastWhere(
      (s) => s.startsWith('pass:'),
      orElse: () => throw const ApiException(code: 'NOTHING_TO_UNDO', message: 'Nothing to undo.', statusCode: 409),
    );
    swipes.remove(last);
    return last.substring('pass:'.length);
  }

  @override
  Future<Perks> perks() async => perksValue;

  @override
  Future<void> boost() async => boosts++;

  @override
  Future<void> unmatch(String matchId) async => unmatched.add(matchId);

  List<ProfileCard> _unanswered(List<ProfileCard> cards) =>
      cards.where((c) => !swipes.any((s) => s.endsWith(':${c.userId}'))).toList();
}

ChatMessage chatMessage(String id, String senderId, String body, {String? clientId, int minutesAgo = 0}) => ChatMessage(
  id: id,
  matchId: 'm1',
  senderId: senderId,
  type: 'TEXT',
  body: body,
  clientMessageId: clientId,
  createdAt: DateTime.now().subtract(Duration(minutes: minutesAgo)),
);

class FakeChatRepository implements ChatRepository {
  List<ChatMessage> messages = [];
  final sent = <String>[];
  final sentClientIds = <String>[];
  int failNextSends = 0;
  int markReadCalls = 0;
  int _n = 0;

  @override
  Future<List<ChatMessage>> history(String matchId, {DateTime? before}) async => messages;

  Future<ChatMessage> _send(String clientId, String type, String body) async {
    if (failNextSends > 0) {
      failNextSends--;
      throw const ApiException(code: 'NETWORK_UNAVAILABLE', message: "Can't reach the server.");
    }
    sent.add('$type:$body');
    sentClientIds.add(clientId);
    return ChatMessage(
      id: 'sent-${_n++}',
      matchId: 'm1',
      senderId: 'me',
      type: type,
      body: body,
      clientMessageId: clientId,
      createdAt: DateTime.now(),
    );
  }

  /// Texts containing this word need confirmation, like the server's "may be hurtful" check.
  String hurtfulWord = 'idiot';

  @override
  Future<ChatMessage> sendText(String matchId, String clientMessageId, String text, {bool confirmed = false}) {
    if (!confirmed && text.contains(hurtfulWord)) {
      throw const ApiException(
        code: 'MESSAGE_NEEDS_CONFIRMATION',
        message: 'This message may be hurtful.',
        statusCode: 422,
      );
    }
    return _send(clientMessageId, confirmed ? 'TEXT!' : 'TEXT', text);
  }

  @override
  Future<ChatMessage> sendImage(String matchId, String clientMessageId, String filePath) =>
      _send(clientMessageId, 'IMAGE', filePath);

  @override
  Future<List<int>> imageBytes(String url) async => const [];

  @override
  Future<ChatMessage> sendIcebreaker(String matchId, String clientMessageId, String icebreakerId) =>
      _send(clientMessageId, 'ICEBREAKER', 'What does your perfect Sunday look like?');

  @override
  Future<ChatMessage> sendVoice(String matchId, String clientMessageId, String filePath, int durationMs) =>
      _send(clientMessageId, 'VOICE', '$filePath:$durationMs');

  @override
  Future<void> markRead(String matchId) async => markReadCalls++;

  @override
  Future<List<Icebreaker>> icebreakers() async => const [
    Icebreaker(id: 'q1', text: 'What does your perfect Sunday look like?'),
  ];

  @override
  Future<List<int>> audioBytes(String url) async => const [];

  /// "messageId:emoji" for each reaction sent, "messageId:-" for each removal.
  final reactionCalls = <String>[];
  int typingCalls = 0;
  bool failReactions = false;

  Future<ChatMessage> _reacted(String messageId, String? emoji) async {
    if (failReactions) throw const ApiException(code: 'NETWORK_UNAVAILABLE', message: "Can't reach the server.");
    reactionCalls.add('$messageId:${emoji ?? '-'}');
    final i = messages.indexWhere((m) => m.id == messageId);
    final updated = messages[i].withReaction('me', emoji);
    messages = [...messages]..[i] = updated;
    return updated;
  }

  @override
  Future<ChatMessage> react(String messageId, String emoji) => _reacted(messageId, emoji);

  @override
  Future<ChatMessage> removeReaction(String messageId) => _reacted(messageId, null);

  @override
  Future<void> typing(String matchId) async => typingCalls++;
}

class FakeNotificationRepository implements NotificationRepository {
  List<AppNotification> items = [];
  int allReadCalls = 0;
  final registeredDevices = <String>[];
  final removedDevices = <String>[];

  @override
  Future<void> registerDevice(String token, String platform) async => registeredDevices.add(token);

  @override
  Future<void> removeDevice(String token) async => removedDevices.add(token);

  @override
  Future<List<AppNotification>> list() async => items;

  @override
  Future<int> unreadCount() async => items.where((n) => !n.read).length;

  @override
  Future<void> markRead(String id) async {}

  @override
  Future<void> markAllRead() async {
    allReadCalls++;
    items = [
      for (final n in items)
        AppNotification(id: n.id, type: n.type, title: n.title, body: n.body, read: true, createdAt: n.createdAt),
    ];
  }
}

/// Push notifications the test controls: a fixed token, a permission answer, and taps sent by hand.
class FakePushMessaging implements PushMessaging {
  FakePushMessaging({this.token = 'device-token-1', this.permissionGranted = true, this.launchedWith});

  String token;
  bool permissionGranted;
  Map<String, String>? launchedWith;
  int permissionRequests = 0;
  final _refresh = StreamController<String>.broadcast();
  final _opened = StreamController<Map<String, String>>.broadcast();

  void refreshToken(String newToken) {
    token = newToken;
    _refresh.add(newToken);
  }

  void tap(Map<String, String> data) => _opened.add(data);

  @override
  String get platform => 'ANDROID';

  @override
  Future<String?> requestPermissionAndToken() async {
    permissionRequests++;
    return permissionGranted ? token : null;
  }

  @override
  Future<String?> currentToken() async => permissionGranted ? token : null;

  @override
  Stream<String> get onTokenRefresh => _refresh.stream;

  @override
  Future<Map<String, String>?> initialOpenedData() async => launchedWith;

  @override
  Stream<Map<String, String>> get onOpened => _opened.stream;
}

/// Live events the test pushes by hand.
class FakeRealtime implements RealtimeConnection {
  final _controller = StreamController<RealtimeEvent>.broadcast();

  void push(String type, Map<String, dynamic> data) => _controller.add(RealtimeEvent(type, data));

  @override
  Stream<RealtimeEvent> get events => _controller.stream;

  @override
  void dispose() {}
}

class FakeVoiceRecorder implements VoiceRecorder {
  bool permission = true;
  bool recording = false;

  @override
  Future<bool> start() async => recording = permission;

  @override
  Future<Recording?> stop() async {
    recording = false;
    return const Recording(path: '/tmp/voice.m4a', durationMs: 4200);
  }

  @override
  Future<void> cancel() async => recording = false;
}

class FakeSettingsRepository implements SettingsRepository {
  PrivacySettings privacySettings = const PrivacySettings(
    visibility: ProfileVisibility.public,
    showAge: true,
    showDistance: true,
  );
  final calls = <String>[];
  String? deletePasswordAccepted = 'correct-horse-42';

  @override
  Future<PrivacySettings> privacy() async => privacySettings;

  @override
  Future<PrivacySettings> updatePrivacy(PrivacySettings settings) async {
    calls.add('privacy:${settings.toJson()['visibility']}:${settings.showAge}:${settings.showDistance}');
    return privacySettings = settings;
  }

  @override
  Future<void> setPhotoPrivacy(String photoId, {required bool matchesOnly}) async =>
      calls.add('photoPrivacy:$photoId:$matchesOnly');

  @override
  Future<VerificationState> verification() async => const VerificationState(verified: false);

  @override
  Future<VerificationState> submitSelfie(String filePath) async {
    calls.add('selfie:$filePath');
    return const VerificationState(verified: false, status: 'PENDING');
  }

  @override
  Future<List<PremiumPlan>> plans() async => const [
    PremiumPlan(id: 'p1', name: 'Premium · 1 month', priceMinor: 49900, currency: 'INR', durationDays: 30),
  ];

  @override
  Future<PremiumStatus> premium() async =>
      const PremiumStatus(active: false, paymentsAvailable: false, freeDailyLikes: 50);

  @override
  Future<List<BlockedUser>> blocked() async => const [];

  @override
  Future<void> block(String userId) async => calls.add('block:$userId');

  @override
  Future<void> unblock(String userId) async => calls.add('unblock:$userId');

  @override
  Future<void> report(
    String userId,
    ReportReason reason, {
    String? details,
    String? messageId,
    bool alsoBlock = false,
  }) async => calls.add('report:$userId:${reason.api}:$alsoBlock');

  @override
  Future<String> exportData() async => '{"account": {}}';

  @override
  Future<void> deactivate() async => calls.add('deactivate');

  @override
  Future<void> deleteAccount(String password) async {
    if (password != deletePasswordAccepted) {
      throw const ApiException(code: 'INVALID_CREDENTIALS', message: 'The password is incorrect.', statusCode: 401);
    }
    calls.add('delete');
  }

  HiddenContactsStatus hiddenContactsStatus = const HiddenContactsStatus(available: true, enabled: false, count: 0);

  @override
  Future<HiddenContactsStatus> hiddenContacts() async => hiddenContactsStatus;

  @override
  Future<HiddenContactsStatus> hideFromContacts(List<String> phoneNumbers) async {
    calls.add('hideFrom:${phoneNumbers.join(',')}');
    return hiddenContactsStatus = HiddenContactsStatus(available: true, enabled: true, count: phoneNumbers.length);
  }

  @override
  Future<HiddenContactsStatus> stopHidingFromContacts() async {
    calls.add('stopHiding');
    return hiddenContactsStatus = const HiddenContactsStatus(available: true, enabled: false, count: 0);
  }

  @override
  Future<List<DateIdea>> dateIdeas(String matchId) async => const [
    DateIdea(id: 'd1', title: 'Filter coffee walk', category: 'COFFEE', venueName: 'Corner Café'),
  ];
}

class FakePhoneContacts implements PhoneContacts {
  /// Null: permission refused.
  List<String>? numbers = const ['+91 98765 43210', '044 2345 6789'];

  @override
  bool get supported => true;

  @override
  Future<List<String>?> readNumbers() async => numbers;
}

/// Collects what would have gone to the phone's share sheet.
final sharedTexts = <String>[];

/// The whole app with fake repositories and in-memory token storage. No network, sockets or devices.
Widget testApp({
  required FakeAuthRepository auth,
  required FakeProfileRepository profile,
  FakeExploreRepository? explore,
  FakeChatRepository? chat,
  FakeNotificationRepository? notifications,
  FakeRealtime? realtime,
  FakeVoiceRecorder? recorder,
  FakeSettingsRepository? settings,
  FakePushMessaging? push,
  FakePhoneContacts? contacts,
  MemoryThemeModeStore? themeStore,
  StoredTokens? storedTokens,
}) {
  return ProviderScope(
    overrides: [
      if (push != null) pushMessagingProvider.overrideWithValue(push),
      tokenStorageProvider.overrideWithValue(MemoryTokenStorage(storedTokens)),
      authRepositoryProvider.overrideWithValue(auth),
      profileRepositoryProvider.overrideWithValue(profile),
      exploreRepositoryProvider.overrideWithValue(explore ?? FakeExploreRepository()),
      chatRepositoryProvider.overrideWithValue(chat ?? FakeChatRepository()),
      notificationRepositoryProvider.overrideWithValue(notifications ?? FakeNotificationRepository()),
      realtimeConnectionProvider.overrideWithValue(realtime ?? FakeRealtime()),
      voiceRecorderProvider.overrideWithValue(recorder ?? FakeVoiceRecorder()),
      settingsRepositoryProvider.overrideWithValue(settings ?? FakeSettingsRepository()),
      phoneContactsProvider.overrideWithValue(contacts ?? FakePhoneContacts()),
      themeModeStoreProvider.overrideWithValue(themeStore ?? MemoryThemeModeStore()),
      dateSharerProvider.overrideWithValue((text) async => sharedTexts.add(text)),
    ],
    child: const DatingApp(),
  );
}

/// A typical phone screen (411 x 914 logical pixels) instead of the 800 x 600 test default.
void usePhoneScreen(WidgetTester tester) {
  tester.view.physicalSize = const Size(1080, 2400);
  tester.view.devicePixelRatio = 2.625;
  addTearDown(tester.view.reset);
}
