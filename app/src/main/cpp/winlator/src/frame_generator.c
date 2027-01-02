#define EGL_EGLEXT_PROTOTYPES
#define GL_GLEXT_PROTOTYPES

#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <poll.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl3.h>
#include <GLES2/gl2ext.h>
#include <jni.h>
#include <vulkan/vulkan.h>

#include "bb_lsfg.h"
#include "frame_generator.h"

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "ShadowDeck", __VA_ARGS__)
#define RGBA8 VK_FORMAT_R8G8B8A8_UNORM

/* Framebuffers belong to one context, so each of the two threads has its own. */
typedef struct Painter {
    EGLContext context;
    GLuint program;
    GLuint framebuffer;
    GLuint sampler;
} Painter;

struct FrameGenerator {
    void* library;
    int (*init)(const BbLsfgConfigV2*, BbLsfgInfo*, char*, size_t);
    int (*createContext)(AHardwareBuffer*, AHardwareBuffer*, AHardwareBuffer* const*, uint32_t, uint32_t, uint32_t, int32_t, char*, size_t);
    int (*present)(int, int, uint32_t, BbLsfgPresent*, char*, size_t);
    int (*wait)(int, uint64_t);
    void (*destroyContext)(int);
    void (*shutdown)(void);
    int (*diagnostics)(char*, size_t);
    int (*shaderSet)(char*, size_t);

    BbLsfgInfo info;
    int context;
    int width, height;
    AHardwareBuffer* buffers[FG_IMAGE_COUNT];
    EGLImageKHR images[FG_IMAGE_COUNT];
    GLuint textures[FG_IMAGE_COUNT];
    Painter taker, shower;
};

static void fail(char* error, int size, const char* text) {
    LOG("Frame generation: %s", text);
    if (error && size > 0) snprintf(error, size, "%s", text);
}

/* --- drawing one texture into another --------------------------------------------------------------------------- */

static GLuint compile(GLenum type, const char* source) {
    GLuint shader = glCreateShader(type);
    glShaderSource(shader, 1, &source, NULL);
    glCompileShader(shader);
    return shader;
}

/* The game's pictures are BGRA and the engine only takes RGBA, so a plain copy of the bytes would swap red and blue.
   Sampling and drawing puts each colour where it belongs, whatever the order in memory. */
