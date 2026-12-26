// GBA Studio Android - mGBA-backed emulation core.
// Upstream: mGBA 0.11 (MPL-2.0). The revision is pinned in CMakeLists.txt.
//
// Threading contract: the core struct is only touched by the emulation thread
// or by control calls holding coreMutex_. Frames and audio are published
// through their own small locks so the render and audio threads never wait on
// an emulated frame.
#include "core/gba_core.h"


#include <fcntl.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>

#include <mgba/core/core.h>
#include <mgba/core/interface.h>
#include <mgba/gba/core.h>
#include <mgba/gb/core.h>
#include <mgba-util/vfs.h>

namespace gbastudio {
namespace {

constexpr unsigned kGBWidth = 160;
constexpr unsigned kGBHeight = 144;
constexpr unsigned kGBAWidth = 240;
constexpr unsigned kGBAHeight = 160;
// Both cores render into a GBA-sized buffer so one stride works for either.
constexpr size_t kFrameStride = kGBAWidth;
constexpr size_t kFrameCapacity = kFrameStride * kGBAHeight;
constexpr size_t kAudioRingSamples = 16384;  // interleaved int16
constexpr unsigned kOutputSampleRate = 48000;
constexpr size_t kCoreAudioFrames = 512;

const char* kBuildId = "mGBA-0.11-134f589+gba-studio-android-1";

// Maps our portable mask onto mGBA's key bits (GBAKey / GBKey share the
// first eight positions; only GBA has shoulders).
uint32_t ToCoreKeys(uint32_t mask, bool isGba) {
  uint32_t keys = 0;
  if (mask & kKeyA) keys |= 1u << 0;
  if (mask & kKeyB) keys |= 1u << 1;
  if (mask & kKeySelect) keys |= 1u << 2;
  if (mask & kKeyStart) keys |= 1u << 3;
  if (mask & kKeyRight) keys |= 1u << 4;
  if (mask & kKeyLeft) keys |= 1u << 5;
  if (mask & kKeyUp) keys |= 1u << 6;
  if (mask & kKeyDown) keys |= 1u << 7;
  if (isGba) {
    if (mask & kKeyR) keys |= 1u << 8;
    if (mask & kKeyL) keys |= 1u << 9;
  }
  return keys;
}

// mAVStream carries no user-data pointer, so the owner is recovered from a
// wrapper whose first member *is* the stream: the two addresses are the same,
// which makes the cast back from the callback well defined.
struct AvStreamHost {
  mAVStream stream;
  EmulatorCore* owner;
};

void PostVideoFrameThunk(struct mAVStream* stream, const mColor* buffer, size_t stride) {
  auto* host = reinterpret_cast<AvStreamHost*>(stream);
  if (host->owner) host->owner->OnVideoFrame(buffer, stride);
}

void PostAudioBufferThunk(struct mAVStream* stream, mAudioBuffer* source) {
  auto* host = reinterpret_cast<AvStreamHost*>(stream);
  if (host->owner) host->owner->OnAudioBuffer(source);
}

void SavedataUpdatedThunk(void* context) {
  auto* self = static_cast<EmulatorCore*>(context);
  if (self) self->MarkBatteryDirty();
}

}  // namespace

EmulatorCore::EmulatorCore() {
  coreBuildId_ = kBuildId;
  auto* host = new AvStreamHost();
  std::memset(&host->stream, 0, sizeof(mAVStream));
  host->stream.postVideoFrame = PostVideoFrameThunk;
  host->stream.postAudioBuffer = PostAudioBufferThunk;
  host->owner = this;
  stream_ = &host->stream;
  std::memset(&callbacks_, 0, sizeof(callbacks_));
  callbacks_.context = this;
  callbacks_.savedataUpdated = SavedataUpdatedThunk;
  audioRing_.assign(kAudioRingSamples, 0);
  frameBuffer_.assign(kFrameCapacity, 0);
  mAudioBufferInit(&resampledAudio_, kAudioRingSamples / 2, 2);
  mAudioResamplerInit(&resampler_, mINTERPOLATOR_SINC);
}

EmulatorCore::~EmulatorCore() {
  Close();
  mAudioResamplerDeinit(&resampler_);
  mAudioBufferDeinit(&resampledAudio_);
  delete reinterpret_cast<AvStreamHost*>(stream_);
}

OpenResult EmulatorCore::Open(const std::string& romPath, const std::vector<uint8_t>& battery) {
  OpenResult result;
  std::lock_guard<std::mutex> lock(coreMutex_);
  DestroyCoreLocked();

  struct VFile* rom = VFileOpen(romPath.c_str(), O_RDONLY);
  if (!rom) {
    result.error = "rom_open_failed";
    return result;
  }

  mCore* core = mCoreFindVF(rom);
  if (!core) {
    rom->close(rom);
    result.error = "rom_unrecognized";
    return result;
  }

  // mCoreInitConfig/init come before any buffer or stream setup so the core
  // knows its platform by the time we size the audio path.
  mCoreInitConfig(core, "gba-studio-android");
  core->init(core);
  platform_ = core->platform(core) == mPLATFORM_GBA ? PLATFORM_GBA : PLATFORM_GB;
  const bool isGba = platform_ == PLATFORM_GBA;

  width_ = isGba ? kGBAWidth : kGBWidth;
  height_ = isGba ? kGBAHeight : kGBHeight;
  frameBuffer_.assign(kFrameCapacity, 0);
  hasFrame_ = false;
  frameSequence_ = 0;

  core->setVideoBuffer(core, frameBuffer_.data(), kFrameStride);
  core->setAVStream(core, stream_);
  core->addCoreCallbacks(core, &callbacks_);

  core->setAudioBufferSize(core, kCoreAudioFrames);

  if (!core->loadROM(core, rom)) {
    mCoreConfigDeinit(&core->config);
    // deinit() frees the core struct itself; freeing it here would double free.
    core->deinit(core);
    result.error = "rom_load_failed";
    return result;
  }
  // GBALoadROM keeps the VFile as gba->romVf and closes it on unload, so it is
  // owned by the core from here on; closing it again would free it twice and
  // fault inside GBAUnloadROM during teardown.

  // loadROM unloads the previous cartridge and its save. Attach the new save
  // only after that step, before reset probes the cartridge hardware.
  if (!battery.empty()) {
    struct VFile* sav = VFileMemChunk(battery.data(), battery.size());
    if (!sav || !core->loadSave(core, sav)) {
      if (sav) sav->close(sav);
      mCoreConfigDeinit(&core->config);
      core->deinit(core);
      result.error = "battery_load_failed";
      return result;
    }
  }

  mGameInfo gameInfo{};
  core->getGameInfo(core, &gameInfo);

  core_ = core;
  // loadROM only maps the cartridge; the CPU starts at its reset vector here.
  // Running frames without this leaves the ARM core executing whatever the
  // freshly zeroed memory held, which faults on the first indirect branch.
  core->reset(core);
  core->setKeys(core, 0);
  ResetAudioLocked();
  ApplySpeedLocked();

  result.ok = true;
  result.platform = platform_;
  result.width = static_cast<int>(width_);
  result.height = static_cast<int>(height_);
  result.coreBuildId = coreBuildId_;
  result.title = gameInfo.title;
  return result;
}

void EmulatorCore::Close() {
  Stop();
  std::lock_guard<std::mutex> lock(coreMutex_);
  DestroyCoreLocked();
}

void EmulatorCore::DestroyCoreLocked() {
  if (!core_) return;
  core_->clearCoreCallbacks(core_);
  // Config must be released before deinit: deinit frees the board the config
  // was attached to.
  mCoreConfigDeinit(&core_->config);
  // deinit() tears down the board and frees the core struct; the pointer is
  // dangling afterwards, so it must not be freed a second time here.
  core_->deinit(core_);
  core_ = nullptr;
  hasFrame_ = false;
  ResetAudioLocked();
}

void EmulatorCore::Start() {
  if (core_ == nullptr) return;
  if (running_.exchange(true, std::memory_order_acq_rel)) return;
  stopRequested_.store(false, std::memory_order_release);
  thread_ = std::thread(&EmulatorCore::RunLoop, this);
}

void EmulatorCore::Stop() {
  if (!running_.exchange(false, std::memory_order_acq_rel)) {
    if (thread_.joinable()) thread_.join();
    return;
  }
  stopRequested_.store(true, std::memory_order_release);
  if (thread_.joinable()) thread_.join();
  std::lock_guard<std::mutex> coreLock(coreMutex_);
  ApplySpeedLocked();
  std::lock_guard<std::mutex> audioLock(audioMutex_);
  ResetAudioLocked();
}

void EmulatorCore::SetSpeed(int speed) {
  if (speed != 1 && speed != 2 && speed != 4) speed = 1;
  std::lock_guard<std::mutex> coreLock(coreMutex_);
  if (speed_.exchange(speed, std::memory_order_acq_rel) == speed) return;
  ApplySpeedLocked();
  std::lock_guard<std::mutex> audioLock(audioMutex_);
  ResetAudioLocked();
}

void EmulatorCore::ApplySpeedLocked() {
  if (!core_) return;
  mAudioBufferClear(core_->getAudioBuffer(core_));
  mAudioBufferClear(&resampledAudio_);
  resampler_.timestamp = 0;
  mAudioResamplerSetDestination(&resampler_, &resampledAudio_, kOutputSampleRate);
  tempo_.Reset();
  fadeFrames_ = kOutputSampleRate / 250;
}

void EmulatorCore::SetMuted(bool muted) {
  std::lock_guard<std::mutex> coreLock(coreMutex_);
  if (muted_.exchange(muted, std::memory_order_acq_rel) == muted) return;
  ApplySpeedLocked();
  std::lock_guard<std::mutex> lock(audioMutex_);
  ResetAudioLocked();
}

void EmulatorCore::SetFastForwardAudio(float volume, bool muteHighSpeed) {
  std::lock_guard<std::mutex> coreLock(coreMutex_);
  fastForwardVolume_ = std::clamp(volume, 0.0f, 1.0f);
  muteHighSpeed_ = muteHighSpeed;
  if (speed_.load() == 1) return;
  ApplySpeedLocked();
  std::lock_guard<std::mutex> lock(audioMutex_);
  ResetAudioLocked();
}

void EmulatorCore::SetVideoFilter(int mode) {
  if (mode < 0 || mode > 2) mode = 0;
  videoFilter_.store(mode, std::memory_order_release);
}

void EmulatorCore::SetInput(uint32_t mask) {
  input_.store(mask, std::memory_order_release);
}

bool EmulatorCore::Reset() {
  std::lock_guard<std::mutex> coreLock(coreMutex_);
  if (!core_) return false;
  input_.store(0, std::memory_order_release);
  core_->reset(core_);
  core_->setKeys(core_, 0);
  ApplySpeedLocked();
  std::lock_guard<std::mutex> audioLock(audioMutex_);
  ResetAudioLocked();
  return true;
}

void EmulatorCore::ResetAudioLocked() {
  audioRead_.store(0, std::memory_order_release);
  audioWrite_.store(0, std::memory_order_release);
}

void EmulatorCore::PushSampleLocked(int16_t left, int16_t right) {
  const size_t write = audioWrite_.load(std::memory_order_relaxed);
  const size_t next = (write + 2) % kAudioRingSamples;
  const size_t read = audioRead_.load(std::memory_order_acquire);
  if (next == read) {
    // Ring full: drop the oldest frame so the audio callback never stalls.
    audioRead_.store((read + 2) % kAudioRingSamples, std::memory_order_release);
    audioUnderruns_.fetch_add(1, std::memory_order_relaxed);
  }
  audioRing_[write] = left;
  audioRing_[(write + 1) % kAudioRingSamples] = right;
  audioWrite_.store(next, std::memory_order_release);
}

size_t EmulatorCore::ReadAudio(int16_t* out, size_t frames) {
  if (muted_.load(std::memory_order_acquire)) {
    std::memset(out, 0, frames * 2 * sizeof(int16_t));
    return frames;
  }
  std::unique_lock<std::mutex> lock(audioMutex_, std::try_to_lock);
  if (!lock.owns_lock()) {
    std::memset(out, 0, frames * 2 * sizeof(int16_t));
    audioUnderruns_.fetch_add(1, std::memory_order_relaxed);
    return 0;
  }
  size_t read = audioRead_.load(std::memory_order_relaxed);
  const size_t write = audioWrite_.load(std::memory_order_acquire);
  size_t produced = 0;
  while (produced < frames && read != write) {
    out[produced * 2] = audioRing_[read];
    out[produced * 2 + 1] = audioRing_[(read + 1) % kAudioRingSamples];
    read = (read + 2) % kAudioRingSamples;
    ++produced;
  }
  audioRead_.store(read, std::memory_order_release);
  if (produced < frames) {
    std::memset(out + produced * 2, 0, (frames - produced) * 2 * sizeof(int16_t));
    audioUnderruns_.fetch_add(1, std::memory_order_relaxed);
  }
  return produced;
}

void EmulatorCore::OnVideoFrame(const void* buffer, size_t stride) {
  if (!buffer) return;
  const auto* src = static_cast<const uint16_t*>(buffer);
  std::lock_guard<std::mutex> lock(frameMutex_);
  const size_t copyWidth = std::min<size_t>(width_, stride);
  for (unsigned y = 0; y < height_; ++y) {
    std::memcpy(frameBuffer_.data() + static_cast<size_t>(y) * kFrameStride,
                src + static_cast<size_t>(y) * stride, copyWidth * sizeof(uint16_t));
  }
  hasFrame_ = true;
  ++frameSequence_;
}

void EmulatorCore::OnAudioBuffer(mAudioBuffer* source) {
  if (!core_ || !source) return;
  const int speed = speed_.load();
  if (muted_.load() || (speed > 1 && (fastForwardVolume_ == 0 || (speed >= 4 && muteHighSpeed_)))) {
    mAudioBufferClear(source);
    return;
  }
  mAudioResamplerSetSource(&resampler_, source, core_->audioSampleRate(core_), true);
  mAudioResamplerProcess(&resampler_);
  const size_t available = mAudioBufferAvailable(&resampledAudio_);
  if (!available) return;
  static thread_local std::vector<int16_t> scratch;
  scratch.resize(available * 2);
  scratch.resize(mAudioBufferRead(&resampledAudio_, scratch.data(), available) * 2);
  if (scratch.empty()) return;
  const auto& samples = speed == 1 ? scratch : tempo_.Push(scratch.data(), scratch.size() / 2, speed);
  constexpr float kFadeFrames = kOutputSampleRate / 250;
  const float volume = speed == 1 ? 1.0f : fastForwardVolume_;
  std::lock_guard<std::mutex> lock(audioMutex_);
  for (size_t i = 0; i < samples.size(); i += 2) {
    const float gain = volume * (1.0f - fadeFrames_ / kFadeFrames);
    if (fadeFrames_) --fadeFrames_;
    PushSampleLocked(static_cast<int16_t>(samples[i] * gain),
                     static_cast<int16_t>(samples[i + 1] * gain));
  }
}

bool EmulatorCore::CopyLatestFrame(std::vector<uint16_t>* out, unsigned* width,
                                   unsigned* height, uint64_t* sequence) {
  std::lock_guard<std::mutex> lock(frameMutex_);
  if (!hasFrame_) return false;
  out->resize(static_cast<size_t>(width_) * height_);
  for (unsigned y = 0; y < height_; ++y) {
    std::memcpy(out->data() + static_cast<size_t>(y) * width_,
                frameBuffer_.data() + static_cast<size_t>(y) * kFrameStride,
                width_ * sizeof(uint16_t));
  }
  *width = width_;
  *height = height_;
  *sequence = frameSequence_;
  return true;
}

bool EmulatorCore::SnapshotBattery(std::vector<uint8_t>* out) {
  std::lock_guard<std::mutex> lock(coreMutex_);
  if (!core_ || !core_->savedataClone) return false;
  void* sram = nullptr;
  const size_t size = core_->savedataClone(core_, &sram);
  if (size == 0 || !sram) {
    if (sram) free(sram);
    return false;
  }
  out->assign(static_cast<uint8_t*>(sram), static_cast<uint8_t*>(sram) + size);
  free(sram);
  return true;
}

bool EmulatorCore::LoadBattery(const std::vector<uint8_t>& bytes) {
  std::lock_guard<std::mutex> lock(coreMutex_);
  if (!core_ || !core_->savedataRestore || bytes.empty()) return false;
  return core_->savedataRestore(core_, bytes.data(), bytes.size(), true);
}

StateResult EmulatorCore::CaptureState() {
  StateResult result;
  std::lock_guard<std::mutex> lock(coreMutex_);
  if (!core_) {
    result.error = "no_session";
    return result;
  }
  const size_t size = core_->stateSize(core_);
  if (size == 0) {
    result.error = "state_unsupported";
    return result;
  }
  result.payload.resize(size);
  if (!core_->saveState(core_, result.payload.data())) {
    result.payload.clear();
    result.error = "state_save_failed";
    return result;
  }
  result.ok = true;
  return result;
}

bool EmulatorCore::RestoreState(const std::vector<uint8_t>& payload, std::string* error) {
  std::lock_guard<std::mutex> lock(coreMutex_);
  if (!core_) {
    if (error) *error = "no_session";
    return false;
  }
  const size_t expected = core_->stateSize(core_);
  if (expected == 0 || payload.size() != expected) {
    if (error) *error = "state_size_mismatch";
    return false;
  }
  std::vector<uint8_t> rollback(expected);
  if (!core_->saveState(core_, rollback.data())) {
    if (error) *error = "state_save_failed";
    return false;
  }
  if (!core_->loadState(core_, payload.data())) {
    core_->loadState(core_, rollback.data());
    if (error) *error = "state_load_failed";
    return false;
  }
  ApplySpeedLocked();
  std::lock_guard<std::mutex> audioLock(audioMutex_);
  ResetAudioLocked();
  return true;
}

void EmulatorCore::RunLoop() {
  const int64_t frameNsBase = 1000000000LL * core_->frameCycles(core_) / core_->frequency(core_);
  auto clock = []() {
    return std::chrono::duration_cast<std::chrono::nanoseconds>(
               std::chrono::steady_clock::now().time_since_epoch())
        .count();
  };
  int64_t nextFrame = clock();
  int previousSpeed = speed_.load(std::memory_order_acquire);

  while (!stopRequested_.load(std::memory_order_acquire)) {
    const int speed = speed_.load(std::memory_order_acquire);
    if (speed != previousSpeed) {
      nextFrame = clock();
      previousSpeed = speed;
    }
    {
      std::lock_guard<std::mutex> lock(coreMutex_);
      if (!core_) break;
      core_->setKeys(core_, ToCoreKeys(input_.load(std::memory_order_acquire),
                                       platform_ == PLATFORM_GBA));
      // The core posts video and audio from inside runFrame via mAVStream.
      core_->runFrame(core_);
    }

    const int64_t now = clock();
    nextFrame += frameNsBase / speed;
    if (nextFrame > now) {
      std::this_thread::sleep_for(std::chrono::nanoseconds(nextFrame - now));
    } else if (now - nextFrame > 250000000LL) {
      nextFrame = now;  // fell too far behind; resync instead of catching up
    }
  }
}

}  // namespace gbastudio
