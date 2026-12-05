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
      AndroidManifest.xml         LAN sync network permission, optional camera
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
  docs/ACCEPTANCE.md              what "done" means for this port
```

## Building

On Windows, double-click `install-phone.bat` after building the ARM64 APK.
Connect one phone over USB and allow USB debugging. The script installs the
current ARM64 build, keeps app data when updating, and verifies the installed
package. The emulator is ignored. If the phone prompts for installation
approval, confirm it on the phone.

Requirements: JDK 17+, Android SDK with platform 34, build-tools 34.0.0,
NDK 26.1.10909125 and CMake 3.22.1, all reachable through `ANDROID_HOME`
(or a `local.properties` `sdk.dir`). The first build needs network access to
download Gradle, Maven dependencies and the two native source archives.

```bash
# phone build -> app/build/outputs/apk/arm64/debug/app-arm64-debug.apk
./gradlew :app:assembleArm64Debug

# emulator build (x86_64, package id com.gbastudio.android.emulator)
./gradlew :app:assembleEmulatorDebug

# release variants of the same two
./gradlew :app:assembleArm64Release :app:assembleEmulatorRelease
```

CMake downloads the pinned mGBA and Oboe source archives from GitHub, verifies
their SHA-256 digests, and caches them in the Android native build directories.
The first build compiles both libraries. Later builds can reuse the downloads
and compiled objects. [Native dependency configuration](app/src/main/cpp/CMakeLists.txt)

## Interface

Two palettes, one for each half of the app. The library uses a light "cloud"
palette (or ink in dark mode) and the game screen always uses the dark "stage"
palette, because a game picture should never sit on white.

- **Library** — an adaptive grid with a recent-game card and a fixed top bar for
  importing and settings. Successful ROM imports show a brief confirmation.
  Each ROM gets a generated cover. Covers are deterministic art: the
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
- **Pause menu** — four save slots with timestamps, speed, and sound. Landscape
  uses a 2×2 slot grid. Resume and Back to library stay visible below the
  scrollable content. Loading and overwriting ask for confirmation. If writing
  the battery save fails on exit, the session stays open while the player
  decides to retry or leave with the last committed save.

Theme source: `ui/theme/Color.kt`, `Type.kt`, `Theme.kt` (`GbaStudioTheme` for the
library, `GbaStageTheme` for play).

## Testing

To customize touch controls, open the in-game pause menu and select
**Edit layout**. Drag the direction pad, the A/B group, or the individual
shoulder and menu buttons. The size slider scales the display between 50% and
100% while preserving the aspect ratio. Save applies the changes, and Reset
restores defaults for the current orientation. Portrait and landscape layouts
are stored separately.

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
- **Audio** — mGBA's `postAudioBuffer` feeds an Oboe output stream through a
  bounded ring. Fast-forward shortens the audio while preserving pitch up to
  the configured limit. Switching speeds clears queued samples.
- **Saves** — battery saves are written 10 seconds apart and on pause, background
  and close, always via temp file -> fsync -> atomic rename, with the previous
  primary rotated to `battery.bak`. Save states use the `GBAS` container
  described in `docs/ANDROID_DESIGN.md`, which records the core build id and the
  ROM hash so a state can be rejected instead of loaded into the wrong game.

## Data on device

The library lives in the app's private storage. GBA battery saves can be
exchanged manually through the game card's **More** menu and the system picker.

```
files/library/roms/<romSha256>.rom          imported ROM bytes
files/library/incoming/<randomId>.part      in-progress imports
files/saves/<romSha256>/battery.sav         battery save
files/saves/<romSha256>/battery.bak         previous battery save
files/saves/<romSha256>/slot-1..8.state     save states
```

ROMs are named by SHA-256, so importing the same file twice is a no-op rather
than a duplicate. Deleting a game is two-phase: the row is marked
`pendingDelete` first, files are removed second, the row last — a crash in the
middle is repaired on the next launch instead of leaving orphaned files.

### Transfer a GBA battery save

Use **Sync save** in the GBA game card menu to transfer an in-game save over the same Wi-Fi network. Start the transfer on the PC's **Saves** panel, then use **Scan to sync** on Android and scan the displayed QR code. The QR code selects the direction and starts the transfer. Manual pairing and file import or export are also available.

1. Use the same ROM file on both devices. Make an in-game save and close the
   game to complete writeback. On Android, open the game card's **More** menu,
   choose **Export GBA save**, and choose a destination.
2. On Windows, copy the raw `.sav` to the directory holding the ROM and give it
   the same base name as that ROM. The desktop app picks it up on first load
   when its own save is absent. To replace an existing desktop save, first
   exit the desktop app and back up the matching file under
   `%APPDATA%/GBA Studio/saves/` or the portable build's `data/saves/`,
   then replace that file.
3. From Windows to Android, copy the desktop game's actual `.sav` to the phone.
   Use **Import GBA save** on the matching Android game card, select the file,
   then confirm the target game. An existing readable save is preserved as a backup.

## ROMs and licensing

The library contains the game files imported by the player. [Project license](../LICENSE)

- **mGBA** builds from the pinned development revision that supports GBA
  savestate format 11, which GBA Studio for Windows writes with node-mgba 0.3.2.
  [mGBA source](https://github.com/mgba-emu/mgba/tree/134f58970928c8459f628e931f8ce00e70c4912f) ·
  [MPL-2.0 license](https://github.com/mgba-emu/mgba/blob/134f58970928c8459f628e931f8ce00e70c4912f/LICENSE)
- **Oboe** 1.9.0 provides the native audio output.
  [Oboe source](https://github.com/google/oboe/tree/03242e9ef9495e418e6ae83954d239dc9193ec5c) ·
  [Apache-2.0 license](https://github.com/google/oboe/blob/03242e9ef9495e418e6ae83954d239dc9193ec5c/LICENSE)
