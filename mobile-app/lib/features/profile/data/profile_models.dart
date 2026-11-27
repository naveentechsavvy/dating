// Mirrors of the backend profile DTOs. Enum values are the backend's names.

enum Gender {
  woman('WOMAN', 'Woman'),
  man('MAN', 'Man'),
  nonBinary('NON_BINARY', 'Non-binary'),
  other('OTHER', 'Other');

  const Gender(this.api, this.label);

  final String api;
  final String label;

  static Gender fromApi(String value) => values.firstWhere((g) => g.api == value);
}

enum RelationshipGoal {
  marriage('MARRIAGE', 'Marriage'),
  longTerm('LONG_TERM', 'Long-term relationship'),
  longTermOpenToShort('LONG_TERM_OPEN_TO_SHORT', 'Long-term, open to short'),
  shortTermOpenToLong('SHORT_TERM_OPEN_TO_LONG', 'Short-term, open to long'),
  shortTerm('SHORT_TERM', 'Short-term fun'),
  friendship('FRIENDSHIP', 'New friends'),
  unsure('UNSURE', 'Still figuring it out');

  const RelationshipGoal(this.api, this.label);

  final String api;
  final String label;

  static RelationshipGoal fromApi(String value) => values.firstWhere((g) => g.api == value);
}

class ProfileBasics {
  const ProfileBasics({
    required this.displayName,
    required this.birthDate,
    required this.age,
    required this.gender,
    this.bio,
    this.education,
    this.profession,
    this.relationshipGoal,
  });

  factory ProfileBasics.fromJson(Map<String, dynamic> json) => ProfileBasics(
    displayName: json['displayName'] as String,
    birthDate: DateTime.parse(json['birthDate'] as String),
    age: json['age'] as int,
    gender: Gender.fromApi(json['gender'] as String),
    bio: json['bio'] as String?,
    education: json['education'] as String?,
    profession: json['profession'] as String?,
    relationshipGoal: json['relationshipGoal'] == null
        ? null
        : RelationshipGoal.fromApi(json['relationshipGoal'] as String),
  );

  final String displayName;
  final DateTime birthDate;
  final int age;
  final Gender gender;
  final String? bio;
  final String? education;
  final String? profession;
  final RelationshipGoal? relationshipGoal;
}

class ProfilePhoto {
  const ProfilePhoto({
    required this.id,
    required this.position,
    required this.primary,
    required this.url,
    this.matchesOnly = false,
  });

  factory ProfilePhoto.fromJson(Map<String, dynamic> json) => ProfilePhoto(
    id: json['id'] as String,
    position: json['position'] as int,
    primary: json['primary'] as bool,
    url: json['url'] as String,
    matchesOnly: json['privacy'] == 'MATCHES_ONLY',
  );

  final String id;
  final int position;
  final bool primary;

  /// Path on the API host, e.g. /api/v1/photos/{id}. Requires the access token.
  final String url;

  /// Shown only to matches.
  final bool matchesOnly;
}

class Interest {
  const Interest({required this.id, required this.name, required this.category});

  factory Interest.fromJson(Map<String, dynamic> json) =>
      Interest(id: json['id'] as int, name: json['name'] as String, category: json['category'] as String);

  final int id;
  final String name;
  final String category;
}

class DiscoveryPreferences {
  const DiscoveryPreferences({
    required this.minAge,
    required this.maxAge,
    required this.maxDistanceKm,
    required this.interestedIn,
    required this.relationshipGoals,
  });

  factory DiscoveryPreferences.fromJson(Map<String, dynamic> json) => DiscoveryPreferences(
    minAge: json['minAge'] as int,
    maxAge: json['maxAge'] as int,
    maxDistanceKm: json['maxDistanceKm'] as int,
    interestedIn: (json['interestedIn'] as List).map((e) => Gender.fromApi(e as String)).toSet(),
    relationshipGoals: (json['relationshipGoals'] as List).map((e) => RelationshipGoal.fromApi(e as String)).toSet(),
  );

  final int minAge;
  final int maxAge;
  final int maxDistanceKm;
  final Set<Gender> interestedIn;
  final Set<RelationshipGoal> relationshipGoals;

  Map<String, dynamic> toJson() => {
    'minAge': minAge,
    'maxAge': maxAge,
    'maxDistanceKm': maxDistanceKm,
    'interestedIn': interestedIn.map((g) => g.api).toList(),
    'relationshipGoals': relationshipGoals.map((g) => g.api).toList(),
  };
}

