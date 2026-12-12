#include <assert.h>
#include <unistd.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <EGL/egl.h>

static unsigned frame_budget, delivered, reads, pauses, display_attempts, swaps;
static bool replace_session, retire_session, retire_after_init;
static int fixture_usleep(useconds_t);
#define usleep fixture_usleep
#define main production_mirror_main
#include "../mirror/src/main.cpp"
#undef main
#undef usleep

static int fixture_usleep(useconds_t) {
    if (++pauses >= 250) g_stop = 1;
    return 0;
}

Private111DirectSource::Private111DirectSource(bool) {
    generation_ = 9; writer_pid_ = 42; stream_cookie_ = 17;
    h264_ready_ = decoded_ready_ = true;
    last_h264_packets_ = 10; last_h264_bytes_ = 1024;
    last_sequence_ = last_frame_count_ = 0;
}
Private111DirectSource::~Private111DirectSource() {}
bool Private111DirectSource::init() { return true; }
bool Private111DirectSource::current_session_active() { return !retire_session || delivered < 2; }
bool Private111DirectSource::current_frame_valid() {
    return delivered != 0 && current_session_active();
}
void Private111DirectSource::shutdown() {}
bool Private111DirectSource::read_frame(VideoFrame *frame) {
    ++reads;
    if (delivered >= frame_budget) return false;
    static unsigned char pixels[12] = {16,16,16,16,16,16,16,16,128,128,128,128};
    frame->data = pixels; frame->width = 4; frame->height = 2;
    frame->stride = 4; frame->format = PIXEL_FORMAT_NV12;
    if (replace_session && delivered == 1) {
        ++generation_; ++writer_pid_; ++stream_cookie_;
    }
    ++delivered; ++last_sequence_; ++last_frame_count_;
    return true;
}

Mhi2qBackend::Mhi2qBackend() : ready_(false) {}
Mhi2qBackend::~Mhi2qBackend() {}
bool Mhi2qBackend::init(const Mhi2qBackendConfig &) {
    ++display_attempts;
    if (retire_after_init) { retire_session = true; ready_ = true; return true; }
    return false; // The fixture stops at QNX window creation.
}
bool Mhi2qBackend::swap() { ++swaps; return false; }
bool Mhi2qBackend::sample_window_state(Mhi2qWindowState *) const { return false; }
void Mhi2qBackend::shutdown() {}

int main(int argc, char **argv) {
    assert(argc == 4);
    frame_budget = (unsigned)atoi(argv[1]);
    replace_session = atoi(argv[2]) != 0;
    retire_session = atoi(argv[3]) == 1;
    retire_after_init = atoi(argv[3]) == 2;
    EGLDisplay egl = EGL_NO_DISPLAY;
    EGLSurface surface = EGL_NO_SURFACE;
    EGLContext context = EGL_NO_CONTEXT;
    if (retire_after_init) {
        egl = eglGetDisplay(EGL_DEFAULT_DISPLAY);assert(eglInitialize(egl,NULL,NULL));
        const EGLint attributes[]={EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,
            EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_NONE};
        const EGLint size[]={EGL_WIDTH,1440,EGL_HEIGHT,455,EGL_NONE};
        const EGLint version[]={EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE};
        EGLConfig config;EGLint count;
        assert(eglChooseConfig(egl,attributes,&config,1,&count) && count==1);
        surface=eglCreatePbufferSurface(egl,config,size);
        context=eglCreateContext(egl,config,EGL_NO_CONTEXT,version);
        assert(eglMakeCurrent(egl,surface,surface,context));
    }
    assert(setenv("ALT111_RECOVER_CURRENT_SESSION", "1", 1) == 0);
    assert(setenv("ALT111_MIRROR_READY_FILE", "startup-ready.fixture", 1) == 0);
    assert(setenv("ALT111_MIRROR_BASE_READY_FILE", "startup-base.fixture", 1) == 0);
    assert(setenv("ALT111_DISPLAYABLE_STATE_FILE", "startup-state.fixture", 1) == 0);
    assert(setenv("ALT111_MIRROR_HOOK_LOG", "startup-hook.fixture", 1) == 0);
    assert(setenv("ALT111_MIRROR_GATE_TOKEN_FILE", "startup-gate.fixture", 1) == 0);
    char name[] = "mirror-startup-test";
    char *args[] = {name, NULL};
    int result = production_mirror_main(1, args);
    bool expected = atoi(argv[3]) != 1 && frame_budget >= (replace_session ? 3u : 2u);
    assert(display_attempts == (expected ? 1u : 0u));
    assert(result == (expected ? (retire_after_init ? 2 : 3) : 0));
    assert(!swaps);
    if (retire_after_init) {
        assert(access("startup-ready.fixture",F_OK)!=0);
        eglMakeCurrent(egl,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
        eglDestroyContext(egl,context);eglDestroySurface(egl,surface);eglTerminate(egl);
    }
    printf("NATIVE_STARTUP=PASS frames=%u replace=%d retire=%d display_attempts=%u\n",
           frame_budget, (int)replace_session, atoi(argv[3]), display_attempts);
}
