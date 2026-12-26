// GBA Studio Android - mGBA-backed emulation core facade.
// Upstream: mGBA 0.11 (MPL-2.0). The revision is pinned in CMakeLists.txt.
#pragma once

#include <atomic>
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

// mCoreCallbacks is stored by value (addCoreCallbacks keeps the pointer), so
// the full definition has to be visible here.
#include <mgba/core/interface.h>
#include <mgba-util/audio-buffer.h>
#include <mgba-util/audio-resampler.h>
#include "audio/tempo_stream.h"

struct mCore;
struct mAVStream;

namespace gbastudio {

enum Platform {
  PLATFORM_GB = 0,
  PLATFORM_GBA = 1,
};

// Key bits, identical to InputMask.kt: A B Select Start Right Left Up Down R L
constexpr uint32_t kKeyA = 1u << 0;
constexpr uint32_t kKeyB = 1u << 1;
constexpr uint32_t kKeySelect = 1u << 2;
constexpr uint32_t kKeyStart = 1u << 3;
constexpr uint32_t kKeyRight = 1u << 4;
constexpr uint32_t kKeyLeft = 1u << 5;
constexpr uint32_t kKeyUp = 1u << 6;
constexpr uint32_t kKeyDown = 1u << 7;
constexpr uint32_t kKeyR = 1u << 8;
constexpr uint32_t kKeyL = 1u << 9;

struct OpenResult {
  bool ok = false;
  int platform = PLATFORM_GBA;
  int width = 240;
  int height = 160;
  std::string coreBuildId;
  std::string title;
  std::string error;
};

struct StateResult {
  bool ok = false;
  std::vector<uint8_t> payload;
  std::string error;
};

// One emulation core with its own emulation thread. Every public method is
// safe to call from any thread; the core itself is only touched by the
// emulation thread or under coreMutex_.
class EmulatorCore {
 public:
  EmulatorCore();
  ~EmulatorCore();

  EmulatorCore(const EmulatorCore&) = delete;
  EmulatorCore& operator=(const EmulatorCore&) = delete;

  // Loads the ROM, applies the battery image (when non-empty) and prepares
  // audio/video. The emulation thread is not started yet.
  OpenResult Open(const std::string& romPath, const std::vector<uint8_t>& battery);

  // Idempotent teardown; waits for the emulation thread.
  void Close();

  void Start();
  void Stop();
  bool running() const { return running_.load(std::memory_order_acquire); }

  void SetSpeed(int speed);
  void SetMuted(bool muted);
  void SetFastForwardAudio(float volume, bool muteHighSpeed);
  void SetVideoFilter(int mode);
  void SetInput(uint32_t mask);
  bool Reset();
  int speed() const { return speed_.load(std::memory_order_relaxed); }
  bool muted() const { return muted_.load(std::memory_order_relaxed); }
  int videoFilter() const { return videoFilter_.load(std::memory_order_acquire); }

  // Battery image of the cartridge, or false when the game has no save.
  bool SnapshotBattery(std::vector<uint8_t>* out);
  bool LoadBattery(const std::vector<uint8_t>& bytes);

  // Raw mGBA savestate payload (no container); container lives in Kotlin.
  StateResult CaptureState();
  bool RestoreState(const std::vector<uint8_t>& payload, std::string* error);

  // Copies the newest completed frame (RGB565, stride == width).
  bool CopyLatestFrame(std::vector<uint16_t>* out, unsigned* width, unsigned* height,
                       uint64_t* sequence);

  // Interleaved stereo PCM pull for the audio callback.
  size_t ReadAudio(int16_t* out, size_t frames);

  int platform() const { return platform_; }
  unsigned width() const { return width_; }
  unsigned height() const { return height_; }
  const std::string& coreBuildId() const { return coreBuildId_; }

  void MarkBatteryDirty() { batteryDirty_.store(true, std::memory_order_release); }
  bool batteryDirty() const { return batteryDirty_.load(std::memory_order_acquire); }
  void ClearBatteryDirty() { batteryDirty_.store(false, std::memory_order_release); }

  // Called by the mAVStream thunks from the emulation thread.
  void OnVideoFrame(const void* buffer, size_t stride);
  void OnAudioBuffer(mAudioBuffer* source);

 private:
  void RunLoop();
  void DestroyCoreLocked();
  void ResetAudioLocked();
  void PushSampleLocked(int16_t left, int16_t right);
  void ApplySpeedLocked();

  mCore* core_ = nullptr;
  mAVStream* stream_ = nullptr;
  // Must outlive the core: addCoreCallbacks stores the pointer.
  mCoreCallbacks callbacks_;
  mAudioBuffer resampledAudio_{};
  mAudioResampler resampler_{};
  TempoStream tempo_;
  float fastForwardVolume_ = 0.5f;
  bool muteHighSpeed_ = true;
  size_t fadeFrames_ = 0;

  int platform_ = PLATFORM_GBA;
  unsigned width_ = 240;
  unsigned height_ = 160;
  std::string coreBuildId_;

  std::vector<uint16_t> frameBuffer_;
  bool hasFrame_ = false;
  uint64_t frameSequence_ = 0;

  mutable std::mutex coreMutex_;
  mutable std::mutex frameMutex_;
  mutable std::mutex audioMutex_;

  std::thread thread_;
  std::atomic<bool> running_{false};
  std::atomic<bool> stopRequested_{false};
  std::atomic<int> speed_{1};
  std::atomic<bool> muted_{false};
  std::atomic<int> videoFilter_{0};
  std::atomic<uint32_t> input_{0};
  std::atomic<bool> batteryDirty_{false};
  std::atomic<uint64_t> audioUnderruns_{0};

  // SPSC ring of interleaved stereo samples.
  std::vector<int16_t> audioRing_;
  std::atomic<size_t> audioRead_{0};
  std::atomic<size_t> audioWrite_{0};
};

}  // namespace gbastudio
