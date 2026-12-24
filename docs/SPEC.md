# Cool Down: Product Specification (v1, Android)

This document is the source of truth for what the app does. If code and this document disagree, ask the owner before changing either.
The reference implementation of the counting rules is the Chrome extension logic in `reference/extension/limits.js` and its tests in `reference/extension/limits.test.js`. Port that behaviour, do not reinvent it.

## 1. Purpose

Cool Down restricts how long the owner can use chosen apps (Instagram, TikTok, YouTube and so on) on their own phone. It is a self-control tool, not a parental-control or monitoring tool. It is the phone version of the "Site Limits" browser extension and works the same way:

- A **daily limit** caps total time per app per day.
- A **continuous limit** caps one uninterrupted stretch of use, then forces a **break**.
- Limits are **activated per app for a lock period the owner chooses** (for example 7 days or 1 month). While the lock is running the limits cannot be edited, paused, reset or removed from inside the app. When it ends the owner can edit, remove or lock them again.

## 2. Scope

**In v1:** Android only (Android 8.0+, API 26; test targets Android 13 to 16). Flutter UI plus a Kotlin native core. Local only: no accounts, no server, no analytics, no ads.
**Not in v1:** iOS, websites inside browsers (the extension covers those), remote or parental control, cloud sync, multiple profiles, usage charts and history, scheduled quiet hours, per-app "heads-up before block" warnings. These go in section 17 (Later).

## 3. Glossary

- **Monitored app:** an installed app the owner added, identified by its Android package name (for example `com.instagram.android`).
- **Draft:** a monitored app that is saved but not activated. Drafts are never enforced and can be edited or removed.
- **Locked app:** an activated app whose lock period is still running. Its limits are enforced and cannot be changed.
- **Lock period:** how long an activated app stays locked, chosen by the owner at activation (for example 7 days or 1 month).
- **Unlocked app:** an activated app whose lock period has ended. Its limits are still enforced until the owner edits, removes or locks it again.
- **Active time:** time that counts toward limits (section 5).
- **Session:** one continuous stretch of active time in an app, tracked by the continuous limit.
- **Break:** a forced pause after a session reaches the continuous limit.
- **Day:** the period between two daily resets. The reset time is global (default 00:00).

## 4. Settings

### 4.1 Per app (all in whole numbers)

| Setting | Meaning | Default | Rules |
|---|---|---|---|
| Daily limit (optional) | Total active minutes allowed per day | 60 min | On/off toggle. When on: whole minutes, at least 1 |
| Continuous limit (optional) | Active minutes allowed in one session | 20 min | On/off toggle. When on: whole minutes, at least 1 |
| Break length | Minutes the app stays blocked after a session hits the continuous limit | 60 min | Whole minutes, at least 1. Used only when the continuous limit is on |
| Refill time | If the owner stays away from the app this long, an unfinished session refills to a full allowance | 60 min | Whole minutes, at least 1 |
| Lock period | How long the limits stay locked once activated | 7 days | Chosen in the Activate dialog, not in the rules form. Presets 7, 14, 30 days or a custom whole number of days from 1 to 365 |

At least one of daily or continuous limit must be on.
The extension's "idle timeout" setting does not exist on the phone. Phone usage ends when the screen turns off or locks, which replaces it.

### 4.2 Global

| Setting | Meaning | Default | Rules |
|---|---|---|---|
| Day resets at | Time of day when daily usage returns to zero | 00:00 | Editable only while no app's lock is running. Locked while any lock period is running |

## 5. What counts as active time

Time counts for a monitored app only while ALL of these are true:

1. The app owns the focused foreground window (the app the user is looking at).
2. The screen is on (interactive).
3. The device is unlocked (not showing the keyguard).
4. The app is not currently blocked.

Consequences (all intentional):

- Switching to another app, the launcher, recents, or the notification shade for a moment: the clock pauses for that app. Returning resumes it. Short system windows that appear on top (keyboard, volume panel, notification shade, our own block overlay) must NOT be treated as leaving the app: ignore windows from the system UI package, input methods, and this app.
- Picture-in-picture or audio playing in the background does not count, because the app does not hold the focused window.
- Screen off or phone locked: the clock stops. Waking and unlocking into the app resumes it.
- Two monitored apps are independent. Switching from one monitored app to another stops the first clock and starts the second.
- Split-screen or multi-window: only the app that holds focus counts.
- A gap between two checks is never credited beyond 90 seconds (protects against sleep, crashes and clock jumps).

