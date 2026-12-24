# Build plan

Ten milestones. Do them in order, one per GitHub Copilot session. After each milestone: review the diff, run the app or tests yourself, commit, then start a fresh session (`/clear`) for the next one.

## How to use each prompt

1. Open the Chat view in the project folder and pick Plan mode (or type `/plan`) so it proposes before it edits. Switch to Agent mode only after you approve the plan.
2. Paste the milestone prompt. Answer its questions. Approve the plan only when it matches the milestone's goal.
3. Let it build. Run the "Check it yourself" steps.
4. Commit: `git add -A && git commit -m "Milestone N: <title>"`.

Every prompt begins the same way, so Copilot always has context even if the instructions file is not picked up. It is repeated in each prompt below on purpose.

---

## Milestone 0: Project scaffold and repo hygiene

**Goal:** an empty Flutter Android app that builds, runs on your phone, and has CI.

**Check it yourself:** `flutter run` shows the default screen on your phone; `flutter analyze` is clean; the GitHub Actions run is green after you push.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md and docs/ARCHITECTURE.md fully before doing anything.
This is milestone 0 of docs/BUILD_PLAN.md. Goal: a clean Flutter Android scaffold.

The Flutter project already exists in this folder (created with flutter create, Android only). Do this:
1. Ask me for the application id (for example com.<myname>.cooldown) and the app display name, then apply them. Do not guess.
2. Set minSdk to 26. Keep targetSdk at the Flutter default.
3. Create the folder structure from ARCHITECTURE.md section 2 as empty placeholder files only where needed (do not create files that have no content yet).
4. Replace the default counter app with a minimal Material 3 app that shows the title "Cool Down" and supports light and dark system themes.
5. Configure analysis_options.yaml with flutter_lints.
6. Make sure .gitignore ignores build outputs, local.properties, *.jks, *.keystore and android/key.properties.
7. Add .github/workflows/ci.yml that runs flutter pub get, flutter analyze and flutter test on push and pull request.
8. Run flutter analyze and flutter test and report the real results.
Ask me questions first if anything is unclear. Do not add dependencies.
```

---

## Milestone 1: Core engine in Kotlin (no UI, no Android)

**Goal:** the rules from `limits.js` ported to pure Kotlin, fully unit-tested.

**Check it yourself:** from the `android` folder run `./gradlew testDebugUnitTest` (on Windows: `gradlew.bat testDebugUnitTest`). Open the test file and confirm each test from `reference/extension/limits.test.js` has a Kotlin equivalent.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (sections 3 to 6 and 8) and docs/ARCHITECTURE.md (sections 4 and 6) fully.
This is milestone 1 of docs/BUILD_PLAN.md. Goal: the pure Kotlin core engine in android/app/src/main/kotlin/<package>/core/, with JUnit tests.

Port reference/extension/limits.js to Kotlin following the mapping table in ARCHITECTURE.md section 4. Port every test in reference/extension/limits.test.js, adapting the lock tests: the extension locks forever, but this app locks for a chosen period (SPEC section 8). Implement lockApp(days 1 to 365), extendLock(days, never shortens) and isLocked(now); edits, removal and reset-time changes are allowed only when not locked. Then add tests for: lock expiry (edits rejected before the end and allowed after), extendLock only lengthening, a lock running across a reboot, monotonic-clock behaviour (wall clock moved backwards and forwards must not change usage), a break that survives a reboot (bootCount changed), daily reset while a session is running, rapid switching between two apps, and invalid rule values.
Rules: no Android imports in core/. Time is passed in through a Clock interface so tests control it. Throw RuleException with a user-readable message for rule violations. Keep it simple, no extra abstractions.
Make sure JUnit is configured in the android project. Run the tests and report the real output. Plan first and ask me questions before writing code.
```

---

## Milestone 2: Storage and Flutter bridge

**Goal:** state persists on the phone and Flutter can read it and send commands. A temporary debug screen proves it works.

**Check it yourself:** in the debug screen add a draft app, kill the app, reopen it, and see the draft still there. Try to edit a locked app via the debug button and see the rule error.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (sections 8, 13, 14) and docs/ARCHITECTURE.md (sections 7 and 8) fully.
This is milestone 2 of docs/BUILD_PLAN.md. Goal: storage plus the Flutter bridge.

