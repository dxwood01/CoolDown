# Cool Down (Android, Flutter UI + Kotlin core)

A self-control app that limits time in chosen apps (Instagram etc.) with a daily limit, a continuous limit with forced breaks, and limits that stay locked for a period the owner chooses (for example 7 days or 1 month). It is the phone version of a Chrome extension; the behaviour to match is in `reference/extension/`.

## Read first, every session
1. `docs/SPEC.md` is the product source of truth.
2. `docs/ARCHITECTURE.md` is the technical design.
3. `docs/BUILD_PLAN.md` lists the milestones. Work on ONE milestone per session, the one I name.
If code and docs disagree, stop and ask me. Do not silently change either.

## Stack and commands
- Flutter (Dart 3) UI in `lib/`. Kotlin native core and service in `android/app/src/main/kotlin/`.
- Enforcement lives in Kotlin (it must work without the Flutter UI). Flutter only shows state and sends commands.
- Run app: `flutter run`. Analyze: `flutter analyze`. Flutter tests: `flutter test`.
- Kotlin tests: from `android/` run `./gradlew testDebugUnitTest` (Windows: `gradlew.bat testDebugUnitTest`).
- Release build: `flutter build apk --release`.

## How to work with me
- Start in plan mode. Show a short plan and wait for approval before editing.
- I told you not to assume. If something is unclear or missing, ask me before writing code. One batch of questions, not many small ones.
- Do not add dependencies, permissions, files or features that were not asked for. Ask first.
- Do not claim a test passed unless you ran it in this session. If something needs a real phone and you cannot test it, say so plainly.
- After finishing, report briefly: files created or modified, what was implemented, tests run with real results, known limitations.

## Engineering standards
- Prefer the simplest solution that correctly solves the problem. Do not overengineer. No unnecessary abstractions, wrappers, helpers or layers. Do not create a function for trivial logic used once unless it clearly improves readability.
- Write the minimum clear code the requirement needs. Reuse existing code. Avoid duplicate logic. Prefer platform APIs and the standard library over dependencies.
- Keep modules to one concern: business logic (`core/`), Android APIs (`service/`, `bridge/`, `apps/`), storage (`store/`), UI (`lib/ui/`). Do not split into many tiny files just to look modular.
- Readable names, early returns, shallow nesting. Comments only where the code cannot say why.
- Handle meaningful errors explicitly. Validate external input and persisted data. No swallowed exceptions, no silent failures.
- Consider the Android service lifecycle: the service can be killed and restarted at any time, so all state that matters must be persisted.
- Write tests for meaningful behaviour and edge cases, not to raise the count. Re-run existing tests after changing shared code.
- Before finishing ask yourself: can this be shorter without losing clarity? Any needless abstraction or file? Any duplicated logic? Does it do exactly what the spec says and nothing extra? Refactor if needed.

## Hard rules for this project
- `core/` is pure Kotlin: no Android imports, time comes from a `Clock`.
- The accessibility service must NOT read screen content: `canRetrieveWindowContent="false"`, only window-state-changed events. Never log or store window text.
- No `INTERNET` permission in the release manifest. No analytics, ads, crash reporters or network code.
- Never use `QUERY_ALL_PACKAGES`. List launchable apps with a `<queries>` launcher intent.
- Never commit keystores, `key.properties`, `local.properties`, or any secret.
- While an app's lock period is running it can never be edited, removed or reset, in the UI or the native API. This is the core feature. Protect it with tests. After the lock ends the app may be edited, removed or locked again.
- UI is minimal and calm. Light and dark theme. No decoration for its own sake.

## Out of scope for v1
iOS, websites in browsers, remote control, accounts, sync, history charts, notification hiding. See SPEC section 17.
