# Vendored third-party sources

These are upstream sources for the Android native build. The build options are
in `app/src/main/cpp/CMakeLists.txt`.

## mgba/ — mGBA 0.11 development revision

- Upstream: [mGBA commit 134f589](mgba/UPSTREAM.md)
- Licence: MPL-2.0 (`mgba/LICENSE`)
- Used for: the GBA/GB/GBC emulation core, built as the static library `mgba`.

The vendored source includes the library's headers and build files, CMake
modules, POSIX support, and inih for configuration parsing. Standalone platform
frontends, release tooling, optional third-party libraries and assets are
omitted. The Android build disables optional dependencies and frontends.

Built with `COLOR_16_BIT` + `COLOR_5_6_5`, which makes `color_t` a `uint16_t`
RGB565 pixel — the format the GLES2 renderer uploads directly.

## oboe/ — Oboe 1.9.0

- Upstream: https://github.com/google/oboe, tag `1.9.0`
- Licence: Apache-2.0 (`oboe/LICENSE`)
- Used for: low-latency audio output, built as the static library `oboe`.

Trimmed to: `CMakeLists.txt`, `include/`, `src/`. Samples, docs and the Gradle
wrapper of the standalone project are removed; the CMake target `oboe` is what
the app links against, so the Maven AAR is not used.
