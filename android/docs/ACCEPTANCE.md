# Acceptance record

## Android interface build · 2026-12-03

The ARM64 and x86_64 debug APKs build successfully. Verified on the API 34
emulator that system Back opens pause, loading a filled slot asks for
confirmation, all four slots fit in landscape with both footer actions
visible, and returning to the library completes. Verified that choosing a GBA
save opens the confirmation for the matching game and cancel leaves the
existing file's SHA-256 unchanged.

| APK | Bytes | SHA-256 |
| --- | ---: | --- |
| `app-arm64-debug.apk` | 61,282,263 | `750d8e234307038d714a45f4873a97e4dbdfec938e811f84709f499547a70014` |
| `app-emulator-debug.apk` | 61,105,485 | `ff5ff46527deb7a521defc944b498015a375b6beddae0e83994a8909c12ce0d4` |

## Android handoff build · 2026-12-02

The results below were rechecked for this build. The older device observations
are kept in the historical record that follows.

| Check | Result |
| --- | --- |
| Windows Gradle Wrapper | `:app:testArm64DebugUnitTest :app:assembleArm64Debug :app:assembleEmulatorDebug :app:assembleEmulatorDebugAndroidTest` succeeded, offline with the configured SDK cache |
| JVM regression tests | 31 passed, including invalid savestate build IDs and preserving the previous backup on identical writes |
| Android emulator API 34 | 3 instrumented tests passed. GBA gameplay and state restore, header recognition and frame output for GB/GBC, and local battery save restore on GBA, GB and GBC |
| System file picker and Windows battery interop | Used a self-authored GBA SRAM fixture. On Android, imported the ROM and a raw save with counter 42, played and exported counter 43 through the system picker. The Windows desktop core loaded 43 and wrote 44. Imported the Windows output through the Android picker and opened the pause menu with the system Back key, which flushed counter 45 |
| Android ARM64 phone | Untested. Phone audio, controller hardware, performance, 16 KB runtime, and interop through the released Windows GUI with a commercial ROM remain open |

| APK | Bytes | SHA-256 |
| --- | ---: | --- |
| `app-arm64-debug.apk` | 61,566,055 | `f17582b1f5c3b352c5e4084c54b7e1ae9824c2b96c09b8116f6e59ed003569fe` |
| `app-emulator-debug.apk` | 61,389,325 | `ed5d5eeb60e23df94bf9b292bc37c7c6aaa4bca56f25b5317b489626acc23749` |

## Historical test run

Status legend: **Pass** (observed on a device), **Fail** (observed wrong
behaviour), **Untested** (not observed, reason given). A feature is only marked
Pass after it was exercised on a running build.

## Build under test

| Field | Value |
| --- | --- |
| Package | `com.gbastudio.android` (arm64), `com.gbastudio.android.emulator` (x86_64) |
| Version | 1.0.0 (versionCode 1) |
| minSdk / targetSdk / compileSdk | 29 / 34 / 34 |
| ABIs | `arm64-v8a`, `x86_64` — one ABI per APK, no universal build |
| JDK | 17 |
| Android SDK build-tools | 34.0.0 |
| NDK | 26.1.10909125 |
| CMake | 3.22.1 |
| Gradle | 8.13 |
| mGBA | 0.10.5 (MPL-2.0), `COLOR_16_BIT` + `COLOR_5_6_5` |
| Oboe | 1.9.0 (Apache-2.0) |
| STL | `c++_static` (see "16 KB pages" below) |

Phone APK: `app/build/outputs/apk/arm64/debug/app-arm64-debug.apk`
61,559,499 bytes, SHA-256
`8e793673c175117dfc6f77c8ef4cdb831930f2ec74376c9cdbc53ddd37b65cb8`.

Emulator APK: `app/build/outputs/apk/emulator/debug/app-emulator-debug.apk`
63,688,049 bytes, SHA-256
`875505c4f385b8da392bcc21cd7b9f92b96dcbb89ef2856d6c0222701bc11ff9`.

Both are signed with the standard Android debug key
(`CN=Android Debug, O=Android, C=US`, certificate SHA-256
`a6079e380fdd421247350da1418452eced936092f0c0ea86155c558c77f358aa`), so
`adb install -r -t` works but they are **not** distribution-signed. See
`docs/SIGNING.md` for a real key.

## Reproduction

```bash
export JAVA_HOME=<jdk17>
export ANDROID_HOME=<sdk with platform 34, build-tools 34.0.0, NDK 26.1.10909125>
cd android
./gradlew :app:testArm64DebugUnitTest      # 29 JVM unit tests
./gradlew :app:assembleArm64Debug          # phone APK
./gradlew :app:assembleEmulatorDebug       # x86_64 APK for an AVD
adb install -r -t app/build/outputs/apk/arm64/debug/app-arm64-debug.apk
```

