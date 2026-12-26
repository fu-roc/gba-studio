// GBA Studio Android - OpenGL ES 2.0 renderer implementation.
#include "video/egl_renderer.h"

#include <android/native_window.h>
#include <EGL/egl.h>
#include <GLES2/gl2.h>

#include <algorithm>
#include <chrono>
#include <cstring>
#include <memory>
#include <vector>

#include "core/gba_core.h"

namespace gbastudio {
namespace {

const char* kVertexShader = R"GLSL(attribute vec2 aPosition;
attribute vec2 aTexCoord;
varying vec2 vTexCoord;
void main() {
  gl_Position = vec4(aPosition, 0.0, 1.0);
  vTexCoord = aTexCoord;
}
)GLSL";

const char* kFragmentShader = R"GLSL(#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vTexCoord;
uniform sampler2D uTexture;
uniform int uFilterMode;
uniform vec2 uTexSize;
uniform vec2 uOutputSize;
void main() {
  vec4 color = texture2D(uTexture, vTexCoord);
  if (uFilterMode == 1) {
    vec2 pixelScale = uOutputSize / max(uTexSize, vec2(1.0));
    float minScale = min(pixelScale.x, pixelScale.y);
    float visibility = smoothstep(1.8, 3.2, minScale);
    if (visibility > 0.001) {
      vec2 subpixel = fract(vTexCoord * uTexSize);
      vec2 edgePx = min(subpixel, vec2(1.0) - subpixel) * pixelScale;
      float halfLinePx = clamp(minScale * 0.085, 0.32, 0.95);
      vec2 line = vec2(1.0) - smoothstep(halfLinePx * 0.45, halfLinePx * 1.35, edgePx);
      float grid = max(line.x, line.y);
      color.rgb *= 1.0 - grid * (0.20 * visibility);
    }
  }
  gl_FragColor = color;
}
)GLSL";

GLuint CompileShader(GLenum type, const char* source) {
  GLuint shader = glCreateShader(type);
  glShaderSource(shader, 1, &source, nullptr);
  glCompileShader(shader);
  GLint ok = GL_FALSE;
  glGetShaderiv(shader, GL_COMPILE_STATUS, &ok);
  if (!ok) {
    glDeleteShader(shader);
    return 0;
  }
  return shader;
}

}  // namespace

EglRenderer::EglRenderer(EmulatorCore* core) : core_(core) {
  frameScratch_.assign(240 * 160, 0);
}

EglRenderer::~EglRenderer() { Stop(); }

void EglRenderer::Attach(ANativeWindow* window, int generation) {
  std::lock_guard<std::mutex> lock(surfaceMutex_);
  if (generation <= surfaceGeneration_.load(std::memory_order_acquire)) {
    if (window) ANativeWindow_release(window);
    return;
  }
  if (pendingWindow_ && pendingWindow_ != window) ANativeWindow_release(pendingWindow_);
  pendingWindow_ = window;
  pendingGeneration_ = generation;
  surfaceDirty_ = true;
  surfaceGeneration_.store(generation, std::memory_order_release);
}

void EglRenderer::Detach(int generation) {
  std::lock_guard<std::mutex> lock(surfaceMutex_);
  if (generation != surfaceGeneration_.load(std::memory_order_acquire)) return;
  if (pendingWindow_) {
    ANativeWindow_release(pendingWindow_);
    pendingWindow_ = nullptr;
  }
  pendingGeneration_ = 0;
  surfaceDirty_ = true;
  surfaceGeneration_.store(0, std::memory_order_release);
}

void EglRenderer::Start() {
  if (running_.exchange(true, std::memory_order_acq_rel)) return;
  thread_ = std::thread(&EglRenderer::ThreadMain, this);
}

void EglRenderer::Stop() {
  if (!running_.exchange(false, std::memory_order_acq_rel)) {
    if (thread_.joinable()) thread_.join();
    return;
  }
  if (thread_.joinable()) thread_.join();
  std::lock_guard<std::mutex> lock(surfaceMutex_);
  if (pendingWindow_) {
    ANativeWindow_release(pendingWindow_);
    pendingWindow_ = nullptr;
  }
}

void EglRenderer::SetVideoFilter(int mode) {
  if (mode < VIDEO_FILTER_PIXELATED || mode > VIDEO_FILTER_SMOOTH) {
    mode = VIDEO_FILTER_PIXELATED;
  }
  const int previous = videoFilter_.exchange(mode, std::memory_order_acq_rel);
  if (previous != mode) {
    filterDirty_.store(true, std::memory_order_release);
  }
}