## 6. Counting and rules (must match the reference implementation)

For each activated app the app stores: used seconds today (`daily`), used seconds in the current session (`continuous`), the end of the current break (`breakUntil`, or none), and when the app was last active (`lastActive`).

1. **Crediting.** Each check adds the elapsed active seconds to `daily` and (if the continuous limit is on) to `continuous`.
2. **Reaching the continuous limit.** When `continuous` reaches the limit: set `continuous` to 0 and start a break lasting the break length. The app is blocked immediately.
3. **Break ends.** When the break time passes the app is usable again with a full session allowance. The break does NOT restore the daily allowance.
4. **Reaching the daily limit.** When `daily` reaches the limit the app is blocked until the next daily reset.
5. **Daily reset.** At the reset time every app's `daily` returns to 0. An active break keeps running across the reset. If both a daily block and a break apply, the daily block is shown.
6. **Away refill.** If `continuous` is above 0 and the app has not been active for the refill time, `continuous` returns to 0.
7. **Pause and resume.** Leaving the app before the continuous limit pauses the session. Returning resumes it with the remaining allowance. Opening the same app again never gives a fresh session.
8. Usage is credited from elapsed time on a monotonic clock, not by comparing wall-clock timestamps, so changing the phone's clock cannot add or remove usage (see section 11).

## 7. Blocking behaviour

When a block applies (break or daily limit):

- If the app is in the foreground, a full-screen **block screen** appears over it immediately, and the user is then sent to the Home screen.
- If the owner opens the app while blocked, the block screen appears within about a second and the user is sent Home.
- The block screen is drawn by the native layer (not Flutter), so it works even if the Flutter UI is not running.
- The block screen shows: the app's icon and name, a title (`Take a break from <App>` for breaks, `Daily limit reached for <App>` for the daily limit), a live countdown, and the text `You can use it again at <time>.` (include the weekday if it is not today). It has one button: `Go to Home`. There is no snooze, skip, "5 more minutes" or unlock option anywhere.
- Back, Home and recents gestures all leave the blocked app and must not reveal it.
- Notifications from a blocked app still arrive (the app only blocks opening it). This is accepted for v1.
- When a block ends nothing is shown. The app simply opens normally next time.

## 8. Setup mode and locking

1. The owner adds apps and sets their limits. These are **drafts**. Drafts can be edited (the same form) and removed. Drafts are not tracked or blocked.
2. The owner presses **Activate** on a draft. A confirmation dialog shows:
   - the app and a summary of its limits;
   - a **lock period** picker: 7 days (default), 14 days, 30 days, or a custom whole number of days from 1 to 365;
   - the exact end date and time, for example `Locked until Fri 1 Jan 2027, 3:40 PM`;
   - text explaining that until then the limits cannot be edited, paused, reset or removed, and that only uninstalling the app ends the lock earlier.

   The Activate button is disabled for 5 seconds and requires ticking `I understand I cannot undo this until <date>`.