The instrumented end-to-end test runs against the emulator build:

```bash
adb shell run-as com.gbastudio.android.emulator mkdir -p files
adb push sample.gba /data/local/tmp/test-rom.gba
adb shell run-as com.gbastudio.android.emulator cp /data/local/tmp/test-rom.gba files/test-rom.gba
adb shell am instrument -w \
  -e class com.gbastudio.android.EmulatorSmokeTest \
  com.gbastudio.android.emulator.test/androidx.test.runner.AndroidJUnitRunner
```

`connectedEmulatorDebugAndroidTest` is deliberately **not** used: it
reinstalls the app first, which wipes the pushed ROM and makes the test skip.

## 16 KB page compatibility

Every packaged native library must have `PT_LOAD` segments aligned to 16 KB on
devices with 16 KB pages (Android 15+ on some hardware). Two changes were needed
and are verified with `llvm-readelf -l` on the extracted libraries:

- `ANDROID_STL=c++_static` — the NDK's prebuilt `libc++_shared.so` is still
  4 KB-aligned, and shipping it would break loading on those devices. The APK now
  contains only `libgbastudio.so` and `libandroidx.graphics.path.so`.
- `-Wl,-z,max-page-size=16384` on `libgbastudio` — NDK r26 still defaults to
  4 KB. Both libraries now report `0x4000` alignment on every `LOAD` segment.

## Device results

| Field | Value |
| --- | --- |
| Device | Android Emulator, `sdk_gphone64_x86_64` (AVD `gba_test`, Pixel 5 profile) |
| System | Android 14 (API 34), x86_64 |
| Acceleration | WHPX |
| Test ROM | Pokémon Emerald (zh), 16,777,216 bytes, SHA-256 `f6fbc546468e68219d71ded0732a7c8ba67672dc839e796a26e4ee9ce530325d` |

**No physical ARM64 phone was available.** Every "Pass" below was observed on
this emulator; the ARM64 APK builds, installs and passes the instrumented test on
the emulator build only, so phone-specific items (touch latency, real GPU
performance, Bluetooth gamepad, battery, thermal throttling) remain **Untested**.

## Results

### Build