1. Implement store/Storage.kt (atomic JSON files in filesDir, defensive parsing, corrupt data starts empty and logs an event).
2. Implement a singleton StateHolder that owns the one Engine instance, loads state, applies commands, saves, and notifies listeners.
3. Implement bridge/Channels.kt with the MethodChannel and EventChannel from ARCHITECTURE.md section 8, plus apps/InstalledApps.kt (launchable apps with 96 px PNG icons; use a <queries> intent for the launcher in the manifest, NOT QUERY_ALL_PACKAGES).
4. Implement lib/data/native_bridge.dart, lib/data/models.dart and lib/state/app_state.dart.
5. Add a TEMPORARY debug screen listing state as text with buttons to add a draft app, lock it for N days (in DEBUG BUILDS ONLY also allow N minutes), extend the lock, try to remove it, and set the reset time. Mark it clearly as temporary.
6. Add Kotlin tests for Storage and Flutter tests for model parsing. Run everything and report real results.
Plan first. Ask me questions before assuming anything.
```

---

## Milestone 3: Accessibility service, foreground detection, counting (no blocking yet)

**Goal:** the service runs, knows the foreground app, and credits usage for locked apps. It only logs; it does not block.

**Check it yourself:** enable the service (see START_HERE.md section 7), lock Instagram via the debug screen, use it for a minute, switch away and back. The debug screen shows daily and session usage rising only while Instagram is in front and the screen is on. Locking the phone stops the clock.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (sections 5, 6, 10, 11) and docs/ARCHITECTURE.md (sections 5 and 6) fully.
This is milestone 3 of docs/BUILD_PLAN.md. Goal: GuardService with foreground detection and usage counting. NO blocking yet.

1. Create service/GuardService.kt as an AccessibilityService with an accessibility_service_config.xml that sets canRetrieveWindowContent=false, only typeWindowStateChanged, and a clear description string. Register it in the manifest. Do not read node trees or text.
2. Implement foreground detection with the ignore rules in SPEC section 5 (system UI, input methods, this app).
3. Implement screen on/off and keyguard handling so the clock only runs when SPEC section 5 says so.
4. Tick every second while an activated monitored app is active; persist as ARCHITECTURE section 5 says. Use the real elapsedRealtime clock via the Clock interface and keep the 90 second credit cap.
5. Show live usage in the temporary debug screen (it listens to the EventChannel).
6. Write down in docs/DEVICE_CHECKLIST.md the manual steps to verify this milestone on a phone.
Be honest about what you could not test without a real device. Plan first and ask me questions.
```

---

## Milestone 4: Blocking

**Goal:** breaks and daily limits actually block apps.

**Check it yourself:** lock an app with continuous 1 min and break 2 min (use the debug screen to create short test rules, remove that shortcut later). After a minute of use the block screen appears and you are sent Home. Opening the app again shows the countdown. After 2 minutes it opens normally.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (sections 6, 7, 14) and docs/ARCHITECTURE.md (section 5) fully.
This is milestone 4 of docs/BUILD_PLAN.md. Goal: enforcement.

1. Implement service/BlockOverlay.kt: a native full-screen view added with WindowManager type TYPE_ACCESSIBILITY_OVERLAY, showing app icon, title, live countdown, the "You can use it again at <time>" text and one "Go to Home" button, exactly as SPEC section 7 says. Support light and dark.
2. When the foreground app becomes blocked, or a limit is reached while using it, show the overlay and perform GLOBAL_ACTION_HOME. Remove the overlay when the foreground app changes to a non-blocked app.
3. Schedule exact re-checks using nextEvent so blocks start and end on time.
4. If the overlay cannot be shown, fall back to a BlockActivity and tell me.
5. Allow very short rules (seconds) and short lock periods (minutes) in DEBUG BUILDS ONLY so I can test quickly. Release builds must enforce the minimums in SPEC section 4.
6. Add tests for what is testable and extend docs/DEVICE_CHECKLIST.md for the rest.
Plan first. Ask me questions before assuming.
```

---

## Milestone 5: The real Flutter UI

**Goal:** replace the debug screen with the screens in SPEC section 12 (except Status).

**Check it yourself:** walk through the acceptance criteria in SPEC section 15 on your phone using only the real UI.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (sections 4, 8, 10, 12) and docs/ARCHITECTURE.md (section 9) fully.
This is milestone 5 of docs/BUILD_PLAN.md. Goal: the real UI.

Build: Permissions/Setup checklist, Home, Add app (searchable, with icons), Rules form (also for Edit), Activate confirmation (lock period picker with 7, 14, 30 days or custom 1 to 365, the exact end date, a 5 second delay and an "I understand I cannot undo this until <date>" checkbox), Extend lock, and the lock-ended state (Edit, Remove, Lock again), and Settings (reset time, disabled and explained while any lock is running). Use only Flutter and the existing AppState. Material 3, calm and minimal, light and dark, large tap targets, all strings in one file.
Validation messages must match the rules in SPEC section 4. Show native error messages as they come.
Remove the temporary debug screen and the debug-only shortcuts from the UI.
Add widget tests for the rules form and the activation dialog. Run flutter analyze and flutter test, report real results.
Plan first, show me the screen list and navigation, and ask questions before assuming.
```

