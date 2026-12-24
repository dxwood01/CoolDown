# Architecture

## 1. Decision

**Flutter for the UI, Kotlin for everything that enforces limits.**

Why the split: enforcement must keep working when the Flutter UI is closed or killed. Android runs an accessibility service in its own process, without a Flutter engine. So all rules, timing, storage and blocking live in Kotlin. Flutter only shows state and sends commands.

Alternatives considered and rejected for v1: pure Kotlin with Jetpack Compose (less glue, but the owner knows Flutter and wants to reuse the UI later for iOS), React Native (same native need, no benefit), a Dart-only engine (cannot run reliably inside the service).

## 2. Repository layout

```
.github/copilot-instructions.md                      rules for GitHub Copilot
README.md  PRIVACY.md          public project docs (PRIVACY.md is created in milestone 9)
docs/                          SPEC.md  ARCHITECTURE.md  BUILD_PLAN.md
reference/extension/           limits.js + limits.test.js (the behaviour to port; never edited, never shipped)
lib/                           Flutter app (Dart)
  main.dart
  data/native_bridge.dart      the only file that talks to platform channels
  data/models.dart             Dart copies of Config/Usage/AppEntry (parsed from JSON)
  state/app_state.dart         one ChangeNotifier holding the latest native state
  ui/                          home, add_app, rules_form, settings, status, permissions
test/                          Flutter widget and unit tests
android/app/src/main/kotlin/<package path>/
  core/                        PURE Kotlin, no Android imports
    Models.kt                  Config, AppRules, Usage, AppUsage
    Engine.kt                  port of limits.js (credit, settle, blockStatus, nextEvent, config edits)
    Clock.kt                   interface Clock { elapsed(), wall(), bootCount() } + TrustedTime rules
  store/Storage.kt             reads/writes JSON in a private file or SharedPreferences
  service/GuardService.kt      AccessibilityService: foreground detection, ticking, enforcement
  service/BlockOverlay.kt      native block screen (accessibility overlay window)
  bridge/Channels.kt           MethodChannel + EventChannel handlers for Flutter
  apps/InstalledApps.kt        launchable apps list with icons
android/app/src/test/kotlin/   JUnit tests for core/ (port of limits.test.js plus mobile cases)
```

## 3. Dependencies

Keep them near zero. Dart: only `flutter` and `flutter_lints`. Kotlin: AndroidX core only, JUnit for tests. Ask the owner before adding anything else. No networking libraries, no analytics, no crash reporters, no `INTERNET` permission in the release manifest (the debug manifest that Flutter generates may keep it for hot reload).

## 4. The core engine (pure Kotlin)

Port `reference/extension/limits.js` function by function. Same names where possible:

| JavaScript | Kotlin |
|---|---|
| `lastReset`, `nextReset` | `lastReset(now, resetTime)`, `nextReset(...)` using `java.time.ZonedDateTime` (handles DST) |
| `saveSite`, `removeSite`, `lockSite`, `setResetTime` | `saveApp`, `removeApp`, `lockApp(days)`, `extendLock(days)`, `setResetTime`; throw `RuleException` with a user-readable message |
| `validateSettings` | `validateRules` (minutes are converted to seconds in the UI; core works in seconds) |
| `remaining`, `secondsUntilLimit` | same |
| `creditUsage` | `credit(config, usage, nowElapsed)` (90 s cap kept) |
| `settle` | `settle(config, usage, nowElapsed, nowWall)` |
| `blockStatus` | `blockStatus(...)` returns `Block?(reason, untilWall)` |
| `nextEvent` | `nextEvent(...)` returns the next elapsed-time moment to re-check, or null |

Differences from the extension: package names instead of domains (no subdomain matching or overlap rule), no idle timeout, timestamps are elapsed-realtime based (see section 6), and locks last a chosen period instead of forever. The engine takes a `Clock`, so tests can control time.

