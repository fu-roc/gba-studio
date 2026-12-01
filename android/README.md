# GBA Studio for Android

A native Android front end for the mGBA core, sharing the desktop app's data model
but nothing of its Electron/TypeScript runtime. Kotlin + Jetpack Compose on top,
C++17 + NDK/CMake below, JNI in between.

Supported platforms: Game Boy Advance (priority), Game Boy, Game Boy Color.
Minimum API level: 29 (Android 10). ABIs: `arm64-v8a` (phones) and `x86_64`
(emulator). There are no other variants on purpose — a single ABI per APK keeps
the download small and removes any doubt about which binary is running.

## Layout

```
android/
  app/
    build.gradle.kts              compileSdk 34, minSdk 29, ndkVersion 26.1.10909125
    src/main/
      AndroidManifest.xml         no INTERNET / storage / Bluetooth permissions
      java/com/gbastudio/android/
        MainActivity.kt           Compose host, navigation, lifecycle hooks
        GbaStudioApp.kt           Application + AppContainer (manual DI)
        data/                     Room entity/DAO/database, storage paths,
                                  ROM importer, battery + save-state storage,
                                  repository
        session/                  InputMask, NativeBridge (JNI), SessionController
        ui/library/               library screen + view model
        ui/game/                  game screen, SurfaceView host, touch pad, menu
        ui/settings/              language switch
        ui/theme/                 Compose theme
        LocaleManager.kt          persisted language override, wraps the base context
      cpp/
        CMakeLists.txt            builds mGBA + Oboe + libgbastudio.so
        core/gba_core.{h,cpp}     emulation thread, mAVStream, savedata access
        video/egl_renderer.*      EGL surface, GLES2 texture upload, letterbox
        audio/audio_output.*      Oboe stream fed by the core's audio callback
        jni/jni_bridge.cpp        the com.gbastudio.android.session.NativeBridge surface
      res/                        English default + values-zh-rCN
  third_party/
    mgba/                         mGBA 0.10.5 (GPL-3.0), trimmed to the core
    oboe/                         Oboe 1.9.0 (Apache-2.0)
  docs/ACCEPTANCE.md              what "done" means for this port
```

## Building

Requirements: JDK 17+, Android SDK with platform 34, build-tools 34.0.0,
NDK 26.1.10909125 and CMake 3.22.1, all reachable through `ANDROID_HOME`
(or a `local.properties` `sdk.dir`). Nothing else is downloaded at build time
except Maven dependencies.

```bash
# phone build -> app/build/outputs/apk/arm64/debug/app-arm64-debug.apk
./gradlew :app:assembleArm64Debug

# emulator build (x86_64, package id com.gbastudio.android.emulator)
./gradlew :app:assembleEmulatorDebug

# release variants of the same two
./gradlew :app:assembleArm64Release :app:assembleEmulatorRelease
```

The Gradle wrapper downloads its distribution from a Tencent mirror
(`gradle/wrapper/gradle-wrapper.properties`), because `services.gradle.org`
redirects to GitHub, which is unreachable on some networks. Point it back at
`https\://services.gradle.org/distributions/gradle-8.13-bin.zip` if that mirror
is not appropriate for you. Re-running `gradle wrapper` rewrites the URL, so
re-apply the edit if you regenerate the wrapper.

The first build compiles the whole mGBA core, so expect several minutes; later
builds are incremental. `./gradlew :app:externalNativeBuildCleanArm64Debug`
forces the native half to rebuild.

## Interface

Two palettes, one for each half of the app. The library uses a light "cloud"
palette (or ink in dark mode) and the game screen always uses the dark "stage"
palette, because a game picture should never sit on white.

- **Library** — an adaptive shelf (156 dp minimum column, 720 dp cap) with a
  Continue card, a generated cover per ROM. Covers are deterministic art: the
  ROM SHA-256 seeds a hue pair and one of four motifs, so a game keeps its look
  between launches without shipping any artwork.
- **Game** — the picture keeps its 3:2 ratio, drawn on a rounded bezel with a
  soft radial glow behind it, and it is centred in whatever band the pads leave
  free rather than pushed against one edge. Controls float over the picture
  instead of sitting in a deck, so the layout follows two thumbs rather than a
  desktop: D-pad bottom-left and the B/A pair bottom-right (B low, A high, the
  real GBA diagonal), Select/Start stacked between them. Held sideways the L/R
  pills sit in the top corners under the index fingers and the pause button
  moves into the left margin under L, off the picture; held upright nothing
  reaches the top of the glass, so L/R ride at the bottom edge as part of each
  thumb cluster.
- **Touch model** — the D-pad and the A/B pair are each a single pointer
  surface. A finger is tracked by `PointerId` and re-resolved against the pad
  centre on every move, so a thumb can roll from A to B or slide from left to
  down without lifting; a 10% dead zone in the middle keeps a resting thumb from
  registering. Opening the pause menu removes the pads instead of dimming them.