class ProfileLocation {
  const ProfileLocation({required this.city, required this.latitude, required this.longitude});

  factory ProfileLocation.fromJson(Map<String, dynamic> json) => ProfileLocation(
    city: json['city'] as String,
    latitude: (json['latitude'] as num).toDouble(),
    longitude: (json['longitude'] as num).toDouble(),
  );

  final String city;
  final double latitude;
  final double longitude;
}

/// The onboarding steps, in the order the app asks for them.
enum OnboardingStep { basics, photos, interests, preferences, location }

class ProfileCompletion {
  const ProfileCompletion({
    required this.basics,
    required this.photos,
    required this.interests,
    required this.preferences,
    required this.location,
    required this.complete,
  });

  factory ProfileCompletion.fromJson(Map<String, dynamic> json) => ProfileCompletion(
    basics: json['basics'] as bool,
    photos: json['photos'] as bool,
    interests: json['interests'] as bool,
    preferences: json['preferences'] as bool,
    location: json['location'] as bool,
    complete: json['complete'] as bool,
  );

  final bool basics;
  final bool photos;
  final bool interests;
  final bool preferences;
  final bool location;
  final bool complete;

  bool isDone(OnboardingStep step) => switch (step) {
    OnboardingStep.basics => basics,
    OnboardingStep.photos => photos,
    OnboardingStep.interests => interests,
    OnboardingStep.preferences => preferences,
    OnboardingStep.location => location,
  };

  /// The first step that still needs doing, or null when the profile is complete.
  OnboardingStep? get nextStep {
    for (final step in OnboardingStep.values) {
      if (!isDone(step)) return step;
    }
    return null;
  }
}

/// A prompt people can answer on their profile, e.g. "My perfect Sunday is…".
class Prompt {
  const Prompt({required this.id, required this.text, this.category});

  factory Prompt.fromJson(Map<String, dynamic> json) =>
      Prompt(id: json['id'] as int, text: json['text'] as String, category: json['category'] as String?);

  final int id;
  final String text;
  final String? category;
}

/// One answered prompt on a profile.
class PromptAnswer {
  const PromptAnswer({required this.promptId, required this.prompt, required this.answer});

  factory PromptAnswer.fromJson(Map<String, dynamic> json) => PromptAnswer(
    promptId: json['promptId'] as int,
    prompt: json['prompt'] as String,
    answer: json['answer'] as String,
  );

  final int promptId;
  final String prompt;
  final String answer;
}

class MyProfile {
  const MyProfile({
    required this.userId,
    required this.basics,
    required this.photos,
    required this.interests,
    required this.preferences,
    required this.location,
    required this.completion,
    this.prompts = const [],
  });

  factory MyProfile.fromJson(Map<String, dynamic> json) => MyProfile(
    userId: json['userId'] as String,
    basics: json['basics'] == null ? null : ProfileBasics.fromJson(json['basics'] as Map<String, dynamic>),
    photos: (json['photos'] as List).map((e) => ProfilePhoto.fromJson(e as Map<String, dynamic>)).toList(),
    interests: (json['interests'] as List).map((e) => Interest.fromJson(e as Map<String, dynamic>)).toList(),
    preferences: json['preferences'] == null
        ? null
        : DiscoveryPreferences.fromJson(json['preferences'] as Map<String, dynamic>),
    location: json['location'] == null ? null : ProfileLocation.fromJson(json['location'] as Map<String, dynamic>),
    completion: ProfileCompletion.fromJson(json['completion'] as Map<String, dynamic>),
    prompts: ((json['prompts'] as List?) ?? const [])
        .map((e) => PromptAnswer.fromJson(e as Map<String, dynamic>))
        .toList(),
  );

  final String userId;
  final ProfileBasics? basics;
  final List<ProfilePhoto> photos;
  final List<Interest> interests;
  final DiscoveryPreferences? preferences;
  final ProfileLocation? location;
  final ProfileCompletion completion;
  final List<PromptAnswer> prompts;

  MyProfile withPhotos(List<ProfilePhoto> photos) => MyProfile(
    userId: userId,
    basics: basics,
    photos: photos,
    interests: interests,
    preferences: preferences,
    location: location,
    completion: completion,
    prompts: prompts,
  );
}
