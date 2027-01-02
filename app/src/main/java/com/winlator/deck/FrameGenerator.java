package com.winlator.deck;

import android.util.Log;

import com.winlator.core.GPUHelper;
import com.winlator.renderer.GPUImage;
import com.winlator.renderer.Texture;
import com.winlator.xserver.Drawable;
import com.winlator.xserver.Window;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Stands between the game's finished frames and the window they appear in, and adds one made by libbloodframe.so
 * between every two. The game's own thread is never held up: it gets its buffer back as quickly as without this, and
 * when generation cannot keep up, the real frame is shown at once.
 */
public class FrameGenerator {
    public static final int WAITING = 0, PREPARING = 1, WORKING = 2, FAILED = 3, STOPPED = 4;
    public static final int MODEL_LSFG3 = 0, MODEL_LSFG4 = 2;
    private static final int GENERATED = 2, WINDOW = 3, SMALLEST = 200, LONGEST_WAIT = 60, MOST_ERRORS = 3;
    private static final long SECOND = 1000000000L;
    private final XServer xServer;
    private final String library, dll;
    private final int model;
    private final float flow;
    private final Runnable onBegin;
    private final ScheduledExecutorService screen;
    private final FramePacer pacer = new FramePacer();

    private volatile int state = WAITING;
    private volatile String reason = "", engine = "";
    private volatile long realFrames, generatedFrames, lateFrames, lastGenerated;
    private long pointer;
    /** The screen's context that ours shares its pictures with. */
    private long shared;
    private int errors;

    // Only touched where the game's frames arrive.
    private Window window;
    private long windowSeen;
    private int slot;
    private boolean gap;
    /** Set while the last frame is still on its way, which also means that its picture is in use. */
    private volatile boolean busy;
    /** The latest real frame. Written and compared under the picture's lock, so that an older one never lands on top. */
    private volatile long newest;
    private volatile int readyWidth, readyHeight, askedWidth, askedHeight;

    // Changed with the locks of the X server only. The window shows one of the engine's pictures while the next is drawn.
    private int back;
    private Drawable borrowed;
    private Texture original;

    /** A picture that belongs to the engine. Whoever else holds it can show it and no more. */
    private static class Picture extends Texture {
        Picture(Drawable owner, int id) {
            super(owner);
            textureId = id;
            needsUpdate = false;
        }

        @Override
        public void updateFromDrawable() {}

        @Override
        public void destroy() {}
    }

