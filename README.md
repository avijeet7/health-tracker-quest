# health-tracker-quest

Mixed-reality home workout timer for **Meta Quest 3**, built with the Meta Spatial SDK
(Kotlin + Jetpack Compose). Passthrough shows your room; a floating panel tells you which
exercise to do, with a timer, spoken cues and big Start / Pause / Skip / Stop buttons.

Part of the Health Tracker family (`health-tracker-api`, `-app`, `-wearos`). It works fully
offline today; live heart rate from the API is planned.

## Features (v0.1)
- Three built-in workouts: standing-only, easy start, full body (marks floor exercises).
- Work/rest timer with progress bar, 5 s get-ready countdown, 3-2-1 beeps.
- Voice coach (Horizon OS text-to-speech) announces each exercise and rest, so you don't need
  to look at the panel during floor work.
- Panel appears ~1.3 m in front of you; grab it to move it, or use **Move panel here**.
- Pauses automatically when the headset is taken off.

## Build and run
Requires the Quest in developer mode, connected by USB with debugging allowed.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.avijeet.healthtracker.quest/.WorkoutActivity
```

## Code map
- `Workouts.kt`: exercises and preset workouts.
- `WorkoutSession.kt`: pure timer/state machine (unit tested).
- `WorkoutController.kt`: runs a session in real time, feeds cues to `VoiceCoach.kt`.
- `WorkoutPanel.kt`: Compose UI for the floating panel.
- `WorkoutActivity.kt`: Spatial SDK activity: passthrough, panel registration and placement.
