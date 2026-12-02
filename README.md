# MeetPilot

Android app (Java) that turns a Google Meet link into a scheduled meeting card with reminders,
auto-open at start time, calendar import and audio recording. Version 0.4 adds accounts, groups
and push notifications, built on Firebase (project `meetpilot-a2ba5`).

## Features

- Sign up and sign in with email and password; password reset and email verification
- Paste a Google Meet link, or share one from WhatsApp, Chrome or Gmail
- Meetings sync through Firestore and work offline
- Groups: create a class or team, share a 6-character invite code, and add meetings for everyone
- Push notifications when a group meeting is added, moved or cancelled, and when one is about to start
- Local reminders at 1 hour, 30, 20, 15, 10 and 5 minutes before, plus a notification at start time
- Auto-open Google Meet at start time (optional)
- Import Meet events from the phone calendar (next 14 days)
- Record meeting audio from the microphone; play, share or delete from the Recordings tab
- Splash screen, adaptive app icon, bottom navigation, light and dark themes

Minimum Android version: 5.0 (API 21).

## One-time Firebase setup

1. **Authentication** > Sign-in method > enable **Email/Password**.
2. **Firestore Database** > create the database, then **Rules** > paste the contents of
   `firestore.rules` and publish. (Or run `firebase deploy --only firestore:rules`.)
3. `app/google-services.json` is already included for package `com.coviespark.meetpilot`.

### Server push notifications (Cloud Functions)

The app already receives and displays pushes. Something on a server has to send them, which is
what `functions/index.js` does. It needs the **Blaze (pay-as-you-go) plan**; usage at class scale
stays inside the free quota, but Google asks for a billing card.

```
npm install -g firebase-tools
firebase login
cd functions && npm install && cd ..
firebase deploy --only functions,firestore:rules
```

Without the functions, everything else still works: group meetings sync in real time while the
app is open, and every phone sets its own local alarms for the meetings it has synced.

## Notes

- Recording uses the phone's microphone, so put the call on speaker to capture both sides.
- For reliable auto-open on Android 10 and newer, allow "Display over other apps" for MeetPilot
  (Settings tab > Allow reliable auto-open).
- Some phones (Tecno, Infinix, Xiaomi) stop background apps aggressively. If reminders are late,
  set MeetPilot to "No restrictions" in the phone's battery settings.

## Project structure

```
.github/workflows/build.yml   GitHub Actions workflow that builds the APK
app/src/main/java/...         Application code (com.coviespark.meetpilot)
app/src/main/res/             Layouts, theme, icons, drawables
app/google-services.json      Firebase configuration
firestore.rules               Firestore security rules
functions/                    Cloud Functions that send push notifications
design/                       Logo source (SVG) and 512px PNG
```

## Build the APK

**GitHub (no computer needed):**
1. Upload the contents of this folder to a GitHub repository (the `.github` folder included).
2. Open the repository's **Actions** tab. The build runs on every push to `main`,
   or start it with **Run workflow**.
3. When it finishes, download `MeetPilot.apk` from the repository's **Releases** page
   (or from the run's **Artifacts**).

**Android Studio:** open this folder, then Build > Build APK(s).