bool EglRenderer::InitGl() {
  GLuint vs = CompileShader(GL_VERTEX_SHADER, kVertexShader);
  GLuint fs = CompileShader(GL_FRAGMENT_SHADER, kFragmentShader);
  if (!vs || !fs) return false;
  program_ = glCreateProgram();
  glAttachShader(program_, vs);
  glAttachShader(program_, fs);
  glLinkProgram(program_);
  GLint linked = GL_FALSE;
  glGetProgramiv(program_, GL_LINK_STATUS, &linked);
  glDeleteShader(vs);
  glDeleteShader(fs);
  if (!linked) {
    glDeleteProgram(program_);
    program_ = 0;
    return false;
  }

  aPositionLoc_ = glGetAttribLocation(program_, "aPosition");
  aTexCoordLoc_ = glGetAttribLocation(program_, "aTexCoord");
  uTextureLoc_ = glGetUniformLocation(program_, "uTexture");
  uFilterModeLoc_ = glGetUniformLocation(program_, "uFilterMode");
  uTexSizeLoc_ = glGetUniformLocation(program_, "uTexSize");
  uOutputSizeLoc_ = glGetUniformLocation(program_, "uOutputSize");

  glGenTextures(1, &texture_);
  glBindTexture(GL_TEXTURE_2D, texture_);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

  glGenBuffers(1, &vertexBuffer_);
  // Matches the Compose stage colour (StageBlack #070A08) so the letterbox
  // band disappears into the bezel instead of showing as a lighter slab.
  glClearColor(0.0275f, 0.0392f, 0.0314f, 1.0f);
  return true;
}

bool EglRenderer::CreateEglSurface(ANativeWindow* window) {
  auto display = static_cast<EGLDisplay>(display_);
  EGLint attributes[] = {EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT, EGL_SURFACE_TYPE,
                         EGL_WINDOW_BIT, EGL_RED_SIZE, 5, EGL_GREEN_SIZE, 6, EGL_BLUE_SIZE,
                         5, EGL_NONE};
  EGLConfig config = nullptr;
  EGLint count = 0;
  if (!eglChooseConfig(display, attributes, &config, 1, &count) || count == 0) return false;
  config_ = config;

  EGLint surfaceAttributes[] = {EGL_NONE};
  EGLSurface surface = eglCreateWindowSurface(display, config, window, surfaceAttributes);
  if (surface == EGL_NO_SURFACE) return false;

  EGLint contextAttributes[] = {EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE};
  if (!context_) {
    context_ = eglCreateContext(display, config, EGL_NO_CONTEXT, contextAttributes);
    if (context_ == EGL_NO_CONTEXT) {
      eglDestroySurface(display, surface);
      return false;
    }
  }
  if (!eglMakeCurrent(display, surface, surface, static_cast<EGLContext>(context_))) {
    eglDestroySurface(display, surface);
    return false;
  }
  eglSurface_ = surface;
  if (!program_) InitGl();
  EGLint width = 0;
  EGLint height = 0;
  eglQuerySurface(display, surface, EGL_WIDTH, &width);
  eglQuerySurface(display, surface, EGL_HEIGHT, &height);
  viewWidth_ = static_cast<unsigned>(width);
  viewHeight_ = static_cast<unsigned>(height);
  return true;
}

void EglRenderer::DestroyEglSurface() {
  auto display = static_cast<EGLDisplay>(display_);
  if (eglSurface_ != EGL_NO_SURFACE && display != EGL_NO_DISPLAY) {
    eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    eglDestroySurface(display, static_cast<EGLSurface>(eglSurface_));
  }
  eglSurface_ = nullptr;
}