static bool preparePainter(Painter* painter) {
    EGLContext context = eglGetCurrentContext();
    if (context == EGL_NO_CONTEXT) return false;
    if (painter->context == context && glIsFramebuffer(painter->framebuffer)) return true;
    memset(painter, 0, sizeof(Painter));

    GLuint vertex = compile(GL_VERTEX_SHADER, "#version 300 es\nvoid main() { vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2); gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0); }");
    GLuint fragment = compile(GL_FRAGMENT_SHADER, "#version 300 es\nprecision highp float; uniform sampler2D source; out vec4 color; void main() { color = vec4(texelFetch(source, ivec2(gl_FragCoord.xy), 0).rgb, 1.0); }");
    painter->program = glCreateProgram();
    glAttachShader(painter->program, vertex);
    glAttachShader(painter->program, fragment);
    glLinkProgram(painter->program);
    glDeleteShader(vertex);
    glDeleteShader(fragment);
    GLint linked = 0;
    glGetProgramiv(painter->program, GL_LINK_STATUS, &linked);
    if (!linked) return false;

    glGenFramebuffers(1, &painter->framebuffer);
    glGenSamplers(1, &painter->sampler);
    glSamplerParameteri(painter->sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glSamplerParameteri(painter->sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glSamplerParameteri(painter->sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glSamplerParameteri(painter->sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glBindFramebuffer(GL_FRAMEBUFFER, painter->framebuffer);
    painter->context = context;
    return true;
}

/* Returns 0, or what went wrong: the state of the framebuffer, an error of OpenGL, or 1 when there is no context. */
static int paint(Painter* painter, GLuint from, GLuint to, int width, int height) {
    if (!preparePainter(painter)) return 1;
    while (glGetError() != GL_NO_ERROR) {}
    glBindFramebuffer(GL_FRAMEBUFFER, painter->framebuffer);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, to, 0);
    GLenum problem = glCheckFramebufferStatus(GL_FRAMEBUFFER);
    if (problem != GL_FRAMEBUFFER_COMPLETE) {
        glGetError();
        return problem ? (int)problem : 1;
    }
    glViewport(0, 0, width, height);
    glDisable(GL_BLEND);
    glDisable(GL_SCISSOR_TEST);
    glUseProgram(painter->program);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, from);
    glBindSampler(0, painter->sampler);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    glBindTexture(GL_TEXTURE_2D, 0);
    /* Lets go of the picture, as its owner may free it any time. */
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0);
    return (int)glGetError();
}

/* --- waiting between the two graphics interfaces ---------------------------------------------------------------- */

/* A sync file for everything drawn so far in this context. */
static int finishLater(void) {
    static PFNEGLDUPNATIVEFENCEFDANDROIDPROC dup = NULL;
    if (!dup) dup = (PFNEGLDUPNATIVEFENCEFDANDROIDPROC)eglGetProcAddress("eglDupNativeFenceFDANDROID");
    EGLDisplay display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    EGLSyncKHR sync = dup ? eglCreateSyncKHR(display, EGL_SYNC_NATIVE_FENCE_ANDROID, NULL) : EGL_NO_SYNC_KHR;
    /* The file only exists once the work has been handed to the chip. */
    glFlush();
    int fd = -1;
    if (sync != EGL_NO_SYNC_KHR) {
        fd = dup(display, sync);
        eglDestroySyncKHR(display, sync);
    }
    if (fd < 0) glFinish();
    return fd < 0 ? -1 : fd;
}

bool fg_wait(int fd, int milliseconds) {
    if (fd < 0) return true;
    struct pollfd file = {.fd = fd, .events = POLLIN};
    int result;
    do result = poll(&file, 1, milliseconds);
    while (result < 0 && (errno == EINTR || errno == EAGAIN));
    close(fd);
    return result > 0 && !(file.revents & (POLLERR | POLLNVAL));
}

/* --- the engine ------------------------------------------------------------------------------------------------- */

/* The engine opens the same driver again and has to recognise it. */
static bool describeDriver(BbLsfgConfig* config, char* name) {
    void* vulkan = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (!vulkan) return false;
    PFN_vkGetInstanceProcAddr get = (PFN_vkGetInstanceProcAddr)dlsym(vulkan, "vkGetInstanceProcAddr");
    PFN_vkCreateInstance create = get ? (PFN_vkCreateInstance)get(NULL, "vkCreateInstance") : NULL;
    if (!create) return false;
    VkApplicationInfo app = {.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO, .apiVersion = VK_API_VERSION_1_1};
    VkInstanceCreateInfo info = {.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO, .pApplicationInfo = &app};
    VkInstance instance = VK_NULL_HANDLE;
    if (create(&info, NULL, &instance) != VK_SUCCESS) return false;
    PFN_vkEnumeratePhysicalDevices enumerate = (PFN_vkEnumeratePhysicalDevices)get(instance, "vkEnumeratePhysicalDevices");
    PFN_vkGetPhysicalDeviceProperties2 describe = (PFN_vkGetPhysicalDeviceProperties2)get(instance, "vkGetPhysicalDeviceProperties2");
    PFN_vkDestroyInstance destroy = (PFN_vkDestroyInstance)get(instance, "vkDestroyInstance");
    uint32_t count = 1;
    VkPhysicalDevice device = VK_NULL_HANDLE;
    enumerate(instance, &count, &device);
    if (device && describe) {
        VkPhysicalDeviceIDProperties ids = {.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_ID_PROPERTIES};
        VkPhysicalDeviceProperties2 all = {.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, .pNext = &ids};
        describe(device, &all);
        memcpy(config->device_uuid, ids.deviceUUID, VK_UUID_SIZE);
        memcpy(config->driver_uuid, ids.driverUUID, VK_UUID_SIZE);
        snprintf(name, 256, "%s", all.properties.deviceName);
    }
    destroy(instance, NULL);
    config->vk_get_instance_proc_addr = (void*)get;
    return device != VK_NULL_HANDLE;
}

FrameGenerator* fg_create(const char* library, const char* dll, int model, float flow, char* error, int errorSize) {
    /* The library needs Android 11. It is only opened here, so older systems never see it. */
    void* handle = dlopen(library, RTLD_NOW | RTLD_LOCAL);
    if (!handle) {
        fail(error, errorSize, dlerror());
        return NULL;
    }
    FrameGenerator* fg = calloc(1, sizeof(FrameGenerator));
    fg->library = handle;
    fg->context = -1;
    *(void**)&fg->init = dlsym(handle, "bb_lsfg_init_v2");
    *(void**)&fg->createContext = dlsym(handle, "bb_lsfg_create_context");
    *(void**)&fg->present = dlsym(handle, "bb_lsfg_present");
    *(void**)&fg->wait = dlsym(handle, "bb_lsfg_wait");
    *(void**)&fg->destroyContext = dlsym(handle, "bb_lsfg_destroy_context");
    *(void**)&fg->shutdown = dlsym(handle, "bb_lsfg_shutdown");
    *(void**)&fg->diagnostics = dlsym(handle, "bb_lsfg_diagnostics");
    *(void**)&fg->shaderSet = dlsym(handle, "bb_lsfg_shader_set");

    BbLsfgConfigV2 config = {.struct_size = sizeof(config), .version = BB_LSFG_CONFIG_VERSION, .backend = model};
    config.config.dll_path = dll;
    config.config.flow_scale = flow;
    config.config.performance = 1;
    config.config.generation_count = 1;
    config.config.shared_format = RGBA8;
    config.config.fp16 = 1;
    char name[256] = "";
    if (!fg->init || !fg->createContext || !fg->present || !fg->wait || !fg->destroyContext || !fg->shutdown || !fg->diagnostics || !fg->shaderSet) fail(error, errorSize, "The engine is not complete");
    else if (!describeDriver(&config.config, name)) fail(error, errorSize, "The system has no Vulkan driver");
    else if (fg->init(&config, &fg->info, error, errorSize) == 0) {
        LOG("Frame generation: engine started on %s", name);
        return fg;
    }
    /* Left open on purpose: a driver may still hold on to parts of it. */
    free(fg);
    return NULL;
}

static void releaseImages(FrameGenerator* fg) {
    if (fg->context >= 0) {
        fg->wait(fg->context, 1000000000ULL);
        fg->destroyContext(fg->context);
        fg->context = -1;
    }
    EGLDisplay display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    for (int i = 0; i < FG_IMAGE_COUNT; i++) {
        if (fg->textures[i]) glDeleteTextures(1, &fg->textures[i]);
        if (fg->images[i]) eglDestroyImageKHR(display, fg->images[i]);
        if (fg->buffers[i]) AHardwareBuffer_release(fg->buffers[i]);
        fg->textures[i] = 0;
        fg->images[i] = NULL;
        fg->buffers[i] = NULL;
    }
    fg->width = fg->height = 0;
}

/* Returns what went wrong, or NULL. */
static const char* createImage(FrameGenerator* fg, int index, int width, int height) {
    AHardwareBuffer_Desc desc = {.width = width, .height = height, .layers = 1, .format = AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM};
    /* What the engine asks for, and what drawing with OpenGL needs on top. */
    desc.usage = (index == FG_IMAGE_GENERATED ? fg->info.output_ahb_usage : fg->info.input_ahb_usage)
        | AHARDWAREBUFFER_USAGE_GPU_SAMPLED_IMAGE | AHARDWAREBUFFER_USAGE_GPU_COLOR_OUTPUT;
#ifdef FRAME_GENERATOR_TEST
    desc.usage |= FRAME_GENERATOR_TEST;
#endif
    if (AHardwareBuffer_allocate(&desc, &fg->buffers[index]) != 0) {
        /* Some systems do not know this flag for pictures and can write to them from shaders all the same. */
        desc.usage &= ~AHARDWAREBUFFER_USAGE_GPU_DATA_BUFFER;
        if (AHardwareBuffer_allocate(&desc, &fg->buffers[index]) != 0) return "No memory for the shared pictures";
        LOG("Frame generation: shared picture %d without the flag for data", index);
    }
    EGLClientBuffer client = eglGetNativeClientBufferANDROID(fg->buffers[index]);
    const EGLint attributes[] = {EGL_IMAGE_PRESERVED_KHR, EGL_TRUE, EGL_NONE};
    fg->images[index] = client ? eglCreateImageKHR(eglGetDisplay(EGL_DEFAULT_DISPLAY), EGL_NO_CONTEXT, EGL_NATIVE_BUFFER_ANDROID, client, attributes) : NULL;
    if (!fg->images[index]) return "OpenGL does not take the shared pictures";
    while (glGetError() != GL_NO_ERROR) {}
    glGenTextures(1, &fg->textures[index]);
    glBindTexture(GL_TEXTURE_2D, fg->textures[index]);
    /* For the app's renderer, which puts the window's picture on the screen in any size. */
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glEGLImageTargetTexture2DOES(GL_TEXTURE_2D, fg->images[index]);
    glBindTexture(GL_TEXTURE_2D, 0);
    return glGetError() == GL_NO_ERROR ? NULL : "OpenGL cannot use the shared pictures";
}

bool fg_resize(FrameGenerator* fg, int width, int height, char* error, int errorSize) {
    releaseImages(fg);
    for (int i = 0; i < FG_IMAGE_COUNT; i++) {
        const char* problem = createImage(fg, i, width, height);
        if (!problem) continue;
        fail(error, errorSize, problem);
        releaseImages(fg);
        return false;
    }
    fg->context = fg->createContext(fg->buffers[0], fg->buffers[1], &fg->buffers[FG_IMAGE_GENERATED], 1, width, height, RGBA8, error, errorSize);
    if (fg->context < 0) {
        releaseImages(fg);
        return false;
    }
    fg->width = width;
    fg->height = height;
    /* The engine's first use of a shared picture may throw away what is in it, which would be the game's first frames.
       Two rounds without content get that over with; two, because the pictures take turns. */
    for (int i = 0; i < 2; i++) {
        int ready, done;
        glFinish();
        if (fg_generate(fg, -1, false, &ready, &done, error, errorSize) && fg_wait(ready, 1000) && fg_wait(done, 1000)) continue;
        if (error && errorSize > 0 && !error[0]) fail(error, errorSize, "The engine does not answer");
        releaseImages(fg);
        return false;
    }
    /* So that the other context sees the textures. */
    glFinish();
    return true;
}

int fg_take(FrameGenerator* fg, unsigned int texture, int slot) {
    int problem = paint(&fg->taker, texture, fg->textures[slot & 1], fg->width, fg->height);
    return problem ? -1 - problem : finishLater();
}

bool fg_generate(FrameGenerator* fg, int taken, bool make, int* ready, int* done, char* error, int errorSize) {
    BbLsfgPresent result;
    *ready = *done = -1;
    /* Without sync files the engine cannot wait for the picture, so it is waited for here. */
    if (!fg->info.sync_fd_ok) {
        fg_wait(taken, 1000);
        taken = -1;
    }
    if (fg->present(fg->context, taken, make ? 1 : 0, &result, error, errorSize) != 0) return false;
    *ready = result.out_ready_fd[0];
    *done = result.batch_complete_fd;
    for (int i = 1; i < 3; i++) if (result.out_ready_fd[i] >= 0) close(result.out_ready_fd[i]);
    return true;
}

int fg_show(FrameGenerator* fg, int image, int window) {
    int problem = paint(&fg->shower, fg->textures[image], fg->textures[FG_IMAGE_WINDOW0 + (window & 1)], fg->width, fg->height);
    return problem ? -1 - problem : finishLater();
}

unsigned int fg_texture(FrameGenerator* fg, int image) {
    return fg->textures[image];
}

AHardwareBuffer* fg_image(FrameGenerator* fg, int image) {
    return fg->buffers[image];
}

void fg_describe(FrameGenerator* fg, char* text, int size) {
    char reason[256] = "";
    fg->diagnostics(text, size);
    fg->shaderSet(reason, sizeof(reason));
    int length = (int)strlen(text);
    snprintf(text + length, size - length, " | %s", reason);
}

void fg_destroy(FrameGenerator* fg) {
    releaseImages(fg);
    fg->shutdown();
    free(fg);
}

/* --- for FrameGenerator.java ------------------------------------------------------------------------------------- */

#ifndef FRAME_GENERATOR_TEST

static void setError(JNIEnv* env, jobjectArray result, const char* text) {
    jstring string = (*env)->NewStringUTF(env, text);
    (*env)->SetObjectArrayElement(env, result, 0, string);
    (*env)->DeleteLocalRef(env, string);
}

JNIEXPORT jlong JNICALL
Java_com_winlator_deck_FrameGenerator_create(JNIEnv* env, jclass cls, jstring library, jstring dll, jint model, jfloat flow, jobjectArray result) {
    const char* libraryPath = (*env)->GetStringUTFChars(env, library, NULL);
    const char* dllPath = (*env)->GetStringUTFChars(env, dll, NULL);
    char error[512] = "";
    FrameGenerator* fg = fg_create(libraryPath, dllPath, model, flow, error, sizeof(error));
    (*env)->ReleaseStringUTFChars(env, library, libraryPath);
    (*env)->ReleaseStringUTFChars(env, dll, dllPath);
    setError(env, result, error);
    return (jlong)fg;
}

JNIEXPORT jboolean JNICALL
Java_com_winlator_deck_FrameGenerator_resize(JNIEnv* env, jclass cls, jlong fg, jint width, jint height, jobjectArray result) {
    char text[1024] = "";
    bool success = fg_resize((FrameGenerator*)fg, width, height, text, sizeof(text));
    if (success) fg_describe((FrameGenerator*)fg, text, sizeof(text));
    setError(env, result, text);
    return success;
}

JNIEXPORT void JNICALL
Java_com_winlator_deck_FrameGenerator_destroy(JNIEnv* env, jclass cls, jlong fg) {
    fg_destroy((FrameGenerator*)fg);
}

JNIEXPORT jint JNICALL
Java_com_winlator_deck_FrameGenerator_take(JNIEnv* env, jclass cls, jlong fg, jint texture, jint slot) {
    return fg_take((FrameGenerator*)fg, texture, slot);
}

JNIEXPORT jboolean JNICALL
Java_com_winlator_deck_FrameGenerator_generate(JNIEnv* env, jclass cls, jlong fg, jint taken, jboolean make, jintArray files, jobjectArray result) {
    char error[512] = "";
    int values[2];
    bool success = fg_generate((FrameGenerator*)fg, taken, make, &values[0], &values[1], error, sizeof(error));
    if (success) (*env)->SetIntArrayRegion(env, files, 0, 2, values);
    else setError(env, result, error);
    return success;
}

JNIEXPORT jint JNICALL
Java_com_winlator_deck_FrameGenerator_show(JNIEnv* env, jclass cls, jlong fg, jint image, jint window) {
    return fg_show((FrameGenerator*)fg, image, window);
}

JNIEXPORT jint JNICALL
Java_com_winlator_deck_FrameGenerator_texture(JNIEnv* env, jclass cls, jlong fg, jint image) {
    return (jint)fg_texture((FrameGenerator*)fg, image);
}

JNIEXPORT jboolean JNICALL
Java_com_winlator_deck_FrameGenerator_waitFor(JNIEnv* env, jclass cls, jint fd, jint milliseconds) {
    return fg_wait(fd, milliseconds);
}

#endif
