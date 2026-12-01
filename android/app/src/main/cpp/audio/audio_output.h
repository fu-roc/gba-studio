// GBA Studio Android - Oboe output stream pulling PCM from the emulation core.
#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>

#include <oboe/Oboe.h>

namespace gbastudio {

class EmulatorCore;

class AudioOutput : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
 public:
  explicit AudioOutput(EmulatorCore* core);
  ~AudioOutput() override;

  bool Start();
  void Stop();
  void Pause();
  void Resume();
  void SetEnabled(bool enabled);

  oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                        int32_t numFrames) override;
  void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

 private:
  bool OpenStream();
  void CloseStream();

  EmulatorCore* core_;
  std::shared_ptr<oboe::AudioStream> stream_;
  std::mutex mutex_;
  std::atomic<bool> running_{false};
  std::atomic<bool> enabled_{true};
  std::atomic<bool> needsRestart_{false};
};

}  // namespace gbastudio
