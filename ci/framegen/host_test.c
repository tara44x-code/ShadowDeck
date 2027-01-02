/* The app's bridge to the engine, on a real Android, with the same kinds of buffers as the app:
 *   host_test LIBRARY DLL [other.dll ...]
 * A "game" shows red and blue in turn, with a green corner that never moves. */
/* The emulator keeps a picture twice, once for OpenGL and once for Vulkan, and does not bring the second up to date by
 * itself. Real devices have one memory for both. So here a picture is carried over by the processor, which needs these flags. */
#define FRAME_GENERATOR_TEST (AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN | AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN)
#include "../../app/src/main/cpp/winlator/src/frame_generator.c"
#include <time.h>

#define W 640
#define H 400
#define HAL_PIXEL_FORMAT_BGRA_8888 5
#define CHECK(condition, ...) do { if (!(condition)) { printf("FAILED: " __VA_ARGS__); printf("\n"); exit(1); } } while (0)

static EGLDisplay display;
static EGLContext game, screen;

static double now(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1e3 + t.tv_nsec / 1e6; }
static EGLSurface surfaces[2];
/* The emulator needs a surface for every context, a real device does not. */
static void use(EGLContext context) { EGLSurface s = surfaces[context == game]; CHECK(eglMakeCurrent(display, s, s, context), "no context: %x", eglGetError()); }

/* As in gpu_image.c. */
static GLuint picture(int format, AHardwareBuffer** buffer) {
    AHardwareBuffer_Desc desc = {.width = W, .height = H, .layers = 1, .format = format, .usage = AHARDWAREBUFFER_USAGE_GPU_COLOR_OUTPUT};
    CHECK(AHardwareBuffer_allocate(&desc, buffer) == 0, "no buffer of format %d", format);
    const EGLint attributes[] = {EGL_IMAGE_PRESERVED_KHR, EGL_TRUE, EGL_NONE};
    EGLImageKHR image = eglCreateImageKHR(display, EGL_NO_CONTEXT, EGL_NATIVE_BUFFER_ANDROID, eglGetNativeClientBufferANDROID(*buffer), attributes);
    CHECK(image, "no image of format %d", format);
    GLuint texture; glGenTextures(1, &texture); glBindTexture(GL_TEXTURE_2D, texture); glEGLImageTargetTexture2DOES(GL_TEXTURE_2D, image); glBindTexture(GL_TEXTURE_2D, 0);
    return texture;
}
static GLuint attach(GLuint texture) {
    GLuint framebuffer; glGenFramebuffers(1, &framebuffer); glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
    CHECK(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE, "cannot draw into the picture");
    return framebuffer;
}
static void draw(GLuint texture, int number) {
    GLuint framebuffer = attach(texture);
    glDisable(GL_SCISSOR_TEST); glClearColor(number % 2 ? 0 : 1, 0, number % 2 ? 1 : 0, 1); glClear(GL_COLOR_BUFFER_BIT);
    glEnable(GL_SCISSOR_TEST); glScissor(0, 0, W / 4, H / 4); glClearColor(0, 1, 0, 1); glClear(GL_COLOR_BUFFER_BIT); glDisable(GL_SCISSOR_TEST);
    glDeleteFramebuffers(1, &framebuffer);
}
static int seen(GLuint texture, int x, int y) {
    GLuint framebuffer = attach(texture); unsigned char p[4]; glReadPixels(x, y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, p); glDeleteFramebuffers(1, &framebuffer);
    return p[0] << 16 | p[1] << 8 | p[2];
}
static void carry(AHardwareBuffer* buffer) {
    void* data; static unsigned char copy[4096 * H];
    AHardwareBuffer_Desc desc; AHardwareBuffer_describe(buffer, &desc); size_t size = desc.stride * 4 * H;
    CHECK(AHardwareBuffer_lock(buffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, NULL, &data) == 0, "cannot read"); memcpy(copy, data, size); AHardwareBuffer_unlock(buffer, NULL);
    CHECK(AHardwareBuffer_lock(buffer, AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN, -1, NULL, &data) == 0, "cannot write"); memcpy(data, copy, size); AHardwareBuffer_unlock(buffer, NULL);
}
static int near(int a, int b) { for (int i = 0; i < 24; i += 8) if (abs((a >> i & 255) - (b >> i & 255)) > 6) return 0; return 1; }