---

## Milestone 6: Protection status and keeping the service alive

**Goal:** the owner can see whether protection is on, and gets guidance for phones that kill background apps.

**Check it yourself:** turn the accessibility service off in system settings; the Home banner and Status screen show it, and (if allowed) a notification appears. Force-stop the app and confirm the Status event list records it after the next launch.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (sections 10, 12.7, 14) and docs/ARCHITECTURE.md fully.
This is milestone 6 of docs/BUILD_PLAN.md. Goal: protection status and keep-alive guidance.

1. Implement getProtectionStatus (accessibility enabled, battery unrestricted, notifications allowed, last service start) and the Status screen with the last 50 events.
2. Show a Home banner when protection is off.
3. If notifications are allowed, post a single notification "Protection is off" when the service disconnects (onUnbind/onDestroy) and clear it when it reconnects. Make it low priority.
4. Add the brand-specific battery guidance checklist (Xiaomi, OPPO/realme/OnePlus, vivo, Samsung, stock Android) with a link to dontkillmyapp.com. Keep text short.
5. Finish docs/DEVICE_CHECKLIST.md covering every acceptance criterion in SPEC section 15.
Plan first and ask questions before assuming.
```

---

## Milestone 7: Clock tamper resistance

**Goal:** changing the phone's clock cannot add or remove usage or end breaks or locks early.

**Check it yourself:** during a break, set the phone clock forward an hour: the break must not end early. Set it backwards: nothing changes. The Status screen logs the change.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (section 11) and docs/ARCHITECTURE.md (section 6) fully.
This is milestone 7 of docs/BUILD_PLAN.md. Goal: finish the time model.

Implement the high-water mark for the wall clock, breaks and lock ends measured on the monotonic clock within a boot, wall-clock fallback after a reboot using BOOT_COUNT, and forward-jump detection that only logs a clock_changed event (SPEC section 18 question 1 default). Make sure the daily reset cannot be triggered early by moving the clock forward within the same boot if that is possible without hurting legitimate use; if you find a conflict, explain it to me and propose options instead of choosing.
Add unit tests for every case. Report real results and what you could not test.
Plan first, ask questions before assuming.
```

---

## Milestone 8: Hardening (settings guard, optional device admin)

**Goal:** make removing protection take real effort, with honest documentation of the limits.

**Check it yourself:** with an app locked, try Settings, Apps, Cool Down, and the accessibility settings for the service: you are sent Home. Other Settings pages still work.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (section 9) and docs/ARCHITECTURE.md fully.
This is milestone 8 of docs/BUILD_PLAN.md. Goal: layers 2 and 3 of SPEC section 9.

1. Settings guard: while at least one app's lock is running, detect the Android Settings screens for this app (app info, this accessibility service, device admin, uninstall confirmation) and send the user Home. This must not block unrelated Settings screens, and must not read screen text beyond what is needed; if detecting these screens requires reading window content, STOP and explain the trade-off to me before doing it, because SPEC section 10 says the service must not read screen content.
2. Optional device admin: add a DeviceAdminReceiver and a Settings switch with an explanation; while any lock is running it can no longer be switched off from inside the app.
3. Add a "What this cannot stop" section to README.md listing the known holes from SPEC section 9, and a docs/DEVICE_OWNER.md describing the advanced adb device-owner setup (document only, no code).
Plan first and ask me questions before assuming.
```

---

## Milestone 9: Release and GitHub

**Goal:** a signed release APK on a GitHub Release, a good README, and a privacy statement.

**Check it yourself:** install the APK from the GitHub Release page on a clean phone and run through setup.

**Prompt:**
```
Read .github/copilot-instructions.md, docs/SPEC.md (sections 15, 16) and docs/ARCHITECTURE.md (section 11) fully.
This is milestone 9 of docs/BUILD_PLAN.md. Goal: release.

1. App icon and name polish (ask me what I want; keep it simple).
2. PRIVACY.md from SPEC section 16, and make the README accurate: what it does, screenshots placeholders, install steps for the APK including "Allow restricted settings", permissions explained, known limitations, how to build, how to run tests.
3. Release signing configuration reading android/key.properties; document how I create the keystore with keytool in docs/RELEASING.md. Never commit secrets.
4. Extend the GitHub Actions workflow: on a tag like v1.0.0 build the signed release APK and attach it to a GitHub Release, using repository secrets for the keystore (document the secret names).
5. Verify the release manifest has no INTERNET permission and the service config requests no window content, and show me the evidence.
6. Run every check and report the real results.
Plan first and ask me questions before assuming.
```
