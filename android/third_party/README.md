# Vendored third-party sources

These are unmodified upstream trees, trimmed to what the Android build actually
compiles. Nothing here is patched; if a fix is ever needed it goes in
`app/src/main/cpp`, not in these directories.

## mgba/ — mGBA 0.10.5

- Upstream: https://github.com/mgba-emu/mgba, tag `0.10.5`
- Licence: MPL-2.0 (`mgba/LICENSE`)
- Used for: the GBA/GB/GBC emulation core, built as the static library `mgba`.

Trimmed to: `CMakeLists.txt`, `version.cmake`, `include/`, `src/`, `doc/`,
`README.md` (CPack requires it) and `src/platform/cmake/` (the `FindFeature` /
`FindFunction` modules the top-level CMakeLists includes). Frontends
(`src/platform/qt`, `sdl`, `libretro`, `3ds`, `wii`, `switch`, `psp2`, …),
`src/third-party/` (zlib, lzma, inih, sqlite) and `res/` are removed. The build
turns those off with `DISABLE_DEPS`, `DISABLE_FRONTENDS` and `USE_*` flags, so
none of the removed code is referenced.

Built with `COLOR_16_BIT` + `COLOR_5_6_5`, which makes `color_t` a `uint16_t`
RGB565 pixel — the format the GLES2 renderer uploads directly.

## oboe/ — Oboe 1.9.0

- Upstream: https://github.com/google/oboe, tag `1.9.0`
- Licence: Apache-2.0 (`oboe/LICENSE`)
- Used for: low-latency audio output, built as the static library `oboe`.

Trimmed to: `CMakeLists.txt`, `include/`, `src/`. Samples, docs and the Gradle
wrapper of the standalone project are removed; the CMake target `oboe` is what
the app links against, so the Maven AAR is not used.
