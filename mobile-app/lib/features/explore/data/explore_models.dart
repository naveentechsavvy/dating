// Mirrors of the backend explore and matching DTOs.

import '../../profile/data/profile_models.dart';

class InterestTag {
  const InterestTag({required this.id, required this.name, required this.shared});

  factory InterestTag.fromJson(Map<String, dynamic> json) =>
      InterestTag(id: json['id'] as int, name: json['name'] as String, shared: json['shared'] as bool);

  final int id;
  final String name;

  /// The viewer chose this interest too.
  final bool shared;
}

class Compatibility {
  const Compatibility({required this.score, required this.reasons});

  factory Compatibility.fromJson(Map<String, dynamic> json) =>
      Compatibility(score: json['score'] as int, reasons: (json['reasons'] as List).cast<String>());

  final int score;
  final List<String> reasons;
}

/// How a person liked me. Sent only where I may know: Super Likes, the Likes list, and their profile page.
class LikeInfo {
  const LikeInfo({required this.superLike, this.comment, this.context});

  factory LikeInfo.fromJson(Map<String, dynamic> json) => LikeInfo(
    superLike: json['superLike'] as bool? ?? false,
    comment: json['comment'] as String?,
    context: json['context'] as String?,
  );

  final bool superLike;
  final String? comment;

  /// What the like was about, e.g. "Liked your photo".
  final String? context;
}

/// Another person, as the server allows the viewer to see them.
class ProfileCard {
  const ProfileCard({
    required this.userId,
    required this.displayName,
    required this.photos,
    required this.interests,
    required this.compatibility,
    this.age,
    this.city,
    this.distance,
    this.bio,
    this.education,
    this.profession,
    this.relationshipGoal,
    this.verified = false,
    this.prompts = const [],
    this.activity,
    this.like,
  });

  factory ProfileCard.fromJson(Map<String, dynamic> json) => ProfileCard(
    userId: json['userId'] as String,
    displayName: json['displayName'] as String,
    age: json['age'] as int?,
    city: json['city'] as String?,
    distance: json['distance'] as String?,
    bio: json['bio'] as String?,
    education: json['education'] as String?,
    profession: json['profession'] as String?,
    relationshipGoal: json['relationshipGoal'] == null
        ? null
        : RelationshipGoal.fromApi(json['relationshipGoal'] as String),
    verified: json['verified'] as bool? ?? false,
    photos: (json['photos'] as List).map((e) => ProfilePhoto.fromJson(e as Map<String, dynamic>)).toList(),
    interests: (json['interests'] as List).map((e) => InterestTag.fromJson(e as Map<String, dynamic>)).toList(),
    compatibility: Compatibility.fromJson(json['compatibility'] as Map<String, dynamic>),
    prompts: ((json['prompts'] as List?) ?? const [])
        .map((e) => PromptAnswer.fromJson(e as Map<String, dynamic>))
        .toList(),
    activity: json['activity'] as String?,
    like: json['like'] == null ? null : LikeInfo.fromJson(json['like'] as Map<String, dynamic>),
  );

  final String userId;
  final String displayName;

  /// Null when the person hides their age.
  final int? age;
  final String? city;

  /// A rough bucket such as "Less than 5 km away"; null when hidden.
  final String? distance;
  final String? bio;
  final String? education;
  final String? profession;
  final RelationshipGoal? relationshipGoal;
  final bool verified;
  final List<ProfilePhoto> photos;
  final List<InterestTag> interests;
  final Compatibility compatibility;
  final List<PromptAnswer> prompts;

  /// "Active today" or "Active this week", or null.
  final String? activity;

  /// Set when this person liked me and I may know how.
  final LikeInfo? like;

  String get title => age == null ? displayName : '$displayName, $age';
}

class MatchItem {
  const MatchItem({
    required this.matchId,
    required this.matchedAt,
    required this.profile,
    this.lastMessageType,
    this.lastMessagePreview,
    this.lastMessageAt,
    this.unreadCount = 0,
  });

