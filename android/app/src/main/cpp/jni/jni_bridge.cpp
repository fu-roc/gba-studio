// GBA Studio Android - JNI bridge.
// Every native session owns one core, one EGL renderer and one audio stream.
// Handles are never reused, so a stale Kotlin session can never reach a newer
// core.
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <jni.h>
#include <fcntl.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

#include <mgba/gb/interface.h>
#include <mgba/gba/interface.h>
#include <mgba-util/vfs.h>
#include "audio/audio_output.h"
#include "core/gba_core.h"
#include "video/egl_renderer.h"

namespace {

struct Session {
  Session() : renderer(&core), audio(&core) {}

  gbastudio::EmulatorCore core;
  gbastudio::EglRenderer renderer;
  gbastudio::AudioOutput audio;
};

struct Registry {
  std::mutex mutex;
  std::unordered_map<jlong, std::shared_ptr<Session>> sessions;
  jlong nextHandle = 1;
};

Registry& registry() {
  static Registry instance;
  return instance;
}

std::string ToString(JNIEnv* env, jstring value) {
  if (!value) return {};
  const char* chars = env->GetStringUTFChars(value, nullptr);
  std::string out = chars ? chars : "";
  if (chars) env->ReleaseStringUTFChars(value, chars);
  return out;
}

std::shared_ptr<Session> Find(jlong handle) {
  Registry& reg = registry();
  std::lock_guard<std::mutex> lock(reg.mutex);
  auto it = reg.sessions.find(handle);
  return it == reg.sessions.end() ? nullptr : it->second;
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeBuildId(JNIEnv* env, jclass) {
  gbastudio::EmulatorCore probe;
  return env->NewStringUTF(probe.coreBuildId().c_str());
}

JNIEXPORT jint JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeProbeRom(JNIEnv* env, jclass, jstring path) {
  VFile* rom = VFileOpen(ToString(env, path).c_str(), O_RDONLY);
  if (!rom) return 0;
  int platform = 0;
  if (GBAIsROM(rom)) {
    platform = 1;
  } else if (GBIsROM(rom)) {
    uint8_t cgbFlag = 0;
    rom->seek(rom, 0x143, SEEK_SET);
    if (rom->read(rom, &cgbFlag, 1) == 1) {
      platform = cgbFlag == 0x80 || cgbFlag == 0xC0 ? 3 : 2;
    }
  }
  rom->close(rom);
  return platform;
}

JNIEXPORT jlong JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeCreate(JNIEnv*, jclass) {
  Registry& reg = registry();
  std::lock_guard<std::mutex> lock(reg.mutex);
  const jlong handle = reg.nextHandle++;
  reg.sessions.emplace(handle, std::make_shared<Session>());
  return handle;
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeDestroy(JNIEnv*, jclass, jlong handle) {
  std::shared_ptr<Session> owned;
  {
    Registry& reg = registry();
    std::lock_guard<std::mutex> lock(reg.mutex);
    auto it = reg.sessions.find(handle);
    if (it == reg.sessions.end()) return;
    owned = std::move(it->second);
    reg.sessions.erase(it);
  }
  owned->renderer.Stop();
  owned->audio.Stop();
  owned->core.Close();
}

// Returns [ok, platform, width, height].
JNIEXPORT jintArray JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeOpen(
    JNIEnv* env, jclass, jlong handle, jstring romPath, jbyteArray battery) {
  auto session = Find(handle);
  jintArray out = env->NewIntArray(4);
  if (!session) {
    jint values[4] = {0, 1, 240, 160};
    env->SetIntArrayRegion(out, 0, 4, values);
    return out;
  }
  std::vector<uint8_t> batteryBytes;
  if (battery) {
    const jsize size = env->GetArrayLength(battery);
    batteryBytes.resize(static_cast<size_t>(size));
    env->GetByteArrayRegion(battery, 0, size,
                            reinterpret_cast<jbyte*>(batteryBytes.data()));
  }
  const gbastudio::OpenResult result = session->core.Open(ToString(env, romPath), batteryBytes);
  jint values[4] = {result.ok ? 1 : 0, result.platform, result.width, result.height};
  env->SetIntArrayRegion(out, 0, 4, values);
  return out;
}

// Attaching a Surface both installs it for the renderer and starts the render
// thread; generation ordering is enforced natively.
JNIEXPORT jboolean JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeAttachSurface(
    JNIEnv* env, jclass, jlong handle, jobject surface, jint generation) {
  auto session = Find(handle);
  if (!session || !surface) return JNI_FALSE;
  ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
  if (!window) return JNI_FALSE;
  session->renderer.Attach(window, generation);
  session->renderer.Start();
  return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeDetachSurface(JNIEnv*, jclass, jlong handle,
                                                                   jint generation) {
  if (auto session = Find(handle)) session->renderer.Detach(generation);
}

JNIEXPORT jboolean JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeStartAudio(JNIEnv*, jclass, jlong handle) {
  auto session = Find(handle);
  if (!session) return JNI_FALSE;
  return session->audio.Start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeStopAudio(JNIEnv*, jclass, jlong handle) {
  if (auto session = Find(handle)) session->audio.Stop();
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativePauseAudio(JNIEnv*, jclass, jlong handle) {
  if (auto session = Find(handle)) session->audio.Pause();
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeResumeAudio(JNIEnv*, jclass, jlong handle) {
  if (auto session = Find(handle)) session->audio.Resume();
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeStart(JNIEnv*, jclass, jlong handle) {
  if (auto session = Find(handle)) session->core.Start();
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeStop(JNIEnv*, jclass, jlong handle) {
  if (auto session = Find(handle)) session->core.Stop();
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeClose(JNIEnv*, jclass, jlong handle) {
  if (auto session = Find(handle)) {
    session->core.Stop();
    session->core.Close();
  }
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeSetSpeed(JNIEnv*, jclass, jlong handle,
                                                               jint speed) {
  if (auto session = Find(handle)) session->core.SetSpeed(speed);
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeSetMuted(JNIEnv*, jclass, jlong handle,
                                                               jboolean muted) {
  if (auto session = Find(handle)) {
    session->core.SetMuted(muted == JNI_TRUE);
    session->audio.SetEnabled(muted != JNI_TRUE);
  }
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeSetFastForwardAudio(
    JNIEnv*, jclass, jlong handle, jfloat volume, jboolean muteHighSpeed) {
  if (auto session = Find(handle)) {
    session->core.SetFastForwardAudio(volume, muteHighSpeed == JNI_TRUE);
  }
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeSetVideoFilter(
    JNIEnv*, jclass, jlong handle, jint mode) {
  if (auto session = Find(handle)) {
    session->core.SetVideoFilter(mode);
    session->renderer.SetVideoFilter(mode);
  }
}

JNIEXPORT jboolean JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeReset(JNIEnv*, jclass, jlong handle) {
  auto session = Find(handle);
  if (!session) return JNI_FALSE;
  return session->core.Reset() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeSetInput(JNIEnv*, jclass, jlong handle,
                                                               jint mask) {
  if (auto session = Find(handle)) {
    session->core.SetInput(static_cast<uint32_t>(mask));
  }
}

JNIEXPORT jint JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativePlatform(JNIEnv*, jclass, jlong handle) {
  auto session = Find(handle);
  return session ? session->core.platform() : -1;
}

JNIEXPORT jbyteArray JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeSnapshotBattery(JNIEnv* env, jclass,
                                                                     jlong handle) {
  auto session = Find(handle);
  if (!session) return nullptr;
  std::vector<uint8_t> bytes;
  if (!session->core.SnapshotBattery(&bytes) || bytes.empty()) return nullptr;
  jbyteArray out = env->NewByteArray(static_cast<jsize>(bytes.size()));
  env->SetByteArrayRegion(out, 0, static_cast<jsize>(bytes.size()),
                          reinterpret_cast<const jbyte*>(bytes.data()));
  return out;
}

JNIEXPORT jboolean JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeLoadBattery(JNIEnv* env, jclass,
                                                                 jlong handle,
                                                                 jbyteArray bytes) {
  auto session = Find(handle);
  if (!session || !bytes) return JNI_FALSE;
  const jsize size = env->GetArrayLength(bytes);
  std::vector<uint8_t> buffer(static_cast<size_t>(size));
  env->GetByteArrayRegion(bytes, 0, size, reinterpret_cast<jbyte*>(buffer.data()));
  return session->core.LoadBattery(buffer) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeBatteryDirty(JNIEnv*, jclass, jlong handle) {
  auto session = Find(handle);
  return session && session->core.batteryDirty() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeCaptureState(JNIEnv* env, jclass,
                                                                  jlong handle) {
  auto session = Find(handle);
  if (!session) return nullptr;
  gbastudio::StateResult result = session->core.CaptureState();
  if (!result.ok) return nullptr;
  jbyteArray out = env->NewByteArray(static_cast<jsize>(result.payload.size()));
  env->SetByteArrayRegion(out, 0, static_cast<jsize>(result.payload.size()),
                          reinterpret_cast<const jbyte*>(result.payload.data()));
  return out;
}

JNIEXPORT jboolean JNICALL
Java_com_gbastudio_android_session_NativeBridge_nativeRestoreState(JNIEnv* env, jclass,
                                                                  jlong handle,
                                                                  jbyteArray payload) {
  auto session = Find(handle);
  if (!session || !payload) return JNI_FALSE;
  const jsize size = env->GetArrayLength(payload);
  std::vector<uint8_t> buffer(static_cast<size_t>(size));
  env->GetByteArrayRegion(payload, 0, size, reinterpret_cast<jbyte*>(buffer.data()));
  std::string error;
  return session->core.RestoreState(buffer, &error) ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"
