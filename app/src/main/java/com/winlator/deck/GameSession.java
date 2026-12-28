package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.view.PixelCopy;

import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.WineUtils;
import com.winlator.widget.XServerView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Runs beside one game: keeps its last saves, each with a picture of the moment it was written, and notices when the
 * game ended by an error.
 */
public class GameSession extends Thread implements Callback<String> {
    private static final int INTERVAL = 4000, SPACING = 180000, SHORTEST_GAME = 60000, WIDTH = 480;
    private final Shortcut shortcut;
    private final XServerView view;
    private final SaveKeeper keeper;
    private final Object lock = new Object();
    private volatile boolean paused, ended;
    private boolean ready, pending, crashNoted;
    private byte[] picture;
    private long lastPack, gameSeen;
    private volatile long lastSave, fault;

    public GameSession(Shortcut shortcut, XServerView view) {
        super("GameSession");
        this.shortcut = shortcut;
        this.view = view;
        keeper = keeper(shortcut);
        setDaemon(true);
    }

    static SaveKeeper keeper(Shortcut shortcut) {
        File exe = shortcut.isLinkPath() ? null : new File(WineUtils.dosToUnixPath(shortcut.path, shortcut.container));
        File folder = exe != null ? gameFolder(exe) : null;
        // A game lying loose among the downloads has no folder of its own.
        if (folder != null && (folder.getPath().equals(AppUtils.DIRECTORY_DOWNLOADS) || folder.getPath().split("/").length < 5)) folder = null;
        return new SaveKeeper(new File(shortcut.container.getRootDir(), ".wine/drive_c"), folder, GameStore.savesFolder(shortcut.name));
    }

    /** Many games keep the program some folders below their own. */
    static File gameFolder(File exe) {
        File folder = exe.getParentFile();
        while (folder != null && folder.getParentFile() != null && folder.getName().toLowerCase(Locale.ROOT).matches("bin.*|win32|win64|x64|x86|retail|system")) folder = folder.getParentFile();
        return folder;
    }

    @Override
    public void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        try {
            long start = System.currentTimeMillis(), wait;
            synchronized (lock) {
                keeper.start();
                ready = true;
                // A slow card must not be read all the time.
                wait = Math.max(INTERVAL, (System.currentTimeMillis() - start) * 20);
            }
            while (!ended) {
                sleep(wait);
                if (paused || ended) continue;
                synchronized (lock) {
                    look();
                    if (pending && System.currentTimeMillis() - lastPack >= SPACING && !changedNow) pack();
                }
            }
        }
        catch (InterruptedException e) {}
    }

    private boolean changedNow;

    private void look() {
        changedNow = keeper.poll();
        long now = System.currentTimeMillis();
        if (changedNow) {
            pending = true;
            lastSave = now;
            byte[] taken = grabAndWait();
            if (taken != null) picture = taken;
        }
        if (fault > 0 || gameSeen == 0) {
            boolean runs = MemoryWatch.findGame(MemoryWatch.program(shortcut.path)) != null;
            if (runs && gameSeen == 0) gameSeen = now;
            if (!runs) noteCrash();
        }
    }

    private void pack() {
        try {
            File zip = keeper.pack(picture, lastSave);
            Log.i("ShadowDeck", "Saves kept: "+zip);
        }
        catch (IOException e) {
            Log.w("ShadowDeck", "Saves not kept", e);
        }
        pending = false;
        lastPack = System.currentTimeMillis();
    }

    /** Wine writes this line for any program, so the game itself must be gone too. */
    @Override
    public void call(String text) {
        if (text.startsWith("wine: Unhandled")) fault = System.currentTimeMillis();
    }

    private void noteCrash() {
        long now = System.currentTimeMillis();
        if (crashNoted || fault == 0 || gameSeen == 0 || fault - gameSeen < SHORTEST_GAME || now - fault > 60000) return;
        crashNoted = true;
        GameFixes.onCrash(shortcut);
    }

    /** Zero when the game saved nothing since it started. */
    public long getLastSave() {
        return lastSave;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /** Keeps what was saved last. May take a moment. */
    public void flush() {
        synchronized (lock) {
            if (!ready) return;
            if (!paused) look();
            if (pending) pack();
        }
    }

    public void finish() {
        ended = true;
        flush();
        interrupt();
    }

    private byte[] grabAndWait() {
        CountDownLatch done = new CountDownLatch(1);
        byte[][] result = new byte[1][];
        grab(view, (bytes) -> {
            result[0] = bytes;
            done.countDown();
        });
        try {
            done.await(1500, TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException e) {
            currentThread().interrupt();
        }
        return result[0];
    }

    /** A small picture of the game, taken by the graphics chip without slowing the game. Null when there is none. */
    public static void grab(XServerView view, Callback<byte[]> callback) {
        int width = view.getWidth(), height = view.getHeight();
        if (width < 1 || height < 1 || !view.getHolder().getSurface().isValid()) {
            callback.call(null);
            return;
        }
        Bitmap bitmap = Bitmap.createBitmap(WIDTH, Math.max(1, WIDTH * height / width), Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(view, bitmap, (status) -> {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (status == PixelCopy.SUCCESS) bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out);
                bitmap.recycle();
                callback.call(status == PixelCopy.SUCCESS ? out.toByteArray() : null);
            }, new Handler(Looper.getMainLooper()));
        }
        catch (IllegalArgumentException e) {
            // The surface went away in between.
            callback.call(null);
        }
    }
}
