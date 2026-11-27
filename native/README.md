# Pomo (native Android)

A from-scratch Kotlin + Jetpack Compose rewrite of the React Native app in the parent folder.
Same features; one runtime; one owner of the timer state.

```bash
./gradlew testDebugUnitTest      # logic tests + on-JVM app tests; screenshots → app/build/outputs/roborazzi
./gradlew assembleRelease        # → app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
adb logcat -s Pomo:*
```

Release builds are signed with the key described by `~/.config/pomo-signing/keystore.properties`
(override with `POMO_SIGNING=/path/to/keystore.properties`). That key is not in the repo; without
it a release build falls back to the debug key, and such an APK cannot update one signed with the
release key. Keep a backup of the keystore and its properties file.

Installs as `com.kusm.pomo.next`, beside the old app. To replace the old app instead, set
`applicationId = "com.kusm.pomo"` and sign with its key; settings, challenges, groups and
challenge history are then imported on first launch (`Store.importLegacy`).

## How it fits together

- `core/` — pure Kotlin, no Android. `TimerMachine.reduce(state, event, settings, now)` is the
  whole timer; `ChallengePicker` chooses break challenges.
- `Engine` — the single owner of state. Every change (button, notification action, alarm) goes
  through `mutate`, which persists the new state and then makes the pending alarm and the timer
  notification match it. The UI only observes.
- `alarm/` — `AlarmScheduler` holds the one `setAlarmClock` alarm. When it fires, `AlarmService`
  asks the Engine to advance the session (this also schedules the next alarm under auto-start, so
  the chain runs with the app closed), then `AlarmPlayer` makes the sound, then a notification or
  `AlarmActivity` is shown. Sound never depends on which UI the system picks.
- `ui/` — Compose screens. `MainActivity` hosts the three tabs and the break-challenge overlay.

Rules worth keeping:

- Only `AlarmPlayer` makes noise. Notification channels are silent, so they never need new ids.
- The alarm carries the `endAt` it was scheduled for; `Engine.onAlarmFired` ignores any alarm
  that does not match the current state. Late and duplicate deliveries are harmless.
- The UI never ends a session. If an alarm goes missing, `Engine.catchUp` notices.
