# START HERE: from zero to a working repo with GitHub Copilot

Commands are for Windows PowerShell first, with macOS/Linux equivalents where they differ. Do the steps in order. Do not skip step 2.

## 1. What you need

- A computer with: VS Code, Git, the Flutter SDK (you have it), and Android Studio (it installs the Android SDK, platform tools and the JDK that Flutter needs).
- An Android phone (Android 8.0 or newer) and a USB cable. A real phone is strongly recommended: this app depends on how Android and your phone brand behave. An emulator can work for early milestones but cannot prove the keep-alive behaviour.
- A GitHub account.
- GitHub Copilot enabled on your GitHub account (check the usage limits of your plan; agent mode uses requests quickly).

## 2. Check Flutter and Android tooling

```
flutter doctor -v
flutter doctor --android-licenses
```
Fix everything marked with a red cross for Android. Accept all licenses with `y`. Re-run `flutter doctor -v` until the Android toolchain line is green. Also check `git --version`.

## 3. Set up GitHub Copilot in VS Code

1. In VS Code press `Ctrl+Shift+X`, search "GitHub Copilot", install **GitHub Copilot** and **GitHub Copilot Chat** (recent VS Code versions may bundle them).
2. Click the account icon (bottom left), sign in with GitHub, and confirm Copilot is active (Copilot icon in the status bar).
3. Open the Chat view (`Ctrl+Alt+I`). At the bottom pick the **Agent** mode (it edits files and runs terminal commands after asking you). The **Plan** mode proposes a plan and writes no code until you approve.
4. Settings check: search "instruction" in VS Code settings and make sure `github.copilot.chat.codeGeneration.useInstructionFiles` is on, so `.github/copilot-instructions.md` is read in every chat.

## 4. Create the Flutter project and add the starter pack

Choose a folder for projects (for example `C:\dev`) and run:

```
cd C:\dev
flutter create --platforms android --org com.icarus --project-name cooldown cooldown
cd cooldown
```
Replace `yourname` with your own lowercase name. `--platforms android` is deliberate: v1 is Android only.

Now copy the starter pack into the project (it contains .github/copilot-instructions.md, docs, reference, README and this file). Save `app-limits-starter.zip`, unzip it, and copy its contents into the `cooldown` folder. Overwrite files if asked.
Check that these exist in the project root: `.github/copilot-instructions.md`, `START_HERE.md`, `docs/SPEC.md`, `docs/ARCHITECTURE.md`, `docs/BUILD_PLAN.md`, `reference/extension/limits.js`.

Start version control and make the first commit:

```
git init
git add -A
git commit -m "Scaffold and project docs"
```

## 5. Start your first Copilot session

1. `code .` (opens the project in VS Code).
2. Open the Chat view and start a new chat (the `+` button, or type `/clear`).
3. Do NOT run `/init`: `.github/copilot-instructions.md` already exists and is written for this project.
4. Choose **Plan** mode (or type `/plan`) so it proposes before editing.
5. Open `docs/BUILD_PLAN.md`, copy the **Milestone 0** prompt (the text inside the code block), paste it, and answer its questions.
6. When you approve the plan, switch to **Agent** mode and tell it to implement the approved plan. Then do the "Check it yourself" steps.

## 6. Run the app on your phone

On the phone: Settings, About phone, tap "Build number" 7 times. Then Settings, System (or Additional settings), Developer options, turn on USB debugging. Connect the cable and accept the "Allow USB debugging" prompt.

```
flutter devices
flutter run
```
Your phone must appear in the list. If `adb` is not found later, add the Android SDK `platform-tools` folder to your PATH (Android Studio, Settings, Android SDK shows the location).

## 7. Enable the accessibility service on the phone (needed from milestone 3)


1. Open Cool Down, go to the setup checklist, tap the accessibility item.
2. In the Accessibility settings find **Cool Down** (it may be under "Installed apps" or "Downloaded apps") and turn it on, then accept the warning.
3. If the switch is greyed out ("Restricted setting"), which happens on Android 13+ for apps installed outside the Play Store: Settings, Apps, Cool Down, three-dot menu (top right), **Allow restricted settings**, confirm with your PIN, then go back and turn the service on. Apps installed with `flutter run` over USB may skip this, but APKs you download later will need it.
4. Battery: Settings, Apps, Cool Down, Battery, choose **Unrestricted**. On Xiaomi/Redmi/POCO also enable Autostart and lock the app in Recents; on OPPO/realme/OnePlus allow background activity and auto-launch; on vivo allow background power use and Autostart; on Samsung remove the app from "Sleeping apps". See dontkillmyapp.com for your exact phone.
5. After you reinstall the app, or if you force-stop it, the service usually turns off. Turn it on again.

