package com.winlator.deck;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.PixelFormat;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.util.Log;
import android.view.Display;

import com.winlator.R;
import com.winlator.renderer.GLRenderer;
import com.winlator.renderer.effects.HdrEffect;
import com.winlator.widget.XServerView;

import java.util.Locale;
import java.util.function.Consumer;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.egl.EGLSurface;

/**
 * Shows the game's ordinary picture on an HDR screen with highlights brighter than white. The view gets another surface
 * for that, while the context and with it all of the game's pictures stay. Without a screen that can do it the view is
 * made as ever, and while it is off the surface is the ordinary one and nothing is drawn on top.
 */
public class HdrScreen implements GLSurfaceView.EGLContextFactory, GLSurfaceView.EGLWindowSurfaceFactory {
    public static final String EXTRA = "hdr";
    /** More would only make white menus glare. */
    private static final float HIGHEST = 2.5f;
    private static final int CONTEXT_VERSION = 0x3098, ES3 = 0x40;
    private static final int COMPONENT_TYPE = 0x3339, COMPONENT_FLOAT = 0x333b;
    private static final int COLORSPACE = 0x309d, COLORSPACE_SCRGB = 0x3351;

    private final XServerView view;
    private final Display display;
    /** The emulator has no such screen; there only the change of the surface is tried. */
    private final boolean test;
    private final HdrEffect effect = new HdrEffect();
    private EGLContext context;
    private volatile boolean wanted, working, failed;
    private volatile float headroom = 1;
    private Object listener;
    private Runnable onChanged;
    private Consumer<String> log;

    private HdrScreen(XServerView view, Display display, boolean test) {
        this.view = view;
        this.display = display;
        this.test = test;
    }

    /** @return null when this device cannot do it */
    public static HdrScreen create(XServerView view) {
        Context context = view.getContext();
        if (!(context instanceof Activity)) return null;
        Activity activity = (Activity)context;
        boolean test = activity.getIntent().getBooleanExtra("hdr_test", false);
        Display display = activity.getWindowManager().getDefaultDisplay();
        return test || problem(display) == 0 ? new HdrScreen(view, display, test) : null;
    }

    /** @return what to tell the player, or 0 */
    public static int problem(Display display) {
        if (Build.VERSION.SDK_INT < 35) return R.string.deck_hdr_old_android;
        if (!display.isHdr()) return R.string.deck_hdr_no_screen;
        return display.isHdrSdrRatioAvailable() ? 0 : R.string.deck_hdr_no_headroom;
    }

    /** What the system says about the screen, for the log. */
    public static String describeScreen(Display display) {
        if (Build.VERSION.SDK_INT < 34) return "Android "+Build.VERSION.RELEASE;
        Display.HdrCapabilities capabilities = display.getHdrCapabilities();
        return "HDR "+display.isHdr()+", headroom known "+display.isHdrSdrRatioAvailable()+
            (capabilities != null ? ", brightest "+Math.round(capabilities.getDesiredMaxLuminance())+" nits" : "");
    }

    public void setLog(Consumer<String> log) {
        this.log = log;
    }

    /** Called on the main thread whenever there is something new to tell. */
    public void setOnChanged(Runnable onChanged) {
        this.onChanged = onChanged;
    }

    public boolean isWanted() {
        return wanted;
    }

    public void setOn(boolean on) {
        if (on == wanted) return;
        wanted = on;
        failed = false;
        if (!on) removeEffect();
        // A new format makes the view replace its surface.
        view.getHolder().setFormat(on ? PixelFormat.RGBA_F16 : PixelFormat.OPAQUE);
        if (Build.VERSION.SDK_INT >= 35) view.setDesiredHdrHeadroom(on ? HIGHEST : 0);
        if (on) listen();
        else stop();
    }

    @SuppressLint("NewApi")
    private void listen() {
        if (test) setHeadroom(HIGHEST);
        if (test || listener != null) return;
        Consumer<Display> changed = (display) -> setHeadroom(display.getHdrSdrRatio());
        display.registerHdrSdrRatioChangedListener(view.getContext().getMainExecutor(), changed);
        listener = changed;
        setHeadroom(display.getHdrSdrRatio());
    }

    /** The system holds on to the listener, and that to the game's screen. */
    @SuppressLint("NewApi")
    public void stop() {
        if (listener != null) display.unregisterHdrSdrRatioChangedListener((Consumer<Display>)listener);
        listener = null;
        headroom = 1;
    }

