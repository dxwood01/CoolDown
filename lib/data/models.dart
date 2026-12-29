import 'dart:convert';
import 'dart:typed_data';

class AppRules {
  const AppRules({
    required this.label,
    required this.daily,
    required this.continuous,
    required this.breakSeconds,
    required this.awayRefill,
    required this.activated,
    required this.lockedUntilElapsedMs,
    required this.lockedUntilWallMs,
    required this.lockBootCount,
  });

  final String label;
  final int? daily;
  final int? continuous;
  final int breakSeconds;
  final int awayRefill;
  final bool activated;
  final int? lockedUntilElapsedMs;
  final int? lockedUntilWallMs;
  final int? lockBootCount;

  bool get isDraft => !activated;

  Map<String, Object?> toJson() => {
    'label': label,
    'daily': daily,
    'continuous': continuous,
    'breakSeconds': breakSeconds,
    'awayRefill': awayRefill,
    'activated': activated,
    'lockedUntilElapsedMs': lockedUntilElapsedMs,
    'lockedUntilWallMs': lockedUntilWallMs,
    'lockBootCount': lockBootCount,
  };

  factory AppRules.fromJson(Object? json) {
    final map = _object(json, 'app rules');
    return AppRules(
      label: _string(map['label'], 'label'),
      daily: _nullableInt(map['daily'], 'daily'),
      continuous: _nullableInt(map['continuous'], 'continuous'),
      breakSeconds: _integer(map['breakSeconds'], 'breakSeconds'),
      awayRefill: _integer(map['awayRefill'], 'awayRefill'),
      activated: _boolean(map['activated'], 'activated'),
      lockedUntilElapsedMs: _nullableInt(
        map['lockedUntilElapsedMs'],
        'lockedUntilElapsedMs',
      ),
      lockedUntilWallMs: _nullableInt(
        map['lockedUntilWallMs'],
        'lockedUntilWallMs',
      ),
      lockBootCount: _nullableInt(map['lockBootCount'], 'lockBootCount'),
    );
  }
}

class AppUsage {
  const AppUsage({
    required this.daily,
    required this.continuous,
    required this.breakUntilElapsedMs,
    required this.breakUntilWallMs,
    required this.breakBootCount,
    required this.lastActiveElapsedMs,
    required this.lastActiveBootCount,
  });

  final double daily;
  final double continuous;
  final int breakUntilElapsedMs;
  final int breakUntilWallMs;
  final int breakBootCount;
  final int lastActiveElapsedMs;
  final int lastActiveBootCount;

  Map<String, Object?> toJson() => {
    'daily': daily,
    'continuous': continuous,
    'breakUntilElapsedMs': breakUntilElapsedMs,
    'breakUntilWallMs': breakUntilWallMs,
    'breakBootCount': breakBootCount,
    'lastActiveElapsedMs': lastActiveElapsedMs,
    'lastActiveBootCount': lastActiveBootCount,
  };

  factory AppUsage.fromJson(Object? json) {
    final map = _object(json, 'app usage');
    return AppUsage(
      daily: _number(map['daily'], 'daily'),
      continuous: _number(map['continuous'], 'continuous'),
      breakUntilElapsedMs: _integer(
        map['breakUntilElapsedMs'],
        'breakUntilElapsedMs',
      ),
      breakUntilWallMs: _integer(map['breakUntilWallMs'], 'breakUntilWallMs'),
      breakBootCount: _integer(map['breakBootCount'], 'breakBootCount'),
      lastActiveElapsedMs: _integer(
        map['lastActiveElapsedMs'],
        'lastActiveElapsedMs',
      ),
      lastActiveBootCount: _integer(
        map['lastActiveBootCount'],
        'lastActiveBootCount',
      ),
    );
  }
}

class ActiveApp {
  const ActiveApp({
    required this.packageName,
    required this.sinceElapsedMs,
    required this.bootCount,
  });

  final String packageName;
  final int sinceElapsedMs;
  final int bootCount;

  Map<String, Object?> toJson() => {
    'package': packageName,
    'sinceElapsedMs': sinceElapsedMs,
    'bootCount': bootCount,
  };

  factory ActiveApp.fromJson(Object? json) {
    final map = _object(json, 'active app');
    return ActiveApp(
      packageName: _string(map['package'], 'package'),
      sinceElapsedMs: _integer(map['sinceElapsedMs'], 'sinceElapsedMs'),
      bootCount: _integer(map['bootCount'], 'bootCount'),
    );
  }
}

class NativeEvent {
  const NativeEvent({required this.type, required this.wallMs});

  final String type;
  final int wallMs;

  Map<String, Object?> toJson() => {'type': type, 'wallMs': wallMs};

  factory NativeEvent.fromJson(Object? json) {
    final map = _object(json, 'event');
    return NativeEvent(
      type: _string(map['type'], 'type'),
      wallMs: _integer(map['wallMs'], 'wallMs'),
    );
  }
}

class MonitoredApp {
  const MonitoredApp({
    required this.packageName,
    required this.rules,
    required this.usage,
  });

  final String packageName;
  final AppRules rules;
  final AppUsage? usage;