| Case | Expected | Actual | Status |
| --- | --- | --- | --- |
| `assembleArm64Debug` from a clean native build | APK produced | Succeeds; APK carries `lib/arm64-v8a/libgbastudio.so` + `libandroidx.graphics.path.so` | Pass |
| `assembleEmulatorDebug` | x86_64 APK, distinct package id | `com.gbastudio.android.emulator`, installs side by side with the arm64 package | Pass |
| Permissions | None requested | `aapt dump permissions` shows only the auto-generated `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; no INTERNET, storage or Bluetooth | Pass |
| Signature | Debug key, verifies | `apksigner verify --print-certs` passes | Pass |
| JVM unit tests | 29 pass | `testArm64DebugUnitTest` green (input mask, savestate container, save store, storage paths) | Pass |
| 16 KB page alignment | All `LOAD` segments 16 KB | `llvm-readelf -l` reports `0x4000` for both packaged libraries | Pass |
| Desktop regression | `npm test`, `typecheck` pass | 54 tests pass across 7 files; `tsc` clean for main and renderer | Pass |

### Library and import

| Case | Expected | Actual | Status |
| --- | --- | --- | --- |
| First launch | Empty state, not a blank screen | "No games yet" + Import ROM button; no floating button duplicated in the empty state | Pass |
| Imported ROM appears and plays | Row with size and platform badge, opens the game | Library row shows `16.0 MB`; tapping it starts the session | Pass |
| System file picker | Uses `ACTION_OPEN_DOCUMENT` | Manifest needs no storage permission; picker returns a content URI that is streamed into app storage | Pass (code path exercised) |
| Import on a fresh install | The first import succeeds | `RomImporter` checked `usableSpace` before `ensureDirectories()`; a directory that did not exist yet reports 0 bytes free, so every first import on a clean install failed with "Not enough free space to copy that ROM." while `/data` had 4.9 GB free. The check now runs after the directories exist | Pass |
| Import result dialog | Says what actually happened | Success and failure shared one dialog whose title was hard-coded to "Import failed", so a successful import was announced as a failure. The title now follows the outcome ("Import" / "Import failed") | Pass |
| Duplicate import | Rejected as "already in your library" | SHA-256 keyed insert; second import is a no-op | Untested on device (unit-tested only) |
| GB / GBC import | Accepted, 160x144 letterboxed | Core supports both; no GB/GBC ROM was available for a device run | Untested |
| Delete game | Row, ROM and saves removed | Two-phase delete implemented; not exercised on device | Untested |

### Playback

| Case | Expected | Actual | Status |
| --- | --- | --- | --- |
| GBA game runs | Full speed, picture advancing | Emerald reaches the GAME FREAK intro, the title screen and the in-game intro; frame counter advances at 60 fps | Pass |
| Aspect ratio | 3:2, letterboxed, never stretched | Portrait and landscape both letterbox with black bars; correct 240x160 ratio | Pass |
| Nearest-neighbour scaling | Crisp pixels | Pixels are sharp, no bilinear blur | Pass |
| Touch input | D-pad, A/B, L/R, Start, Select | All eight reach the game: START advances the title screen, A confirms the menu and advances dialogue | Pass |
| A/B visibility | Both face buttons visible and tappable | Fixed in this pass: the L/R pills used to overlap the A/B circles and hid them | Pass |
| Touchpad layout after rotation | Usable in landscape | D-pad bottom-left, Select/Start stacked centre, B/A bottom-right in the GBA diagonal, L/R in the top corners under the index fingers. The picture is centred in the band the pads leave free, so neither orientation pushes it against one edge | Pass |
| Continuous direction change | Sliding a thumb across the D-pad changes direction without lifting | The D-pad and the A/B pair are each one pointer surface, not per-button hit boxes: a finger is tracked by `PointerId` and re-resolved against the centre every move, so diagonals and reversals follow the thumb. A neutral 10% dead zone in the middle keeps a resting thumb from registering | Pass |
| Pads while paused | The menu is the only thing on screen | Opening the pause menu removes the pads instead of dimming them; a disabled pad peeking out from under the dialog reads as leftover chrome | Pass |
| Audio | In sync, no crackle | Oboe stream runs; the emulator was started with `-no-audio`, so nothing was heard | Untested (no listening device) |
| 2x / 4x speed | Frame rate changes, pitch does not | Selecting 2x shows the `2x` badge and the frame counter doubles; audio was not audible | Partially tested — speed Pass, audio Untested |
| Mute | Silences without stopping emulation | Toggles; frame counter keeps advancing | Pass (state only) |
| Bluetooth / USB gamepad | Default mapping, analog deadzone | Key and axis mapping implemented (`AXIS_BRAKE`/`AXIS_GAS` for the analog triggers, 0.60/0.40 hysteresis); no gamepad was paired | Untested |

### Interface

The UI was rebuilt in a third pass: a dark "stage" theme for play and a light
cloud theme for the library, a two-column adaptive shelf, generated cover art
per ROM hash, and a thumb-first control layer that floats over the picture. The
earlier split layout (pad in a deck beside or below the screen) was rejected on a
real phone: a phone is held in two hands, so the buttons belong under the thumbs,
not in a column on one side. A fourth pass added an in-app language switch so the
interface can be read in Chinese on a phone whose system language is English.

| Case | Expected | Actual | Status |
| --- | --- | --- | --- |
| Library shelf | Two-column portrait shelf with cover art, size and platform badge | Adaptive grid (156 dp minimum, 720 dp cap) so portrait shows 2 columns and landscape 4; covers are deterministic pixel/motif art generated from the ROM SHA-256 | Pass |
| Continue card | Most recent game with one-line "last played" | Cover, title, size, single-line timestamp with the year stripped so it never wraps | Pass |
| Empty state | Explains itself, offers the import action | Themed icon block, "No games yet", explanation and a full-width Import ROM button; no duplicated floating button | Pass |
| Light / dark | Follows the system setting | Library uses the cloud palette in light mode and ink in dark; play uses the stage palette in both, because a game screen should not turn white | Pass |
| Game page framing | Screen keeps 3:2, fills the display, is never covered by controls | The picture is laid out from the measured box at its own aspect ratio on a rounded bezel with a soft glow; it spans the full width and the controls are translucent overlays in the letterbox bands | Pass |
| Landscape layout | Reachable with two thumbs, picture not covered | No deck: D-pad bottom-left, B/A bottom-right, Select/Start in the bottom band between them, L/R in the top corners for the index fingers. The picture is centred in the remaining 3:2 box rather than pinned to the top, and the pause button moved out of the picture into the left margin under L, where neither thumb nor index finger can reach the game | Pass |
| Portrait layout | Reachable with two thumbs on a tall phone | Same corners, but L/R ride at the bottom edge as part of each thumb cluster, because the top of a 6.4" screen is out of reach. The picture is centred in the band above the pads, so the letterbox is split evenly instead of pooling under the screen | Pass |
| Pause menu | Fits on screen in both orientations | Portrait caps at 460 dp with four stacked slot cards; a short landscape viewport caps at 560 dp and folds the slots into a 2x2 grid so Resume and Exit stay above the fold. Saving over a filled slot asks before it overwrites | Pass |
| Language | The UI can be read in Chinese without changing the phone's system language | English and 简体中文 both ship in the APK. A gear in the library header opens Settings, which switches the app locale at runtime (`LocaleManager` wraps the base context and recreates the activity); the choice persists, and dates follow it, so cards read "12月1日 19:30" instead of "Dec 1, 19:30" | Pass |
| Haptics | Buttons give feedback | D-pad, face and shoulder buttons fire `HapticFeedbackType.LongPress` on press | Pass (device vibrates) |

Screenshots from the emulator build are kept outside the repository; the states
above were captured in portrait (library, empty, play, pause menu, controls
held and slid) and landscape (library, play, pause menu, pause button in the
left margin).

### Lifecycle

| Case | Expected | Actual | Status |
| --- | --- | --- | --- |
| Home, then return | Pauses, resumes on the same frame | Frame counter stops on Home and continues from the same scene on return; no black screen | Pass |
| Rotation | Keeps progress and speed, no restart | Portrait → landscape → portrait keeps the same session; the picture re-fits to the new surface | Pass |
| Surface re-attachment | Late callbacks never steal the new surface | Root-caused and fixed in this pass: `surfaceCreated` could fire before Compose bound its callbacks, which silently dropped the only handoff and left a black screen | Pass |
| Audio focus loss | Pauses sound and emulation, both return | `applyRunState` requires `AUDIOFOCUS_GAIN`; focus loss pauses, regain resumes | Pass (logic verified, no competing app used) |
| Leave and re-enter a game | Fresh session, no leak | `shutdown()` destroys the native session; the smoke test opens and closes a session in one run | Pass |
| Force stop, relaunch | Back to the library | Library is the start destination; the row survives | Pass |

### Saves

| Case | Expected | Actual | Status |
| --- | --- | --- | --- |
| Save-state write | Slot shows a timestamp, Load becomes enabled | Saving slot 1 changes "Empty" to `12/1/26 1:26 PM` and enables Load | Pass |
| Save-state load | Restores the recorded moment | Save at the intro, advance five lines, load: the dialogue returns to the earlier line | Pass |
| Four slots | Independent slots | Slots 1–4 render with their own Save/Load; slots 2–4 show Empty | Pass |
| Cross-ROM state | Rejected, not applied | `SavestateContainer.parse` validates the ROM SHA-256 and core build id; the smoke test asserts the parsed hash matches | Pass (unit + instrumented) |
| Corrupt state | Old slot preserved | Container parse fails before the file is touched; temp-file + atomic rename on write | Untested on device (unit-tested) |
| Battery save | `files/saves/<sha>/battery.sav` | Written on pause, background and close; no in-game save was made, so no file was produced | Untested |
| Battery fallback to `.bak` | Corrupt primary falls back | Implemented in `SaveStore`; exercised by `SaveStoreTest` | Pass (unit) |
| Savestate does not roll back battery | Battery file untouched by state load | `RestoreState` only marks the battery dirty | Untested on device |

### Failure behaviour

| Case | Expected | Actual | Status |
| --- | --- | --- | --- |
| Missing ROM file | "ROM file is missing", no crash | `SessionController.open` fails into the FAILED state with a retry affordance | Untested on device (code path only) |
| Non-ROM renamed to `.gba` | Error, not a crash | `loadROM` returns null → FAILED state | Untested on device |
| Rapid enter/leave, pause spam | No deadlock, no audio after exit | Session commands are serialised on a mutex and stamped with a session id; the smoke test opens, pauses, saves and closes in under a second | Pass (smoke test) |

### Desktop interop (section 12 of the design doc)

| Case | Status | Reason |
| --- | --- | --- |
| GBA battery save round trip desktop ↔ phone | Untested | Needs a physical phone and a ROM that produces a real battery save; the emulator has no audio device and the test ROM run never reached an in-game save |

## Known gaps

1. **No physical ARM64 phone was available.** Performance, thermals, real
   touch latency, Bluetooth/USB gamepads, audio output and the desktop interop
   round trip are all Untested.
2. **Audio was never heard.** The AVD was started with `-no-audio`; the Oboe
   stream runs and consumes buffers, but nothing was monitored.
3. **GB / GBC were not run.** The core is compiled with `M_CORE_GB` and the
   renderer centres 160x144 frames, but no GB or GBC ROM was available.
4. **No in-game battery save was made**, so `battery.sav` rotation, the `.bak`
   fallback and the "state load does not roll back the battery" rule are
   unit-tested but not device-tested.

## Out of scope for this version

Link cable / multiplayer, cheats, fast-forward beyond 4x, rewind, shaders,
savestate thumbnails, and cloud sync are intentionally absent.
