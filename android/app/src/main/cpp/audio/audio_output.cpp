// GBA Studio Android - Oboe audio output implementation.
#include "audio/audio_output.h"

#include <algorithm>
#include <cstring>

#include "core/gba_core.h"

namespace gbastudio {
namespace {
constexpr int kSampleRate = 48000;
constexpr int kChannelCount = 2;
}  // namespace

AudioOutput::AudioOutput(EmulatorCore* core) : core_(core) {}

AudioOutput::~AudioOutput() { Stop(); }

bool AudioOutput::OpenStream() {
  oboe::AudioStreamBuilder builder;
  builder.setDirection(oboe::Direction::Output)
      ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
      ->setSharingMode(oboe::SharingMode::Exclusive)
      ->setFormat(oboe::AudioFormat::I16)
      ->setChannelCount(kChannelCount)
      ->setSampleRate(kSampleRate)
      ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
      ->setDataCallback(this)
      ->setErrorCallback(this);

  std::shared_ptr<oboe::AudioStream> stream;
  oboe::Result result = builder.openStream(stream);
  if (result != oboe::Result::OK) {
    builder.setSharingMode(oboe::SharingMode::Shared)
        ->setPerformanceMode(oboe::PerformanceMode::None);
    result = builder.openStream(stream);
    if (result != oboe::Result::OK) return false;
  }
  stream_ = stream;
  return true;
}

void AudioOutput::CloseStream() {
  if (!stream_) return;
  stream_->stop();
  stream_->close();
  stream_.reset();
}

bool AudioOutput::Start() {
  std::lock_guard<std::mutex> lock(mutex_);
  if (running_.load(std::memory_order_acquire)) return true;
  if (!OpenStream()) return false;
  if (stream_->requestStart() != oboe::Result::OK) {
    CloseStream();
    return false;
  }
  running_.store(true, std::memory_order_release);
  return true;
}

void AudioOutput::Stop() {
  std::lock_guard<std::mutex> lock(mutex_);
  running_.store(false, std::memory_order_release);
  CloseStream();
}

void AudioOutput::Pause() {
  std::lock_guard<std::mutex> lock(mutex_);
  if (stream_ && running_.load(std::memory_order_acquire)) {
    stream_->requestPause();
  }
}

void AudioOutput::Resume() {
  std::lock_guard<std::mutex> lock(mutex_);
  if (stream_ && running_.load(std::memory_order_acquire)) {
    stream_->requestStart();
  }
}

void AudioOutput::SetEnabled(bool enabled) {
  enabled_.store(enabled, std::memory_order_release);
}

oboe::DataCallbackResult AudioOutput::onAudioReady(oboe::AudioStream*, void* audioData,
                                                   int32_t numFrames) {
  auto* out = static_cast<int16_t*>(audioData);
  if (!enabled_.load(std::memory_order_acquire) || !core_) {
    std::memset(out, 0, static_cast<size_t>(numFrames) * kChannelCount * sizeof(int16_t));
    return oboe::DataCallbackResult::Continue;
  }
  // ReadAudio never blocks on file IO or allocation: it only moves samples
  // out of the lock-protected ring the emulation thread fills.
  core_->ReadAudio(out, static_cast<size_t>(numFrames));
  return oboe::DataCallbackResult::Continue;
}

void AudioOutput::onErrorAfterClose(oboe::AudioStream*, oboe::Result) {
  // Reopening is deferred to the control thread so the audio callback never
  // performs a stream rebuild.
  needsRestart_.store(true, std::memory_order_release);
}

}  // namespace gbastudio