  factory MatchItem.fromJson(Map<String, dynamic> json) {
    final last = json['lastMessage'] as Map<String, dynamic>?;
    return MatchItem(
      matchId: json['matchId'] as String,
      matchedAt: DateTime.parse(json['matchedAt'] as String),
      profile: ProfileCard.fromJson(json['profile'] as Map<String, dynamic>),
      lastMessageType: last?['type'] as String?,
      lastMessagePreview: last?['body'] as String?,
      lastMessageAt: last == null ? null : DateTime.parse(last['createdAt'] as String),
      unreadCount: json['unreadCount'] as int? ?? 0,
    );
  }

  final String matchId;
  final DateTime matchedAt;
  final ProfileCard profile;
  final String? lastMessageType;
  final String? lastMessagePreview;
  final DateTime? lastMessageAt;
  final int unreadCount;

  /// One-line summary for the match list.
  String get preview => switch (lastMessageType) {
    null => 'New match. Say hello!',
    'VOICE' => 'Voice message',
    'IMAGE' => 'Photo',
    _ => lastMessagePreview ?? '',
  };
}

/// People who liked me. When [locked], only the count is known (no Premium).
class LikesSummary {
  const LikesSummary({required this.count, required this.locked, required this.profiles});

  factory LikesSummary.fromJson(Map<String, dynamic> json) => LikesSummary(
    count: json['count'] as int,
    locked: json['locked'] as bool,
    profiles: (json['profiles'] as List).map((e) => ProfileCard.fromJson(e as Map<String, dynamic>)).toList(),
  );

  final int count;
  final bool locked;
  final List<ProfileCard> profiles;
}

class PersonView {
  const PersonView({required this.profile, required this.likedYou, this.matchId});

  factory PersonView.fromJson(Map<String, dynamic> json) => PersonView(
    profile: ProfileCard.fromJson(json['profile'] as Map<String, dynamic>),
    likedYou: json['likedYou'] as bool,
    matchId: json['matchId'] as String?,
  );

  final ProfileCard profile;
  final bool likedYou;
  final String? matchId;
}

enum SwipeAction { like, pass }

/// Extras a like can carry. [photoId] or [promptId] says what the like is about.
class LikeOptions {
  const LikeOptions({this.superLike = false, this.comment, this.photoId, this.promptId});

  final bool superLike;
  final String? comment;
  final String? photoId;
  final int? promptId;

  Map<String, dynamic> toJson() => {
    if (superLike) 'superLike': true,
    if (comment != null && comment!.trim().isNotEmpty) 'comment': comment!.trim(),
    'photoId': ?photoId,
    'promptId': ?promptId,
  };
}

/// What Discover needs to show its extra buttons: Super Likes left, Undo, Boost.
class Perks {
  const Perks({
    required this.superLikesLeft,
    required this.superLikesPerDay,
    required this.canUndo,
    required this.canBoost,
    this.boostActiveUntil,
    this.boostAvailableAt,
  });

  factory Perks.fromJson(Map<String, dynamic> json) {
    final boost = json['boost'] as Map<String, dynamic>? ?? const {};
    DateTime? time(Object? v) => v == null ? null : DateTime.parse(v as String);
    return Perks(
      superLikesLeft: json['superLikesLeft'] as int,
      superLikesPerDay: json['superLikesPerDay'] as int,
      canUndo: json['canUndo'] as bool,
      canBoost: boost['entitled'] as bool? ?? false,
      boostActiveUntil: time(boost['activeUntil']),
      boostAvailableAt: time(boost['availableAt']),
    );
  }

  final int superLikesLeft;
  final int superLikesPerDay;
  final bool canUndo;

  /// The account's plan includes Boost.
  final bool canBoost;
  final DateTime? boostActiveUntil;

  /// When the next boost can start (once a day), or null if now.
  final DateTime? boostAvailableAt;
}

class SwipeResult {
  const SwipeResult({required this.matched, this.matchId});

  factory SwipeResult.fromJson(Map<String, dynamic> json) =>
      SwipeResult(matched: json['matched'] as bool, matchId: json['matchId'] as String?);

  final bool matched;
  final String? matchId;
}