Locking differs from the extension, which locked forever. Here `lockApp(config, package, days, now)` (1 to 365 days) records the lock end, `extendLock` can only add time, and `isLocked(app, now)` is true while the app is activated and its lock end is in the future. `saveApp` on an existing app, `removeApp` and `setResetTime` reject while `isLocked`. Tracking and blocking apply to every activated app, locked or unlocked (`enforcedApps`, the counterpart of the extension's `lockedDomains`).

## 5. The service (`GuardService : AccessibilityService`)

- Declared with `canRetrieveWindowContent="false"` and only `typeWindowStateChanged`. Do not read node trees or text.
- On `TYPE_WINDOW_STATE_CHANGED`: take `event.packageName`. Ignore the system UI package, input-method packages (query via `InputMethodManager`), and this app's own package (except for deciding to hide the overlay). Otherwise it is the new foreground package.
- Screen/keyguard state: a `BroadcastReceiver` registered in code for `ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON`, `ACTION_USER_PRESENT`; also check `PowerManager.isInteractive` and `KeyguardManager.isKeyguardLocked` when deciding if the clock should run.
- Ticking: while an activated (enforced) monitored app is the active foreground app, post a `Handler` message every second (cheap) that calls `engine.credit` and re-checks the block status. Also schedule an exact `postDelayed` for `nextEvent`. When no monitored app is active, stop ticking.
- Persistence: save state when the active app changes, when a block starts or ends, on screen off, and every 10 seconds while ticking. On `onServiceConnected` reload state and call `settle`.
- Blocking: ask `BlockOverlay` to show a full-screen view using `WindowManager` with type `TYPE_ACCESSIBILITY_OVERLAY` (needs no extra permission), then call `performGlobalAction(GLOBAL_ACTION_HOME)`. Remove the overlay when the foreground package changes to something not blocked.
- Events and errors are logged to the Events list in storage.

Verify on a real device: Android versions differ in how reliably the overlay appears above full-screen apps. If it fails on some device, add a fallback `BlockActivity` launched by the service, and report it to the owner.

## 6. Time model

```
elapsed = SystemClock.elapsedRealtime()   // monotonic, counts sleep, resets on reboot
wall    = System.currentTimeMillis()      // user-changeable
bootCount = Settings.Global.BOOT_COUNT
```

- Use `elapsed` for credit and for `breakUntilElapsed` within the same boot.
- Store `breakUntilWall` too. If `bootCount` changed since the value was written, use the wall time, never earlier than `highWaterWall`.
- Daily reset uses `wall` with the high-water mark (never goes backwards).
- Lock end: store `lockedUntilElapsed`, `lockedUntilWall` and the boot count exactly like a break end. Within a boot use `elapsed`; after a reboot use the wall time, never earlier than `highWaterWall`.
- Forward wall-clock jump detection: compare the wall delta with the elapsed delta between ticks. A difference over 2 minutes is logged as a `clock_changed` event.

## 7. Storage

One JSON document per concern (`config.json`, `usage.json`, `clock.json`, `events.json`) in `Context.filesDir`, written atomically (write a temp file, then rename). Parse defensively: on corrupt data log an event and start empty. The Flutter side never writes these files.

## 8. Flutter and native communication

- `MethodChannel("cooldown/core")` commands, each returns the new full state JSON or throws `PlatformException(code, message)`:
  `getState`, `listInstalledApps`, `saveApp(package, rules)`, `removeApp(package)`, `lockApp(package, days)`, `extendLock(package, days)`, `setResetTime("HH:MM")`, `getProtectionStatus`, `openAccessibilitySettings`, `openAppInfo`, `openBatterySettings`.
- `EventChannel("cooldown/state")` streams the full state JSON whenever it changes (from the service or from a command).
- App icons come as PNG bytes in `listInstalledApps` (downscaled to 96 px) and are cached in Dart memory.
- `getProtectionStatus` returns `{ accessibilityEnabled, batteryUnrestricted, notificationsAllowed, lastServiceStart }`.
- Rule violations use error code `rule` and a message the UI shows as is.
- The service and the Flutter engine share the same process; use one `Engine` instance behind a singleton `StateHolder` so there is a single writer and no divergent state.

## 9. Flutter state and UI

One `AppState extends ChangeNotifier` that subscribes to the EventChannel and exposes `state`, `protection`, and command methods. Screens use `ListenableBuilder`. No state-management package. Material 3, one accent colour, system light/dark theme, large tap targets, no animations beyond defaults. All user-facing strings live in one place so they can be translated later.

## 10. Testing

- **Kotlin unit tests (JUnit)** for `core/`: port every case in `reference/extension/limits.test.js`, then add: monotonic-clock cases (wall clock changed, reboot with a break or lock running), lock expiry, edits rejected while locked and allowed after, extend only lengthening, refill, rapid switching, daily reset during a session, corrupt data. These run with `./gradlew testDebugUnitTest` from `android/`.
- **Flutter tests:** unit tests for model parsing, widget tests for the rules form validation and the lock confirmation (period picker, end date, 5-second delay, checkbox).
- **Manual device checklist** in `docs/DEVICE_CHECKLIST.md` (created in milestone 6): the acceptance criteria in `SPEC.md` section 15, on at least one real phone.
- Never claim a test passed unless it was run in this session. Say clearly what could not be tested (for example the overlay on a real device).

## 11. Build, signing, release

- Debug: `flutter run`. Release: `flutter build apk --release`.
- Signing key: create with `keytool`, keep the `.jks` and `android/key.properties` OUT of git (listed in `.gitignore`).
- GitHub Actions: on push and pull request run `flutter analyze`, `flutter test` and the Kotlin unit tests. On a version tag build the release APK and attach it to a GitHub Release (signing via repository secrets; set up in milestone 9).
- `minSdk 26`, `targetSdk` the current Flutter default. Application id chosen by the owner in milestone 0.