    public FrameGenerator(XServer xServer, String library, String dll, int model, Runnable onBegin) {
        this.xServer = xServer;
        this.library = library;
        this.dll = dll;
        this.model = model;
        this.onBegin = onBegin;
        // How finely movement is looked for. Model 4 costs about twice as much.
        flow = model == MODEL_LSFG4 ? 0.5f : 0.7f;
        screen = Executors.newSingleThreadScheduledExecutor((task) -> new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY);
            task.run();
        }, "FrameGenerator"));
    }

    public int state() {
        return state;
    }

    /** Empty when nothing went wrong. */
    public String reason() {
        return reason;
    }

    /** What the engine says about itself, for the log. */
    public String engine() {
        return engine;
    }

    public long realFrames() {
        return realFrames;
    }

    public long generatedFrames() {
        return generatedFrames;
    }

    /** Real frames that were shown alone because the generated one before them was not ready. */
    public long lateFrames() {
        return lateFrames;
    }

    public boolean isActive(long now) {
        return state == WORKING && lastGenerated != 0 && now - lastGenerated < SECOND;
    }

    /**
     * Called with a context and the locks of the X server, for every frame of every window.
     * @return false when the frame is to be shown the usual way
     */
    public boolean present(Window window, Drawable content, Texture frame) {
        if (take(window, content, frame)) return true;
        // The usual way draws into the window's own picture, so that has to be back.
        if (content == borrowed) giveBack();
        return false;
    }

    private boolean take(Window window, Drawable content, Texture frame) {
        if (state >= FAILED || !(frame instanceof GPUImage) || Math.min(content.width, content.height) < SMALLEST) return false;
        long now = System.nanoTime();
        if (window != this.window) {
            // One window at a time. Launchers and videos before the game have their own, so the newest takes over from a silent one.
            if (this.window != null && now - windowSeen < SECOND) return false;
            this.window = window;
            gap = true;
        }
        windowSeen = now;
        newest = ++realFrames;

        if (readyWidth != content.width || readyHeight != content.height) {
            prepare(content.width, content.height);
            return false;
        }
        if (busy) {
            lateFrames++;
            gap = true;
            pacer.arrived(now);
            return false;
        }

        if (!frame.isAllocated()) frame.allocateTexture(content.width, content.height, null);
        int taken = take(pointer, frame.getTextureId(), slot);
        if (taken < -1) {
            fail("The game's picture cannot be read ("+describe(taken)+")");
            return false;
        }
        pacer.arrived(now);
        final int current = slot;
        final boolean make = !gap;
        final long number = newest;
        slot ^= 1;
        gap = false;
        busy = true;
        screen.execute(() -> generate(window, number, current, taken, make, now));
        return true;
    }

    private void prepare(final int width, final int height) {
        if (askedWidth == width && askedHeight == height) return;
        askedWidth = width;
        askedHeight = height;
        readyWidth = readyHeight = 0;
        // The pictures are about to be replaced.
        giveBack();
        screen.execute(() -> {
            if (state >= FAILED || askedWidth != width || askedHeight != height) return;
            if (!share()) return;
            state = PREPARING;
            onBegin.run();
            String[] text = {""};
            try {
                if (pointer == 0) pointer = create(library, dll, model, flow, text);
                if (pointer == 0 || !resize(pointer, width, height, text)) {
                    fail(text[0]);
                    return;
                }
            }
            catch (LinkageError e) {
                fail(String.valueOf(e.getMessage()));
                return;
            }
            engine = text[0];
            slot = 0;
            gap = true;
            state = WORKING;
            readyHeight = height;
            readyWidth = width;
        });
    }

    /**
     * Not before the first frame: the game starts beside the screen, and a context made before the screen's own shares
     * nothing. The numbers of its pictures then belong to others there, and the player sees the pointer instead of the game.
     */
    private boolean share() {
        long context = GPUHelper.getGlobalEGLContext();
        if (shared != 0 && shared == context) return true;
        if (shared == 0 && context == 0) {
            // The next frame asks again.
            askedWidth = askedHeight = 0;
            return false;
        }
        if (shared != 0 || GPUHelper.createOffscreenEGLContext(true) == 0) {
            fail("The pictures cannot be shared with the screen");
            return false;
        }
        shared = context;
        return true;
    }

    /** The first frame after a gap only tells the engine where things are; there is nothing before it to go between. */
    private void generate(Window window, long number, int current, int taken, boolean make, long arrival) {
        if (pointer == 0) return;
        int[] files = {-1, -1};
        String[] text = {""};
        boolean success = false;
        try {
            success = generate(pointer, taken, make, files, text);
            if (!success) Log.e("ShadowDeck", "Frame generation: "+text[0]);
            long shown = 0;
            if (success && make && waitFor(files[0], LONGEST_WAIT)) {
                if (show(window, number, GENERATED)) {
                    shown = lastGenerated = System.nanoTime();
                    generatedFrames++;
                }
            }
            else if (success && make) success = false;
            final int done = files[1];
            long delay = shown != 0 ? pacer.realTime(arrival, shown) - System.nanoTime() : 0;
            screen.schedule(() -> finish(window, number, current, done), Math.max(0, delay), TimeUnit.NANOSECONDS);
        }
        catch (RuntimeException e) {
            Log.e("ShadowDeck", "Frame generation", e);
            busy = false;
        }
        if (success) errors = 0;
        else if (++errors >= MOST_ERRORS) fail(text[0].isEmpty() ? "The graphics chip takes too long" : text[0]);
    }

    private void finish(Window window, long number, int current, int done) {
        try {
            show(window, number, current);
            waitFor(done, LONGEST_WAIT * 10);
        }
        catch (RuntimeException e) {
            Log.e("ShadowDeck", "Frame generation", e);
        }
        busy = false;
    }

    /** @return false when the next real frame has overtaken this one, or the window is gone */
    private boolean show(Window window, long number, int image) {
        int drawn;
        Drawable content;
        // Only the handing over happens under the locks. The game's requests need them too and must not wait for the chip.
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
            content = contentFor(window, number);
            if (content == null) return false;
            drawn = show(pointer, image, back);
        }
        if (drawn < -1) {
            fail("The picture for the window cannot be drawn ("+describe(drawn)+")");
            return false;
        }
        waitFor(drawn, LONGEST_WAIT);
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
            if (contentFor(window, number) != content) return false;
            synchronized (content.renderLock) {
                borrow(content, new Picture(content, texture(pointer, WINDOW + back)));
            }
            back ^= 1;
        }
        content.forceUpdate();
        return true;
    }

    /** @return null when the next real frame has overtaken this one, or the window has gone or changed */
    private Drawable contentFor(Window window, long number) {
        if (number != newest || pointer == 0 || xServer.windowManager.getWindow(window.id) != window) return null;
        Drawable content = window.getContent();
        return content.width == readyWidth && content.height == readyHeight ? content : null;
    }

    /** Has to happen before the app exits: the engine would otherwise be taken down after the graphics driver, and crash. */
    public void stop() {
        if (state == STOPPED) return;
        state = STOPPED;
        screen.execute(() -> {
            long engine;
            // A frame of the game may be in the middle of being taken.
            try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
                engine = pointer;
                pointer = 0;
                giveBack();
            }
            if (engine != 0) destroy(engine);
        });
        screen.shutdown();
        try {
            screen.awaitTermination(3, TimeUnit.SECONDS);
        }
        catch (InterruptedException e) {}
    }

    private void borrow(Drawable content, Texture picture) {
        if (content != borrowed) {
            giveBack();
            borrowed = content;
            original = content.getTexture();
        }
        content.setTexture(picture);
    }

    private void giveBack() {
        if (borrowed == null) return;
        if (xServer.drawableManager.getDrawable(borrowed.id) == borrowed) borrowed.setTexture(original);
        else xServer.getRenderer().xServerView.queueEvent(original::destroy);
        borrowed = null;
        original = null;
    }

    private static String describe(int problem) {
        return String.format("0x%x", -1 - problem);
    }

    /** From here on every frame goes the usual way. */
    private void fail(String text) {
        if (state >= FAILED) return;
        reason = text.isEmpty() ? "Unknown error" : text;
        state = FAILED;
        Log.e("ShadowDeck", "Frame generation is off: "+reason);
    }

    private static native long create(String library, String dll, int model, float flow, String[] result);

    private static native boolean resize(long pointer, int width, int height, String[] result);

    private static native void destroy(long pointer);

    private static native int take(long pointer, int texture, int slot);

    private static native boolean generate(long pointer, int taken, boolean make, int[] files, String[] result);

    private static native int show(long pointer, int image, int window);

    private static native int texture(long pointer, int image);

    private static native boolean waitFor(int fd, int milliseconds);
}
