#include <EGL/egl.h>
#include "../Toolbox/carplay_alt_screen/rgi_renderer/src/gl_compat.h"
#undef PLATFORM_QNX
#define main renderer_application_main
#include "../Toolbox/carplay_alt_screen/rgi_renderer/src/main.c"
#undef main
#include <assert.h>
#include <sys/socket.h>
#include <netinet/in.h>

static EGLDisplay display;
static EGLSurface surface;
static EGLContext context;
static int listener, peer = -1, demand, injected, stopped;

void __real_glGetProgramiv(GLuint program, GLenum name, GLint *value);
void __wrap_glGetProgramiv(GLuint program, GLenum name, GLint *value) {
    __real_glGetProgramiv(program, name, value);
    if (name == GL_LINK_STATUS && *value && !injected
        && glGetUniformLocation(program, "u_light_key_color") >= 0) {
        injected = 1;
        *value = GL_FALSE;
    }
}

int platform_init(int width, int height) {
    display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    assert(eglInitialize(display, NULL, NULL));
    EGLint attrs[] = {EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,
        EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_DEPTH_SIZE,16,EGL_NONE};
    EGLConfig config;
    EGLint count;
    assert(eglChooseConfig(display,attrs,&config,1,&count) && count);
    EGLint size[] = {EGL_WIDTH,width,EGL_HEIGHT,height,EGL_NONE};
    EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE};
    surface = eglCreatePbufferSurface(display,config,size);
    context = eglCreateContext(display,config,EGL_NO_CONTEXT,version);
    assert(eglMakeCurrent(display,surface,surface,context));
    return 0;
}
int platform_swap(void) { return eglSwapBuffers(display,surface); }
void platform_poll(void) {
    if (peer >= 0) return;
    peer = accept(listener,NULL,NULL);
    assert(peer >= 0);
    if (demand) {
        cr_cmd_t command = {CMD_MANEUVER,0,{0}};
        command.payload[0] = ICON_TURN;
        command.payload[1] = 1;
        command.payload[3] = 90;
        assert(send(peer,&command,sizeof(command),0) == sizeof(command));
    }
}
int platform_should_close(void) { return 0; }
void platform_shutdown(void) {
    stopped = 1;
    eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
    eglDestroyContext(display,context);
    eglDestroySurface(display,surface);
    eglTerminate(display);
}
void platform_get_framebuffer_size(int *w, int *h) { *w=328; *h=181; }
void platform_get_routing_ids(int *d, int *c, int *w) { *d=0; *c=80; *w=98; }
void platform_ensure_focus(void) {}
void platform_check_and_recover_window(void) {}
void platform_release_displayable(void) {}
int platform_key_tap(int key) { (void)key; return 0; }

int main(int argc, char **argv) {
    assert(argc == 2);
    demand = !strcmp(argv[1],"demand");
    alarm(10);
    listener = socket(AF_INET,SOCK_STREAM,0);
    assert(listener >= 0);
    struct sockaddr_in addr;
    memset(&addr,0,sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    assert(bind(listener,(struct sockaddr *)&addr,sizeof(addr)) == 0);
    socklen_t size = sizeof(addr);
    assert(getsockname(listener,(struct sockaddr *)&addr,&size) == 0);
    assert(listen(listener,1) == 0);
    char port[32];
    snprintf(port,sizeof(port),"--port=%d",ntohs(addr.sin_port));
    char *args[] = {"renderer_startup_failure",port,NULL};
    int result = renderer_application_main(2,args);
    assert(injected && stopped && result == 1 && peer >= 0);
    cr_cmd_t event;
    int ready = 0;
    ssize_t bytes;
    while ((bytes=recv(peer,&event,sizeof(event),MSG_WAITALL)) > 0) {
        assert(bytes == sizeof(event) && event.cmd != EVT_FRAME_READY);
        if (event.cmd == EVT_READY) ready++;
    }
    assert(bytes == 0 && ready == 1);
    close(peer);close(listener);
    puts("renderer startup: mandatory shader failure exits, closes transport, and never announces a frame PASS");
    return 0;
}