- **Language** — English and 简体中文 ship inside the APK. Settings (the gear
  in the library header) switches the UI at runtime without touching the phone's
  system language; the choice is stored and survives a restart. Dates follow it
  too, so a card reads "12月1日 19:30" rather than "Dec 1, 19:30".
- **Pause menu** — capped at 460 dp in portrait and 560 dp when the viewport is
  short (a phone on its side), where the four slot cards fold into a 2x2 grid so
  Resume and Exit stay above the fold; speed is a segmented control, each slot is
  a card showing either `Empty` or its save time, and saving over a filled slot
  asks before it overwrites.

Theme source: `ui/theme/Color.kt`, `Type.kt`, `Theme.kt` (`GbaStudioTheme` for the
library, `GbaStageTheme` for play).

## Testing

```bash
./gradlew :app:testArm64DebugUnitTest        # JVM tests: input mask, savestate container, save store, paths
./gradlew :app:assembleEmulatorDebug         # x86_64 APK for an AVD
```

`app/src/androidTest/.../EmulatorSmokeTest.kt` is an end-to-end test that opens
a real ROM, waits for the first frame, saves and loads a state, then closes the
session. It reads the ROM from `files/test-rom.gba` inside the app sandbox and
skips itself when that file is absent. Push it first, then run the test through
`am instrument`:

```bash
adb push sample.gba /data/local/tmp/test-rom.gba
adb shell run-as com.gbastudio.android.emulator mkdir -p files
adb shell run-as com.gbastudio.android.emulator cp /data/local/tmp/test-rom.gba files/test-rom.gba
adb shell am instrument -w -e class com.gbastudio.android.EmulatorSmokeTest \
  com.gbastudio.android.emulator.test/androidx.test.runner.AndroidJUnitRunner
```

Do not use `connectedEmulatorDebugAndroidTest`: the connected task reinstalls
the app first, which deletes the pushed ROM and turns the test into a skip.

Results from the last run, including what is still untested, are in
`docs/ACCEPTANCE.md`.

## 16 KB pages

Devices with 16 KB memory pages reject libraries whose `PT_LOAD` segments are
4 KB-aligned. Two things make the APK compatible, and both are easy to undo by
accident:

- The build uses `ANDROID_STL=c++_static`. The NDK's prebuilt
  `libc++_shared.so` is still 4 KB-aligned, so shipping it would break loading.
- `libgbastudio` links with `-Wl,-z,max-page-size=16384`; NDK r26 still
  defaults to 4 KB.

Verify with `llvm-readelf -l` on the libraries inside the APK: every `LOAD`
segment should report alignment `0x4000`.

## Runtime model

The emulation thread owns the core and is the only thread that touches it.
Kotlin never calls into the core directly: every command goes through
`SessionController`, which serialises commands on a mutex and stamps each with a
session id, so a result that arrives after the game was closed is dropped rather
than applied to a new session.

Run state is a conjunction, not a switch. The core runs only when all of these
hold: a Surface is attached, the activity is in the foreground, audio focus is
held, and the player has not paused. Losing any one of them pauses emulation and
flushes the audio queue instead of letting it drift.

- **Video** — the core writes 16-bit 5-6-5 pixels into one 240x160 buffer (Game
  Boy frames are centred in the same stride). The renderer uploads the newest
  frame into a GLES2 texture on the emulation thread and draws it aspect-fit with
  nearest-neighbour sampling, so integer scaling stays crisp.
- **Audio** — mGBA's `postAudioBuffer` is drained into a bounded ring; an Oboe
  output stream reads from it. At 2x/4x the core produces more samples per
  second than the device consumes, so the ring is trimmed and the sample rate is
  kept honest rather than letting pitch rise with speed.
- **Saves** — battery saves are written 10 seconds apart and on pause, background
  and close, always via temp file -> fsync -> atomic rename, with the previous
  primary rotated to `battery.bak`. Save states use the `GBAS` container
  described in `docs/ANDROID_DESIGN.md`, which records the core build id and the
  ROM hash so a state can be rejected instead of loaded into the wrong game.

## Data on device

Everything lives in the app's private storage; nothing is exported and no
permission is requested to read it.

```
files/library/roms/<romSha256>.rom          imported ROM bytes
files/library/incoming/<randomId>.part      in-progress imports
files/saves/<romSha256>/battery.sav         battery save
files/saves/<romSha256>/battery.bak         previous battery save
files/saves/<romSha256>/slot-1..4.state     save states
```

ROMs are named by SHA-256, so importing the same file twice is a no-op rather
than a duplicate. Deleting a game is two-phase: the row is marked
`pendingDelete` first, files are removed second, the row last — a crash in the
middle is repaired on the next launch instead of leaving orphaned files.

## ROMs and licensing

No ROM is bundled, and none can be: the library only ever contains files the
player imports. mGBA is GPL-3.0, so this app is distributed under the same terms;
see `LICENSE` at the repository root and `third_party/mgba/LICENSE`.
