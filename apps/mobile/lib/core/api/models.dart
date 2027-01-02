/// The data that core sends and accepts. See contracts/openapi/core.yaml.
library;

typedef Json = Map<String, dynamic>;

List<T> _list<T>(Object? json, T Function(Json) parse) => [
  for (final item in json as List<dynamic>) parse(item as Json),
];

DateTime? _time(Object? json) =>
    json == null ? null : DateTime.parse(json as String);

class PrivacyContact {
  const PrivacyContact({required this.name, required this.email});

  final String name;
  final String email;
}

class Notice {
  const Notice({
    required this.purpose,
    required this.version,
    required this.language,
    required this.title,
    required this.text,
  });

  factory Notice.fromJson(Json json) => Notice(
    purpose: json['purpose'] as String,
    version: json['version'] as String,
    language: json['language'] as String,
    title: json['title'] as String,
    text: json['text'] as String,
  );

  final String purpose;
  final String version;
  final String language;
  final String title;
  final String text;
}

class PrivacyNotices {
  const PrivacyNotices({required this.contact, required this.notices});

  factory PrivacyNotices.fromJson(Json json) {
    final contact = json['contact'] as Json?;
    return PrivacyNotices(
      contact: contact == null
          ? null
          : PrivacyContact(
              name: contact['name'] as String,
              email: contact['email'] as String,
            ),
      notices: _list(json['notices'], Notice.fromJson),
    );
  }

  final PrivacyContact? contact;
  final List<Notice> notices;

  Notice? of(String purpose) =>
      notices.where((notice) => notice.purpose == purpose).firstOrNull;
}

class ConsentState {
  const ConsentState({
    required this.purpose,
    required this.granted,
    required this.decidedAt,
    required this.newConsentNeeded,
  });

  factory ConsentState.fromJson(Json json) => ConsentState(
    purpose: json['purpose'] as String,
    granted: json['granted'] as bool,
    decidedAt: _time(json['decidedAt']),
    newConsentNeeded: json['newConsentNeeded'] as bool,
  );

  final String purpose;
  final bool granted;

  /// Null if the user has never decided.
  final DateTime? decidedAt;
  final bool newConsentNeeded;

  bool get active => granted && !newConsentNeeded;
}

class ConsentEvent {
  const ConsentEvent({
    required this.purpose,
    required this.granted,
    required this.decidedAt,
  });

  factory ConsentEvent.fromJson(Json json) => ConsentEvent(
    purpose: json['purpose'] as String,
    granted: json['granted'] as bool,
    decidedAt: DateTime.parse(json['decidedAt'] as String),
  );

  final String purpose;
  final bool granted;
  final DateTime decidedAt;
}

class Consents {
  const Consents({required this.current, required this.history});

  factory Consents.fromJson(Json json) => Consents(
    current: _list(json['current'], ConsentState.fromJson),
    history: _list(json['history'], ConsentEvent.fromJson),
  );

  final List<ConsentState> current;
  final List<ConsentEvent> history;

  ConsentState? of(String purpose) =>
      current.where((state) => state.purpose == purpose).firstOrNull;
}

class ActivityEntry {
  const ActivityEntry({
    required this.action,
    required this.detail,
    required this.refused,
    required this.at,
  });

  factory ActivityEntry.fromJson(Json json) => ActivityEntry(
    action: json['action'] as String,
    detail: json['detail'] as String?,
    refused: json['result'] == 'refused',
    at: DateTime.parse(json['at'] as String),
  );

  final String action;
  final String? detail;
  final bool refused;
  final DateTime at;
}

class ActivityPage {
  const ActivityPage({required this.entries, required this.next});

  factory ActivityPage.fromJson(Json json) => ActivityPage(
    entries: _list(json['entries'], ActivityEntry.fromJson),
    next: json['next'] as int?,
  );

  final List<ActivityEntry> entries;
  final int? next;
}

class DeletionPreview {
  const DeletionPreview({
    required this.erased,
    required this.kept,
    required this.keptUntil,
  });

  factory DeletionPreview.fromJson(Json json) => DeletionPreview(
    erased: (json['erased'] as List<dynamic>).cast<String>(),
    kept: (json['kept'] as List<dynamic>).cast<String>(),
    keptUntil: _time(json['keptUntil']),
  );

  final List<String> erased;
  final List<String> kept;
  final DateTime? keptUntil;
}

enum Mode { normal, player }

enum Level { recreational, amateur, professional }

class Sport {
  const Sport({required this.code, required this.name});

  factory Sport.fromJson(Json json) =>
      Sport(code: json['code'] as String, name: json['name'] as String);

  /// For a sport that is not listed. The user types its name.
  static const other = 'other';

  final String code;
  final String name;
}

class ProfileSport {
  const ProfileSport({required this.code, this.otherName, required this.level});

  factory ProfileSport.fromJson(Json json) => ProfileSport(
    code: json['code'] as String,
    otherName: json['otherName'] as String?,
    level: Level.values.byName(json['level'] as String),
  );

  final String code;
  final String? otherName;
  final Level level;

  Json toJson() => {'code': code, 'otherName': otherName, 'level': level.name};

  ProfileSport withLevel(Level level) =>
      ProfileSport(code: code, otherName: otherName, level: level);
}

class Profile {
  const Profile({
    this.name,
    this.mode = Mode.normal,
    this.sports = const <ProfileSport>[],
  });

  factory Profile.fromJson(Json json) => Profile(
    name: json['name'] as String?,
    mode: Mode.values.byName(json['mode'] as String),
    sports: _list(json['sports'], ProfileSport.fromJson),
  );

  static const maxSports = 5;
  static const maxName = 50;
  static const maxOtherName = 40;

  final String? name;
  final Mode mode;

  /// The first one is the main sport.
  final List<ProfileSport> sports;

  bool get isEmpty => name == null && sports.isEmpty;

  Json toJson() => {
    'name': name,
    'mode': mode.name,
    'sports': [for (final sport in sports) sport.toJson()],
  };

  Profile withMode(Mode mode) =>
      Profile(name: name, mode: mode, sports: sports);
}