void EglRenderer::DrawFrame(const uint16_t* pixels, unsigned width, unsigned height) {
  if (!eglSurface_ || !program_) return;
  auto display = static_cast<EGLDisplay>(display_);
  auto surface = static_cast<EGLSurface>(eglSurface_);
  EGLint vw = 0;
  EGLint vh = 0;
  eglQuerySurface(display, surface, EGL_WIDTH, &vw);
  eglQuerySurface(display, surface, EGL_HEIGHT, &vh);
  if (vw <= 0 || vh <= 0 || width == 0 || height == 0) return;
  viewWidth_ = static_cast<unsigned>(vw);
  viewHeight_ = static_cast<unsigned>(vh);

  // Aspect-fit letterboxing keeps the console aspect ratio intact.
  const float viewAspect = static_cast<float>(vw) / static_cast<float>(vh);
  const float gameAspect = static_cast<float>(width) / static_cast<float>(height);
  float sx = 1.0f;
  float sy = 1.0f;
  if (gameAspect > viewAspect) {
    sy = viewAspect / gameAspect;
  } else {
    sx = gameAspect / viewAspect;
  }

  const float vertices[] = {
      -sx, -sy, 0.0f, 1.0f,
       sx, -sy, 1.0f, 1.0f,
      -sx,  sy, 0.0f, 0.0f,
       sx,  sy, 1.0f, 0.0f,
  };

  const int filterMode = videoFilter_.load(std::memory_order_acquire);
  const GLint glFilter = filterMode == VIDEO_FILTER_SMOOTH ? GL_LINEAR : GL_NEAREST;

  glViewport(0, 0, vw, vh);
  glClear(GL_COLOR_BUFFER_BIT);
  glUseProgram(program_);

  glActiveTexture(GL_TEXTURE0);
  glBindTexture(GL_TEXTURE_2D, texture_);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, glFilter);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, glFilter);
  if (static_cast<int>(width) != textureWidth_ || static_cast<int>(height) != textureHeight_) {
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB, static_cast<GLsizei>(width),
                 static_cast<GLsizei>(height), 0, GL_RGB, GL_UNSIGNED_SHORT_5_6_5, pixels);
    textureWidth_ = static_cast<int>(width);
    textureHeight_ = static_cast<int>(height);
  } else {
    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, static_cast<GLsizei>(width),
                    static_cast<GLsizei>(height), GL_RGB, GL_UNSIGNED_SHORT_5_6_5, pixels);
  }

  if (uTextureLoc_ >= 0) glUniform1i(uTextureLoc_, 0);
  if (uFilterModeLoc_ >= 0) glUniform1i(uFilterModeLoc_, filterMode);
  if (uTexSizeLoc_ >= 0) {
    glUniform2f(uTexSizeLoc_, static_cast<float>(width), static_cast<float>(height));
  }
  if (uOutputSizeLoc_ >= 0) {
    glUniform2f(uOutputSizeLoc_, sx * static_cast<float>(vw), sy * static_cast<float>(vh));
  }

  glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer_);
  glBufferData(GL_ARRAY_BUFFER, sizeof(vertices), vertices, GL_DYNAMIC_DRAW);
  if (aPositionLoc_ >= 0 && aTexCoordLoc_ >= 0) {
    glEnableVertexAttribArray(static_cast<GLuint>(aPositionLoc_));
    glVertexAttribPointer(static_cast<GLuint>(aPositionLoc_), 2, GL_FLOAT, GL_FALSE,
                          4 * sizeof(float), nullptr);
    glEnableVertexAttribArray(static_cast<GLuint>(aTexCoordLoc_));
    glVertexAttribPointer(static_cast<GLuint>(aTexCoordLoc_), 2, GL_FLOAT, GL_FALSE,
                          4 * sizeof(float), reinterpret_cast<void*>(2 * sizeof(float)));
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
  }
  eglSwapBuffers(display, surface);
}

void EglRenderer::ThreadMain() {
  display_ = eglGetDisplay(EGL_DEFAULT_DISPLAY);
  auto display = static_cast<EGLDisplay>(display_);
  if (display == EGL_NO_DISPLAY || !eglInitialize(display, nullptr, nullptr)) {
    running_.store(false, std::memory_order_release);
    return;
  }
  eglBindAPI(EGL_OPENGL_ES_API);

  std::unique_ptr<ANativeWindow, decltype(&ANativeWindow_release)> window(nullptr, ANativeWindow_release);
  int windowWidth = 0;
  int windowHeight = 0;
  int redrawsRemaining = 0;
  while (running_.load(std::memory_order_acquire)) {
    {
      std::lock_guard<std::mutex> lock(surfaceMutex_);
      if (surfaceDirty_) {
        surfaceDirty_ = false;
        DestroyEglSurface();
        window.reset(pendingWindow_);
        pendingWindow_ = nullptr;
        if (window) {
          if (!CreateEglSurface(window.get())) DestroyEglSurface();
        }
        windowWidth = 0;
        windowHeight = 0;
        redrawsRemaining = 0;
      }
    }

    if (!eglSurface_) {
      std::this_thread::sleep_for(std::chrono::milliseconds(8));
      continue;
    }
    const int currentWidth = ANativeWindow_getWidth(window.get());
    const int currentHeight = ANativeWindow_getHeight(window.get());
    if (currentWidth != windowWidth || currentHeight != windowHeight) {
      windowWidth = currentWidth;
      windowHeight = currentHeight;
      // The first swap can acquire the resized EGL buffer. The next draw
      // paints that buffer even when the game's frame counter is paused.
      redrawsRemaining = 2;
    }
    if (filterDirty_.exchange(false, std::memory_order_acq_rel)) {
      redrawsRemaining = std::max(redrawsRemaining, 2);
    }

    unsigned width = 0;
    unsigned height = 0;
    uint64_t sequence = 0;
    if (core_ && core_->CopyLatestFrame(&frameScratch_, &width, &height, &sequence)) {
      if (sequence != lastSequence_ || redrawsRemaining > 0) {
        if (redrawsRemaining > 0) --redrawsRemaining;
        lastSequence_ = sequence;
        DrawFrame(frameScratch_.data(), width, height);
      } else {
        std::this_thread::sleep_for(std::chrono::milliseconds(4));
      }
    } else {
      std::this_thread::sleep_for(std::chrono::milliseconds(4));
    }
  }

  DestroyEglSurface();
  if (context_) {
    eglDestroyContext(display, static_cast<EGLContext>(context_));
    context_ = nullptr;
  }
  eglTerminate(display);
  display_ = nullptr;
}

}  // namespace gbastudio