## 8. The working loop (this is the whole method)

1. One milestone per session. Start a new chat (or `/clear`) so context is fresh.
2. Paste the milestone prompt from `docs/BUILD_PLAN.md` in Plan mode. Answer its questions. Read the plan. If it does something the spec does not say, reply: "Not in the spec. Remove it."
3. After it builds, run it yourself. Do the "Check it yourself" steps. Do not trust a "done" without running.
4. If something is wrong, give it evidence: what you did, what you expected, what happened, and the log. To get logs, run `adb logcat` (ask GitHub Copilot to tag its logs `CoolDown` so you can filter: PowerShell `adb logcat | Select-String CoolDown`).
5. Commit: `git add -A` then `git commit -m "Milestone N: title"`.
6. If GitHub Copilot drifts, say: "Stop. Re-read docs/SPEC.md section X and .github/copilot-instructions.md, then redo the plan."
7. When the spec itself needs to change, change `docs/SPEC.md` first, commit it, then tell GitHub Copilot.

## 9. Put it on GitHub

First check nothing secret is staged:
```
git status
```
`local.properties`, `build/`, `*.jks` and `key.properties` must NOT be listed. If they are, stop and ask GitHub Copilot to fix `.gitignore` (milestone 0 does this).

**Option A: GitHub website.** Create a new repository named `cooldown`. Leave "Add a README" and "Add .gitignore" and license UNCHECKED (your local project already has files). Copy the repository URL, then:
```
git branch -M main
git remote add origin https://github.com/YOUR_USERNAME/cooldown.git
git push -u origin main
```
Sign in through the browser window or credential prompt when asked.

**Option B: GitHub CLI** (install from cli.github.com):
```
gh auth login
gh repo create cooldown --public --source=. --remote=origin --push
```

Then on the GitHub page: add a description and topics (`android`, `flutter`, `digital-wellbeing`), and add a license (Add file, Create new file, name it `LICENSE`, use the license template picker; MIT is the usual simple choice). Check that Actions shows a green run (milestone 0 adds the workflow).

Push after each milestone: `git push`. Mark progress with tags: `git tag v0.1.0` then `git push --tags`.

## 10. Make a release APK (milestone 9)

1. Create a signing key ONCE and keep it outside the repo:
```
keytool -genkey -v -keystore $HOME\cooldown-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias cooldown
```
Back the file up and store its passwords in a password manager. If you lose it you cannot update the app for people who installed it.
2. Milestone 9 sets up `android/key.properties` (ignored by git) and the build.
3. Build: `flutter build apk --release`. The file is `build/app/outputs/flutter-apk/app-release.apk`.
4. Publish: `gh release create v1.0.0 build/app/outputs/flutter-apk/app-release.apk --title "v1.0.0" --notes "First release"`, or use Releases, Draft a new release on the website.
5. People install it by downloading the APK, allowing installs from the browser, and then following the "Allow restricted settings" step in section 7. Android may show a warning for apps that use accessibility; that is expected for apps outside the Play Store.

Play Store: possible later, but Google requires a prominent in-app disclosure and an Accessibility declaration for apps like this, and may prefer narrower APIs. Plan that as a separate project.

## 11. Troubleshooting

| Problem | Fix |
|---|---|
| `flutter doctor` complains about Android licenses | `flutter doctor --android-licenses` and accept all |
| Phone not listed in `flutter devices` | Cable that carries data, USB debugging on, accept the prompt on the phone, try `adb kill-server` then `adb devices` |
| Gradle or Java version errors | In Android Studio use the bundled JDK; run `flutter doctor -v` and follow its Java hint. Ask GitHub Copilot to read the exact error |
| Accessibility switch greyed out | "Allow restricted settings" (section 7, step 3) |
| Service turns itself off | Battery set to Unrestricted, Autostart on, app not force-stopped; re-enable it. This is a phone-brand behaviour, see dontkillmyapp.com |
| Block screen does not appear over some app | Tell GitHub Copilot the phone model, Android version and app; ARCHITECTURE section 5 describes a fallback |
| Usage seems not to count | Check screen on and unlocked, the app in front, service enabled, and look at the Status screen events |
| GitHub Copilot edits things you did not ask for | Plan mode, point to .github/copilot-instructions.md "Do not add ... that were not asked for", and ask it to revert that part |
| Tests fail only on Windows | Use `gradlew.bat` instead of `./gradlew` |

## 12. Honest limits

No normal app can make itself impossible to remove: safe mode, adb, factory reset and force-stop exist. This app raises the effort a lot, and the README must say so. iOS is a separate later project: Apple's Screen Time API needs a paid Apple developer account and an approved Family Controls entitlement, and the design differs.