3. The lock starts at activation. Its length is days x 24 hours, measured as in section 11 (not calendar days).
4. While the lock is running the app is **locked**:
   - its limits, break length and refill time cannot be edited, it cannot be removed or paused, and its usage cannot be reset;
   - the global reset time cannot be changed (while any app's lock is running);
   - the only allowed change is **Extend lock**: add 7, 14 or 30 days or a custom number, using the same confirmation dialog. A lock can be lengthened but never shortened.
5. When the lock ends the app becomes **unlocked**:
   - its limits keep being enforced exactly as before, so protection never lapses silently;
   - Home shows `Lock ended` with the buttons `Edit`, `Remove` and `Lock again`;
   - `Edit` saves new limits that apply from that moment (today's usage and any running break are kept); `Remove` stops tracking the app and deletes its usage; `Lock again` starts a new lock period using the dialog from step 2.
6. New apps can be added at any time, each with its own lock period. Each package name appears once.
7. Enforcement is in the native layer. Even if the Flutter UI is bypassed, the native layer rejects edits to an app whose lock is running. The native layer decides whether a lock is still running using the time rules in section 11, never the UI.

## 9. Making the lock hard to bypass (Android)

Be honest with the owner: no ordinary app can make itself impossible to remove. These layers raise the effort:

1. **Layer 1, always:** no edit controls, native rejects edits (section 8).
2. **Layer 2, milestone 8:** a **settings guard**. While at least one app's lock is running, if the Android Settings app opens a screen about this app (App info, accessibility settings for this service, Device admin, Uninstall), the app sends the user Home. The guard never blocks the rest of Settings.
3. **Layer 3, milestone 8, optional:** **Device admin** registration, which makes Android require deactivating the admin before uninstalling. While any lock is running it cannot be switched off from inside the app.
4. **Layer 4, advanced and documented only:** making the app a **device owner** through adb on a freshly set-up device, which can block uninstalling. Document the steps, do not automate them.
5. **Known holes** (document in the README): safe mode, adb uninstall, factory reset, a second user profile, another browser or app that is not monitored, force-stopping the app (which turns the accessibility service off), and moving the phone clock forward and then rebooting, which can end a lock or a break early (section 11).

## 10. Permissions and setup flow

The app needs these, requested in this order on first launch, each with a plain explanation screen BEFORE sending the user to system settings:

1. **Accessibility service** (required). Used only to learn which app is in the foreground. The service must not read screen content (`canRetrieveWindowContent="false"`, only window-state-changed events). The explanation screen must say exactly this.
2. **Allow restricted settings** (Android 13+ when installed from a downloaded APK): the Accessibility toggle may be greyed out. Show instructions: Settings, Apps, Cool Down, three-dot menu, Allow restricted settings, then try again.
3. **Battery: unrestricted / no optimisation** (strongly recommended). Without it some phone brands stop the service. Link the owner to the brand-specific guidance (`dontkillmyapp.com`) and show a short checklist for Xiaomi, OPPO/realme/OnePlus, vivo, Samsung and stock Android.
4. **Notifications** (optional, Android 13+): used only to warn that protection is off.

The app must work without the Internet permission. Release builds must NOT declare `INTERNET`.

## 11. Time handling

- Durations (usage, session, break, refill) use the monotonic clock `SystemClock.elapsedRealtime()`, which keeps counting during sleep and ignores clock changes.
- The wall clock is used only for the daily reset boundary and for showing times to the user. It must never be allowed to move backwards past the latest time ever seen (keep a high-water mark).
- A break that spans a reboot: the monotonic clock restarts, so store the break end as wall-clock time too, and after a reboot use the wall-clock end (not earlier than the high-water mark).
- The end of a lock period is stored like the end of a break: monotonic time within a boot, and the wall-clock end (never earlier than the high-water mark) after a reboot. Moving the clock backwards never extends a lock, and moving it forward cannot end a lock early within the same boot.
- If the wall clock jumps forward by much more than the monotonic time elapsed, record a "clock changed" event and show it on the Status screen. In v1 it only logs and displays. Whether to act on it is an open question for the owner (section 18).
- Time zone changes use the new local time for the next reset boundary.

## 12. Screens (keep the UI minimal: plain, calm, light and dark theme)

**12.1 Setup / Permissions** (first launch and whenever protection is off). Checklist of the four items in section 10 with status (done / needed) and a button for each.

**12.2 Home.** Title `Cool Down`. A list of apps with limits, each row: icon, name, a lock line (`Locked until Fri 1 Jan, 3:40 PM` or `Lock ended`) and a live status line: remaining time (`40m left today, 12m left this session`), or `On a break until 10:20`, or `Daily limit reached. Back tomorrow 12:00 AM`. Locked rows have one button, `Extend lock`. Rows whose lock ended have `Edit`, `Remove` and `Lock again`. Below it a section `Drafts` with draft apps and buttons `Edit`, `Remove`, `Activate`. A floating button `Add app`. A banner at the top if protection is off (links to the Status screen). If nothing exists: `No apps yet. Add one to begin.`

**12.3 Add app.** Searchable list of installed apps that have a launcher icon (icon + name). Tapping one opens the rules form. Apps already added are shown disabled.

**12.4 Rules form** (also used for Edit; a locked app opens it read-only). App header (icon + name). Daily limit (switch + minutes), Continuous limit (switch + minutes), Break length (minutes), Refill time (minutes). Inline validation messages from section 4. Button `Save as draft` (`Save` for an app whose lock has ended).

**12.5 Activate confirmation.** The dialog from section 8.2: the app, a summary of its limits, the lock period picker (7, 14, 30 days or custom) and the exact end date. The same dialog is used for `Extend lock` and `Lock again`.

**12.6 Settings.** `Day resets at` time picker (disabled with the note `Locked while an app's lock is running` while any lock is running). An About line with the version and a link to the privacy statement.

**12.7 Status.** Health of protection: accessibility service on/off, battery setting, last time the service started, and a list of events: `Service turned off`, `Clock changed` with timestamps (keep the last 50). Short help text on each.

**12.8 Block screen** (native, section 7).

Copy and tone: short, plain English, no guilt or jokes.

## 13. Data (stored locally in the native layer)

```
Config:   { resetTime: "HH:MM", apps: { <package>: { label, daily: seconds|null, continuous: seconds|null,
            breakSeconds, awayRefill, activated: bool, lockedUntilWallMs, lockedUntilElapsedMs, lockBootCount } } }
Usage:    { dayStart: epochMs, active: { package, sinceElapsedMs } | null,
            apps: { <package>: { daily, continuous, breakUntilElapsedMs, breakUntilWallMs, lastActiveElapsedMs } } }
Clock:    { highWaterWallMs, bootCount }
Events:   [ { type, wallMs } ]  (max 50)
```

An app is a **draft** when `activated` is false, **locked** when it is activated and the lock end is in the future, and **unlocked** when it is activated and the lock has ended. Durations are seconds. Only the native layer writes this data. Flutter reads state and sends commands (section 8 of `ARCHITECTURE.md`).

## 14. Edge cases (each needs a test or a manual check)

1. Phone restarts while an app is blocked: block resumes correctly after boot.
2. Service killed or app force-stopped: no usage is credited while it is off; Status shows the event; a notification (if allowed) says protection is off.
3. A monitored app is uninstalled: its entry stays but shows `Not installed`; usage keeps its data; reinstalling resumes.
4. A monitored app is updated: nothing changes (package name is the identity).
5. Two limits hit at the same moment: daily block wins for display.
6. The reset time passes while an app is in use: that day's usage rolls to the new day, the session continues.
7. Rapid switching between apps: no double crediting; each credited interval ends exactly at the switch.
8. Low memory or slow device: the block screen must still appear (it must not depend on Flutter).
9. Edits to an app whose lock is running, sent straight to the native layer, are rejected with a clear error.
10. Corrupt or missing stored data: start empty and log an event, never crash.
11. The lock ends while the app is in use or the phone is off: the app becomes unlocked (still enforced) the next time state is evaluated. Nothing interrupts the owner.
12. The owner extends a lock: the new end is the current end plus the chosen days. A request that would shorten a lock is rejected.
13. The phone reboots during a lock: the lock end survives and is evaluated with the wall-clock rule in section 11.
14. The owner edits an unlocked app: the new limits apply from that moment. Today's usage and any running break are kept.

## 15. Acceptance criteria (summary)

- Adding Instagram with daily 60, continuous 20, break 60, activating it, then using it for 20 minutes blocks it and shows a break countdown of 60 minutes.
- Leaving at 10 minutes and returning keeps 10 minutes remaining; staying away 60 minutes refills to 20.
- After the break the app opens; daily remaining is reduced by the time already used.
- Reaching 60 daily minutes blocks it until the next reset at the chosen time.
- While an app's lock is running it cannot be edited, removed or reset from the UI or the native API. After the lock ends it can be edited, removed or locked again.
- Activating with a 7-day lock shows the exact end date, and edits are rejected until then.
- Extending a lock only ever makes it longer.
- Changing the phone clock cannot end a lock early within the same boot.
- Changing the phone clock backwards or forwards does not add or remove usage.
- Rebooting keeps limits, usage and breaks.
- Release APK has no `INTERNET` permission and the service config requests no window content.

## 16. Privacy statement (publish in README and `PRIVACY.md`)

Everything stays on the device. The app does not collect, send or store anything outside the phone. The accessibility service is used only to detect which app is in the foreground and does not read screen content, text, passwords or messages. The app has no Internet permission in release builds.

## 17. Later (not in v1)

iOS (Screen Time API, separate design), a heads-up one minute before a block, usage history charts, quiet-hours schedules, notification suppression for blocked apps, a managed-device mode, a Play Store release (needs Google's Accessibility declaration and prominent in-app disclosure), website blocking in mobile browsers.

## 18. Open questions (owner decides; default in brackets)

1. When a forward clock jump is detected, only log it [default], or also treat it as tampering?
2. Should blocked apps' notifications be hidden? [no, v1]
3. Turn on the settings guard (section 9, layer 2) automatically at the first activation? [yes, but with a clear explanation screen]
4. When a lock ends, keep enforcing the limits until the owner changes them [default yes], or stop enforcing?
5. Allow shortening a lock? [no, only extending]
6. Maximum lock period [365 days]
