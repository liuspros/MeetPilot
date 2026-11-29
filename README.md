# MeetPilot

Android app (Java) that turns a Google Meet link into a scheduled meeting card with reminders,
auto-open at start time, calendar import and audio recording.

## Features

- Paste a Google Meet link, or share one from WhatsApp, Chrome or Gmail
- Pick the start time; each meeting becomes a card with a live "starts in" countdown
- Meetings are saved on the phone and survive restarts
- Reminders at 1 hour, 30, 20, 15, 10 and 5 minutes before, plus a notification at start time
- Auto-open Google Meet at start time (optional)
- Edit a meeting's title or time, or add it to the phone calendar
- Import Meet events from the phone calendar (next 14 days)
- Record meeting audio from the microphone; play, share or delete from the Recordings list
- Settings screen to choose reminders and auto-open behaviour

Minimum Android version: 5.0 (API 21).

## Notes

- Recording uses the phone's microphone, so put the call on speaker to capture both sides.
  Android may silence microphone use by other apps while Meet is open; test on your device.
- For reliable auto-open on Android 10 and newer, allow "Display over other apps" for MeetPilot
  (Settings > Allow reliable auto-open).

## Project structure

```
.github/workflows/build.yml   GitHub Actions workflow that builds the APK
app/src/main/java/...         Application code (com.coviespark.meetpilot)
app/src/main/res/             Layouts, menu, strings, theme, icon, file provider paths
app/build.gradle              App module configuration
build.gradle, settings.gradle Project configuration
```

## Build the APK

**GitHub (no computer needed):**
1. Upload the contents of this folder to a GitHub repository (the `.github` folder included).
2. Open the repository's **Actions** tab. The build runs on every push to `main`,
   or start it with **Run workflow**.
3. When it finishes, download `MeetPilot.apk` from the repository's **Releases** page
   (or from the run's **Artifacts**).

**Android Studio:** open this folder, then Build > Build APK(s).
