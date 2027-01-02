#ifndef WINLATOR_FRAME_GENERATOR_H
#define WINLATOR_FRAME_GENERATOR_H

#include <android/hardware_buffer.h>
#include <stdbool.h>
#include <stdint.h>

/*
 * Frame generation inside the app, behind the X server: takes the game's finished frames, has libbloodframe.so make
 * one in between, and draws whichever is due into the picture of the window. The game knows nothing of it.
 *
 * Two threads, each with a graphics context of its own that shares textures with the other:
 *   fg_take                            where the game's frames arrive, never waits
 *   fg_resize, fg_generate, fg_show    the one that shows frames
 */
typedef struct FrameGenerator FrameGenerator;

enum {FG_MODEL_LSFG3 = 0, FG_MODEL_LSFG4 = 2};
enum {FG_IMAGE_REAL0 = 0, FG_IMAGE_REAL1 = 1, FG_IMAGE_GENERATED = 2, FG_IMAGE_WINDOW0 = 3, FG_IMAGE_WINDOW1 = 4, FG_IMAGE_COUNT = 5};

/* Starts the engine. NULL when this device, driver or file will not do; error says why. */
FrameGenerator* fg_create(const char* library, const char* dll, int model, float flow, char* error, int errorSize);

/* Makes the shared pictures and the pipelines for this size. Takes up to some seconds. */
bool fg_resize(FrameGenerator* fg, int width, int height, char* error, int errorSize);

/* Copies a texture into real picture 0 or 1. Returns a sync file that ends with the copy, -1 when it has ended, or something below on errors. */
int fg_take(FrameGenerator* fg, unsigned int texture, int slot);

/* Hands over the picture taken last. With make, one is generated between it and the one before.
   Returns false on errors. ready and done are sync files or -1: the generated picture, and the engine being through with its input. */
bool fg_generate(FrameGenerator* fg, int taken, bool make, int* ready, int* done, char* error, int errorSize);

/* Draws a picture into window picture 0 or 1. Returns the same as fg_take.
   The window's own picture is BGRA, which Adreno reads but does not draw to. These are made like the others, and the
   window shows their textures instead. */
int fg_show(FrameGenerator* fg, int image, int window);

unsigned int fg_texture(FrameGenerator* fg, int image);

/* Waits for a sync file and closes it. False when it takes too long. */
bool fg_wait(int fd, int milliseconds);

void fg_describe(FrameGenerator* fg, char* text, int size);
void fg_destroy(FrameGenerator* fg);

AHardwareBuffer* fg_image(FrameGenerator* fg, int image);

#endif
