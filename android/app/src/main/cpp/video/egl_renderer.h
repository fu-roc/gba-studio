// GBA Studio Android - OpenGL ES 2.0 renderer for the emulator framebuffer.
// A dedicated render thread owns the EGL context; the Surface may be attached
// and detached at any time (rotation, backgrounding) without touching the core.
#pragma once

#include <atomic>
#include <cstdint>
#include <mutex>
#include <thread>
#include <vector>

struct ANativeWindow;
typedef int GLint;
typedef unsigned int GLuint;

namespace gbastudio {

enum VideoFilterMode : int {
  VIDEO_FILTER_PIXELATED = 0,
  VIDEO_FILTER_LCD_GRID = 1,
  VIDEO_FILTER_SMOOTH = 2,
};

class EmulatorCore;

class EglRenderer {
 public:
  explicit EglRenderer(EmulatorCore* core);
  ~EglRenderer();

  EglRenderer(const EglRenderer&) = delete;
  EglRenderer& operator=(const EglRenderer&) = delete;

  // Attaches a new window. Old generations are ignored once superseded.
  void Attach(ANativeWindow* window, int generation);
  void Detach(int generation);

  void Start();
  void Stop();

  void SetVideoFilter(int mode);
  int videoFilter() const { return videoFilter_.load(std::memory_order_acquire); }

  bool hasSurface() const { return surfaceGeneration_.load(std::memory_order_acquire) != 0; }

 private:
  void ThreadMain();
  bool CreateEglSurface(ANativeWindow* window);
  void DestroyEglSurface();
  bool InitGl();
  void DrawFrame(const uint16_t* pixels, unsigned width, unsigned height);

  EmulatorCore* core_;
  std::thread thread_;
  std::atomic<bool> running_{false};
  std::atomic<int> surfaceGeneration_{0};
  std::atomic<int> videoFilter_{VIDEO_FILTER_PIXELATED};
  std::atomic<bool> filterDirty_{false};

  std::mutex surfaceMutex_;
  ANativeWindow* pendingWindow_ = nullptr;
  int pendingGeneration_ = 0;
  bool surfaceDirty_ = false;

  void* display_ = nullptr;
  void* context_ = nullptr;
  void* eglSurface_ = nullptr;
  void* config_ = nullptr;

  GLuint program_ = 0;
  GLuint texture_ = 0;
  GLuint vertexBuffer_ = 0;
  GLint aPositionLoc_ = -1;
  GLint aTexCoordLoc_ = -1;
  GLint uTextureLoc_ = -1;
  GLint uFilterModeLoc_ = -1;
  GLint uTexSizeLoc_ = -1;
  GLint uOutputSizeLoc_ = -1;
  int textureWidth_ = 0;
  int textureHeight_ = 0;
  unsigned viewWidth_ = 0;
  unsigned viewHeight_ = 0;

  std::vector<uint16_t> frameScratch_;
  uint64_t lastSequence_ = 0;
};

}  // namespace gbastudio