    private void setHeadroom(float ratio) {
        float value = Float.isNaN(ratio) ? 1 : Math.max(1, Math.min(HIGHEST, ratio));
        if (Math.abs(value - headroom) < 0.01f) return;
        // The way there has many steps, and the log only needs to know that it began.
        if (log != null && (headroom == 1 || value == 1)) log.accept(String.format(Locale.ENGLISH, "HDR: the screen offers %.2f times white", ratio));
        headroom = value;
        effect.setHeadroom(value);
        view.requestRender();
        changed();
    }

    private void changed() {
        view.post(() -> {
            if (onChanged != null) onChanged.run();
        });
    }

    public String describe(Context context) {
        if (!wanted) return context.getString(R.string.deck_hdr_hint);
        if (failed) return context.getString(R.string.deck_hdr_failed);
        if (!working) return context.getString(R.string.deck_hdr_starting);
        return headroom > 1.05f ? context.getString(R.string.deck_hdr_on, String.format(Locale.ENGLISH, "%.1f", headroom)) : context.getString(R.string.deck_hdr_no_light);
    }

    private void removeEffect() {
        working = false;
        view.getRenderer().effectComposer.removeEffect(effect);
    }

    private void report(String text) {
        Log.i("ShadowDeck", "HDR: "+text);
        if (log != null) log.accept("HDR: "+text);
        changed();
    }

    /* On the drawing thread from here on. */

    /** A context that belongs to no format goes with both surfaces. */
    @Override
    public EGLContext createContext(EGL10 egl, EGLDisplay display, EGLConfig config) {
        context = null;
        if (makeFreeContext()) {
            context = egl.eglGetCurrentContext();
            egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
        }
        if (context == null || context == EGL10.EGL_NO_CONTEXT) {
            Log.w("ShadowDeck", "HDR: no context without a format");
            context = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, new int[]{CONTEXT_VERSION, 3, EGL10.EGL_NONE});
        }
        return context;
    }

    @Override
    public void destroyContext(EGL10 egl, EGLDisplay display, EGLContext context) {
        egl.eglDestroyContext(display, context);
    }

    @Override
    public EGLSurface createWindowSurface(EGL10 egl, EGLDisplay display, EGLConfig config, Object window) {
        if (wanted) {
            EGLSurface surface = createWide(egl, display, config, window);
            if (surface != null) {
                working = true;
                effect.setHeadroom(headroom);
                view.getRenderer().effectComposer.addEffect(effect);
                report("on");
                return surface;
            }
            failed = true;
            removeEffect();
            report("the graphics driver refuses the surface, 0x"+Integer.toHexString(egl.eglGetError()));
        }
        try {
            return egl.eglCreateWindowSurface(display, config, window, null);
        }
        catch (IllegalArgumentException e) {
            // The view has gone in the meantime, as in the view's own way of doing this.
            Log.e("ShadowDeck", "No surface", e);
            return null;
        }
    }

    private EGLSurface createWide(EGL10 egl, EGLDisplay display, EGLConfig ordinary, Object window) {
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        int[] attributes = {EGL10.EGL_RENDERABLE_TYPE, ES3, EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT, EGL10.EGL_RED_SIZE, 16, EGL10.EGL_GREEN_SIZE, 16,
            EGL10.EGL_BLUE_SIZE, 16, EGL10.EGL_ALPHA_SIZE, 16, COMPONENT_TYPE, COMPONENT_FLOAT, EGL10.EGL_NONE};
        if (!egl.eglChooseConfig(display, attributes, configs, 1, count) || count[0] == 0) {
            if (!test) return null;
            configs[0] = ordinary;
        }
        String extensions = String.valueOf(egl.eglQueryString(display, EGL10.EGL_EXTENSIONS));
        boolean wide = (extensions+" ").contains("EGL_EXT_gl_colorspace_scrgb ");
        if (!wide && !test) return null;
        EGLSurface surface;
        try {
            surface = egl.eglCreateWindowSurface(display, configs[0], window, wide ? new int[]{COLORSPACE, COLORSPACE_SCRGB, EGL10.EGL_NONE} : null);
        }
        catch (IllegalArgumentException e) {
            return null;
        }
        if (surface == null || surface == EGL10.EGL_NO_SURFACE) return null;
        // Better to find out here than to leave the player with a black screen.
        if (egl.eglMakeCurrent(display, surface, surface, context)) return surface;
        egl.eglDestroySurface(display, surface);
        return null;
    }

    @Override
    public void destroySurface(EGL10 egl, EGLDisplay display, EGLSurface surface) {
        egl.eglDestroySurface(display, surface);
    }

    /** Leaves it current. */
    private static native boolean makeFreeContext();
}
