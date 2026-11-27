import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';

enum ProfileVisibility { public, matchesOnly, hidden }

class PrivacySettings {
  const PrivacySettings({
    required this.visibility,
    required this.showAge,
    required this.showDistance,
    this.showActivity = true,
  });

  factory PrivacySettings.fromJson(Map<String, dynamic> json) => PrivacySettings(
    visibility: switch (json['visibility']) {
      'MATCHES_ONLY' => ProfileVisibility.matchesOnly,
      'HIDDEN' => ProfileVisibility.hidden,
      _ => ProfileVisibility.public,
    },
    showAge: json['showAge'] as bool,
    showDistance: json['showDistance'] as bool,
    showActivity: json['showActivity'] as bool? ?? true,
  );

  final ProfileVisibility visibility;
  final bool showAge;
  final bool showDistance;

  /// Others see "Active today" / "Active this week".
  final bool showActivity;

  Map<String, dynamic> toJson() => {
    'visibility': switch (visibility) {
      ProfileVisibility.public => 'PUBLIC',
      ProfileVisibility.matchesOnly => 'MATCHES_ONLY',
      ProfileVisibility.hidden => 'HIDDEN',
    },
    'showAge': showAge,
    'showDistance': showDistance,
    'showActivity': showActivity,
  };

  PrivacySettings copyWith({ProfileVisibility? visibility, bool? showAge, bool? showDistance, bool? showActivity}) =>
      PrivacySettings(
        visibility: visibility ?? this.visibility,
        showAge: showAge ?? this.showAge,
        showDistance: showDistance ?? this.showDistance,
        showActivity: showActivity ?? this.showActivity,
      );
}

/// "Hide me from my contacts". [available] is false when the server has the feature turned off.
class HiddenContactsStatus {
  const HiddenContactsStatus({required this.available, required this.enabled, required this.count});

  factory HiddenContactsStatus.fromJson(Map<String, dynamic> json) => HiddenContactsStatus(
    available: json['available'] as bool,
    enabled: json['enabled'] as bool,
    count: json['count'] as int,
  );

  final bool available;
  final bool enabled;
  final int count;
}

class VerificationState {
  const VerificationState({required this.verified, this.status, this.rejectionReason});

  factory VerificationState.fromJson(Map<String, dynamic> json) => VerificationState(
    verified: json['verified'] as bool,
    status: json['status'] as String?,
    rejectionReason: json['rejectionReason'] as String?,
  );

  final bool verified;

  /// PENDING, APPROVED, REJECTED, or null if never submitted.
  final String? status;
  final String? rejectionReason;
}

class PremiumPlan {
  const PremiumPlan({
    required this.id,
    required this.name,
    required this.priceMinor,
    required this.currency,
    required this.durationDays,
    this.description,
  });

  factory PremiumPlan.fromJson(Map<String, dynamic> json) => PremiumPlan(
    id: json['id'] as String,
    name: json['name'] as String,
    description: json['description'] as String?,
    priceMinor: json['priceMinor'] as int,
    currency: json['currency'] as String,
    durationDays: json['durationDays'] as int,
  );

  final String id;
  final String name;
  final String? description;
  final int priceMinor;
  final String currency;
  final int durationDays;

  String get price {
    final major = priceMinor / 100;
    final symbol = currency == 'INR' ? '₹' : '$currency ';
    return '$symbol${major == major.roundToDouble() ? major.toStringAsFixed(0) : major.toStringAsFixed(2)}';
  }
}

class PremiumStatus {
  const PremiumStatus({
    required this.active,
    required this.paymentsAvailable,
    required this.freeDailyLikes,
    this.planName,
    this.endsAt,
  });

  factory PremiumStatus.fromJson(Map<String, dynamic> json) => PremiumStatus(
    active: json['active'] as bool,
    planName: json['planName'] as String?,
    endsAt: json['endsAt'] == null ? null : DateTime.parse(json['endsAt'] as String),
    paymentsAvailable: json['paymentsAvailable'] as bool,
    freeDailyLikes: json['freeDailyLikes'] as int,
  );

  final bool active;
  final String? planName;
  final DateTime? endsAt;
  final bool paymentsAvailable;
  final int freeDailyLikes;
}

class BlockedUser {
  const BlockedUser({required this.userId, required this.displayName});

  factory BlockedUser.fromJson(Map<String, dynamic> json) =>
      BlockedUser(userId: json['userId'] as String, displayName: json['displayName'] as String);

  final String userId;
  final String displayName;
}

class DateIdea {
  const DateIdea({
    required this.id,
    required this.title,
    required this.category,
    this.description,
    this.venueName,
    this.city,
    this.priceLevel,
  });

  factory DateIdea.fromJson(Map<String, dynamic> json) => DateIdea(
    id: json['id'] as String,
    title: json['title'] as String,
    category: json['category'] as String,
    description: json['description'] as String?,
    venueName: json['venueName'] as String?,
    city: json['city'] as String?,
    priceLevel: json['priceLevel'] as int?,
  );

  final String id;
  final String title;
  final String category;
  final String? description;
  final String? venueName;
  final String? city;
  final int? priceLevel;
}

