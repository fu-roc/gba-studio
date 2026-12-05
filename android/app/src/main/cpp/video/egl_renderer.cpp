// GBA Studio Android - OpenGL ES 2.0 renderer implementation.
#include "video/egl_renderer.h"

#include <android/native_window.h>
#include <EGL/egl.h>
#include <GLES2/gl2.h>

#include <chrono>
#include <cstring>
#include <memory>
#include <vector>

#include "core/gba_core.h"

namespace gbastudio {
namespace {

const char* kVertexShader = R"GLSL(
attribute vec2 aPosition;
attribute vec2 aTexCoord;
varying vec2 vTexCoord;
void main() {
  gl_Position = vec4(aPosition, 0.0, 1.0);
  vTexCoord = aTexCoord;
}
)GLSL";

const char* kFragmentShader = R"GLSL(
precision mediump float;
varying vec2 vTexCoord;
uniform sampler2D uTexture;
void main() {
  gl_FragColor = texture2D(uTexture, vTexCoord);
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
  if (!linked) return false;

  glGenTextures(1, &texture_);
  glBindTexture(GL_TEXTURE_2D, texture_);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
  glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

  glGenBuffers(1, &vertexBuffer_);
  // Matches the Compose stage colour (StageDeck #0A0C12) so the letterbox
        // band disappears into the page instead of showing as a lighter slab.
        glClearColor(0.039f, 0.047f, 0.071f, 1.0f);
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
  if (!eglSurface_) return;
  auto display = static_cast<EGLDisplay>(display_);
  auto surface = static_cast<EGLSurface>(eglSurface_);
  EGLint vw = 0;
  EGLint vh = 0;
  eglQuerySurface(display, surface, EGL_WIDTH, &vw);
  eglQuerySurface(display, surface, EGL_HEIGHT, &vh);
  if (vw <= 0 || vh <= 0) return;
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

  glViewport(0, 0, vw, vh);
  glClear(GL_COLOR_BUFFER_BIT);
  glUseProgram(program_);

  glBindTexture(GL_TEXTURE_2D, texture_);
  if (static_cast<int>(width) != textureWidth_ || static_cast<int>(height) != textureHeight_) {
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB, static_cast<GLsizei>(width),
                 static_cast<GLsizei>(height), 0, GL_RGB, GL_UNSIGNED_SHORT_5_6_5, pixels);
    textureWidth_ = static_cast<int>(width);
    textureHeight_ = static_cast<int>(height);
  } else {
    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, static_cast<GLsizei>(width),
                    static_cast<GLsizei>(height), GL_RGB, GL_UNSIGNED_SHORT_5_6_5, pixels);
  }

  glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer_);
  glBufferData(GL_ARRAY_BUFFER, sizeof(vertices), vertices, GL_DYNAMIC_DRAW);
  GLint position = glGetAttribLocation(program_, "aPosition");
  GLint texCoord = glGetAttribLocation(program_, "aTexCoord");
  glEnableVertexAttribArray(static_cast<GLuint>(position));
  glVertexAttribPointer(static_cast<GLuint>(position), 2, GL_FLOAT, GL_FALSE,
                        4 * sizeof(float), nullptr);
  glEnableVertexAttribArray(static_cast<GLuint>(texCoord));
  glVertexAttribPointer(static_cast<GLuint>(texCoord), 2, GL_FLOAT, GL_FALSE,
                        4 * sizeof(float), reinterpret_cast<void*>(2 * sizeof(float)));
  glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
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