  Map<String, Object?> toJson() => {
    'rules': rules.toJson(),
    'usage': usage?.toJson(),
  };
}

class NativeState {
  const NativeState({
    required this.resetTime,
    required this.apps,
    required this.dayStart,
    required this.active,
    required this.highWaterWallMs,
    required this.bootCount,
    required this.events,
  });

  final String resetTime;
  final Map<String, MonitoredApp> apps;
  final int dayStart;
  final ActiveApp? active;
  final int highWaterWallMs;
  final int bootCount;
  final List<NativeEvent> events;

  String toJsonString() => jsonEncode({
    'config': {
      'resetTime': resetTime,
      'apps': {
        for (final entry in apps.entries) entry.key: entry.value.rules.toJson(),
      },
    },
    'usage': {
      'dayStart': dayStart,
      'active': active?.toJson(),
      'apps': {
        for (final entry in apps.entries)
          if (entry.value.usage != null) entry.key: entry.value.usage!.toJson(),
      },
    },
    'clock': {'highWaterWallMs': highWaterWallMs, 'bootCount': bootCount},
    'events': events.map((event) => event.toJson()).toList(),
  });

  factory NativeState.fromJsonString(String source) {
    final decoded = jsonDecode(source);
    final root = _object(decoded, 'state');
    final config = _object(root['config'], 'config');
    final usage = _object(root['usage'], 'usage');
    final clock = _object(root['clock'], 'clock');
    final rulesByPackage = _object(config['apps'], 'apps');
    final usageByPackage = _object(usage['apps'], 'usage.apps');
    final apps = <String, MonitoredApp>{};
    for (final entry in rulesByPackage.entries) {
      apps[entry.key] = MonitoredApp(
        packageName: entry.key,
        rules: AppRules.fromJson(entry.value),
        usage: usageByPackage.containsKey(entry.key)
            ? AppUsage.fromJson(usageByPackage[entry.key])
            : null,
      );
    }
    final eventsJson = root['events'];
    if (eventsJson is! List) {
      throw const FormatException('Expected events to be a list.');
    }
    return NativeState(
      resetTime: _string(config['resetTime'], 'resetTime'),
      apps: apps,
      dayStart: _integer(usage['dayStart'], 'dayStart'),
      active: usage['active'] == null
          ? null
          : ActiveApp.fromJson(usage['active']),
      highWaterWallMs: _integer(clock['highWaterWallMs'], 'highWaterWallMs'),
      bootCount: _integer(clock['bootCount'], 'bootCount'),
      events: eventsJson.map(NativeEvent.fromJson).toList(),
    );
  }
}

class InstalledApp {
  const InstalledApp({
    required this.packageName,
    required this.label,
    required this.icon,
  });

  final String packageName;
  final String label;
  final Uint8List icon;

  factory InstalledApp.fromMessage(Object? value) {
    final map = _object(value, 'installed app');
    final icon = map['icon'];
    if (icon is! Uint8List) {
      throw const FormatException('Expected app icon to be PNG bytes.');
    }
    return InstalledApp(
      packageName: _string(map['packageName'], 'packageName'),
      label: _string(map['label'], 'label'),
      icon: icon,
    );
  }
}

class ProtectionStatus {
  const ProtectionStatus({
    required this.accessibilityEnabled,
    required this.batteryUnrestricted,
    required this.notificationsAllowed,
    required this.lastServiceStart,
  });

  final bool accessibilityEnabled;
  final bool batteryUnrestricted;
  final bool notificationsAllowed;
  final int? lastServiceStart;

  factory ProtectionStatus.fromMessage(Object? value) {
    final map = _object(value, 'protection status');
    return ProtectionStatus(
      accessibilityEnabled: _boolean(
        map['accessibilityEnabled'],
        'accessibilityEnabled',
      ),
      batteryUnrestricted: _boolean(
        map['batteryUnrestricted'],
        'batteryUnrestricted',
      ),
      notificationsAllowed: _boolean(
        map['notificationsAllowed'],
        'notificationsAllowed',
      ),
      lastServiceStart: _nullableInt(
        map['lastServiceStart'],
        'lastServiceStart',
      ),
    );
  }
}

Map<String, Object?> _object(Object? value, String name) {
  if (value is! Map) {
    throw FormatException('Expected $name to be an object.');
  }
  return value.map<String, Object?>((key, value) {
    if (key is! String) {
      throw FormatException('Expected $name keys to be strings.');
    }
    return MapEntry<String, Object?>(key, value);
  });
}

String _string(Object? value, String name) {
  if (value is! String) {
    throw FormatException('Expected $name to be a string.');
  }
  return value;
}

bool _boolean(Object? value, String name) {
  if (value is! bool) {
    throw FormatException('Expected $name to be a boolean.');
  }
  return value;
}

int _integer(Object? value, String name) {
  if (value is! int) {
    throw FormatException('Expected $name to be an integer.');
  }
  return value;
}

int? _nullableInt(Object? value, String name) {
  if (value == null) return null;
  return _integer(value, name);
}

double _number(Object? value, String name) {
  if (value is! num || !value.isFinite) {
    throw FormatException('Expected $name to be a finite number.');
  }
  return value.toDouble();
}
