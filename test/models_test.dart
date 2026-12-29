import 'package:flutter_test/flutter_test.dart';

import 'package:cooldown/data/models.dart';

void main() {
  test('parses native state with drafts, usage, and events', () {
    final state = NativeState.fromJsonString('''
    {
      "config": {
        "resetTime": "04:00",
        "apps": {
          "example.app": {
            "label": "Example",
            "daily": 3600,
            "continuous": null,
            "breakSeconds": 60,
            "awayRefill": 90,
            "activated": false,
            "lockedUntilElapsedMs": null,
            "lockedUntilWallMs": null,
            "lockBootCount": null
          }
        }
      },
      "usage": {
        "dayStart": 1234,
        "active": null,
        "apps": {
          "example.app": {
            "daily": 12.5,
            "continuous": 3,
            "breakUntilElapsedMs": 0,
            "breakUntilWallMs": 0,
            "breakBootCount": 0,
            "lastActiveElapsedMs": 100,
            "lastActiveBootCount": 2
          }
        }
      },
      "clock": {"highWaterWallMs": 9876, "bootCount": 2},
      "events": [{"type": "storage_corrupt", "wallMs": 4321}]
    }
    ''');

    final app = state.apps['example.app']!;
    expect(state.resetTime, '04:00');
    expect(app.rules.isDraft, isTrue);
    expect(app.rules.daily, 3600);
    expect(app.rules.continuous, isNull);
    expect(app.usage?.daily, 12.5);
    expect(state.highWaterWallMs, 9876);
    expect(state.events.single.type, 'storage_corrupt');
  });

  test('rejects invalid native model shapes', () {
    expect(
      () => NativeState.fromJsonString(
        '{"config": [], "usage": {}, "clock": {}, "events": []}',
      ),
      throwsFormatException,
    );
  });
}