enum ReportReason {
  fakeProfile('FAKE_PROFILE', 'Fake profile or scam'),
  harassment('HARASSMENT', 'Harassment or threats'),
  inappropriate('INAPPROPRIATE_CONTENT', 'Inappropriate photos or messages'),
  spam('SPAM_OR_SCAM', 'Spam or asking for money'),
  underage('UNDERAGE', 'May be under 18'),
  hate('HATE_SPEECH', 'Hate speech'),
  other('OTHER', 'Something else');

  const ReportReason(this.api, this.label);

  final String api;
  final String label;
}

abstract interface class SettingsRepository {
  Future<PrivacySettings> privacy();
  Future<PrivacySettings> updatePrivacy(PrivacySettings settings);
  Future<void> setPhotoPrivacy(String photoId, {required bool matchesOnly});
  Future<VerificationState> verification();
  Future<VerificationState> submitSelfie(String filePath);
  Future<List<PremiumPlan>> plans();
  Future<PremiumStatus> premium();
  Future<List<BlockedUser>> blocked();
  Future<void> block(String userId);
  Future<void> unblock(String userId);
  Future<void> report(String userId, ReportReason reason, {String? details, String? messageId, bool alsoBlock});
  Future<String> exportData();
  Future<void> deactivate();
  Future<void> deleteAccount(String password);
  Future<List<DateIdea>> dateIdeas(String matchId);
  Future<HiddenContactsStatus> hiddenContacts();

  /// Sends the phone numbers once; the server keeps only keyed hashes.
  Future<HiddenContactsStatus> hideFromContacts(List<String> phoneNumbers);
  Future<HiddenContactsStatus> stopHidingFromContacts();
}

class ApiSettingsRepository implements SettingsRepository {
  ApiSettingsRepository(this._api);

  final ApiClient _api;

  @override
  Future<PrivacySettings> privacy() => _api.get('/me/privacy', decode: (d) => PrivacySettings.fromJson(asJson(d)));

  @override
  Future<PrivacySettings> updatePrivacy(PrivacySettings settings) =>
      _api.put('/me/privacy', body: settings.toJson(), decode: (d) => PrivacySettings.fromJson(asJson(d)));

  @override
  Future<HiddenContactsStatus> hiddenContacts() =>
      _api.get('/me/hidden-contacts', decode: (d) => HiddenContactsStatus.fromJson(asJson(d)));

  @override
  Future<HiddenContactsStatus> hideFromContacts(List<String> phoneNumbers) => _api.put(
    '/me/hidden-contacts',
    body: {'phoneNumbers': phoneNumbers},
    decode: (d) => HiddenContactsStatus.fromJson(asJson(d)),
  );

  @override
  Future<HiddenContactsStatus> stopHidingFromContacts() =>
      _api.delete('/me/hidden-contacts', decode: (d) => HiddenContactsStatus.fromJson(asJson(d)));

  @override
  Future<void> setPhotoPrivacy(String photoId, {required bool matchesOnly}) => _api.put(
    '/me/photos/$photoId/privacy',
    body: {'privacy': matchesOnly ? 'MATCHES_ONLY' : 'PUBLIC'},
    decode: (_) {},
  );

  @override
  Future<VerificationState> verification() =>
      _api.get('/me/verification', decode: (d) => VerificationState.fromJson(asJson(d)));

  @override
  Future<VerificationState> submitSelfie(String filePath) => _api.upload(
    '/me/verification',
    filePath: filePath,
    field: 'selfie',
    decode: (d) => VerificationState.fromJson(asJson(d)),
  );

  @override
  Future<List<PremiumPlan>> plans() => _api.get(
    '/premium/plans',
    decode: (d) => (d as List).map((e) => PremiumPlan.fromJson(e as Map<String, dynamic>)).toList(),
  );

  @override
  Future<PremiumStatus> premium() => _api.get('/me/premium', decode: (d) => PremiumStatus.fromJson(asJson(d)));

  @override
  Future<List<BlockedUser>> blocked() => _api.get(
    '/blocks',
    decode: (d) => (d as List).map((e) => BlockedUser.fromJson(e as Map<String, dynamic>)).toList(),
  );

  @override
  Future<void> block(String userId) => _api.postNoContent('/blocks', body: {'userId': userId});

  @override
  Future<void> unblock(String userId) => _api.delete('/blocks/$userId', decode: (_) {});

  @override
  Future<void> report(
    String userId,
    ReportReason reason, {
    String? details,
    String? messageId,
    bool alsoBlock = false,
  }) => _api.post(
    '/reports',
    body: {
      'userId': userId,
      'reason': reason.api,
      if (details != null && details.trim().isNotEmpty) 'details': details.trim(),
      'messageId': ?messageId,
      'alsoBlock': alsoBlock,
    },
    decode: (_) {},
  );

  @override
  Future<String> exportData() => _api.get('/me/export', decode: (d) => const JsonEncoder.withIndent('  ').convert(d));

  @override
  Future<void> deactivate() => _api.postNoContent('/me/deactivate');

  @override
  Future<void> deleteAccount(String password) => _api.postNoContent('/me/delete', body: {'password': password});

  @override
  Future<List<DateIdea>> dateIdeas(String matchId) => _api.get(
    '/matches/$matchId/date-ideas',
    decode: (d) => (d as List).map((e) => DateIdea.fromJson(e as Map<String, dynamic>)).toList(),
  );
}

final settingsRepositoryProvider = Provider<SettingsRepository>(
  (ref) => ApiSettingsRepository(ref.watch(apiClientProvider)),
);