int main(int argc, char** argv) {
    setvbuf(stdout, NULL, _IONBF, 0);
    display = eglGetDisplay(EGL_DEFAULT_DISPLAY); eglInitialize(display, NULL, NULL);
    EGLConfig config; EGLint count; const EGLint want[] = {EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR, EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_NONE}, one[] = {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE}, version[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
    eglChooseConfig(display, want, &config, 1, &count);
    screen = eglCreateContext(display, config, EGL_NO_CONTEXT, version); game = eglCreateContext(display, config, screen, version); for (int i = 0; i < 2; i++) surfaces[i] = eglCreatePbufferSurface(display, config, one); use(game);
    printf("OpenGL: %s, sync files %d\n", glGetString(GL_RENDERER), strstr(eglQueryString(display, EGL_EXTENSIONS), "EGL_ANDROID_native_fence_sync") != NULL);

    char text[1024] = "";
    /* Files that will not do: a reason and no more. */
    for (int i = 3; i < argc; i++) { text[0] = 0; CHECK(!fg_create(argv[1], argv[i], FG_MODEL_LSFG3, 0.7f, text, sizeof(text)) && text[0], "%s was taken", argv[i]); printf("%s: %s\n", argv[i], text); }
    text[0] = 0; CHECK(!fg_create(argv[1], argv[2], FG_MODEL_LSFG4, 0.5f, text, sizeof(text)) && text[0], "model 4 without its shaders"); printf("model 4: %s\n", text);
    CHECK(!fg_create("/none/libbloodframe.so", argv[2], 0, 0.7f, text, sizeof(text)), "a missing engine"); printf("missing engine: %s\n", text);

    FrameGenerator* fg = fg_create(argv[1], argv[2], FG_MODEL_LSFG3, 0.7f, text, sizeof(text));
    CHECK(fg, "start: %s", text);
    printf("asks for input usage 0x%llx, output usage 0x%llx, sync files %d\n", (unsigned long long)fg->info.input_ahb_usage, (unsigned long long)fg->info.output_ahb_usage, fg->info.sync_fd_ok);

    /* The reason for the copy: the game's own buffers, as they are, are refused. */
    AHardwareBuffer *raw[3]; for (int i = 0; i < 3; i++) picture(HAL_PIXEL_FORMAT_BGRA_8888, &raw[i]);
    AHardwareBuffer_Desc real; AHardwareBuffer_describe(raw[0], &real); printf("the game's buffer: format %u usage 0x%llx\n", real.format, (unsigned long long)real.usage);
    text[0] = 0; int direct = fg->createContext(raw[0], raw[1], &raw[2], 1, W, H, RGBA8, text, sizeof(text)); printf("handed over directly: %d %s\n", direct, text); if (direct >= 0) fg->destroyContext(direct);

    for (int round = 0; round < 4; round++) {
        use(screen); double start = now(); text[0] = 0;
        CHECK(fg_resize(fg, W, H, text, sizeof(text)), "pictures: %s", text); fg_describe(fg, text, sizeof(text)); printf("ready after %.0f ms: %s\n", now() - start, text);
        AHardwareBuffer *a; GLuint window = 0; int back = 0; use(game); GLuint pixmap = picture(HAL_PIXEL_FORMAT_BGRA_8888, &a);
        double longest = 0;
        /* OpenGL alone first: game to shared picture to window. */
        if (1) { use(game); draw(pixmap, 0); int fd = fg_take(fg, pixmap, 0); CHECK(fd >= -1 && fg_wait(fd, 1000), "take"); printf("game %06x, shared %06x", seen(pixmap, W / 2, H / 2), seen(fg->textures[0], W / 2, H / 2));
            use(screen); printf(", shared from the other side %06x", seen(fg->textures[0], W / 2, H / 2)); fd = fg_show(fg, 0, back); window = fg_texture(fg, FG_IMAGE_WINDOW0 + back); fg_wait(fd, 1000); printf(", window %06x\n", seen(window, W / 2, H / 2)); }
        for (int i = 0; i < 24; i++) {
            use(game); draw(pixmap, i); int taken = fg_take(fg, pixmap, i); CHECK(taken >= -1, "the game's picture cannot be read");
            CHECK(fg_wait(taken, 1000), "copy"); taken = -1; carry(fg_image(fg, i & 1));
            use(screen); start = now(); int ready, done; text[0] = 0;
            CHECK(fg_generate(fg, taken, i >= 2, &ready, &done, text, sizeof(text)), "frame %d: %s", i, text);
            if (i < 2 + !round) { fg->wait(fg->context, 1000000000ull); printf("frame %d after the engine: shared %06x %06x, generated %06x\n", i, seen(fg->textures[0], W / 2, H / 2), seen(fg->textures[1], W / 2, H / 2), seen(fg->textures[2], W / 2, H / 2)); }
            if (i >= 2) {
                CHECK(fg_wait(ready, 5000), "frame %d never got ready", i); if (now() - start > longest) longest = now() - start;
                int shown = fg_show(fg, FG_IMAGE_GENERATED, back ^= 1); window = fg_texture(fg, FG_IMAGE_WINDOW0 + back); CHECK(shown >= -1 && fg_wait(shown, 1000), "the generated frame cannot be shown");
                int middle = seen(window, W / 2, H / 2), corner = seen(window, 20, 20), other = seen(window, 20, H - 20);
                CHECK(near(middle, 0x800080) && near(corner, 0x00ff00) && near(other, 0x800080), "generated frame %d is %06x %06x %06x", i, middle, corner, other);
            }
            int shown = fg_show(fg, i & 1, back ^= 1); window = fg_texture(fg, FG_IMAGE_WINDOW0 + back); CHECK(shown >= -1 && fg_wait(shown, 1000), "the real frame cannot be shown");
            int middle = seen(window, W / 2, H / 2), corner = seen(window, 20, 20);
            CHECK(near(middle, i % 2 ? 0x0000ff : 0xff0000) && near(corner, 0x00ff00), "real frame %d is %06x %06x", i, middle, corner);
            CHECK(fg_wait(done, 5000), "the engine holds on to frame %d", i);
        }
        printf("round %d: 24 real, 22 generated, colours right, longest %.1f ms\n", round, longest);
    }
    use(screen); fg_destroy(fg);
    fg = fg_create(argv[1], argv[2], FG_MODEL_LSFG3, 0.7f, text, sizeof(text)); CHECK(fg, "second start: %s", text); fg_destroy(fg);
    /* The app stops the engine before it exits; going down with it running is what crashed. */
    printf("host test passed\n");
    return 0;
}
