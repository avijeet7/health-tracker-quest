# health-tracker-quest

Mixed-reality home workout timer for **Meta Quest 3**, built with the Meta Spatial SDK
(Kotlin + Jetpack Compose). Passthrough shows your room; a floating panel tells you which
exercise to do, with a timer, spoken cues and big Start / Pause / Skip / Stop buttons.

Part of the Health Tracker family (`health-tracker-api`, `-app`, `-wearos`). It works fully
offline today; live heart rate from the API is planned.

## Features (v0.1)
- Three built-in workouts: standing-only, easy start, full body (marks floor exercises). Before
  starting, see the exercise list, tap one to watch the trainer demonstrate it, leave some out.
- Work/rest timer with progress bar, 5 s get-ready countdown, 3-2-1 beeps.
- Voice coach announces each exercise and rest, so you don't need to look at the panel during
  floor work (recorded clips, see below).
- Panel appears ~2 m away, off to the side; hold its **Move** button to carry it somewhere else.
  All controls (previous, pause, skip, stop, turn trainer, move) sit in its bottom bar.
- Pauses automatically when the headset is taken off.

## 3D trainer (optional, not in this repo)
An animated trainer stands on your floor to the left, demonstrates the current exercise, idles
during rest and freezes when paused. Grab it to move it, or turn it from the panel. Several
characters can be bundled; the start screen lets you pick one (or none), and the choice is saved.

The models come from Mixamo, whose license allows shipping them inside the app but not publishing
the files, so they are **not committed here**. To include them:
1. For each character, download its FBX files into `G:\Projects\health-tracker\mixamo\<Character>\`
   (`Idle.fbx` "With Skin", the other animations "Without Skin", same character selected).
2. Build `G:\Projects\health-tracker\quest-assets\trainers\<character>.glb` for every folder with
   Blender (materials are made matte, textures capped at 1024 px):
   ```powershell
   G:\Apps\Blender\blender.exe --background --factory-startup --python tools\build_trainer_glb.py
   ```
3. Build the app as usual; Gradle adds `..\quest-assets\` to the APK's assets
   (override with `-PtrainerAssetsDir=<folder>`). Without models the app runs without a trainer.

## Coach voice (optional, not in this repo)
Quest's built-in text-to-speech is switched off by Meta, so the coach plays clips recorded ahead of
time with [Piper](https://github.com/OHF-Voice/piper1-gpl) (offline neural TTS) and the
`en_US-joe-medium` voice (CC0 dataset): one WAV per sentence, named by a hash of its text. They
are generated, so they live next to the trainer in `..\quest-assets\voice\` instead of git.
After changing any line in `CoachLines.kt`:
```powershell
.\gradlew.bat testDebugUnitTest --tests "*CoachLinesTest*" -PcoachLinesOut=..\quest-assets\sentences.tsv --rerun
G:\Apps\Piper\venv\Scripts\python.exe tools\generate_voice.py ..\quest-assets\sentences.tsv
```
Piper lives in `G:\Apps\Piper` (a venv with `piper-tts`, voice in `voices\`). A test checks every
line the coach can say is in the exported list. Without clips the app falls back to the system
text-to-speech engine (works on other Android devices) and beeps.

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
- `CoachLines.kt`: everything the coach says; `VoiceCoach.kt` plays it (clips, beeps).
- `WorkoutPanel.kt`: Compose UI for the floating panel.
- `WorkoutActivity.kt`: Spatial SDK activity: passthrough, panel registration and placement.
