# GBA Studio Android - native build.
# Produces libgbastudio.so: the JNI bridge, the mGBA core, the GLES2 renderer
# and the Oboe audio output.
cmake_minimum_required(VERSION 3.22.1)
project(gbastudio C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)

include(FetchContent)

# Keep these revisions aligned with the core and audio versions used by the app.
FetchContent_Declare(mgba
    URL https://codeload.github.com/mgba-emu/mgba/tar.gz/134f58970928c8459f628e931f8ce00e70c4912f
    DOWNLOAD_NAME mgba-134f589.tar.gz
    URL_HASH SHA256=244dc76c2c593acaf4c6dba474910f5725221faa9b799d23ea7f6ffb64dbd571
    TLS_VERIFY ON)
FetchContent_Declare(oboe
    URL https://codeload.github.com/google/oboe/tar.gz/03242e9ef9495e418e6ae83954d239dc9193ec5c
    DOWNLOAD_NAME oboe-1.9.0.tar.gz
    URL_HASH SHA256=441ff733bbb90059f12b5e299431c795e65d1635b1d59057eff2629230ab7305
    TLS_VERIFY ON)

# ---------------------------------------------------------------------------
# mGBA core
# ---------------------------------------------------------------------------
# COLOR_16_BIT/COLOR_5_6_5 make mColor a uint16_t RGB565 pixel, which is what
# the GLES2 renderer uploads directly. They must be set as CMake variables (so
# flags.h picks them up) *and* consistently for every translation unit, since
# mColor changes size and would otherwise mismatch across the ABI boundary.
set(COLOR_16_BIT ON CACHE BOOL "" FORCE)
set(COLOR_5_6_5 ON CACHE BOOL "" FORCE)

set(LIBMGBA_ONLY ON CACHE BOOL "" FORCE)
set(BUILD_STATIC ON CACHE BOOL "" FORCE)
set(BUILD_SHARED OFF CACHE BOOL "" FORCE)
set(SKIP_GIT ON CACHE BOOL "" FORCE)
set(DISABLE_DEPS ON CACHE BOOL "" FORCE)
set(DISABLE_FRONTENDS ON CACHE BOOL "" FORCE)
set(BUILD_GL OFF CACHE BOOL "" FORCE)
set(BUILD_GLES2 OFF CACHE BOOL "" FORCE)
set(BUILD_GLES3 OFF CACHE BOOL "" FORCE)
set(BUILD_SUITE OFF CACHE BOOL "" FORCE)
set(M_CORE_GBA ON CACHE BOOL "" FORCE)
set(M_CORE_GB ON CACHE BOOL "" FORCE)
set(USE_DEBUGGERS OFF CACHE BOOL "" FORCE)
set(ENABLE_SCRIPTING OFF CACHE BOOL "" FORCE)
set(USE_FFMPEG OFF CACHE BOOL "" FORCE)
set(USE_EDITLINE OFF CACHE BOOL "" FORCE)
set(USE_ELF OFF CACHE BOOL "" FORCE)
set(USE_PNG OFF CACHE BOOL "" FORCE)
set(USE_SQLITE3 OFF CACHE BOOL "" FORCE)

add_definitions(-DCOLOR_16_BIT -DCOLOR_5_6_5)
FetchContent_MakeAvailable(mgba oboe)

# ---------------------------------------------------------------------------
# Our library
# ---------------------------------------------------------------------------
add_library(gbastudio SHARED
    core/gba_core.cpp
    video/egl_renderer.cpp
    audio/audio_output.cpp
    jni/jni_bridge.cpp)

target_include_directories(gbastudio PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

target_link_libraries(gbastudio
    mgba
    oboe
    android
    log
    EGL
    GLESv2)

# mGBA applies these privately. The facade uses mCore directly, whose
# structure includes a directory set only when both VFS flags are defined.
target_compile_definitions(gbastudio PRIVATE ENABLE_VFS ENABLE_DIRECTORIES)

target_compile_options(gbastudio PRIVATE -Wall -Wextra -Wno-unused-parameter)
# 16 KB page devices require every PT_LOAD segment to be 16 KB-aligned.
# NDK r26 still defaults to 4 KB, so this must be requested explicitly.
target_link_options(gbastudio PRIVATE
    "-u ANativeActivity_onCreate"
    "-Wl,-z,max-page-size=16384")
